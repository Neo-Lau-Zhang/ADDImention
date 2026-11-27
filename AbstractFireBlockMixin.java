package dev.adddi.mixin;

import dev.adddi.DimensionManager;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla only allows lighting a nether portal in the overworld or the nether
 * ({@code AbstractFireBlock.isOverworldOrNether}). Custom adddi dimensions are neither, so
 * lighting an obsidian frame there silently produced a normal fire. This mixin also accepts
 * adddi dimensions, letting vanilla create the nether portal in them.
 */
@Mixin(AbstractFireBlock.class)
public class AbstractFireBlockMixin {
    @Inject(method = "isOverworldOrNether", at = @At("HEAD"), cancellable = true)
    private static void adddi$allowAdddiDimensions(World world, CallbackInfoReturnable<Boolean> info) {
        if (DimensionManager.isAdddiDimension(world.getRegistryKey())) {
            info.setReturnValue(true);
        }
    }
}
