package dev.adddi;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

public final class PortalFrame {
    /** Interior width/height 1..62, so the outer frame can be anything from 3x3 to 64x64. */
    public static final int MIN_INTERIOR_WIDTH = 1;
    public static final int MAX_INTERIOR_WIDTH = 62;
    public static final int MIN_INTERIOR_HEIGHT = 1;
    public static final int MAX_INTERIOR_HEIGHT = 62;

    /**
     * A rectangular portal region in the world. {@code origin} is the block of the
     * interior's minimum corner; the opening extends along {@code axis} and upwards.
     */
    public record Region(Direction.Axis axis, BlockPos origin, int width, int height) {
        public BlockPos at(int alongAxis, int y) {
            return axis == Direction.Axis.X
                ? origin.add(alongAxis, y, 0)
                : origin.add(0, y, alongAxis);
        }

        public List<BlockPos> cells() {
            List<BlockPos> positions = new ArrayList<>(width * height);
            for (int u = 0; u < width; u++) {
                for (int y = 0; y < height; y++) {
                    positions.add(at(u, y));
                }
            }
            return positions;
        }

        public Vec3d center() {
            if (axis == Direction.Axis.X) {
                return new Vec3d(origin.getX() + width / 2.0D, origin.getY() + height / 2.0D, origin.getZ() + 0.5D);
            }
            return new Vec3d(origin.getX() + 0.5D, origin.getY() + height / 2.0D, origin.getZ() + width / 2.0D);
        }

        public Vec3d axisW() {
            return axis == Direction.Axis.X ? new Vec3d(1.0D, 0.0D, 0.0D) : new Vec3d(0.0D, 0.0D, 1.0D);
        }

        /**
         * Width axis signed so that axisW x axisH (the portal normal) points towards the
         * igniting player, i.e. the visible face of the portal faces its creator.
         */
        public Vec3d axisW(Direction facing) {
            if (axis == Direction.Axis.X) {
                return new Vec3d(facing.getOffsetZ() < 0 ? 1.0D : -1.0D, 0.0D, 0.0D);
            }
            return new Vec3d(0.0D, 0.0D, facing.getOffsetX() > 0 ? 1.0D : -1.0D);
        }
    }

    private PortalFrame() {
    }

    /**
     * Tries to ignite a portal for the given clicked frame block. The scan order follows the
     * player's horizontal facing first so a freshly built portal is oriented towards its
     * creator.
     */
    public static boolean tryIgnite(World world, BlockPos clicked, Direction facing) {
        if (!(world instanceof ServerWorld serverWorld)) {
            return false;
        }
        BlockState clickedState = world.getBlockState(clicked);

        for (DimConfig config : DimensionManager.configs()) {
            Block frame = config.frame();
            if (frame == null || frame == Blocks.AIR || !clickedState.isOf(frame)) {
                continue;
            }
            Direction.Axis preferredAxis = facing.getAxis() == Direction.Axis.X
                ? Direction.Axis.Z : Direction.Axis.X;
            Region region = findRegion(serverWorld, clicked, frame, preferredAxis);
            if (region != null) {
                return build(serverWorld, config, region, facing);
            }
        }
        return false;
    }

    /**
     * Locates the portal rectangle that the clicked frame block belongs to without igniting it.
     * The searched rectangle range is outer 3x3 up to 64x64 (interior 1x1..62x62).
     */
    public static Region findRegion(ServerWorld world, BlockPos clicked, Block frame, Direction.Axis preferredAxis) {
        if (frame == null || frame == Blocks.AIR || !world.getBlockState(clicked).isOf(frame)) {
            return null;
        }
        if (!hasOpenNeighbour(world, clicked)) {
            return null;
        }

        Direction.Axis[] order = preferredAxis == Direction.Axis.Z
            ? new Direction.Axis[]{Direction.Axis.Z, Direction.Axis.X}
            : new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z};

