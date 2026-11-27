package dev.adddi;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * Renders a fake block surface inside an ignited portal. Used by
 * {@code /changedoorblockdi}: the portal stops showing the other dimension and
 * looks like a solid block of the configured type instead.
 */
public final class PortalVisuals {
    private PortalVisuals() {
    }

    /** Applies the disguise stored on the config (or removes it when no block is set). */
    public static void updateDisplay(ServerWorld world, BlockPos pos, DimConfig config) {
        Identifier id = config.doorBlockId();
        Block block = id == null ? null : Registries.BLOCK.get(id);
        updateDisplay(world, pos, block);
    }

    /** Replaces the block display at {@code pos} with one showing {@code block}. */
    public static void updateDisplay(ServerWorld world, BlockPos pos, Block block) {
        clearDisplay(world, pos);
        if (block == null || block == Blocks.AIR) {
            return;
        }
        DisplayEntity.BlockDisplayEntity display = EntityType.BLOCK_DISPLAY.create(world, SpawnReason.COMMAND);
        if (display == null) {
            return;
        }
        display.setBlockState(block.getDefaultState());
        display.setPosition(pos.getX(), pos.getY(), pos.getZ());
        display.setNoGravity(true);
        display.setInvulnerable(true);
        display.setSilent(true);
        world.spawnEntity(display);
    }

    public static void clearDisplay(ServerWorld world, BlockPos pos) {
        Box box = new Box(pos).expand(0.5D);
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByClass(
            DisplayEntity.BlockDisplayEntity.class, box, entity -> entity.getBlockPos().equals(pos))) {
            display.discard();
        }
    }
}
