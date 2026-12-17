/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's LagReducer module.
 */

package psychic.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import psychic.systems.modules.Modules;
import psychic.systems.modules.misc.LagReducer;

@Mixin(FramerateLimitTracker.class)
public abstract class FramerateLimitTrackerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @ModifyReturnValue(method = "getFramerateLimit", at = @At("RETURN"))
    private int psychic$applyUnfocusedFpsCap(int original) {
        if (minecraft == null || minecraft.isWindowActive()) return original;
        Modules modules = Modules.get();
        if (modules == null) return original;

        LagReducer lagReducer = modules.get(LagReducer.class);
        if (lagReducer != null && lagReducer.isActive()) {
            return Math.min(original, lagReducer.unfocusedFps.get());
        }
        return original;
    }
}
