package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Holds the client-side circuit board screen state and routes incoming sync packets to it. */
public final class CircuitBoardClientHandler {
    private CircuitBoardClientHandler() {
    }

    public static void openScreen(BlockPos boardPos) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.setScreen(new CircuitBoardScreen(boardPos));
    }

    public static void onSync(CircuitSyncPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CircuitBoardScreen screen && screen.getBoardPos().equals(payload.boardPos())) {
            screen.applySync(payload);
        }
    }
}
