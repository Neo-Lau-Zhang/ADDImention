package dev.adddi.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import dev.adddi.AdddiNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.registry.RegistryKey;
import net.minecraft.text.Text;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;

public class AdddiClient implements ClientModInitializer {
    private static final int FADE_IN_TICKS = 30;
    private static final int HOLD_TICKS = 2;
    private static final int FADE_OUT_TICKS = 15;
    private static final Map<String, Integer> PRESETS = new HashMap<>();

    private static RegistryKey<World> lastDimension;
    private static boolean active;
    private static int phase;
    private static int phaseTicks;

    public static void setPreset(String dimension, int preset) {
        PRESETS.put(dimension, preset);
    }

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(AdddiNetworking.PresetPayload.ID, (payload, context) ->
            context.client().execute(() -> setPreset(payload.dimension(), payload.preset())));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null) {
                return;
            }
            RegistryKey<World> current = client.world.getRegistryKey();
            if (lastDimension != null
                && !current.equals(lastDimension)
                && "adddi".equals(current.getValue().getNamespace())) {
                int preset = PRESETS.getOrDefault(current.getValue().getPath(), 2);
                if (preset != 2) {
                    active = true;
                    phase = 1;
                    phaseTicks = 0;
                }
            }
            lastDimension = current;

            if (!active) {
                return;
            }
            phaseTicks++;
            if (phase == 1 && phaseTicks >= FADE_IN_TICKS) {
                phase = 2;
                phaseTicks = 0;
            } else if (phase == 2 && phaseTicks >= HOLD_TICKS) {
                phase = 3;
                phaseTicks = 0;
            } else if (phase == 3 && phaseTicks >= FADE_OUT_TICKS) {
                active = false;
                phase = 0;
            }
        });

        HudRenderCallback.EVENT.register(AdddiClient::onHudRender);
    }

    private static void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
        if (!active) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        int width = client.getWindow().getScaledWidth();
        int height = client.getWindow().getScaledHeight();

        int alpha;
        Text label;
        if (phase == 1) {
            alpha = (int) (255.0D * phaseTicks / FADE_IN_TICKS);
            label = Text.translatable("adddi.hud.loading");
        } else if (phase == 2) {
            alpha = 255;
            label = Text.translatable("adddi.hud.done");
        } else {
            alpha = (int) (255.0D * (1.0D - (double) phaseTicks / FADE_OUT_TICKS));
            label = Text.translatable("adddi.hud.done");
        }
        alpha = Math.max(0, Math.min(255, alpha));

        context.fill(0, 0, width, height, alpha << 24);
        int textWidth = client.textRenderer.getWidth(label);
        int color = (alpha << 24) | 0xFFFFFF;
        var matrices = context.getMatrices();
        matrices.pushMatrix();
        matrices.scale(2.0F, 2.0F);
        context.drawTextWithShadow(client.textRenderer, label,
            width / 4 - textWidth / 2, height / 4 - 4, color);
        matrices.popMatrix();
    }
}
