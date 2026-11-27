package dev.adddi;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.api.PortalAPI;
import qouteall.imm_ptl.core.portal.Portal;

import java.util.ArrayList;
import java.util.List;

/**
 * Optional Immersive Portals integration. This class must only be touched when
 * {@code immersive_portals} is actually loaded, otherwise the JVM would try to resolve
 * the IP classes and fail.
 */
public final class IpCompat {
    private IpCompat() {
    }

    public static boolean isLoaded() {
        return FabricLoader.getInstance().isModLoaded("immersive_portals");
    }

    /**
     * Whether see-through IP portals may be used. Immersive Portals 6.0.7 + Sodium 0.8.14
     * crashed on nested portals because IP padded its per-layer batch cache with nulls; the
     * HelperMixin compatibility mixin fills those gaps, so IP portals are safe with Sodium too.
     */
    public static boolean usable() {
        return isLoaded();
    }

    /**
     * Repairs the dynamic dimension registry right after DimLib removes a dimension, before
     * the level data is encoded again. DimLib's removal leaves a null slot in the registry
     * entry list, which otherwise crashes the server on the next autosave.
     */
    public static void registerHooks() {
        try {
            qouteall.dimlib.api.DimensionAPI.SERVER_DIMENSION_DYNAMIC_UPDATE_EVENT.register(
                (server, dimensions) -> DimensionRegistryFixer.repair(server)
            );
            AdddiMod.LOGGER.info("Registered dimension registry repair hook");
        } catch (Throwable throwable) {
            AdddiMod.LOGGER.warn("Failed to register dimension registry repair hook", throwable);
        }
    }

    /**
     * Spawns a real Immersive Portals portal entity inside the ignited frame, so the other
     * dimension is rendered through the opening and IP handles walking through it.
     */
    public static boolean spawnPortal(ServerWorld world, Vec3d center, Vec3d axisW, Vec3d axisH,
                                      double width, double height, Identifier destinationId, Vec3d destination) {
        try {
            Portal portal = Portal.ENTITY_TYPE.create(world, SpawnReason.COMMAND);
            if (portal == null) {
                return false;
            }
            portal.setOriginPos(center);
            portal.setOrientationAndSize(axisW, axisH, width, height);
            portal.setScaleTransformation(1.0D);
            portal.setInteractable(true);
            portal.setTeleportable(true);
            portal.setDestDim(destinationWorldKey(destinationId));
            portal.setDestination(destination);
            McHelper.spawnServerEntity(portal);
            portal.reloadAndSyncToClient();

            Portal reverse = PortalAPI.createReversePortal(portal);
            if (reverse != null) {
                McHelper.spawnServerEntity(reverse);
                reverse.reloadAndSyncToClient();
            }
            AdddiMod.LOGGER.info("Created Immersive Portals portal to {} at {}", destinationId, center);
            return true;
        } catch (Throwable throwable) {
            AdddiMod.LOGGER.warn("Failed to create an Immersive Portals portal, falling back to block portal", throwable);
            return false;
        }
    }

    /**
     * Applies new destination coordinates to the existing IP portals of this dimension:
     * forward portals get the new exit point, and reverse portals are physically moved so
     * that the return portal really sits at the configured position.
     */
    public static void updatePortals(MinecraftServer server, DimConfig config) {
        RegistryKey<World> key = destinationWorldKey(config.dimensionId());
        Vec3d destination = new Vec3d(config.destX, config.destY, config.destZ);
        for (ServerWorld world : server.getWorlds()) {
            List<Portal> portals = new ArrayList<>();
            for (Entity entity : world.iterateEntities()) {
                if (entity instanceof Portal portal) {
                    portals.add(portal);
                }
            }
            for (Portal portal : portals) {
                if (key.equals(portal.getDestDim())) {
                    portal.setDestination(destination);
                    portal.reloadAndSyncToClient();
                } else if (key.equals(portal.getOriginDim())) {
                    portal.setOriginPos(destination);
                    portal.reloadAndSyncToClient();
                }
            }
        }
    }

