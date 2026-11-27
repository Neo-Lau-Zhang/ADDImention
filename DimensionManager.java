package dev.adddi;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorConfig;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorLayer;

import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;

public final class DimensionManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, DimConfig> CONFIGS = new LinkedHashMap<>();
    private static final Map<String, String> PORTAL_TARGETS = new HashMap<>();
    private static final Map<UUID, Selection> SELECTED = new HashMap<>();
    private static Path configFile;

    /**
     * Remembers which concrete portal (not just which dimension) an OP selected with the
     * netherite sword, so that /changecodi and /changedoorblockdi only affect that portal.
     */
    public record Selection(String configName, RegistryKey<World> worldKey, PortalFrame.Region region) {
    }

    private DimensionManager() {
    }

    public static Collection<DimConfig> configs() {
        return CONFIGS.values();
    }

    public static DimConfig byName(String name) {
        return CONFIGS.get(name);
    }

    public static DimConfig byDimensionId(Identifier id) {
        if (!AdddiMod.MOD_ID.equals(id.getNamespace())) {
            return null;
        }
        return CONFIGS.get(id.getPath());
    }

    public static void addConfig(DimConfig config) {
        CONFIGS.put(config.name, config);
        save();
    }

    public static void removeConfig(String name) {
        CONFIGS.remove(name);
        String dimensionId = AdddiMod.MOD_ID + ":" + name;
        PORTAL_TARGETS.entrySet().removeIf(entry -> dimensionId.equals(entry.getValue()));
        save();
    }

    public static void onServerStarted(MinecraftServer server) {
        CONFIGS.clear();
        PORTAL_TARGETS.clear();
        SELECTED.clear();
        Path root = server.getSavePath(WorldSavePath.ROOT);
        configFile = root.resolve("adddi").resolve("dimensions.json");
        load();
        for (DimConfig config : new ArrayList<>(CONFIGS.values())) {
            try {
                ensureDimension(server, config);
            } catch (Exception exception) {
                AdddiMod.LOGGER.error("Failed to recreate dimension adddi:{}", config.name, exception);
            }
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        save();
    }

    private static void load() {
        if (configFile == null || !Files.exists(configFile)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(configFile, StandardCharsets.UTF_8)) {
            DimConfig[] loaded = GSON.fromJson(reader, DimConfig[].class);
            if (loaded != null) {
                for (DimConfig config : loaded) {
                    if (config != null && config.name != null && !config.name.isBlank()) {
                        CONFIGS.put(config.name, config);
                    }
                }
            }
        } catch (Exception exception) {
            AdddiMod.LOGGER.error("Failed to load adddi configs from {}", configFile, exception);
        }
    }

    public static void save() {
        if (configFile == null) {
            return;
        }
        try {
            Files.createDirectories(configFile.getParent());
            Files.writeString(configFile, GSON.toJson(CONFIGS.values()), StandardCharsets.UTF_8);
        } catch (Exception exception) {
            AdddiMod.LOGGER.error("Failed to save adddi configs to {}", configFile, exception);
        }
    }

    public static RegistryKey<World> worldKey(Identifier dimensionId) {
        return RegistryKey.of(RegistryKeys.WORLD, dimensionId);
    }

    public static ServerWorld getWorld(MinecraftServer server, DimConfig config) {
        return server.getWorld(worldKey(config.dimensionId()));
    }

    public static boolean exists(MinecraftServer server, Identifier dimensionId) {
        return server.getWorld(worldKey(dimensionId)) != null;
    }

    public static ServerWorld ensureDimension(MinecraftServer server, DimConfig config) {
        Identifier dimensionId = config.dimensionId();
        ServerWorld existing = server.getWorld(worldKey(dimensionId));
        if (existing != null) {
            ensurePlatform(existing);
            ensureReturnFrame(existing, config);
            return existing;
        }
        if (!FabricLoader.getInstance().isModLoaded("immersive_portals")) {
            throw new IllegalStateException("需要安装 Immersive Portals（内含 DimLib）才能创建新维度");
        }

        try {
            DynamicRegistryManager registries = server.getRegistryManager();
            Registry<Biome> biomeRegistry = registries.getOrThrow(RegistryKeys.BIOME);
            RegistryEntry<Biome> voidBiome = biomeRegistry
                .getEntry(BiomeKeys.THE_VOID.getValue())
                .orElseThrow(() -> new IllegalStateException("找不到 minecraft:the_void 生物群系"));

            FlatChunkGeneratorConfig flatConfig = new FlatChunkGeneratorConfig(
                Optional.empty(),
                voidBiome,
                List.of()
            ).with(List.of(new FlatChunkGeneratorLayer(1, Blocks.AIR)), Optional.empty(), voidBiome);
            DimensionOptions options = new DimensionOptions(
                server.getOverworld().getDimensionEntry(),
                new FlatChunkGenerator(flatConfig)
            );

            Class<?> api = Class.forName("qouteall.dimlib.api.DimensionAPI");
            Method method = api.getMethod(
                "addDimensionDynamically",
                MinecraftServer.class,
                Identifier.class,
                DimensionOptions.class
            );
            method.invoke(null, server, dimensionId, options);
        } catch (Exception exception) {
            throw new IllegalStateException("创建维度 " + dimensionId + " 失败: " + exception, exception);
        }

        ServerWorld world = server.getWorld(worldKey(dimensionId));
        if (world == null) {
            throw new IllegalStateException("维度 " + dimensionId + " 创建后未出现在服务器世界列表中");
        }
        ensurePlatform(world);
        ensureReturnFrame(world, config);
        AdddiMod.LOGGER.info("Created dimension {} using frame block {}", dimensionId, config.frameBlock);
        return world;
    }

    /**
     * Places a small return frame on the landing platform so block portals are two-way even
     * without Immersive Portals reverse portals.
     */
    private static void ensureReturnFrame(ServerWorld world, DimConfig config) {
        if (IpCompat.usable()) {
            return;
        }
        Block frame = config.frame();
        if (frame == null || frame == Blocks.AIR) {
            frame = Blocks.STONE;
        }
        BlockPos base = new BlockPos(0, -55, 2);
        for (int dx = -1; dx <= 2; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                if (dx >= 0 && dx <= 1 && dy >= 0 && dy <= 1) {
                    continue;
                }
                world.setBlockState(base.add(dx, dy, 0), frame.getDefaultState(), 3);
            }
        }
        for (int dx = 0; dx <= 1; dx++) {
            for (int dy = 0; dy <= 1; dy++) {
                world.setBlockState(base.add(dx, dy, 0),
                    AdddiMod.PORTAL.getDefaultState().with(PortalBlock.HIDDEN, false), 3);
            }
        }
    }

    private static void ensurePlatform(ServerWorld world) {
        BlockPos center = new BlockPos(0, -56, 0);
        boolean placed = false;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos pos = center.add(dx, 0, dz);
                if (world.getBlockState(pos).isAir()) {
                    world.setBlockState(pos, Blocks.STONE.getDefaultState());
                    placed = true;
                }
            }
        }
        if (placed) {
            AdddiMod.LOGGER.info("Prepared landing platform at 0,-55,0 in {}", world.getRegistryKey().getValue());
        }
    }

    public static void linkPortal(RegistryKey<World> worldKey, BlockPos pos, Identifier targetDimension) {
        String key = portalKey(worldKey, pos);
        PORTAL_TARGETS.put(key, targetDimension.toString());
        DimConfig config = byDimensionId(targetDimension);
        if (config != null && !config.cells.contains(key)) {
            config.cells.add(key);
        }
    }

    public static DimConfig portalTarget(ServerWorld world, BlockPos pos) {
        String dimensionId = PORTAL_TARGETS.get(portalKey(world.getRegistryKey(), pos));
        if (dimensionId == null) {
            return null;
        }
        Identifier id = Identifier.tryParse(dimensionId);
        return id == null ? null : byDimensionId(id);
    }

    private static String portalKey(RegistryKey<World> worldKey, BlockPos pos) {
        return worldKey.getValue() + "@" + pos.asLong();
    }

    public static boolean isAdddiDimension(RegistryKey<World> worldKey) {
        return worldKey != null && AdddiMod.MOD_ID.equals(worldKey.getValue().getNamespace());
    }

    public static void select(UUID playerId, Selection selection) {
        SELECTED.put(playerId, selection);
    }

    public static Selection selected(UUID playerId) {
        return SELECTED.get(playerId);
    }

    /**
     * Moves only the portal the player selected (and its reverse partner in the target
     * dimension), leaving every other portal of the same dimension untouched.
     */
    public static boolean moveSelectionDestination(MinecraftServer server, Selection selection, Vec3d destination) {
        DimConfig config = byName(selection.configName());
        if (config == null) {
            return false;
        }
        config.destX = destination.x;
        config.destY = destination.y;
        config.destZ = destination.z;
        save();
        if (IpCompat.isLoaded()) {
            try {
                IpCompat.moveSelectedPortal(server, selection, config, destination);
            } catch (Throwable throwable) {
                AdddiMod.LOGGER.warn("Failed to move selected portal", throwable);
            }
        }
        return true;
    }

    /**
     * Applies the block-disguise to the selected portal only: hides its IP see-through
     * portal entity and fills its opening with the invisible portal block plus block
     * displays using {@code block}.
     */
    public static boolean applyDoorToSelection(MinecraftServer server, Selection selection, Block block) {
        DimConfig config = byName(selection.configName());
        ServerWorld world = server.getWorld(selection.worldKey());
        if (config == null || world == null || block == null || block == Blocks.AIR) {
            return false;
        }
        for (BlockPos pos : selection.region().cells()) {
            BlockState state = world.getBlockState(pos);
            if (!state.isAir() && !state.isOf(AdddiMod.PORTAL)) {
                continue;
            }
            world.setBlockState(pos, AdddiMod.PORTAL.getDefaultState().with(PortalBlock.HIDDEN, true), 3);
            linkPortal(world.getRegistryKey(), pos, config.dimensionId());
            PortalVisuals.updateDisplay(world, pos, block);
        }
        if (IpCompat.isLoaded()) {
            try {
                IpCompat.setSelectedPortalVisible(server, selection, config, false);
            } catch (Throwable throwable) {
                AdddiMod.LOGGER.warn("Failed to hide selected portal", throwable);
            }
        }
        save();
        return true;
    }

    /**
     * Restores the see-through look of the selected portal: removes the disguise blocks
     * and makes the IP portal render again. Re-igniting the frame also works.
     */
    public static boolean clearDoorFromSelection(MinecraftServer server, Selection selection) {
        DimConfig config = byName(selection.configName());
        ServerWorld world = server.getWorld(selection.worldKey());
        if (config == null || world == null) {
            return false;
        }
        for (BlockPos pos : selection.region().cells()) {
            if (world.getBlockState(pos).isOf(AdddiMod.PORTAL)) {
                world.setBlockState(pos, Blocks.AIR.getDefaultState(), 3);
            }
            PortalVisuals.clearDisplay(world, pos);
        }
        if (IpCompat.isLoaded()) {
            try {
                IpCompat.setSelectedPortalVisible(server, selection, config, true);
            } catch (Throwable throwable) {
                AdddiMod.LOGGER.warn("Failed to restore selected portal", throwable);
            }
        }
        save();
        return true;
    }

    /**
     * Picks the destination among all dimensions sharing the frame block of the linked
     * portal. Configs with an explicit percentage weight keep that weight; unset configs
     * share whatever is left of 100. When explicit weights already exceed 100 only the
     * explicit weights are used (relative ratio).
     */
    public static DimConfig pickPortalTarget(ServerWorld world, BlockPos pos) {
        DimConfig linked = portalTarget(world, pos);
        if (linked == null) {
            return null;
        }
        return pickAmongSameFrame(linked.frame(), linked);
    }

    /**
     * Picks one config among every config sharing the given frame block, honouring the
     * explicit percentages. Used for linked portals and for portals recovered by scanning
     * the frame after a server restart (when the link table is empty again).
     */
    public static DimConfig pickAmongSameFrame(Block frame, DimConfig fallback) {
        if (frame == null || frame == Blocks.AIR) {
            return fallback;
        }

        List<DimConfig> candidates = new ArrayList<>();
        for (DimConfig config : CONFIGS.values()) {
            if (config.frame() == frame) {
                candidates.add(config);
            }
        }
        if (candidates.size() <= 1) {
            return fallback;
        }

        double explicitSum = 0.0D;
        int unset = 0;
        for (DimConfig config : candidates) {
            if (config.randomPercent >= 0.0D) {
                explicitSum += config.randomPercent;
            } else {
                unset++;
            }
        }

        double[] weights = new double[candidates.size()];
        double leftover = Math.max(0.0D, 100.0D - explicitSum);
        for (int i = 0; i < candidates.size(); i++) {
            DimConfig config = candidates.get(i);
            if (config.randomPercent >= 0.0D) {
                weights[i] = config.randomPercent;
            } else {
                weights[i] = unset > 0 ? leftover / unset : 0.0D;
            }
        }

        double total = 0.0D;
        for (double weight : weights) {
            total += weight;
        }
        if (total <= 0.0D) {
            return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        }

        double roll = ThreadLocalRandom.current().nextDouble(total);
        double accumulated = 0.0D;
        for (int i = 0; i < candidates.size(); i++) {
            accumulated += weights[i];
            if (roll < accumulated) {
                return candidates.get(i);
            }
        }
        return candidates.get(candidates.size() - 1);
    }

    /**
     * Vanilla-like fallback used for portal blocks that have no adddi config link:
     * overworld -> the_nether, the_nether -> overworld, the_end -> the_end.
     */
    public static RegistryKey<World> defaultDestination(RegistryKey<World> origin) {
        if (World.OVERWORLD.equals(origin)) {
            return World.NETHER;
        }
        if (World.NETHER.equals(origin)) {
            return World.OVERWORLD;
        }
        if (World.END.equals(origin)) {
            return World.END;
        }
        return null;
    }

    public static Vec3d defaultDestinationPos(RegistryKey<World> origin, RegistryKey<World> target, Vec3d pos) {
        double x = pos.x;
        double y = pos.y;
        double z = pos.z;
        if (World.OVERWORLD.equals(origin) && World.NETHER.equals(target)) {
            x /= 8.0D;
            z /= 8.0D;
        } else if (World.NETHER.equals(origin) && World.OVERWORLD.equals(target)) {
            x *= 8.0D;
            z *= 8.0D;
        }
        y = Math.max(-60.0D, Math.min(y, 250.0D));
        return new Vec3d(x, y, z);
    }

    public static void forEachPortal(MinecraftServer server, DimConfig config, BiConsumer<ServerWorld, BlockPos> action) {
        String dimensionId = config.dimensionId().toString();
        Set<String> keys = new LinkedHashSet<>(config.cells);
        for (Map.Entry<String, String> entry : PORTAL_TARGETS.entrySet()) {
            if (dimensionId.equals(entry.getValue())) {
                keys.add(entry.getKey());
            }
        }
        for (String key : keys) {
            int separator = key.lastIndexOf('@');
            if (separator <= 0) {
                continue;
            }
            Identifier worldId = Identifier.tryParse(key.substring(0, separator));
            if (worldId == null) {
                continue;
            }
            long packed;
            try {
                packed = Long.parseLong(key.substring(separator + 1));
            } catch (NumberFormatException exception) {
                continue;
            }
            ServerWorld world = server.getWorld(worldKey(worldId));
            if (world != null) {
                action.accept(world, BlockPos.fromLong(packed));
            }
        }
    }

    /**
     * Re-applies the door block appearance to every already-known portal of a dimension.
     * With a door block the portal block becomes invisible and a BlockDisplay shows the
     * configured texture; without one the portal returns to its translucent look.
     */
    public static void applyDoorVisuals(MinecraftServer server, DimConfig config) {
        boolean hide = config.doorBlockId() != null;
        if (hide && IpCompat.isLoaded()) {
            try {
                IpCompat.removePortalsInvolving(server, config.dimensionId());
            } catch (Throwable throwable) {
                AdddiMod.LOGGER.warn("Failed to remove Immersive Portals portals for {}", config.name, throwable);
            }
        }
        forEachPortal(server, config, (world, pos) -> {
            if (!hasNearbyFrame(world, pos, config.frame())) {
                String key = portalKey(world.getRegistryKey(), pos);
                config.cells.remove(key);
                PORTAL_TARGETS.remove(key);
                return;
            }
            BlockState state = world.getBlockState(pos);
            if (!state.isAir() && !state.isOf(AdddiMod.PORTAL)) {
                return;
            }
            if (hide) {
                world.setBlockState(pos, AdddiMod.PORTAL.getDefaultState().with(PortalBlock.HIDDEN, true), 3);
                PortalVisuals.updateDisplay(world, pos, config);
            } else if (state.isOf(AdddiMod.PORTAL) || state.isAir()) {
                world.setBlockState(pos, AdddiMod.PORTAL.getDefaultState().with(PortalBlock.HIDDEN, false), 3);
                PortalVisuals.updateDisplay(world, pos, config);
            }
        });
        save();
    }

    private static boolean hasNearbyFrame(ServerWorld world, BlockPos pos, Block frame) {
        if (frame == null || frame == Blocks.AIR) {
            return false;
        }
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (world.getBlockState(pos.add(dx, dy, dz)).isOf(frame)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
