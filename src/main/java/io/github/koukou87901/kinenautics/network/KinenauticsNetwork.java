package io.github.koukou87901.kinenautics.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class KinenauticsNetwork {
    private KinenauticsNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(RopeShapePayload.TYPE, RopeShapePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.shape(payload)));
        registrar.playToClient(RopeRemovePayload.TYPE, RopeRemovePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.remove(payload)));
    }

    /** Kept in its own class so the dedicated server never loads client code. */
    private static final class ClientHandlers {
        static void shape(RopeShapePayload payload) {
            io.github.koukou87901.kinenautics.client.ClientKineticRopes.handleShape(payload);
        }

        static void remove(RopeRemovePayload payload) {
            io.github.koukou87901.kinenautics.client.ClientKineticRopes.handleRemove(payload);
        }
    }
}