        for (Direction.Axis axis : order) {
            for (int width = MIN_INTERIOR_WIDTH; width <= MAX_INTERIOR_WIDTH; width++) {
                for (int height = MIN_INTERIOR_HEIGHT; height <= MAX_INTERIOR_HEIGHT; height++) {
                    Region region = tryRing(world, frame, clicked, axis, width, height);
                    if (region != null) {
                        return region;
                    }
                }
            }
        }
        return null;
    }

    private static Region tryRing(ServerWorld world, Block frame, BlockPos clicked,
                                  Direction.Axis axis, int width, int height) {
        // The clicked block can only be one of the ring cells: the two side columns plus
        // the top and bottom rows.
        for (int relY = -1; relY <= height; relY++) {
            Region region = candidate(world, frame, clicked, axis, width, height, -1, relY);
            if (region != null) {
                return region;
            }
            region = candidate(world, frame, clicked, axis, width, height, width, relY);
            if (region != null) {
                return region;
            }
        }
        for (int relAxis = 0; relAxis < width; relAxis++) {
            Region region = candidate(world, frame, clicked, axis, width, height, relAxis, -1);
            if (region != null) {
                return region;
            }
            region = candidate(world, frame, clicked, axis, width, height, relAxis, height);
            if (region != null) {
                return region;
            }
        }
        return null;
    }

    private static Region candidate(ServerWorld world, Block frame, BlockPos clicked,
                                    Direction.Axis axis, int width, int height, int relAxis, int relY) {
        BlockPos origin = axis == Direction.Axis.X
            ? clicked.add(-relAxis, -relY, 0)
            : clicked.add(0, -relY, -relAxis);
        if (matches(world, frame, origin, axis, width, height)) {
            return new Region(axis, origin, width, height);
        }
        return null;
    }

    private static boolean matches(ServerWorld world, Block frame, BlockPos origin,
                                   Direction.Axis axis, int width, int height) {
        for (int u = 0; u < width; u++) {
            for (int y = 0; y < height; y++) {
                BlockState interior = world.getBlockState(at(origin, axis, u, y));
                if (!interior.isAir() && !interior.isOf(AdddiMod.PORTAL)) {
                    return false;
                }
            }
        }
        for (int u = -1; u <= width; u++) {
            for (int y = -1; y <= height; y++) {
                boolean isInterior = u >= 0 && u < width && y >= 0 && y < height;
                if (isInterior) {
                    continue;
                }
                if (!world.getBlockState(at(origin, axis, u, y)).isOf(frame)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean build(ServerWorld world, DimConfig config, Region region, Direction facing) {
        // Remember where the portal was opened so block portals can send the player back.
        config.returnWorld = world.getRegistryKey().getValue().toString();
        config.returnX = region.center().x;
        config.returnY = region.origin().getY();
        config.returnZ = region.center().z;
        config.returnYaw = facing.getPositiveHorizontalDegrees();
        Direction.Axis axis = region.axis();
        int width = region.width();
        int height = region.height();

        // Immersive Portals 6.0.7 + Sodium 0.8.14 crash inside the IP/Sodium render path when
        // one portal renders another portal (ip_cachedBatchesForPortalRendering keeps null
        // pads). With Sodium installed we keep our own block portal, which never renders
        // another dimension, so that bug cannot trigger.
        boolean useIpPortal = IpCompat.usable() && config.doorBlockId() == null;
        if (useIpPortal) {
            // Remember every interior cell even while IP owns the actual portal, so that
            // the block-based fallback and the per-portal commands can find this portal later.
            for (BlockPos pos : region.cells()) {
                DimensionManager.linkPortal(world.getRegistryKey(), pos, config.dimensionId());
            }

            if (IpCompat.spawnPortal(world, region.center(), region.axisW(facing),
                new Vec3d(0.0D, 1.0D, 0.0D), width, height, config.dimensionId(), config.destination())) {
                for (BlockPos pos : region.cells()) {
                    if (world.getBlockState(pos).isOf(AdddiMod.PORTAL)) {
                        world.setBlockState(pos, Blocks.AIR.getDefaultState(), 3);
                    }
                    PortalVisuals.clearDisplay(world, pos);
                }
                DimensionManager.save();
                playIgniteSound(world, config, region.origin());
                return true;
            }
        }

        boolean hidden = config.doorBlockId() != null;
        for (BlockPos pos : region.cells()) {
            world.setBlockState(pos, AdddiMod.PORTAL.getDefaultState().with(PortalBlock.HIDDEN, hidden), 3);
            DimensionManager.linkPortal(world.getRegistryKey(), pos, config.dimensionId());
            if (hidden) {
                PortalVisuals.updateDisplay(world, pos, config);
            }
        }

        DimensionManager.save();
        playIgniteSound(world, config, region.origin());
        return true;
    }

    public static DimConfig configForFrameBlock(Block block) {
        if (block == null || block == Blocks.AIR) {
            return null;
        }
        for (DimConfig config : DimensionManager.configs()) {
            if (config.frame() == block) {
                return config;
            }
        }
        return null;
    }

    private static void playIgniteSound(ServerWorld world, DimConfig config, BlockPos origin) {
        SoundEvent event = SoundEvents.BLOCK_PORTAL_TRIGGER;
        Identifier soundId = config.soundId();
        if (soundId != null) {
            SoundEvent custom = net.minecraft.registry.Registries.SOUND_EVENT.get(soundId);
            if (custom != null) {
                event = custom;
            }
        }
        world.playSound(null, origin.getX() + 0.5D, origin.getY() + 0.5D, origin.getZ() + 0.5D,
            event, SoundCategory.BLOCKS, 1.0F, 1.0F);
    }

    private static boolean hasOpenNeighbour(ServerWorld world, BlockPos clicked) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) {
                        continue;
                    }
                    BlockState state = world.getBlockState(clicked.add(dx, dy, dz));
                    if (state.isAir() || state.isOf(AdddiMod.PORTAL)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static BlockPos at(BlockPos origin, Direction.Axis axis, int alongAxis, int y) {
        return axis == Direction.Axis.X
            ? origin.add(alongAxis, y, 0)
            : origin.add(0, y, alongAxis);
    }

    public static DimConfig findNearbyConfig(ServerWorld world, BlockPos center) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    Block block = world.getBlockState(center.add(dx, dy, dz)).getBlock();
                    for (DimConfig config : DimensionManager.configs()) {
                        Block frame = config.frame();
                        if (frame != null && frame != Blocks.AIR && block == frame) {
                            return config;
                        }
                    }
                }
            }
        }
        return null;
    }
}
