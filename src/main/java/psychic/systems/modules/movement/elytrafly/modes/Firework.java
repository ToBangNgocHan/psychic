/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's ElytraFly Firework mode (Grim/2b2t-compliant vanilla glide
 * with Dynamic/Static rocket timing, strict anti-desync checks, inventory refill, and highway lock).
 */

package psychic.systems.modules.movement.elytrafly.modes;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.Items;
import psychic.events.entity.player.PlayerMoveEvent;
import psychic.systems.modules.movement.elytrafly.ElytraFlightMode;
import psychic.systems.modules.movement.elytrafly.ElytraFlightModes;
import psychic.systems.modules.movement.elytrafly.ElytraFly;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.SlotUtils;

public class Firework extends ElytraFlightMode {
    private int cooldownTicks;

    public Firework() {
        super(ElytraFlightModes.Firework);
    }

    @Override
    public void onActivate() {
        super.onActivate();
        cooldownTicks = 0;
    }

    @Override
    public void onTick() {
        super.onTick();
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (cooldownTicks > 0) cooldownTicks--;

        // Auto-pull fireworks from main inventory if hotbar/offhand is empty
        if (elytraFly.fireworkInventory.get()) {
            FindItemResult hotbar = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
            if (!hotbar.found()) {
                FindItemResult inv = InvUtils.find(Items.FIREWORK_ROCKET);
                if (inv.found() && !inv.isHotbar() && !inv.isOffhand()) {
                    InvUtils.move().from(inv.slot()).toHotbar(elytraFly.replenishSlot.get() - 1);
                }
            }
        }

        if (!mc.player.isFallFlying()) return;
        if (elytraFly.pauseInLiquids.get() && (mc.player.isInWater() || mc.player.isInLava())) return;

        // Highway / cardinal yaw & pitch stabilization
        switch (elytraFly.fireworkYawLock.get()) {
            case Cardinal -> mc.player.setYRot(Math.round(mc.player.getYRot() / 90.0f) * 90.0f);
            case Highway -> mc.player.setYRot(Math.round(mc.player.getYRot() / 45.0f) * 45.0f);
            case None -> {}
        }

        if (elytraFly.fireworkPitchLock.get()) {
            float targetPitch = elytraFly.fireworkPitch.get().floatValue();
            if (mc.player.getY() < elytraFly.autoPilotMinimumHeight.get()) {
                targetPitch = Math.min(targetPitch, -18.0f);
            }
            mc.player.setXRot(Mth.lerp(0.25f, mc.player.getXRot(), targetPitch));
        }

        if (elytraFly.fireworkStrict.get() && mc.player.isUsingItem()) return;
        if (cooldownTicks > 0) return;

        boolean shouldFire = switch (elytraFly.fireworkDelayMode.get()) {
            case Static -> true;
            case Dynamic -> {
                if (elytraFly.fireworkStrict.get() && hasActiveFirework()) yield false;
                double horizSpeedBps = Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z) * 20.0;
                boolean slow = horizSpeedBps < elytraFly.fireworkMinSpeed.get();
                boolean lowY = mc.player.getY() < elytraFly.autoPilotMinimumHeight.get() && mc.player.getDeltaMovement().y < 0.0;
                yield slow || lowY;
            }
        };

        if (shouldFire && fireRocket()) {
            cooldownTicks = elytraFly.fireworkDelayMode.get() == ElytraFly.FireworkDelayMode.Static
                ? Math.max(4, (int) Math.round(elytraFly.fireworkStaticDelay.get() * 20.0))
                : 10;
        }
    }

    private boolean hasActiveFirework() {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof FireworkRocketEntity fw && fw.isAlive()
                && (fw.getOwner() == mc.player || fw.distanceToSqr(mc.player) < 6.25)) {
                return true;
            }
        }
        return false;
    }

    private boolean fireRocket() {
        FindItemResult rocket = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
        if (!rocket.found()) {
            if (!elytraFly.fireworkInventory.get()) return false;
            FindItemResult inv = InvUtils.find(Items.FIREWORK_ROCKET);
            if (!inv.found()) return false;
            int targetSlot = elytraFly.replenishSlot.get() - 1;
            InvUtils.move().from(inv.slot()).toHotbar(targetSlot);
            rocket = new FindItemResult(targetSlot, inv.count());
        }

        if (rocket.isOffhand()) {
            mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
            mc.player.swing(InteractionHand.OFF_HAND);
            return true;
        }

        if (SlotUtils.isHotbar(rocket.slot())) {
            InvUtils.swap(rocket.slot(), true);
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            mc.player.swing(InteractionHand.MAIN_HAND);
            InvUtils.swapBack();
            return true;
        }

        return false;
    }

    @Override
    public void handleFallMultiplier() {
        // Keep genuine vanilla glide physics so Grim/2b2t stays happy
    }

    @Override
    public void handleHorizontalSpeed(PlayerMoveEvent event) {
        velX = event.movement.x;
        velZ = event.movement.z;
    }

    @Override
    public void handleVerticalSpeed(PlayerMoveEvent event) {
        velY = event.movement.y;
    }

    @Override
    public void handleAutopilot() {
        // Firework mode manages rockets directly via Dynamic/Static scheduler
    }

    @Override
    public String getHudString() {
        int rockets = InvUtils.find(Items.FIREWORK_ROCKET).count();
        return "Firework (" + rockets + ")";
    }
}
