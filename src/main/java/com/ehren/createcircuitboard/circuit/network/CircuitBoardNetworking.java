package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers and handles all circuit-board networking. Client actions are validated
 * against a max distance from the block and always resolved via the board's block entity,
 * which owns the authoritative grid state and Create redstone-link registration.
 */
public final class CircuitBoardNetworking {
    private static final double MAX_INTERACTION_DISTANCE_SQ = 8.0 * 8.0;

    private CircuitBoardNetworking() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToServer(AddNodePayload.TYPE, AddNodePayload.CODEC, CircuitBoardNetworking::handleAddNode);
        registrar.playToServer(RemoveNodePayload.TYPE, RemoveNodePayload.CODEC, CircuitBoardNetworking::handleRemoveNode);
        registrar.playToServer(MoveNodePayload.TYPE, MoveNodePayload.CODEC, CircuitBoardNetworking::handleMoveNode);
        registrar.playToServer(SetNodeKindPayload.TYPE, SetNodeKindPayload.CODEC, CircuitBoardNetworking::handleSetNodeKind);
        registrar.playToServer(SetNodeFrequencyPayload.TYPE, SetNodeFrequencyPayload.CODEC, CircuitBoardNetworking::handleSetNodeFrequency);
        registrar.playToServer(SetNodeConfigValuePayload.TYPE, SetNodeConfigValuePayload.CODEC, CircuitBoardNetworking::handleSetNodeConfigValue);
        registrar.playToServer(SetNodeLabelPayload.TYPE, SetNodeLabelPayload.CODEC, CircuitBoardNetworking::handleSetNodeLabel);
        registrar.playToServer(SetWirePayload.TYPE, SetWirePayload.CODEC, CircuitBoardNetworking::handleSetWire);
        registrar.playToServer(LoadCircuitPayload.TYPE, LoadCircuitPayload.CODEC, CircuitBoardNetworking::handleLoadCircuit);
        registrar.playToServer(RequestCircuitMonitorSyncPayload.TYPE, RequestCircuitMonitorSyncPayload.CODEC,
                CircuitBoardNetworking::handleMonitorSync);
        registrar.playToServer(ResetCircuitMonitorPayload.TYPE, ResetCircuitMonitorPayload.CODEC,
                CircuitBoardNetworking::handleResetMonitor);

