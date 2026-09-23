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
        // Make sure the circuits folder exists as soon as a board is opened, so a player can drop
        // shared circuit files into it without having to visit the save/load screen first.
        CircuitStorage.folder();
        minecraft.setScreen(new CircuitBoardScreen(boardPos));
    }

    public static void openMonitor(BlockPos boardPos) {
        Minecraft.getInstance().setScreen(new CircuitMonitorScreen(boardPos));
    }

    public static void onSync(CircuitSyncPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CircuitBoardScreen screen && screen.getBoardPos().equals(payload.boardPos())) {
            screen.applySync(payload);
        } else if (minecraft.screen instanceof CircuitMonitorScreen screen
                && screen.getBoardPos().equals(payload.boardPos())) {
            screen.applySync(payload);
        }
    }
}
