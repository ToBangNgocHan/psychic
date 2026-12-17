/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Adapted from Lambda Client's GrimControlElytraFly (https://github.com/lambda-client/lambda), GPL-3.0.
 */

package psychic.systems.modules.movement.elytrafly.modes;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import psychic.events.entity.player.PlayerMoveEvent;
import psychic.events.packets.PacketEvent;
import psychic.mixin.ServerboundMovePlayerPacketAccessor;
import psychic.systems.modules.Modules;
import psychic.systems.modules.movement.elytrafly.ElytraFlightMode;
import psychic.systems.modules.movement.elytrafly.ElytraFlightModes;
import psychic.systems.modules.movement.elytrafly.ElytraFly;
import psychic.systems.modules.render.Freecam;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.Rotations;
import psychic.utils.player.SlotUtils;

/**
 * Lambda-inspired GrimControl ElytraFly:
 * Silent server-side 3D directional steering driven by WASD + Space/Shift inputs,
 * automatic firework boost maintenance, FlipFlop or PacketGap mid-air hovering,
 * and alternating 0.0001° yaw micro-jitter for GrimAC rotation checks.
 */
public class GrimControl extends ElytraFlightMode {
    private boolean flipFlop;
    private boolean rotFlipFlop;
    private boolean still;
    private boolean moving;
    private int stillTicks;
    private int rocketCooldown;
    private float targetYaw;
    private float targetPitch;
    private boolean hasTargetRot;

    public GrimControl() {
        super(ElytraFlightModes.GrimControl);
    }

    @Override
    public void onActivate() {
        super.onActivate();
        flipFlop = false;
        rotFlipFlop = false;
        still = false;
        moving = false;
        stillTicks = 0;
        rocketCooldown = 0;
        hasTargetRot = false;
    }

    @Override
    public void onDeactivate() {
        super.onDeactivate();
        still = false;
        moving = false;
        hasTargetRot = false;
    }

    @Override
    public boolean isPausingMovement() {
        return still;
    }

    @Override
    public void onPreTick() {
        super.onPreTick();
        if (mc.player == null || mc.level == null) return;
        if (rocketCooldown > 0) rocketCooldown--;

        if (!mc.player.isFallFlying()) {
            still = false;
            moving = false;
            stillTicks = 0;
            hasTargetRot = false;
            return;
        }

        if (elytraFly.pauseInLiquids.get() && (mc.player.isInWater() || mc.player.isInLava())) {
            still = false;
            moving = false;
            hasTargetRot = false;
            return;
        }

        Vec3 dir = computeInputFlyDirection(
            elytraFly.grimUpAngle.get().floatValue(),
            elytraFly.grimDownAngle.get().floatValue()
        );

        boolean prevStill = still;
        still = dir.lengthSqr() < 1e-4 || Modules.get().isActive(Freecam.class);
        boolean hasFirework = elytraFly.hasActiveFirework();
        ElytraFly.FlipFlopMode ffMode = elytraFly.grimFlipFlopMode.get();

        if (still) {
            moving = false;
            if (!ffMode.isFlipFlopping(hasFirework)) {
                stillTicks++;
                hasTargetRot = false;
                return;
            }

            // Flip-flop yaw 0° <-> 180° at pitch 0° to hover cleanly in place
            targetYaw = flipFlop ? 0.0f : 180.0f;
            targetPitch = 0.0f;
            hasTargetRot = true;
            Rotations.rotate(targetYaw, targetPitch, 50, null);
            flipFlop = !flipFlop;

            if (ffMode == ElytraFly.FlipFlopMode.WithFirework) return;
        } else {
            stillTicks = 0;
        }

        // Fire a rocket when moving (or FlipFlopMode.Full) and not already boosted
        if (!hasFirework && !elytraFly.withinFireworkTimeframe() && rocketCooldown == 0) {
            if (tryFireRocket()) {
                rocketCooldown = 8;
            }
        }

        if (still) return;

        // Compute yaw & pitch from desired 3D input vector and apply silently via Rotations
        double horiz = Math.hypot(dir.x, dir.z);
        targetYaw = (float) (Mth.atan2(dir.z, dir.x) * (180.0 / Math.PI) - 90.0);
        targetPitch = (float) (-Mth.atan2(dir.y, horiz) * (180.0 / Math.PI));
        hasTargetRot = true;
        Rotations.rotate(targetYaw, targetPitch, 50, null);

        if (hasFirework) {
            moving = true;
            if (prevStill) {
                mc.player.setDeltaMovement(elytraFly.getFireworkTargetVelocity(targetPitch, targetYaw));
            }
        }
    }

    @Override
    public void onPacketSend(PacketEvent.Send event) {
        if (mc.player == null || !mc.player.isFallFlying()) return;
        if (!(event.packet instanceof ServerboundMovePlayerPacket packet)) return;

        boolean hasFirework = elytraFly.hasActiveFirework();
        ElytraFly.FlipFlopMode ffMode = elytraFly.grimFlipFlopMode.get();

        // PacketGap hover: hold movement packets while stationary without flip-flop
        if (still && !ffMode.isFlipFlopping(hasFirework) && !moving) {
            if (stillTicks >= elytraFly.grimPacketGap.get()) {
                stillTicks = 0;
            } else {
                event.cancel();
                return;
            }
        }

        // Apply Lambda's ±0.0001f alternating yaw jitter so Grim always registers fresh rotations
        if (hasTargetRot && packet.hasRotation()) {
            float jitter = rotFlipFlop ? 0.0001f : 0.0f;
            rotFlipFlop = !rotFlipFlop;
            ServerboundMovePlayerPacketAccessor accessor = (ServerboundMovePlayerPacketAccessor) packet;
            accessor.meteor$setYaw(targetYaw + jitter);
            accessor.meteor$setPitch(targetPitch);
        }
    }

    private Vec3 computeInputFlyDirection(float upAngle, float downAngle) {
        double forward = (mc.options.keyUp.isDown() ? 1.0 : 0.0) - (mc.options.keyDown.isDown() ? 1.0 : 0.0);
        double strafe = (mc.options.keyLeft.isDown() ? 1.0 : 0.0) - (mc.options.keyRight.isDown() ? 1.0 : 0.0);
        boolean jumping = mc.options.keyJump.isDown();
        boolean sneaking = mc.options.keyShift.isDown();

        boolean hasHoriz = forward != 0.0 || strafe != 0.0;
        float moveYaw = mc.player.getYRot();
        if (hasHoriz) {
            moveYaw += (float) Math.toDegrees(Math.atan2(-strafe, forward));
        }

        float pitch;
        if (sneaking) {
            pitch = hasHoriz ? downAngle : 90.0f;
        } else if (jumping) {
            pitch = hasHoriz ? -upAngle : -90.0f;
        } else if (!hasHoriz) {
            return Vec3.ZERO;
        } else {
            pitch = 0.0f;
        }

        return Vec3.directionFromRotation(pitch, moveYaw);
    }

    private boolean tryFireRocket() {
        if (mc.gameMode == null) return false;
        if (mc.player.isUsingItem()) return false;

        FindItemResult rocket = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
        if (!rocket.found()) {
            if (!elytraFly.grimInventory.get()) return false;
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
    }

    @Override
    public String getHudString() {
        return still ? "GrimControl (Hover)" : "GrimControl";
    }
}
