package io.github.koukou87901.kinenautics.mixin;

import dev.simulated_team.simulated.content.blocks.rope.strand.client.ClientRopePoint;
import dev.simulated_team.simulated.content.blocks.rope.strand.client.RopeStrandRenderer;
import io.github.koukou87901.kinenautics.client.RopeTerrainRenderFix;
import io.github.koukou87901.kinenautics.config.KinenauticsConfig;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Post-processes the rope render points so the drawn rope stays out of terrain. */
@Mixin(value = RopeStrandRenderer.class, remap = false)
public abstract class RopeStrandRendererMixin {
    @Inject(method = "buildRenderPoints", at = @At("RETURN"), cancellable = true)
    private static void kinenautics$keepOutOfTerrain(float partialTick, List<ClientRopePoint> inputPoints,
                                                     CallbackInfoReturnable<ObjectArrayList<RopeStrandRenderer.RopeRenderPoint>> cir) {
        if (!KinenauticsConfig.ropeTerrainRenderFix()) {
            return;
        }
        ObjectArrayList<RopeStrandRenderer.RopeRenderPoint> points = cir.getReturnValue();
        if (points != null && points.size() >= 2) {
            cir.setReturnValue(RopeTerrainRenderFix.apply(points));
        }
    }
}
