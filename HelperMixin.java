package dev.adddi.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.q_misc_util.Helper;

import java.util.List;
import java.util.function.Supplier;

/**
 * Immersive Portals caches per-portal-layer objects in an ArrayList and pads it with nulls up to
 * the requested index (Helper.arrayListComputeIfAbsent). If a render region is first seen at a
 * nested portal layer, the lower slots stay null; the Sodium compat mixin then calls
 * Map.values() on those nulls and the client crashes.
 * <p>
 * Filling each gap with a real value keeps IP's nested portal rendering intact while making
 * the cache lists dense, so neither ip_onUpdate nor ip_onDelete can hit a null entry.
 */
@Mixin(value = Helper.class, remap = false)
public abstract class HelperMixin {
    @Inject(method = "arrayListComputeIfAbsent", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static <T> void adddi$fillNullGaps(List<T> list, int index, Supplier<T> supplier,
                                               CallbackInfoReturnable<T> cir) {
        if (index < 0) {
            cir.setReturnValue(null);
            return;
        }
        while (list.size() <= index) {
            list.add(supplier.get());
        }
        T value = list.get(index);
        if (value == null) {
            value = supplier.get();
            list.set(index, value);
        }
        cir.setReturnValue(value);
    }
}
