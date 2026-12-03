package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import com.ehren.createcircuitboard.circuit.CircuitNode;
import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.CircuitSoundStorage;
import com.ehren.createcircuitboard.compat.SimulatedCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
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
        registrar.playToServer(SetNodeSensorConfigPayload.TYPE, SetNodeSensorConfigPayload.CODEC, CircuitBoardNetworking::handleSetNodeSensorConfig);
        registrar.playToServer(SetNodeLabelPayload.TYPE, SetNodeLabelPayload.CODEC, CircuitBoardNetworking::handleSetNodeLabel);
        registrar.playToServer(SetWirePayload.TYPE, SetWirePayload.CODEC, CircuitBoardNetworking::handleSetWire);
        registrar.playToServer(LoadCircuitPayload.TYPE, LoadCircuitPayload.CODEC, CircuitBoardNetworking::handleLoadCircuit);
        registrar.playToServer(RequestCircuitMonitorSyncPayload.TYPE, RequestCircuitMonitorSyncPayload.CODEC,
                CircuitBoardNetworking::handleMonitorSync);
        registrar.playToServer(ResetCircuitMonitorPayload.TYPE, ResetCircuitMonitorPayload.CODEC,
                CircuitBoardNetworking::handleResetMonitor);
        registrar.playToServer(UndoCircuitPayload.TYPE, UndoCircuitPayload.CODEC, CircuitBoardNetworking::handleUndoCircuit);
        registrar.playToServer(RedoCircuitPayload.TYPE, RedoCircuitPayload.CODEC, CircuitBoardNetworking::handleRedoCircuit);
        registrar.playToServer(UploadCircuitSoundPayload.TYPE, UploadCircuitSoundPayload.CODEC, CircuitBoardNetworking::handleUploadSound);
        registrar.playToServer(ClearCircuitSoundPayload.TYPE, ClearCircuitSoundPayload.CODEC, CircuitBoardNetworking::handleClearSound);
        registrar.playToServer(RequestCircuitSoundPayload.TYPE, RequestCircuitSoundPayload.CODEC, CircuitBoardNetworking::handleRequestSound);
        registrar.playToServer(UnregisterCircuitViewerPayload.TYPE, UnregisterCircuitViewerPayload.CODEC,
                CircuitBoardNetworking::handleUnregisterViewer);

        registrar.playToClient(OpenCircuitScreenPayload.TYPE, OpenCircuitScreenPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitBoardClientHandler.openScreen(payload.boardPos())));
        registrar.playToClient(OpenCircuitMonitorPayload.TYPE, OpenCircuitMonitorPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitBoardClientHandler.openMonitor(payload.boardPos())));
        registrar.playToClient(CircuitSyncPayload.TYPE, CircuitSyncPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitBoardClientHandler.onSync(payload)));
        registrar.playToClient(PlayCircuitSoundPayload.TYPE, PlayCircuitSoundPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitSoundPlayer.play(payload)));
        registrar.playToClient(CircuitSoundDataPayload.TYPE, CircuitSoundDataPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitSoundPlayer.remember(payload.soundId(), payload.data())));
        registrar.playToClient(CircuitNoticePayload.TYPE, CircuitNoticePayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        com.ehren.createcircuitboard.circuit.client.CircuitBoardClientHandler.showNotice(payload.translationKey())));
    }

    public static void openScreen(ServerPlayer player, CircuitBoardBlockEntity board) {
        CircuitBoardViewers.register(player, board.getBlockPos());
        PacketDistributor.sendToPlayer(player, new OpenCircuitScreenPayload(board.getBlockPos()));
        PacketDistributor.sendToPlayer(player, CircuitSyncPayload.of(board));
    }

    public static void openMonitorScreen(ServerPlayer player, BlockPos boardPos) {
        if (resolveBoardForSync(player, boardPos) instanceof CircuitBoardBlockEntity board) {
            PacketDistributor.sendToPlayer(player, new OpenCircuitMonitorPayload(boardPos));
            PacketDistributor.sendToPlayer(player, CircuitSyncPayload.of(board));
        }
    }

    private static void handleMonitorSync(RequestCircuitMonitorSyncPayload payload,
                                          net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            if (resolveBoardForSync(player, payload.boardPos()) instanceof CircuitBoardBlockEntity board) {
                PacketDistributor.sendToPlayer(player, CircuitSyncPayload.of(board));
            }
        });
    }

    private static void handleUnregisterViewer(UnregisterCircuitViewerPayload payload,
                                               net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                CircuitBoardViewers.unregister(player);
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
     * Live GUI refreshes deliberately skip the player-distance check. Sable sublevels can report
     * board coordinates in a different space from the player, even while the player is viewing or
     * editing the board. Sync is read-only, so this cannot mutate a board or bypass permissions.
     */
    public static CircuitBoardBlockEntity resolveBoardForSync(ServerPlayer player, BlockPos boardPos) {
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
            board.recordHistoryBeforeEdit();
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
            if (!kind.isAvailable() || (kind.isSimulatedSensor() && !board.isSimulatedSensorUnlocked(kind))) {
                return;
            }
            board.recordHistoryBeforeEdit();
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
            if (payload.nodeIds().isEmpty()) {
                return;
            }
            board.recordHistoryBeforeEdit();
            for (int nodeId : payload.nodeIds()) {
                board.removeNode(nodeId);
            }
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
            if (payload.moves().isEmpty()) {
                return;
            }
            board.recordHistoryBeforeEdit();
            for (MoveNodePayload.Move move : payload.moves()) {
                board.moveNode(move.nodeId(), move.gridX(), move.gridY());
            }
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
            if (!kind.isAvailable() || (kind.isSimulatedSensor() && !board.isSimulatedSensorUnlocked(kind))) {
                return;
            }
            board.recordHistoryBeforeEdit();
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
            board.recordHistoryBeforeEdit();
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

            board.recordHistoryBeforeEdit();
            board.setNodeConfigValue(payload.nodeId(), payload.value());
            syncAndBroadcast(board);
        });
    }

    private static void handleSetNodeSensorConfig(SetNodeSensorConfigPayload payload,
                                                   net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board != null) {
                board.recordHistoryBeforeEdit();
                if (!board.setNodeSensorConfig(payload.nodeId(), payload.slot(), payload.value())) return;
                syncAndBroadcast(board);
            }
        });
    }

    private static void handleSetNodeLabel(SetNodeLabelPayload payload, net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            board.recordHistoryBeforeEdit();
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
            board.recordHistoryBeforeEdit();
            if (payload.add()) {
                board.addWire(payload.fromNodeId(), payload.toNodeId(), payload.fromPort());
            } else {
                board.removeWire(payload.fromNodeId(), payload.toNodeId(), payload.fromPort());
            }
            syncAndBroadcast(board);
        });
    }

    private static void handleUndoCircuit(UndoCircuitPayload payload,
                                          net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board != null && board.undo()) syncAndBroadcast(board);
        });
    }

    private static void handleRedoCircuit(RedoCircuitPayload payload,
                                          net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board != null && board.redo()) syncAndBroadcast(board);
        });
    }

    public static void playSound(ServerLevel level, BlockPos boardPos, CircuitNode node, boolean stop) {
        Vec3 projected = SimulatedCompat.worldSoundPosition(level, boardPos);
        Vec3 block = Vec3.atCenterOf(boardPos);
        int soundId = node.getAuxB();
        if (!stop && soundId != 0 && CircuitSoundStorage.get(level).get(soundId) == null) {
            soundId = 0;
        }
        PlayCircuitSoundPayload payload = new PlayCircuitSoundPayload(boardPos, node.getId(),
                projected.x, projected.y, projected.z, node.getAuxA(), node.getConfigValue(),
                Math.max(1, node.getSignal()), soundId, stop);
        double rangeSq = 48.0 * 48.0;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(projected) <= rangeSq || player.distanceToSqr(block) <= rangeSq) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    private static void handleUploadSound(UploadCircuitSoundPayload payload,
                                          net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null || !(player.level() instanceof ServerLevel level)) {
                return;
            }
            CircuitNode node = board.getNode(payload.nodeId());
            if (!com.ehren.createcircuitboard.CircuitBoardConfigs.allowCustomAudio()) {
                notice(player, "gui.createcircuitboard.sound.uploads_disabled");
                return;
            }
            if (node == null || node.getKind() != CircuitNodeKind.SOUND || !CircuitSoundStorage.isOgg(payload.data())) {
                notice(player, "gui.createcircuitboard.sound.invalid");
                return;
            }
            int soundId = CircuitSoundStorage.get(level).store(payload.data());
            board.recordHistoryBeforeEdit();
            node.setAuxB(soundId);
            board.setChanged();
            syncAndBroadcast(board);
            CircuitSoundDataPayload data = new CircuitSoundDataPayload(soundId, payload.data());
            PacketDistributor.sendToPlayer(player, data);
            PacketDistributor.sendToPlayersTrackingChunk(level, new net.minecraft.world.level.ChunkPos(payload.boardPos()), data);
            notice(player, "gui.createcircuitboard.sound.imported");
        });
    }

    private static void notice(ServerPlayer player, String translationKey) {
        PacketDistributor.sendToPlayer(player, new CircuitNoticePayload(translationKey));
    }

    private static void handleClearSound(ClearCircuitSoundPayload payload,
                                         net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            ServerPlayer player = (ServerPlayer) context.player();
            CircuitBoardBlockEntity board = resolveBoard(player, payload.boardPos());
            if (board == null) {
                return;
            }
            CircuitNode node = board.getNode(payload.nodeId());
            if (node == null || node.getKind() != CircuitNodeKind.SOUND || node.getAuxB() == 0) {
                return;
            }
            board.recordHistoryBeforeEdit();
            node.setAuxB(0);
            board.setChanged();
            syncAndBroadcast(board);
        });
    }

    private static void handleRequestSound(RequestCircuitSoundPayload payload,
                                           net.neoforged.neoforge.network.handling.IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) {
                return;
            }
            byte[] data = CircuitSoundStorage.get(level).get(payload.soundId());
            if (data != null) {
                PacketDistributor.sendToPlayer(player, new CircuitSoundDataPayload(payload.soundId(), data));
            }
        });
    }
}
