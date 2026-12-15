/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.utils.player;

import psychic.Psychic;
import psychic.events.entity.player.SendMovementPacketsEvent;
import psychic.events.world.TickEvent;
import psychic.systems.config.Config;
import psychic.utils.entity.Target;
import psychic.utils.misc.Pool;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static psychic.Psychic.mc;

public class Rotations {
    private static final Pool<Rotation> rotationPool = new Pool<>(Rotation::new);
    private static final List<Rotation> rotations = new ArrayList<>();
    public static float serverYaw;
    public static float serverPitch;
    public static int rotationTimer;
    private static float preYaw, prePitch;
    private static float lastSentYaw, lastSentPitch;
    private static boolean hasLastSent = false;
    private static int i = 0;

    private static Rotation lastRotation;
    private static int lastRotationTimer;
    private static boolean sentLastRotation;
    private static boolean returningToCamera;
    public static boolean rotating = false;

    private Rotations() {
    }

    public static void init() {
        Psychic.EVENT_BUS.subscribe(Rotations.class);
    }

    public static void rotate(double yaw, double pitch, int priority, boolean clientSide, Runnable callback) {
        Rotation rotation = rotationPool.get();
        rotation.set(yaw, pitch, priority, clientSide, callback);

        int idx = 0;
        for (; idx < rotations.size(); idx++) {
            if (priority > rotations.get(idx).priority) break;
        }

        rotations.add(idx, rotation);
    }

    public static void rotate(double yaw, double pitch, int priority, Runnable callback) {
        rotate(yaw, pitch, priority, false, callback);
    }

    public static void rotate(double yaw, double pitch, Runnable callback) {
        rotate(yaw, pitch, 0, callback);
    }

    public static void rotate(double yaw, double pitch, int priority) {
        rotate(yaw, pitch, priority, null);
    }

    public static void rotate(double yaw, double pitch) {
        rotate(yaw, pitch, 0, null);
    }

    // LiquidBounce-style GCD quantization & smoothing

    public static float getGcdStep() {
        double sensitivity = mc != null && mc.options != null ? mc.options.sensitivity().get() : 0.5;
        double f = sensitivity * 0.6 + 0.2;
        return (float) (f * f * f * 1.2);
    }

    public static float[] applyLiquidBounceFiltering(double targetYaw, double targetPitch) {
        float baseYaw = hasLastSent ? lastSentYaw : (mc.player != null ? mc.player.getYRot() : (float) targetYaw);
        float basePitch = hasLastSent ? lastSentPitch : (mc.player != null ? mc.player.getXRot() : (float) targetPitch);

        float deltaYaw = Mth.wrapDegrees((float) targetYaw - baseYaw);
        float deltaPitch = Mth.clamp((float) targetPitch, -90f, 90f) - basePitch;

        Config cfg = Config.get();
        if (cfg != null && cfg.rotationSmoothMode.get() != Config.RotationSmoothMode.Instant) {
            float maxTurn = cfg.rotationTurnSpeed.get().floatValue();
            double angleDist = Math.hypot(deltaYaw, deltaPitch);

            if (angleDist > 0.001) {
                double step;
                if (cfg.rotationSmoothMode.get() == Config.RotationSmoothMode.Sigmoid) {
                    // Smooth S-curve acceleration/deceleration inspired by LiquidBounce AngleSmoothMode
                    double norm = Math.min(1.0, angleDist / 180.0);
                    double factor = 1.0 / (1.0 + Math.exp(-6.0 * (norm - 0.35)));
                    step = Math.min(angleDist, Math.max(maxTurn * 0.2, maxTurn * factor));
                } else {
                    step = Math.min(angleDist, maxTurn);
                }

                float ratio = (float) (step / angleDist);
                deltaYaw *= ratio;
                deltaPitch *= ratio;
            }
        }

        if (cfg != null && cfg.rotationNoise.get() > 0.0 && Math.hypot(deltaYaw, deltaPitch) > 0.25) {
            double noise = cfg.rotationNoise.get();
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            deltaYaw += (float) (rng.nextGaussian() * noise * 0.5);
            deltaPitch += (float) (rng.nextGaussian() * noise * 0.35);
        }

        if (cfg != null && cfg.rotationGcdFix.get()) {
            float gcd = getGcdStep();
            if (gcd > 1e-6f) {
                deltaYaw -= deltaYaw % gcd;
                deltaPitch -= deltaPitch % gcd;
            }
        }

        float finalYaw = baseYaw + deltaYaw;
        float finalPitch = Mth.clamp(basePitch + deltaPitch, -90f, 90f);
        return new float[]{finalYaw, finalPitch};
    }

