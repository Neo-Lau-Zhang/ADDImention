package dev.adddi;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.command.argument.IdentifierArgumentType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class AdddiCommands {
    private static final Set<String> RESERVED_NAMES = Set.of("the_nether", "overworld", "the_end");

    private AdddiCommands() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("adddi")
            .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
            .then(CommandManager.argument("name", StringArgumentType.word())
                .then(CommandManager.argument("block", IdentifierArgumentType.identifier())
                    .executes(context -> add(context, 2, ""))
                    .then(CommandManager.argument("preset", IntegerArgumentType.integer(0, 99))
                        .executes(context -> add(context, IntegerArgumentType.getInteger(context, "preset"), ""))
                        .then(CommandManager.argument("options", StringArgumentType.greedyString())
                            .executes(context -> add(
                                context,
                                IntegerArgumentType.getInteger(context, "preset"),
                                StringArgumentType.getString(context, "options")
                            )))))));

        dispatcher.register(CommandManager.literal("jumpdi")
            .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
            .then(CommandManager.argument("targets", EntityArgumentType.entities())
                .then(CommandManager.argument("dimension", IdentifierArgumentType.identifier())
                    .then(CommandManager.argument("x", DoubleArgumentType.doubleArg())
                        .then(CommandManager.argument("y", DoubleArgumentType.doubleArg())
                            .then(CommandManager.argument("z", DoubleArgumentType.doubleArg())
                                .executes(AdddiCommands::jump)))))));

        dispatcher.register(CommandManager.literal("deldi")
            .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
            .then(CommandManager.argument("name", StringArgumentType.word())
                .executes(AdddiCommands::delete)));

        dispatcher.register(CommandManager.literal("sounddi")
            .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
            .then(CommandManager.argument("name", StringArgumentType.word())
                .then(CommandManager.argument("sound", IdentifierArgumentType.identifier())
                    .executes(AdddiCommands::setSound))));

        dispatcher.register(CommandManager.literal("whitelistdi")
            .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
            .then(CommandManager.argument("name", StringArgumentType.word())
                .then(CommandManager.literal("add")
                    .then(CommandManager.argument("player", StringArgumentType.word())
                        .executes(context -> whitelist(context, true))))
                .then(CommandManager.literal("del")
                    .then(CommandManager.argument("player", StringArgumentType.word())
                        .executes(context -> whitelist(context, false))))));

        dispatcher.register(CommandManager.literal("changedoorblockdi")
            .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
            .then(CommandManager.argument("block", IdentifierArgumentType.identifier())
                .executes(AdddiCommands::changeDoorBlock)));

        dispatcher.register(CommandManager.literal("randdi")
            .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
            .then(CommandManager.argument("args", StringArgumentType.greedyString())
                .executes(AdddiCommands::random)));

        dispatcher.register(CommandManager.literal("changecodi")
            .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
            .then(CommandManager.argument("x", DoubleArgumentType.doubleArg())
                .then(CommandManager.argument("y", DoubleArgumentType.doubleArg())
                    .then(CommandManager.argument("z", DoubleArgumentType.doubleArg())
                        .executes(AdddiCommands::changeCoords)))));

        dispatcher.register(CommandManager.literal("askdi")
            .executes(AdddiCommands::askDimensions));
    }

    private static int askDimensions(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        MinecraftServer server = source.getServer();
        Collection<DimConfig> raw = DimensionManager.configs();
        if (raw == null || raw.isEmpty()) {
            source.sendFeedback(() -> Text.translatable("adddi.msg.no_dimensions"), false);
            return 0;
        }

        List<DimConfig> configs = new ArrayList<>(raw);
        configs.removeIf(Objects::isNull);
        configs.sort(Comparator.comparing(config -> config.name == null ? "" : config.name));

        String currentDim;
        if (source.getEntity() instanceof ServerPlayerEntity player) {
            currentDim = player.getEntityWorld().getRegistryKey().getValue().toString();
        } else {
            currentDim = source.getWorld().getRegistryKey().getValue().toString();
        }

        source.sendFeedback(
            () -> Text.translatable("adddi.msg.dimension_header", configs.size(), currentDim), false);

        for (DimConfig config : configs) {
            String name = config.name != null ? config.name : "<未命名>";
            ServerWorld world = config.name != null ? DimensionManager.getWorld(server, config) : null;
            Text loaded = Text.translatable(world != null ? "adddi.msg.status_loaded" : "adddi.msg.status_unloaded");
            String frame = config.frameBlock != null ? config.frameBlock : "<unset>";
            Text whitelist = config.whitelist == null || config.whitelist.isEmpty()
                ? Text.translatable("adddi.msg.all_players")
                : Text.literal(String.join(", ", config.whitelist));
            source.sendFeedback(() -> Text.translatable("adddi.msg.dimension_line",
                name, loaded, frame, String.valueOf(config.preset),
                Text.translatable(config.opOnly ? "adddi.msg.op_only" : "adddi.msg.op_all"), whitelist), false);
        }
        return 1;
    }

    private static int changeCoords(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player;
        try {
            player = source.getPlayerOrThrow();
        } catch (CommandSyntaxException exception) {
            source.sendError(Text.translatable("adddi.msg.players_only"));
            return 0;
        }
        DimensionManager.Selection selection = DimensionManager.selected(player.getUuid());
        if (selection == null) {
            source.sendError(Text.translatable("adddi.msg.select_portal_first"));
            return 0;
        }
        DimConfig config = DimensionManager.byName(selection.configName());
        if (config == null) {
            source.sendError(Text.translatable("adddi.msg.dimension_missing", selection.configName()));
            return 0;
        }
        Vec3d destination = new Vec3d(
            DoubleArgumentType.getDouble(context, "x"),
            DoubleArgumentType.getDouble(context, "y"),
            DoubleArgumentType.getDouble(context, "z")
        );
        if (!DimensionManager.moveSelectionDestination(source.getServer(), selection, destination)) {
            source.sendError(Text.translatable("adddi.msg.change_coords_failed"));
            return 0;
        }
        double x = destination.x;
        double y = destination.y;
        double z = destination.z;
        source.sendFeedback(() -> Text.translatable(
            "adddi.msg.change_coords_done",
            selection.configName(), String.valueOf(x), String.valueOf(y), String.valueOf(z)
        ), true);
        return 1;
    }

    private static int add(CommandContext<ServerCommandSource> context, int preset, String optionText) {
        ServerCommandSource source = context.getSource();
        String name = StringArgumentType.getString(context, "name").toLowerCase(Locale.ROOT);

        if (RESERVED_NAMES.contains(name)) {
            source.sendError(Text.translatable("adddi.msg.reserved_name", name));
            return 0;
        }
        if (!name.matches("[a-z0-9_-]+")) {
            source.sendError(Text.translatable("adddi.msg.invalid_name"));
            return 0;
        }
        if (DimensionManager.byName(name) != null) {
            source.sendError(Text.translatable("adddi.msg.dimension_exists", name));
            return 0;
        }

        Identifier blockId = IdentifierArgumentType.getIdentifier(context, "block");
        Block frame = Registries.BLOCK.get(blockId);
        if (frame == Blocks.AIR) {
            source.sendError(Text.translatable("adddi.msg.block_not_found", blockId.toString()));
            return 0;
        }

        DimConfig config = new DimConfig(name, blockId.toString(), preset);
        parseOptions(config, optionText);

        try {
            DimensionManager.ensureDimension(source.getServer(), config);
        } catch (Exception exception) {
            source.sendError(Text.translatable("adddi.msg.create_failed", String.valueOf(exception.getMessage())));
            AdddiMod.LOGGER.error("Failed to create dimension adddi:{}", name, exception);
            return 0;
        }
        DimensionManager.addConfig(config);
        AdddiNetworking.syncAll(source.getServer());

        MutableText suffix = Text.empty();
        if (config.opOnly) {
            suffix.append(Text.translatable("adddi.msg.suffix_op"));
        }
        if (config.whitelist != null && !config.whitelist.isEmpty()) {
            suffix.append(Text.translatable("adddi.msg.suffix_whitelist", String.join(", ", config.whitelist)));
        }
        String createdName = name;
        source.sendFeedback(() -> Text.translatable(
            "adddi.msg.created", createdName, blockId.toString(), String.valueOf(preset), suffix
        ), true);
        return 1;
    }

    private static int delete(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        MinecraftServer server = source.getServer();
        String name = StringArgumentType.getString(context, "name").toLowerCase(Locale.ROOT);
        DimConfig config = DimensionManager.byName(name);
        if (config == null) {
            source.sendError(Text.translatable("adddi.msg.dimension_missing", name));
            return 0;
        }

        ServerWorld world = DimensionManager.getWorld(server, config);
        if (world != null) {
            ServerWorld overworld = server.getOverworld();
            for (ServerPlayerEntity player : new ArrayList<>(world.getPlayers())) {
                player.teleport(overworld, 0.5D, 100.0D, 0.5D, Set.of(), player.getYaw(), player.getPitch(), true);
            }
            try {
                Class<?> api = Class.forName("qouteall.dimlib.api.DimensionAPI");
                api.getMethod("removeDimensionDynamically", ServerWorld.class).invoke(null, world);
            } catch (Exception exception) {
                source.sendError(Text.translatable("adddi.msg.delete_failed", String.valueOf(exception.getMessage())));
                AdddiMod.LOGGER.error("Failed to remove dimension adddi:{}", name, exception);
                return 0;
            }
        }

        DimensionManager.removeConfig(name);
        source.sendFeedback(() -> Text.translatable("adddi.msg.deleted", name), true);
        return 1;
    }

    private static int setSound(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        String name = StringArgumentType.getString(context, "name").toLowerCase(Locale.ROOT);
        DimConfig config = DimensionManager.byName(name);
        if (config == null) {
            source.sendError(Text.translatable("adddi.msg.dimension_missing", name));
            return 0;
        }
        Identifier soundId = IdentifierArgumentType.getIdentifier(context, "sound");
        SoundEvent sound = Registries.SOUND_EVENT.get(soundId);
        if (sound == null) {
            source.sendError(Text.translatable("adddi.msg.sound_not_found", soundId.toString()));
            return 0;
        }
        config.sound = soundId.toString();
        DimensionManager.save();
        source.sendFeedback(() -> Text.translatable("adddi.msg.sound_set", name, soundId.toString()), true);
        return 1;
    }

    private static int whitelist(CommandContext<ServerCommandSource> context, boolean add) {
        ServerCommandSource source = context.getSource();
        String name = StringArgumentType.getString(context, "name").toLowerCase(Locale.ROOT);
        DimConfig config = DimensionManager.byName(name);
        if (config == null) {
            source.sendError(Text.translatable("adddi.msg.dimension_missing", name));
            return 0;
        }
        String playerName = StringArgumentType.getString(context, "player");
        if (config.whitelist == null) {
            config.whitelist = new ArrayList<>();
        }
        if (add) {
            boolean present = false;
            for (String entry : config.whitelist) {
                if (entry != null && entry.equalsIgnoreCase(playerName)) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                config.whitelist.add(playerName);
            }
        } else {
            config.whitelist.removeIf(entry -> entry != null && entry.equalsIgnoreCase(playerName));
        }
        DimensionManager.save();
        source.sendFeedback(() -> Text.translatable(
            add ? "adddi.msg.whitelist_added" : "adddi.msg.whitelist_removed", playerName, name), true);
        return 1;
    }

    private static void parseOptions(DimConfig config, String optionText) {
        if (optionText == null || optionText.isBlank()) {
            return;
        }
        String[] tokens = optionText.trim().split("\\s+");
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (token.startsWith("justop=")) {
                String value = token.substring("justop=".length());
                config.opOnly = value.equals("1") || value.equalsIgnoreCase("true");
            } else if (token.equals("justop") && i + 1 < tokens.length) {
                String value = tokens[++i];
                config.opOnly = value.equals("1") || value.equalsIgnoreCase("true");
            } else if (token.startsWith("whitelist=")) {
                config.whitelist.add(token.substring("whitelist=".length()));
            } else if (token.startsWith("whitelistadd=")) {
                config.whitelist.add(token.substring("whitelistadd=".length()));
            } else if (token.equals("whitelistadd") && i + 1 < tokens.length) {
                config.whitelist.add(tokens[++i]);
            } else if (token.startsWith("sound=")) {
                config.sound = token.substring("sound=".length());
            }
        }
    }

    private static int jump(CommandContext<ServerCommandSource> context) throws CommandSyntaxException {
        ServerCommandSource source = context.getSource();
        Collection<? extends Entity> targets = EntityArgumentType.getEntities(context, "targets");
        Identifier dimensionId = IdentifierArgumentType.getIdentifier(context, "dimension");
        double x = DoubleArgumentType.getDouble(context, "x");
        double y = DoubleArgumentType.getDouble(context, "y");
        double z = DoubleArgumentType.getDouble(context, "z");

        // Bare ids (e.g. "stone") parse as minecraft:stone; map them to the adddi:<name> dimension.
        if ("minecraft".equals(dimensionId.getNamespace())
            && source.getServer().getWorld(DimensionManager.worldKey(dimensionId)) == null
            && DimensionManager.byName(dimensionId.getPath()) != null) {
            dimensionId = Identifier.of(AdddiMod.MOD_ID, dimensionId.getPath());
        }

        ServerWorld target = source.getServer().getWorld(DimensionManager.worldKey(dimensionId));
        if (target == null) {
            source.sendError(Text.translatable("adddi.msg.jump_unknown", dimensionId.toString()));
            return 0;
        }

        DimConfig config = DimensionManager.byDimensionId(dimensionId);
        List<Entity> allowed = new ArrayList<>();
        for (Entity entity : targets) {
            if (entity instanceof ServerPlayerEntity player && config != null && !config.allows(player)) {
                player.sendMessage(Text.translatable("adddi.msg.not_allowed"));
                continue;
            }
            allowed.add(entity);
        }
        if (allowed.isEmpty()) {
            return 0;
        }

        for (Entity entity : allowed) {
            entity.teleport(target, x, y, z, Set.of(), entity.getYaw(), entity.getPitch(), true);
            if (entity instanceof ServerPlayerEntity player && config != null && config.preset == 1) {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 160, 1));
            }
        }

        int count = allowed.size();
        Identifier finalDimensionId = dimensionId;
        source.sendFeedback(() -> Text.translatable("adddi.msg.teleported", count, finalDimensionId.toString()), true);
        return count;
    }

    private static int changeDoorBlock(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player;
        try {
            player = source.getPlayerOrThrow();
        } catch (CommandSyntaxException exception) {
            source.sendError(Text.translatable("adddi.msg.players_only"));
            return 0;
        }

        DimensionManager.Selection selection = DimensionManager.selected(player.getUuid());
        if (selection == null) {
            source.sendError(Text.translatable("adddi.msg.select_portal_first"));
            return 0;
        }
        DimConfig config = DimensionManager.byName(selection.configName());
        if (config == null) {
            source.sendError(Text.translatable("adddi.msg.dimension_missing", selection.configName()));
            return 0;
        }

        Identifier blockId = IdentifierArgumentType.getIdentifier(context, "block");
        Block block = Registries.BLOCK.get(blockId);
        boolean clear = "air".equals(blockId.getPath()) && "minecraft".equals(blockId.getNamespace());
        if (block == Blocks.AIR && !clear) {
            source.sendError(Text.translatable("adddi.msg.block_not_found", blockId.toString()));
            return 0;
        }

        if (clear) {
            if (!DimensionManager.clearDoorFromSelection(source.getServer(), selection)) {
                source.sendError(Text.translatable("adddi.msg.door_restore_failed"));
                return 0;
            }
            config.doorBlock = null;
            DimensionManager.save();
        } else {
            if (!DimensionManager.applyDoorToSelection(source.getServer(), selection, block)) {
                source.sendError(Text.translatable("adddi.msg.door_change_failed"));
                return 0;
            }
            config.doorBlock = blockId.toString();
            DimensionManager.save();
        }

        String dimension = config.name;
        String blockName = blockId.toString();
        source.sendFeedback(() -> Text.translatable(
            clear ? "adddi.msg.door_restored" : "adddi.msg.door_changed",
            clear ? dimension : blockName), true);
        return 1;
    }

    private static int random(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        String raw = StringArgumentType.getString(context, "args").trim();
        String[] tokens = raw.isEmpty() ? new String[0] : raw.split("\\s+");
        if (tokens.length == 0 || tokens.length % 2 != 0 || tokens.length > 8) {
            source.sendError(Text.translatable("adddi.msg.randdi_usage"));
            return 0;
        }

        List<DimConfig> configs = new ArrayList<>();
        List<Double> values = new ArrayList<>();
        for (int i = 0; i < tokens.length; i += 2) {
            String name = tokens[i].toLowerCase(Locale.ROOT);
            DimConfig config = DimensionManager.byName(name);
            if (config == null) {
                source.sendError(Text.translatable("adddi.msg.dimension_missing", name));
                return 0;
            }
            double value;
            try {
                value = Double.parseDouble(tokens[i + 1]);
            } catch (NumberFormatException exception) {
                source.sendError(Text.translatable("adddi.msg.randdi_invalid"));
                return 0;
            }
            if (value < 0.0D || value > 100.0D) {
                source.sendError(Text.translatable("adddi.msg.randdi_invalid"));
                return 0;
            }
            configs.add(config);
            values.add(value);
        }

        Block frame = configs.get(0).frame();
        for (DimConfig config : configs) {
            if (config.frame() != frame) {
                source.sendError(Text.translatable("adddi.msg.randdi_same_frame"));
                return 0;
            }
        }

        for (int i = 0; i < configs.size(); i++) {
            configs.get(i).randomPercent = values.get(i);
        }
        DimensionManager.save();

        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < configs.size(); i++) {
            if (i > 0) {
                builder.append("，");
            }
            builder.append(configs.get(i).name).append(' ').append(values.get(i)).append('%');
        }
        source.sendFeedback(() -> Text.translatable("adddi.msg.randdi_set", builder.toString()), true);
        return 1;
    }
}
