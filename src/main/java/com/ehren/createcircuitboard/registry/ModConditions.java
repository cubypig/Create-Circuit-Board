package com.ehren.createcircuitboard.registry;

import com.ehren.createcircuitboard.CircuitBoardConfigs;
import com.ehren.createcircuitboard.CreateCircuitBoardMod;
import com.ehren.createcircuitboard.compat.SimulatedCompat;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Recipe conditions so config-disabled content leaves the crafting book. */
public final class ModConditions {
    public static final DeferredRegister<MapCodec<? extends ICondition>> CONDITION_CODECS =
            DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS, CreateCircuitBoardMod.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends ICondition>, MapCodec<IntegratedSensorsCondition>> INTEGRATED_SENSORS =
            CONDITION_CODECS.register("integrated_sensors", () -> IntegratedSensorsCondition.CODEC);

    private ModConditions() {
    }

    /** True when Simulated is installed and integrated sensors are enabled. */
    public record IntegratedSensorsCondition() implements ICondition {
        public static final MapCodec<IntegratedSensorsCondition> CODEC =
                MapCodec.unit(new IntegratedSensorsCondition());

        @Override
        public boolean test(IContext context) {
            return SimulatedCompat.isLoaded() && CircuitBoardConfigs.integratedSensors();
        }

        @Override
        public MapCodec<? extends ICondition> codec() {
            return CODEC;
        }
    }
}
