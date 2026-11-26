package io.github.koukou87901.kinenautics.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class KinenauticsClient {
    private KinenauticsClient() {
    }

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ClientKineticRopes.tick());
        NeoForge.EVENT_BUS.addListener(KineticRopeRenderer::onRenderLevel);
    }
}
