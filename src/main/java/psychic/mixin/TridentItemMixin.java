/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import psychic.systems.modules.Modules;
import psychic.systems.modules.movement.TridentBoost;
import psychic.utils.Utils;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import static psychic.Psychic.mc;

@Mixin(TridentItem.class)
public abstract class TridentItemMixin {
    @Inject(method = "releaseUsing", at = @At("HEAD"))
    private void onReleaseUsingHead(ItemStack itemStack, Level level, LivingEntity entity, int remainingTime, CallbackInfoReturnable<Boolean> cir) {
        if (entity == mc.player) Utils.isReleasingTrident = true;
    }

    @Inject(method = "releaseUsing", at = @At("TAIL"))
    private void onReleaseUsingTail(ItemStack itemStack, Level level, LivingEntity entity, int remainingTime, CallbackInfoReturnable<Boolean> cir) {
        if (entity == mc.player) Utils.isReleasingTrident = false;
    }

    @ModifyExpressionValue(method = "use", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isInWaterOrRain()Z"))
    private boolean psychic$tridentBoostUse(boolean original) {
        if (original) return true;
        TridentBoost boost = Modules.get() != null ? Modules.get().get(TridentBoost.class) : null;
        return boost != null && boost.isActive() && boost.allowOutOfWater.get();
    }

    @ModifyExpressionValue(method = "releaseUsing", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isInWaterOrRain()Z"))
    private boolean psychic$tridentBoostRelease(boolean original) {
        if (original) return true;
        TridentBoost boost = Modules.get() != null ? Modules.get().get(TridentBoost.class) : null;
        return boost != null && boost.isActive() && boost.allowOutOfWater.get();
    }

    @ModifyArgs(method = "releaseUsing", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;push(DDD)V"))
    private void psychic$tridentBoostPush(Args args) {
        TridentBoost boost = Modules.get() != null ? Modules.get().get(TridentBoost.class) : null;
        if (boost != null && boost.isActive()) {
            double mul = boost.multiplier.get();
            args.set(0, (double) args.get(0) * mul);
            args.set(1, (double) args.get(1) * mul);
            args.set(2, (double) args.get(2) * mul);
        }
    }
}
