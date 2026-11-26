package io.github.koukou87901.kinenautics;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import io.github.koukou87901.kinenautics.config.KinenauticsConfig;
import io.github.koukou87901.kinenautics.debug.RopeDebugCommand;
import io.github.koukou87901.kinenautics.network.KinenauticsNetwork;
import io.github.koukou87901.kinenautics.registry.KinenauticsRegistry;
import io.github.koukou87901.kinenautics.rope.KineticRopeManager;
import io.github.koukou87901.kinenautics.rope.RopeTracking;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

@Mod(Kinenautics.MOD_ID)
public final class Kinenautics {
    public static final String MOD_ID = "kinenautics";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Kinenautics(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, KinenauticsConfig.COMMON_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, KinenauticsConfig.CLIENT_SPEC);
        KinenauticsRegistry.register(modBus);
        modBus.addListener(KinenauticsNetwork::register);

        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> RopeDebugCommand.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                KineticRopeManager.get(level).tick();
            }
        });
        SableEventPlatform.INSTANCE.onSubLevelContainerReady((level, subLevels) -> {
            if (subLevels instanceof ServerSubLevelContainer server && level instanceof ServerLevel serverLevel) {
                server.trackingSystem().addTrackingPlugin(new RopeTracking(serverLevel));
            }
        });

        if (FMLEnvironment.dist == Dist.CLIENT) {
            io.github.koukou87901.kinenautics.client.KinenauticsClient.init(modBus);
        }
    }
}
