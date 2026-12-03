package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;

/** Plays the circuit board's interface sounds for the local player. */
public final class CircuitUiSounds {
    private CircuitUiSounds() {
    }

    public static void placeNode() {
        play(ModSounds.PLACE_NODE.get());
    }

    public static void removeNode() {
        play(ModSounds.REMOVE_NODE.get());
    }

    public static void groupRemove() {
        play(ModSounds.GROUP_REMOVE.get());
    }

    public static void cutWire() {
        play(ModSounds.CUT_WIRE.get());
    }

    public static void wireFirst() {
        play(ModSounds.WIRE_FIRST.get());
    }

    public static void wireSecond() {
        play(ModSounds.WIRE_SECOND.get());
    }

    public static void configureValueScrollUp() {
        play(ModSounds.CONFIGURE_VALUE_SCROLL_UP.get());
    }

    public static void configureValueScrollDown() {
        play(ModSounds.CONFIGURE_VALUE_SCROLL_DOWN.get());
    }

    private static void play(SoundEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return;
        }
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(event, 1.0f, 1.0f));
    }
}