        registrar.playToClient(OpenCircuitScreenPayload.TYPE, OpenCircuitScreenPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitBoardClientHandler.openScreen(payload.boardPos())));
        registrar.playToClient(OpenCircuitMonitorPayload.TYPE, OpenCircuitMonitorPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitBoardClientHandler.openMonitor(payload.boardPos())));
        registrar.playToClient(CircuitSyncPayload.TYPE, CircuitSyncPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitBoardClientHandler.onSync(payload)));
    }

    public static void openScreen(ServerPlayer player, CircuitBoardBlockEntity board) {
        PacketDistributor.sendToPlayer(player, new OpenCircuitScreenPayload(board.getBlockPos()));
        PacketDistributor.sendToPlayer(player, CircuitSyncPayload.of(board));
    }

    public static void openMonitorScreen(ServerPlayer player, BlockPos boardPos) {
        if (resolveMonitorBoard(player, boardPos) instanceof CircuitBoardBlockEntity board) {
            PacketDistributor.sendToPlayer(player, new OpenCircuitMonitorPayload(boardPos));
            PacketDistributor.sendToPlayer(player, CircuitSyncPayload.of(board));
        }
    }

    private static void handleMonitorSync(RequestCircuitMonitorSyncPayload payload,
                                          net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            if (resolveMonitorBoard(player, payload.boardPos()) instanceof CircuitBoardBlockEntity board) {
                PacketDistributor.sendToPlayer(player, CircuitSyncPayload.of(board));
            }
        });
    }

    private static void handleResetMonitor(ResetCircuitMonitorPayload payload,
                                           net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            if (player.getMainHandItem().getItem() instanceof com.ehren.createcircuitboard.circuit.CircuitMonitorItem) {
                com.ehren.createcircuitboard.circuit.CircuitMonitorItem.reset(player.getMainHandItem());
            }
            if (player.getOffhandItem().getItem() instanceof com.ehren.createcircuitboard.circuit.CircuitMonitorItem) {
                com.ehren.createcircuitboard.circuit.CircuitMonitorItem.reset(player.getOffhandItem());
            }
        });
    }

    /**
     * Monitor refreshes deliberately do not use the normal player-distance check. Sable sublevels
     * can report their board coordinates in a different space from the player, even while the
     * player is interacting with the board. The monitor is read-only, so the relaxed lookup cannot
     * mutate a board or bypass any editing permission.
     */
    private static CircuitBoardBlockEntity resolveMonitorBoard(ServerPlayer player, BlockPos boardPos) {
        Level level = player.level();
        if (!level.isLoaded(boardPos)) {
            return null;
        }
        return level.getBlockEntity(boardPos) instanceof CircuitBoardBlockEntity board ? board : null;
    }

    private static CircuitBoardBlockEntity resolveBoard(ServerPlayer player, BlockPos boardPos) {
        Level level = player.level();
        if (!level.isLoaded(boardPos)) {
            return null;
        }
        if (player.distanceToSqr(boardPos.getX() + 0.5, boardPos.getY() + 0.5, boardPos.getZ() + 0.5) > MAX_INTERACTION_DISTANCE_SQ) {
            return null;
        }
        if (level.getBlockEntity(boardPos) instanceof CircuitBoardBlockEntity board) {
            return board;
        }
        return null;
    }

    public static void broadcastSync(CircuitBoardBlockEntity board) {
        syncAndBroadcast(board);
    }

    private static void syncAndBroadcast(CircuitBoardBlockEntity board) {
        // Only broadcast our own lightweight CircuitSyncPayload (used by the GUI screen); the vanilla
        // block-entity update packet isn't needed since this block has no client-side renderer that
        // reads its NBT, and would otherwise re-serialize + re-send the full node/wire state on every
        // single edit (and every tick a Clock/Toggle/Ramp/Sequencer node changes).
        PacketDistributor.sendToPlayersTrackingChunk((net.minecraft.server.level.ServerLevel) board.getLevel(),
                new net.minecraft.world.level.ChunkPos(board.getBlockPos()), CircuitSyncPayload.of(board));
    }

    /**
     * Replaces a board's circuit with a blueprint the client loaded from disk. The client refuses
     * over-sized circuits up front for immediate feedback, but the capacity check is re-run here
     * (inside {@link CircuitBoardBlockEntity#applyBlueprint}) because the client is not trusted and
     * the board's capacity may have changed since the screen last synced.
     */
    private static void handleLoadCircuit(LoadCircuitPayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            if (!board.applyBlueprint(payload.blueprint())) {
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("gui.createcircuitboard.circuit_board.load_too_large"), true);
                return;
            }
            syncAndBroadcast(board);
        });
    }

    private static void handleAddNode(AddNodePayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            CircuitNodeKind kind = CircuitNodeKind.byId(payload.kind());
            if (!kind.isAvailable()) {
                return;
            }
            board.addNode(payload.gridX(), payload.gridY(), kind);
            syncAndBroadcast(board);
        });
    }

    private static void handleRemoveNode(RemoveNodePayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            board.removeNode(payload.nodeId());
            syncAndBroadcast(board);
        });
    }

    private static void handleMoveNode(MoveNodePayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            board.moveNode(payload.nodeId(), payload.gridX(), payload.gridY());
            syncAndBroadcast(board);
        });
    }

    private static void handleSetNodeKind(SetNodeKindPayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            CircuitNodeKind kind = CircuitNodeKind.byId(payload.kind());
            if (!kind.isAvailable()) {
                return;
            }
            board.setNodeKind(payload.nodeId(), kind);
            syncAndBroadcast(board);
        });
    }

    private static void handleSetNodeFrequency(SetNodeFrequencyPayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            board.setNodeFrequency(payload.nodeId(), payload.firstSlot(), payload.stack());
            syncAndBroadcast(board);
        });
    }

    private static void handleSetNodeConfigValue(SetNodeConfigValuePayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            board.setNodeConfigValue(payload.nodeId(), payload.value());
            syncAndBroadcast(board);
        });
    }

    private static void handleSetNodeLabel(SetNodeLabelPayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            board.setNodeLabel(payload.nodeId(), payload.label());
            syncAndBroadcast(board);
        });
    }

    private static void handleSetWire(SetWirePayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            if (payload.add()) {
                board.addWire(payload.fromNodeId(), payload.toNodeId());
            } else {
                board.removeWire(payload.fromNodeId(), payload.toNodeId());
            }
            syncAndBroadcast(board);
        });
    }
}
