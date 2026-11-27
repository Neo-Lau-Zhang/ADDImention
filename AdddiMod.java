package dev.adddi;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class AdddiMod implements ModInitializer {
    public static final String MOD_ID = "adddi";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final Identifier PORTAL_ID = Identifier.of(MOD_ID, "portal");
    public static final RegistryKey<Block> PORTAL_KEY = RegistryKey.of(RegistryKeys.BLOCK, PORTAL_ID);

    public static final PortalBlock PORTAL = new PortalBlock(AbstractBlock.Settings.create()
        .registryKey(PORTAL_KEY)
        .strength(-1.0F)
        .noCollision()
        .nonOpaque()
        .luminance(state -> 11)
        .dropsNothing());

    public static final net.minecraft.state.property.BooleanProperty HIDDEN = PortalBlock.HIDDEN;

    @Override
    public void onInitialize() {
        Registry.register(Registries.BLOCK, PORTAL_ID, PORTAL);

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> AdddiCommands.register(dispatcher));
        AdddiNetworking.register();
        if (FabricLoader.getInstance().isModLoaded("immersive_portals")) {
            IpCompat.registerHooks();
        }
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            for (DimConfig config : DimensionManager.configs()) {
                AdddiNetworking.sync(handler.player, config);
            }
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            DimConfig config = DimensionManager.byDimensionId(destination.getRegistryKey().getValue());
            if (config != null && config.preset == 1 && !player.hasStatusEffect(StatusEffects.NAUSEA)) {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 160, 1));
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(DimensionManager::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(DimensionManager::onServerStopping);
        ServerTickEvents.END_SERVER_TICK.register(AdddiMod::tickPortals);

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            ItemStack stack = player.getStackInHand(hand);

            if (stack.isOf(Items.NETHERITE_SWORD)) {
                if (world.isClient() || !(world instanceof ServerWorld serverWorld)
                    || !(player instanceof ServerPlayerEntity serverPlayer)) {
                    return ActionResult.PASS;
                }
                if (!CommandManager.GAMEMASTERS_CHECK.allows(serverPlayer.getPermissions())) {
                    serverPlayer.sendMessage(Text.translatable("adddi.msg.op_only_sword"), true);
                    return ActionResult.PASS;
                }
                BlockPos clicked = hitResult.getBlockPos();
                DimConfig config = PortalFrame.configForFrameBlock(serverWorld.getBlockState(clicked).getBlock());
                if (config == null) {
                    return ActionResult.PASS;
                }
                Direction.Axis planeAxis = serverPlayer.getHorizontalFacing().getAxis() == Direction.Axis.X
                    ? Direction.Axis.Z : Direction.Axis.X;
                PortalFrame.Region region = PortalFrame.findRegion(
                    serverWorld, clicked, config.frame(), planeAxis);
                if (region == null) {
                    serverPlayer.sendMessage(Text.translatable("adddi.msg.no_frame_found"), true);
                    return ActionResult.PASS;
                }
                DimensionManager.select(serverPlayer.getUuid(),
                    new DimensionManager.Selection(config.name, serverWorld.getRegistryKey(), region));
                serverPlayer.sendMessage(Text.translatable(
                    "adddi.msg.sword_selected", config.name, region.width(), region.height(),
                    String.valueOf(config.destX), String.valueOf(config.destY), String.valueOf(config.destZ)
                ), false);
                return ActionResult.SUCCESS;
            }

            if (!stack.isOf(Items.FLINT_AND_STEEL)) {
                return ActionResult.PASS;
            }
            if (world.isClient()) {
                return ActionResult.PASS;
            }
            BlockPos pos = hitResult.getBlockPos();
            if (world.getBlockState(pos).isAir()) {
                return ActionResult.PASS;
            }
            if (PortalFrame.tryIgnite(world, pos, player.getHorizontalFacing())) {
                return ActionResult.SUCCESS;
            }
            return ActionResult.PASS;
        });
    }

    private static void tickPortals(MinecraftServer server) {
        // Snapshot both lists: teleporting a player modifies the live player list of the
        // world it leaves/enters, which would otherwise throw ConcurrentModificationException.
        List<ServerWorld> worlds = new ArrayList<>();
        for (ServerWorld world : server.getWorlds()) {
            worlds.add(world);
        }
        for (ServerWorld world : worlds) {
            List<ServerPlayerEntity> players = new ArrayList<>(world.getPlayers());
            for (ServerPlayerEntity player : players) {
                if (player.getPortalCooldown() > 0) {
                    continue;
                }
                BlockPos feet = player.getBlockPos();
                BlockPos portalPos;
                if (world.getBlockState(feet).isOf(PORTAL)) {
                    portalPos = feet;
                } else if (world.getBlockState(feet.up()).isOf(PORTAL)) {
                    portalPos = feet.up();
                } else {
                    continue;
                }

                DimConfig config = DimensionManager.pickPortalTarget(world, portalPos);
                if (config == null) {
                    config = PortalFrame.findNearbyConfig(world, portalPos);
                    if (config != null) {
                        config = DimensionManager.pickAmongSameFrame(config.frame(), config);
                    }
                }
                if (config == null) {
                    RegistryKey<World> originKey = world.getRegistryKey();
                    RegistryKey<World> destinationKey = DimensionManager.defaultDestination(originKey);
                    if (destinationKey != null) {
                        ServerWorld destination = server.getWorld(destinationKey);
                        if (destination != null) {
                            Vec3d destinationPos = DimensionManager.defaultDestinationPos(
                                originKey, destinationKey, Vec3d.ofCenter(portalPos));
                            player.setPortalCooldown(100);
                            player.teleport(destination, destinationPos.x, destinationPos.y, destinationPos.z,
                                Set.of(), player.getYaw(), player.getPitch(), true);
                        }
                    }
                    continue;
                }
                if (!config.allows(player)) {
                    player.sendMessage(Text.translatable("adddi.msg.not_allowed"));
                    player.setPortalCooldown(40);
                    continue;
                }
                boolean inDimension = world.getRegistryKey().getValue().equals(config.dimensionId());
                ServerWorld target;
                Vec3d destination;
                float exitYaw;
                if (inDimension) {
                    RegistryKey<World> returnKey = null;
                    if (config.returnWorld != null) {
                        Identifier returnId = Identifier.tryParse(config.returnWorld);
                        if (returnId != null) {
                            returnKey = RegistryKey.of(RegistryKeys.WORLD, returnId);
                        }
                    }
                    target = returnKey == null ? null : server.getWorld(returnKey);
                    destination = new Vec3d(config.returnX, config.returnY, config.returnZ);
                    exitYaw = config.returnYaw;
                } else {
                    target = DimensionManager.getWorld(server, config);
                    destination = new Vec3d(config.destX, config.destY, config.destZ);
                    // face +Z, towards the return frame placed on the landing platform
                    exitYaw = 0.0F;
                }
                if (target == null) {
                    player.sendMessage(Text.translatable("adddi.msg.target_not_loaded"));
                    player.setPortalCooldown(40);
                    continue;
                }

                player.setPortalCooldown(100);
                player.teleport(target, destination.x, destination.y, destination.z,
                    Set.of(), exitYaw, player.getPitch(), true);
                if (!inDimension && config.preset == 1) {
                    player.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 160, 1));
                }
                playSound(target, config, SoundEvents.BLOCK_PORTAL_TRAVEL, destination);
            }
        }
    }

    public static void playSound(ServerWorld world, DimConfig config, SoundEvent fallback, Vec3d pos) {
        SoundEvent event = fallback;
        Identifier soundId = config.soundId();
        if (soundId != null) {
            SoundEvent custom = Registries.SOUND_EVENT.get(soundId);
            if (custom != null) {
                event = custom;
            }
        }
        world.playSound(null, pos.x, pos.y, pos.z, event, SoundCategory.BLOCKS, 1.0F, 1.0F);
    }
}
