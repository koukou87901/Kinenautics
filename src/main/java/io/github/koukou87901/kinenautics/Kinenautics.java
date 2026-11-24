package io.github.koukou87901.kinenautics;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(Kinenautics.MOD_ID)
public final class Kinenautics {
    public static final String MOD_ID = "kinenautics";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Kinenautics(IEventBus modBus) {
        LOGGER.info("Kinenautics loaded");
    }
}
