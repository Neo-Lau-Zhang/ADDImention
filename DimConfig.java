package dev.adddi;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.server.command.CommandManager;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

public final class DimConfig {
    public String name = "";
    public String frameBlock = "minecraft:stone";
    public int preset = 2;
    public boolean opOnly = false;
    public List<String> whitelist = new ArrayList<>();
    public String sound = null;
    public double destX = 0.5D;
    public double destY = -55.0D;
    public double destZ = 0.5D;
    public String doorBlock = null;
    public double randomPercent = -1.0D;
    public List<String> cells = new ArrayList<>();
    public String returnWorld = null;
    public double returnX = 0.5D;
    public double returnY = 64.0D;
    public double returnZ = 0.5D;
    public float returnYaw = 0.0F;

    public DimConfig() {
    }

    public DimConfig(String name, String frameBlock, int preset) {
        this.name = name;
        this.frameBlock = frameBlock;
        this.preset = preset;
    }

    public Identifier dimensionId() {
        return Identifier.of(AdddiMod.MOD_ID, name);
    }

    public Block frame() {
        Identifier id = Identifier.tryParse(frameBlock);
        if (id == null) {
            return Blocks.AIR;
        }
        return Registries.BLOCK.get(id);
    }

    public Identifier soundId() {
        if (sound == null || sound.isBlank()) {
            return null;
        }
        return Identifier.tryParse(sound);
    }

    public Vec3d destination() {
        return new Vec3d(destX, destY, destZ);
    }

    public Identifier doorBlockId() {
        if (doorBlock == null || doorBlock.isBlank()) {
            return null;
        }
        return Identifier.tryParse(doorBlock);
    }

    public boolean allows(ServerPlayerEntity player) {
        if (opOnly && !CommandManager.GAMEMASTERS_CHECK.allows(player.getPermissions())) {
            return false;
        }
        if (whitelist != null && !whitelist.isEmpty()) {
            String playerName = player.getName().getString();
            for (String allowed : whitelist) {
                if (allowed != null && allowed.equalsIgnoreCase(playerName)) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }
}
