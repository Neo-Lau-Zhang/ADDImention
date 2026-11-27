package dev.adddi;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/**
 * Synchronizes per-dimension transition presets from the server to the client, so the
 * client knows whether it should play the loading overlay (preset 1) or enter instantly
 * without any effect (preset 2).
 */
public final class AdddiNetworking {
    private AdddiNetworking() {
    }

    public record PresetPayload(String dimension, int preset) implements CustomPayload {
        public static final CustomPayload.Id<PresetPayload> ID =
            new CustomPayload.Id<>(Identifier.of(AdddiMod.MOD_ID, "preset"));

        public static final PacketCodec<RegistryByteBuf, PresetPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, PresetPayload::dimension,
            PacketCodecs.VAR_INT, PresetPayload::preset,
            PresetPayload::new);

        @Override
        public CustomPayload.Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(PresetPayload.ID, PresetPayload.CODEC);
    }

    public static void sync(ServerPlayerEntity player, DimConfig config) {
        ServerPlayNetworking.send(player, new PresetPayload(config.name, config.preset));
    }

    public static void syncAll(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            for (DimConfig config : DimensionManager.configs()) {
                sync(player, config);
            }
        }
    }
}
