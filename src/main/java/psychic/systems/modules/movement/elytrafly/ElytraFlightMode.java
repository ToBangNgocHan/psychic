/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-style Takeoff (descending + timer), AutoRedeploy,
 * safe highest-durability Elytra replacement, and PauseInLiquids support.
 */

package psychic.systems.modules.movement.elytrafly;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import psychic.events.entity.player.PlayerMoveEvent;
import psychic.events.packets.PacketEvent;
import psychic.systems.modules.Modules;
import psychic.systems.modules.world.Timer;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.PlayerUtils;

public class ElytraFlightMode {
    protected final Minecraft mc;
    protected final ElytraFly elytraFly;
    private final ElytraFlightModes type;

    protected boolean lastJumpPressed;
    protected boolean incrementJumpTimer;
    protected boolean lastForwardPressed;
    protected int jumpTimer;
    protected double velX, velY, velZ;
    protected double ticksLeft;
    protected Vec3 forward, right;
    protected double acceleration;
    protected boolean takeoffTimerActive;
    protected int redeployCooldown;

    public ElytraFlightMode(ElytraFlightModes type) {
        this.elytraFly = Modules.get().get(ElytraFly.class);
        this.mc = Minecraft.getInstance();
        this.type = type;
    }

    public void onTick() {
        if (mc.player == null) return;
        if (redeployCooldown > 0) redeployCooldown--;

        if (elytraFly.autoReplenish.get()) {
            FindItemResult fireworks = InvUtils.find(Items.FIREWORK_ROCKET);

            if (fireworks.found() && !fireworks.isHotbar() && !fireworks.isOffhand()) {
                InvUtils.move().from(fireworks.slot()).toHotbar(elytraFly.replenishSlot.get() - 1);
            }
        }

        if (elytraFly.replace.get()) {
            ItemStack chestStack = mc.player.getItemBySlot(EquipmentSlot.CHEST);

            if (chestStack.getItem() == Items.ELYTRA && chestStack.isDamageableItem()) {
                int remaining = chestStack.getMaxDamage() - chestStack.getDamageValue();
                if (remaining <= elytraFly.replaceDurability.get()) {
                    int bestSlot = -1;
                    int bestRemaining = elytraFly.replaceDurability.get();

                    for (int i = 0; i < 36; i++) {
                        ItemStack candidate = mc.player.getInventory().getItem(i);
                        if (!candidate.is(Items.ELYTRA) || !candidate.isDamageableItem()) continue;
                        int candRem = candidate.getMaxDamage() - candidate.getDamageValue();
                        if (candRem > bestRemaining) {
                            bestRemaining = candRem;
                            bestSlot = i;
                        }
                    }

                    if (bestSlot != -1) {
                        InvUtils.move().from(bestSlot).toArmor(2);
                    }
                }
            }
        }

        // RusherHack AutoRedeploy: re-open Elytra if flight drops mid-air
        if (elytraFly.autoRedeploy.get()
            && redeployCooldown == 0
            && !mc.player.isFallFlying()
            && !mc.player.onGround()
            && mc.player.getDeltaMovement().y < -0.08
            && !mc.player.getAbilities().flying
            && !mc.player.isPassenger()
            && !mc.player.onClimbable()
            && (!elytraFly.pauseInLiquids.get() || (!mc.player.isInWater() && !mc.player.isInLava()))) {
            ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
            if (chest.is(Items.ELYTRA) && (!chest.isDamageableItem() || chest.getMaxDamage() - chest.getDamageValue() > 1)) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                redeployCooldown = 8;
            }
        }
    }

    public void onPreTick() {
    }

    public void onPacketSend(PacketEvent.Send event) {
    }

    public void onPacketReceive(PacketEvent.Receive event) {
    }

    public void onPlayerMove() {
    }

    public void onActivate() {
        lastJumpPressed = false;
        incrementJumpTimer = false;
        jumpTimer = 0;
        ticksLeft = 0;
        acceleration = 0;
        redeployCooldown = 0;
        clearTakeoffTimer();
    }

    public void onDeactivate() {
        clearTakeoffTimer();
    }

    protected void clearTakeoffTimer() {
        if (takeoffTimerActive) {
            Timer timer = Modules.get().get(Timer.class);
            if (timer != null) timer.setOverride(Timer.OFF);
            takeoffTimerActive = false;
        }
    }

    public void autoTakeoff() {
        if (mc.player == null) return;

        if (mc.player.isFallFlying() || (elytraFly.pauseInLiquids.get() && (mc.player.isInWater() || mc.player.isInLava()))) {
            incrementJumpTimer = false;
            jumpTimer = 0;
            clearTakeoffTimer();
            lastJumpPressed = mc.options.keyJump.isDown();
            return;
        }

        if (incrementJumpTimer) jumpTimer++;

        boolean jumpPressed = mc.options.keyJump.isDown();
        boolean eligibleMode = (elytraFly.autoTakeOff.get() && elytraFly.flightMode.get() != ElytraFlightModes.Pitch40 && elytraFly.flightMode.get() != ElytraFlightModes.Bounce)
            || (!elytraFly.manualTakeoff.get() && elytraFly.flightMode.get() == ElytraFlightModes.Bounce && jumpPressed);

        if (eligibleMode) {
            if (elytraFly.takeoffDescending.get() && elytraFly.flightMode.get() != ElytraFlightModes.Bounce) {
                if (!mc.player.onGround() && jumpPressed && mc.player.getDeltaMovement().y < 0.0) {
                    if (elytraFly.takeoffTimer.get() < 0.999) {
                        Timer timer = Modules.get().get(Timer.class);
                        if (timer != null) {
                            timer.setOverride(elytraFly.takeoffTimer.get());
                            takeoffTimerActive = true;
                        }
                    }
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                } else {
                    clearTakeoffTimer();
                }
            } else {
                if (!lastJumpPressed && jumpPressed) {
                    jumpTimer = 0;
                    incrementJumpTimer = true;
                }

                if (incrementJumpTimer && elytraFly.takeoffTimer.get() < 0.999) {
                    Timer timer = Modules.get().get(Timer.class);
                    if (timer != null) {
                        timer.setOverride(elytraFly.takeoffTimer.get());
                        takeoffTimerActive = true;
                    }
                }

                if (jumpTimer >= 8) {
                    jumpTimer = 0;
                    incrementJumpTimer = false;
                    mc.player.setJumping(false);
                    mc.player.setSprinting(true);
                    mc.player.jumpFromGround();
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                    clearTakeoffTimer();
                }
            }
        } else {
            clearTakeoffTimer();
        }

        lastJumpPressed = jumpPressed;
    }

    public void handleAutopilot() {
        if (!mc.player.isFallFlying()) return;

        if (elytraFly.autoPilot.get() && mc.player.getY() > elytraFly.autoPilotMinimumHeight.get() && elytraFly.flightMode.get() != ElytraFlightModes.Bounce) {
            mc.options.keyUp.setDown(true);
            lastForwardPressed = true;
        }

        if (elytraFly.useFireworks.get()) {
            if (ticksLeft <= 0) {
                ticksLeft = elytraFly.autoPilotFireworkDelay.get() * 20;

                FindItemResult itemResult = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
                if (!itemResult.found()) return;

                if (itemResult.isOffhand()) {
                    mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
                    mc.player.swing(InteractionHand.OFF_HAND);
                } else {
                    InvUtils.swap(itemResult.slot(), true);

                    mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                    mc.player.swing(InteractionHand.MAIN_HAND);

                    InvUtils.swapBack();
                }
            }
            ticksLeft--;
        }
    }

    public void handleHorizontalSpeed(PlayerMoveEvent event) {
        boolean a = false;
        boolean b = false;

        if (mc.options.keyUp.isDown()) {
            velX += forward.x * getSpeed() * 10;
            velZ += forward.z * getSpeed() * 10;
            a = true;
        } else if (mc.options.keyDown.isDown()) {
            velX -= forward.x * getSpeed() * 10;
            velZ -= forward.z * getSpeed() * 10;
            a = true;
        }

        if (mc.options.keyRight.isDown()) {
            velX += right.x * getSpeed() * 10;
            velZ += right.z * getSpeed() * 10;
            b = true;
        } else if (mc.options.keyLeft.isDown()) {
            velX -= right.x * getSpeed() * 10;
            velZ -= right.z * getSpeed() * 10;
            b = true;
        }

        if (a && b) {
            double diagonal = 1 / Math.sqrt(2);
            velX *= diagonal;
            velZ *= diagonal;
        }
    }

    public void handleVerticalSpeed(PlayerMoveEvent event) {
        if (mc.options.keyJump.isDown()) velY += 0.5 * elytraFly.verticalSpeed.get();
        else if (mc.options.keyShift.isDown()) velY -= 0.5 * elytraFly.verticalSpeed.get();
    }

    public void handleFallMultiplier() {
        if (velY < 0) velY *= elytraFly.fallMultiplier.get();
        else if (velY > 0) velY = 0;
    }

    public void handleAcceleration() {
        if (elytraFly.acceleration.get()) {
            if (!PlayerUtils.isMoving()) acceleration = 0;
            acceleration = Math.min(
                acceleration + elytraFly.accelerationMin.get() + elytraFly.accelerationStep.get() * .1,
                elytraFly.horizontalSpeed.get()
            );
        } else {
            acceleration = 0;
        }
    }

    public void zeroAcceleration() {
        acceleration = 0;
    }

    protected double getSpeed() {
        return elytraFly.acceleration.get() ? acceleration : elytraFly.horizontalSpeed.get();
    }

    public boolean isPausingMovement() {
        return false;
    }

    public String getHudString() {
        return type.toString();
    }
}
