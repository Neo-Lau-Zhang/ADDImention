package dev.adddi;

import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.dimension.DimensionOptions;

import java.lang.reflect.Field;
import java.util.List;

/**
 * DimLib removes a dynamic dimension by nulling its slot in the internal
 * {@code SimpleRegistry} entry list instead of compacting it. Any later call to
 * {@code Registry.streamEntries()} (for example when the level data is encoded during
 * an autosave) then hits that null element and crashes the server with a
 * {@link NullPointerException} inside {@code DimensionOptionsRegistryHolder}'s constructor.
 *
 * <p>This class repairs the registry in place after a dynamic removal: it drops the null
 * slots from the entry list and rebuilds the raw-id lookup so the registry is dense again.
 * It is a no-op when the registry is already healthy.</p>
 */
public final class DimensionRegistryFixer {
    private static Field entriesField;
    private static Field rawIdsField;
    private static boolean disabled;

    private DimensionRegistryFixer() {
    }

    public static void repair(MinecraftServer server) {
        if (disabled) {
            return;
        }
        try {
            Registry<DimensionOptions> registry = server.getRegistryManager().getOrThrow(RegistryKeys.DIMENSION);
            if (entriesField == null || !entriesField.getDeclaringClass().isInstance(registry)) {
                if (!locateFields(registry)) {
                    disabled = true;
                    AdddiMod.LOGGER.warn("Could not locate dimension registry internals, registry repair disabled");
                    return;
                }
            }

            @SuppressWarnings("unchecked")
            List<Object> entries = (List<Object>) entriesField.get(registry);

            boolean hasNull = false;
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i) == null) {
                    hasNull = true;
                    break;
                }
            }
            if (!hasNull) {
                return;
            }

            for (int i = entries.size() - 1; i >= 0; i--) {
                if (entries.get(i) == null) {
                    entries.remove(i);
                }
            }

            @SuppressWarnings("unchecked")
            Reference2IntMap<Object> rawIds = (Reference2IntMap<Object>) rawIdsField.get(registry);
            rawIds.clear();
            rawIds.defaultReturnValue(-1);
            for (int i = 0; i < entries.size(); i++) {
                Object entry = entries.get(i);
                if (entry instanceof RegistryEntry.Reference<?> reference && reference.value() != null) {
                    rawIds.put(reference.value(), i);
                }
            }

            AdddiMod.LOGGER.info("Compacted dimension registry after dynamic removal ({} entries)", entries.size());
        } catch (Throwable throwable) {
            disabled = true;
            AdddiMod.LOGGER.error("Failed to repair the dimension registry", throwable);
        }
    }

    private static boolean locateFields(Registry<DimensionOptions> registry) {
        entriesField = null;
        rawIdsField = null;
        for (Field field : registry.getClass().getDeclaredFields()) {
            String type = field.getType().getName();
            if (entriesField == null && "it.unimi.dsi.fastutil.objects.ObjectList".equals(type)) {
                field.setAccessible(true);
                entriesField = field;
            } else if (rawIdsField == null && "it.unimi.dsi.fastutil.objects.Reference2IntMap".equals(type)) {
                field.setAccessible(true);
                rawIdsField = field;
            }
        }
        return entriesField != null && rawIdsField != null;
    }
}