    public static boolean shouldCorrectMovement() {
        if (!rotating || mc.player == null) return false;
        Config cfg = Config.get();
        return cfg != null && cfg.movementCorrection.get() != Config.MovementCorrectionMode.Off;
    }

    public static boolean isSilentMovementCorrection() {
        if (!rotating || mc.player == null) return false;
        Config cfg = Config.get();
        return cfg != null && cfg.movementCorrection.get() == Config.MovementCorrectionMode.Silent;
    }

    public static float getMovementYaw(float originalYaw) {
        return shouldCorrectMovement() ? serverYaw : originalYaw;
    }

    private static void resetLastRotation() {
        if (lastRotation != null) {
            rotationPool.free(lastRotation);

            lastRotation = null;
            lastRotationTimer = 0;
        }
    }

    @EventHandler
    private static void onSendMovementPacketsPre(SendMovementPacketsEvent.Pre event) {
        if (mc.getCameraEntity() != mc.player) return;
        sentLastRotation = false;

        if (!rotations.isEmpty()) {
            rotating = true;
            returningToCamera = false;
            resetLastRotation();

            Rotation rotation = rotations.get(i);
            float[] filtered = applyLiquidBounceFiltering(rotation.yaw, rotation.pitch);
            rotation.yaw = filtered[0];
            rotation.pitch = filtered[1];

            setupMovementPacketRotation(rotation);

            if (rotations.size() > 1) rotationPool.free(rotation);

            i++;
        } else if (lastRotation != null) {
            if (lastRotationTimer >= Config.get().rotationHoldTicks.get()) {
                resetLastRotation();
                Config cfg = Config.get();
                if (cfg != null && cfg.rotationSmoothReturn.get() && cfg.rotationSmoothMode.get() != Config.RotationSmoothMode.Instant) {
                    returningToCamera = true;
                    stepReturnToCamera();
                } else {
                    rotating = false;
                }
            } else {
                setupMovementPacketRotation(lastRotation);
                sentLastRotation = true;

                lastRotationTimer++;
            }
        } else if (returningToCamera && mc.player != null) {
            stepReturnToCamera();
        } else {
            rotating = false;
            if (mc.player != null) {
                lastSentYaw = mc.player.getYRot();
                lastSentPitch = mc.player.getXRot();
                hasLastSent = true;
            }
        }
    }

    private static void stepReturnToCamera() {
        float camYaw = mc.player.getYRot();
        float camPitch = mc.player.getXRot();
        float remYaw = Math.abs(Mth.wrapDegrees(camYaw - lastSentYaw));
        float remPitch = Math.abs(camPitch - lastSentPitch);

        if (remYaw < 2.0f && remPitch < 2.0f) {
            returningToCamera = false;
            rotating = false;
            lastSentYaw = camYaw;
            lastSentPitch = camPitch;
            return;
        }

        float[] step = applyLiquidBounceFiltering(camYaw, camPitch);
        preYaw = camYaw;
        prePitch = camPitch;
        mc.player.setYRot(step[0]);
        mc.player.setXRot(step[1]);
        setCamRotation(step[0], step[1]);
        lastSentYaw = step[0];
        lastSentPitch = step[1];
        hasLastSent = true;
        sentLastRotation = true;
        rotating = true;
    }

    private static void setupMovementPacketRotation(Rotation rotation) {
        setClientRotation(rotation);
        setCamRotation(rotation.yaw, rotation.pitch);
        lastSentYaw = (float) rotation.yaw;
        lastSentPitch = (float) rotation.pitch;
        hasLastSent = true;
    }

    private static void setClientRotation(Rotation rotation) {
        preYaw = mc.player.getYRot();
        prePitch = mc.player.getXRot();

        mc.player.setYRot((float) rotation.yaw);
        mc.player.setXRot((float) rotation.pitch);
    }

