package com.ehren.createcircuitboard.registry;

import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** UI clicks for the circuit board screen. */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, CreateCircuitBoardMod.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> PLACE_NODE = register("ui.place_node");
    public static final DeferredHolder<SoundEvent, SoundEvent> REMOVE_NODE = register("ui.remove_node");
    public static final DeferredHolder<SoundEvent, SoundEvent> GROUP_REMOVE = register("ui.group_remove");
    public static final DeferredHolder<SoundEvent, SoundEvent> CUT_WIRE = register("ui.cut_wire");
    public static final DeferredHolder<SoundEvent, SoundEvent> WIRE_FIRST = register("ui.wire_connection_first");
    public static final DeferredHolder<SoundEvent, SoundEvent> WIRE_SECOND = register("ui.wire_connection_second");
    public static final DeferredHolder<SoundEvent, SoundEvent> CONFIGURE_VALUE_SCROLL_UP =
            register("ui.configure_value_scroll_up");
    public static final DeferredHolder<SoundEvent, SoundEvent> CONFIGURE_VALUE_SCROLL_DOWN =
            register("ui.configure_value_scroll_down");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(CreateCircuitBoardMod.MOD_ID, name)));
    }

    private ModSounds() {
    }
}
