package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Holds the client-side circuit board screen state and routes incoming sync packets to it. */
public final class CircuitBoardClientHandler {
    private CircuitBoardClientHandler() {
    }

    public static void openScreen(BlockPos boardPos) {
        Minecraft minecraft = Minecraft.getInstance();
        // Make sure the circuits folder exists as soon as a board is opened, so a player can drop
        // shared circuit files into it without having to visit the save/load screen first.
        CircuitSoundFiles.folder();
        minecraft.setScreen(new CircuitBoardScreen(boardPos));
    }

    public static void openMonitor(BlockPos boardPos) {
        CircuitMonitorOverlay.show(boardPos);
    }

    public static void showNotice(String translationKey) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CircuitBoardScreen screen) {
            screen.showStatus(Component.translatable(translationKey));
        }
    }

    public static void onSync(CircuitSyncPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CircuitBoardScreen screen && screen.getBoardPos().equals(payload.boardPos())) {
            screen.applySync(payload);
        } else if (CircuitMonitorOverlay.accepts(payload.boardPos())) {
            CircuitMonitorOverlay.applySync(payload);
        }
    }
}
