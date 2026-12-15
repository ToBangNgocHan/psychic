/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.mixin;

import psychic.systems.modules.Modules;
import psychic.systems.modules.movement.Sneak;
import psychic.systems.modules.render.Freecam;
import psychic.utils.player.Rotations;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static psychic.Psychic.mc;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void isPressed(CallbackInfo ci) {
        boolean forceSneak = Modules.get().get(Sneak.class).doVanilla() || Modules.get().get(Freecam.class).staySneaking();

        if (forceSneak) {
            keyPresses = new Input(
                keyPresses.forward(),
                keyPresses.backward(),
                keyPresses.left(),
                keyPresses.right(),
                keyPresses.jump(),
                true,
                keyPresses.sprint()
            );
        }

        // LiquidBounce-style Silent Movement Correction:
        // Rotates WASD input relative to (clientYaw - serverYaw) so movement stays camera-aligned while matching server yaw
        if (Rotations.isSilentMovementCorrection() && mc.player != null) {
            float forward = (keyPresses.forward() ? 1f : 0f) - (keyPresses.backward() ? 1f : 0f);
            float sideways = (keyPresses.left() ? 1f : 0f) - (keyPresses.right() ? 1f : 0f);

            if (forward != 0f || sideways != 0f) {
                double diffRad = Math.toRadians(mc.player.getYRot() - Rotations.serverYaw);
                double cos = Math.cos(diffRad);
                double sin = Math.sin(diffRad);

                int newForward = (int) Math.round(forward * cos + sideways * sin);
                int newSideways = (int) Math.round(sideways * cos - forward * sin);

                keyPresses = new Input(
                    newForward > 0,
                    newForward < 0,
                    newSideways > 0,
                    newSideways < 0,
                    keyPresses.jump(),
                    keyPresses.shift(),
                    keyPresses.sprint()
                );
                moveVector = new Vec2(newSideways, newForward).normalized();
            }
        }
    }
}
