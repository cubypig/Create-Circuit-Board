package com.ehren.createcircuitboard.circuit.network;

import com.ehren.createcircuitboard.circuit.CircuitBoardBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Players with the circuit editor open receive a direct sync every server tick. */
public final class CircuitBoardViewers {
    private static final Map<UUID, BlockPos> VIEWERS = new HashMap<>();

    private CircuitBoardViewers() {
    }

    public static void register(ServerPlayer player, BlockPos boardPos) {
        VIEWERS.put(player.getUUID(), boardPos.immutable());
    }

    public static void unregister(ServerPlayer player) {
        VIEWERS.remove(player.getUUID());
    }

    public static void tick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, BlockPos>> iterator = VIEWERS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, BlockPos> entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                iterator.remove();
                continue;
            }
            if (CircuitBoardNetworking.resolveBoardForSync(player, entry.getValue())
                    instanceof CircuitBoardBlockEntity board) {
                PacketDistributor.sendToPlayer(player, CircuitSyncPayload.of(board));
            }
        }
    }
}