    /**
     * Moves only the IP portal that starts at the selected region (plus its reverse
     * partner), so other portals of the same dimension keep their coordinates.
     */
    public static void moveSelectedPortal(MinecraftServer server, DimensionManager.Selection selection,
                                          DimConfig config, Vec3d destination) {
        ServerWorld originWorld = server.getWorld(selection.worldKey());
        if (originWorld == null) {
            return;
        }
        RegistryKey<World> destKey = destinationWorldKey(config.dimensionId());
        Vec3d center = selection.region().center();

        Vec3d previousDestination = null;
        for (Portal portal : portalsIn(originWorld)) {
            if (!destKey.equals(portal.getDestDim())) {
                continue;
            }
            if (portal.getOriginPos().squaredDistanceTo(center) > 16.0D) {
                continue;
            }
            previousDestination = portal.getDestination();
            portal.setDestination(destination);
            portal.reloadAndSyncToClient();
        }
        if (previousDestination == null) {
            return;
        }
        ServerWorld destinationWorld = server.getWorld(destKey);
        if (destinationWorld == null) {
            return;
        }
        Vec3d oldDestination = previousDestination;
        for (Portal reverse : portalsIn(destinationWorld)) {
            if (!selection.worldKey().equals(reverse.getDestDim())) {
                continue;
            }
            if (reverse.getOriginPos().squaredDistanceTo(oldDestination) > 16.0D) {
                continue;
            }
            reverse.setOriginPos(destination);
            reverse.reloadAndSyncToClient();
        }
    }

    /**
     * Toggles the selected portal's IP rendering and teleport behaviour. The portal entity
     * is kept alive (never discarded) so neither Sodium nor the vanilla world renderer can
     * run into a half-removed portal while a frame is being rendered.
     */
    public static void setSelectedPortalVisible(MinecraftServer server, DimensionManager.Selection selection,
                                                DimConfig config, boolean visible) {
        ServerWorld originWorld = server.getWorld(selection.worldKey());
        if (originWorld == null) {
            return;
        }
        RegistryKey<World> destKey = destinationWorldKey(config.dimensionId());
        Vec3d center = selection.region().center();

        for (Portal portal : portalsIn(originWorld)) {
            if (!destKey.equals(portal.getDestDim())) {
                continue;
            }
            if (portal.getOriginPos().squaredDistanceTo(center) > 16.0D) {
                continue;
            }
            setPortalState(portal, visible);
        }

        ServerWorld destinationWorld = server.getWorld(destKey);
        if (destinationWorld == null) {
            return;
        }
        Vec3d destination = new Vec3d(config.destX, config.destY, config.destZ);
        for (Portal reverse : portalsIn(destinationWorld)) {
            if (!selection.worldKey().equals(reverse.getDestDim())) {
                continue;
            }
            if (reverse.getOriginPos().squaredDistanceTo(destination) > 16.0D) {
                continue;
            }
            setPortalState(reverse, visible);
        }
    }

    private static void setPortalState(Portal portal, boolean visible) {
        portal.setIsVisible(visible);
        portal.setTeleportable(visible);
        portal.setInteractable(visible);
        portal.reloadAndSyncToClient();
    }

    private static List<Portal> portalsIn(ServerWorld world) {
        List<Portal> portals = new ArrayList<>();
        for (Entity entity : world.iterateEntities()) {
            if (entity instanceof Portal portal) {
                portals.add(portal);
            }
        }
        return portals;
    }

    /**
     * Removes every IP portal that starts in, or leads to, the given adddi dimension.
     * Used when a dimension is switched to the non-see-through door block mode.
     */
    public static void removePortalsInvolving(MinecraftServer server, Identifier dimensionId) {
        RegistryKey<World> key = destinationWorldKey(dimensionId);
        for (ServerWorld world : server.getWorlds()) {
            List<Portal> doomed = new ArrayList<>();
            for (Entity entity : world.iterateEntities()) {
                if (entity instanceof Portal portal
                    && (key.equals(portal.getDestDim()) || key.equals(portal.getOriginDim()))) {
                    doomed.add(portal);
                }
            }
            for (Portal portal : doomed) {
                portal.discard();
            }
        }
    }

    private static RegistryKey<World> destinationWorldKey(Identifier id) {
        return RegistryKey.of(RegistryKeys.WORLD, id);
    }
}
