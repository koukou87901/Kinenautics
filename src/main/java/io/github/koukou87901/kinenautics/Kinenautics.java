package io.github.koukou87901.kinenautics;

import com.mojang.logging.LogUtils;
import io.github.koukou87901.kinenautics.config.KinenauticsConfig;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(Kinenautics.MOD_ID)
public final class Kinenautics {
    public static final String MOD_ID = "kinenautics";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Kinenautics(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, KinenauticsConfig.COMMON_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, KinenauticsConfig.CLIENT_SPEC);
    }
}
