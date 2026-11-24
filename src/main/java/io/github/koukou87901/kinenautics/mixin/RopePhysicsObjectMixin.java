package io.github.koukou87901.kinenautics.mixin;

import dev.ryanhcode.sable.api.physics.object.rope.RopePhysicsObject;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import io.github.koukou87901.kinenautics.config.KinenauticsConfig;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Raises the collision radius of Simulated rope strands to at least the configured value
 * (default: the thickness the rope is drawn with), so the drawn rope does not sink into the ground.
 * The radius is read when the strand is added to the physics world, after construction.
 */
@Mixin(value = RopePhysicsObject.class, remap = false)
public abstract class RopePhysicsObjectMixin {
    @Shadow
    @Final
    @Mutable
    protected double collisionRadius;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void kinenautics$raiseCollisionRadius(CallbackInfo ci) {
        if ((Object) this instanceof ServerRopeStrand) {
            double min = KinenauticsConfig.minRopeCollisionRadius();
            if (min > this.collisionRadius) {
                this.collisionRadius = min;
            }
        }
    }
}
