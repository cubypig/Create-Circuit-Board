package com.ehren.createcircuitboard.circuit;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.circuit.network.CircuitBoardViewers;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = CreateCircuitBoardMod.MOD_ID)
public final class CircuitBoardServerEvents {
    private CircuitBoardServerEvents() {
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        CircuitBoardViewers.tick(event.getServer());
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CircuitBoardViewers.unregister(player);
        }
    }
}
