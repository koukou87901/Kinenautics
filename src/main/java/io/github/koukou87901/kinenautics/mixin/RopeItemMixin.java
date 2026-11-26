package io.github.koukou87901.kinenautics.mixin;

import dev.simulated_team.simulated.content.items.rope.RopeItem.RopeItem;
import io.github.koukou87901.kinenautics.rope.RopeRouting;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds Kinenautics route mode to Simulated's rope item. Clicks that are not ours fall through unchanged. */
@Mixin(value = RopeItem.class, remap = false)
public abstract class RopeItemMixin {
    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void kinenautics$routeMode(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        InteractionResult result = RopeRouting.useOn(context);
        if (result != null) {
            cir.setReturnValue(result);
        }
    }
}
