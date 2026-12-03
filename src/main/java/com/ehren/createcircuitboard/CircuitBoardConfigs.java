package com.ehren.createcircuitboard;

import net.createmod.catnip.config.ConfigBase;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

/** Server options edited from Create's config screen, under this mod's entry. */
public final class CircuitBoardConfigs extends ConfigBase {
    private static CircuitBoardConfigs instance;

    public final ConfigBool enableUploadingCustomAudio = b(false, "enableUploadingCustomAudio",
            "Lets players upload .ogg files onto sound nodes. Nearby players can hear an uploaded clip. Built-in 8-bit tones stay available either way.");
    public final ConfigBool enableIntegratedSensors = b(true, "enableIntegratedSensors",
            "Allows Simulated sensor nodes when Simulated is installed. Each sensor still has to be unlocked on a board.");
    public final ConfigInt baseNodeLimit = i(25, 1, 10000, "baseNodeLimit",
            "How many nodes a new circuit board can hold.");
    public final ConfigInt upgradeItemNodeValue = i(25, 1, 10000, "upgradeItemNodeValue",
            "How many nodes each Circuit Extension Upgrade adds.");

    private CircuitBoardConfigs() {
    }

    public static void register(ModContainer container) {
        Pair<CircuitBoardConfigs, ModConfigSpec> specPair = new ModConfigSpec.Builder().configure(builder -> {
            CircuitBoardConfigs config = new CircuitBoardConfigs();
            config.registerAll(builder);
            return config;
        });
        instance = specPair.getLeft();
        instance.specification = specPair.getRight();
        container.registerConfig(ModConfig.Type.SERVER, instance.specification);
    }

    public static boolean allowCustomAudio() {
        return loaded() && instance.enableUploadingCustomAudio.get();
    }

    public static boolean integratedSensors() {
        // Recipe conditions run while the world is opening, before the server config exists.
        return !loaded() || instance.enableIntegratedSensors.get();
    }

    public static int baseNodeLimit() {
        return loaded() ? instance.baseNodeLimit.get() : 25;
    }

    public static int upgradeNodeValue() {
        return loaded() ? instance.upgradeItemNodeValue.get() : 25;
    }

    private static boolean loaded() {
        return instance != null && instance.specification != null && instance.specification.isLoaded();
    }

    @Override
    public String getName() {
        return "server";
    }
}