    @EventHandler
    private static void onSendMovementPacketsPost(SendMovementPacketsEvent.Post event) {
        if (!rotations.isEmpty()) {
            if (mc.getCameraEntity() == mc.player) {
                rotations.get(i - 1).runCallback();

                if (rotations.size() == 1) lastRotation = rotations.get(i - 1);

                resetPreRotation();
            }

            for (; i < rotations.size(); i++) {
                Rotation rotation = rotations.get(i);
                float[] filtered = applyLiquidBounceFiltering(rotation.yaw, rotation.pitch);
                rotation.yaw = filtered[0];
                rotation.pitch = filtered[1];

                setCamRotation(rotation.yaw, rotation.pitch);
                lastSentYaw = (float) rotation.yaw;
                lastSentPitch = (float) rotation.pitch;
                hasLastSent = true;

                if (rotation.clientSide) setClientRotation(rotation);
                rotation.sendPacket();
                if (rotation.clientSide) resetPreRotation();

                if (i == rotations.size() - 1) lastRotation = rotation;
                else rotationPool.free(rotation);
            }

            rotations.clear();
            i = 0;
        } else if (sentLastRotation) {
            resetPreRotation();
        }
    }

    private static void resetPreRotation() {
        mc.player.setYRot(preYaw);
        mc.player.setXRot(prePitch);
    }

    @EventHandler
    private static void onTick(TickEvent.Pre event) {
        rotationTimer++;
    }

    public static double getYaw(Entity entity) {
        return mc.player.getYRot() + Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(entity.getZ() - mc.player.getZ(), entity.getX() - mc.player.getX())) - 90f - mc.player.getYRot());
    }

    public static double getYaw(Vec3 pos) {
        return mc.player.getYRot() + Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(pos.z() - mc.player.getZ(), pos.x() - mc.player.getX())) - 90f - mc.player.getYRot());
    }

    public static double getPitch(Vec3 pos) {
        double diffX = pos.x() - mc.player.getX();
        double diffY = pos.y() - (mc.player.getY() + mc.player.getEyeHeight(mc.player.getPose()));
        double diffZ = pos.z() - mc.player.getZ();

        double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);

        return mc.player.getXRot() + Mth.wrapDegrees((float) -Math.toDegrees(Math.atan2(diffY, diffXZ)) - mc.player.getXRot());
    }

    public static double getPitch(Entity entity, Target target) {
        double y = switch (target) {
            case Head -> entity.getEyeY();
            case Body -> entity.getY() + entity.getBbHeight() / 2;
            case Feet -> entity.getY();
        };

        double diffX = entity.getX() - mc.player.getX();
        double diffY = y - (mc.player.getY() + mc.player.getEyeHeight(mc.player.getPose()));
        double diffZ = entity.getZ() - mc.player.getZ();

        double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);

        return mc.player.getXRot() + Mth.wrapDegrees((float) -Math.toDegrees(Math.atan2(diffY, diffXZ)) - mc.player.getXRot());
    }

    public static double getPitch(Entity entity) {
        return getPitch(entity, Target.Body);
    }

    public static double getYaw(BlockPos pos) {
        return mc.player.getYRot() + Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(pos.getZ() + 0.5 - mc.player.getZ(), pos.getX() + 0.5 - mc.player.getX())) - 90f - mc.player.getYRot());
    }

    public static double getPitch(BlockPos pos) {
        double diffX = pos.getX() + 0.5 - mc.player.getX();
        double diffY = pos.getY() + 0.5 - (mc.player.getY() + mc.player.getEyeHeight(mc.player.getPose()));
        double diffZ = pos.getZ() + 0.5 - mc.player.getZ();

        double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);

        return mc.player.getXRot() + Mth.wrapDegrees((float) -Math.toDegrees(Math.atan2(diffY, diffXZ)) - mc.player.getXRot());
    }

    public static void setCamRotation(double yaw, double pitch) {
        serverYaw = (float) yaw;
        serverPitch = (float) pitch;
        rotationTimer = 0;
    }

    private static class Rotation {
        public double yaw, pitch;
        public int priority;
        public boolean clientSide;
        public Runnable callback;

        public void set(double yaw, double pitch, int priority, boolean clientSide, Runnable callback) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.priority = priority;
            this.clientSide = clientSide;
            this.callback = callback;
        }

        public void sendPacket() {
            mc.getConnection().send(new ServerboundMovePlayerPacket.Rot((float) yaw, (float) pitch, mc.player.onGround(), mc.player.horizontalCollision));
            runCallback();
        }

        public void runCallback() {
            if (callback != null) callback.run();
        }
    }
}
