/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Adapted from Lambda Client's GrimFireworkBox (https://github.com/lambda-client/lambda), GPL-3.0.
 */

package psychic.systems.modules.movement.elytrafly;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import psychic.utils.player.Rotations;

import static psychic.Psychic.mc;

/**
 * Reconstructs GrimAC's firework boost prediction box so ElytraFly can claim
 * maximum Grim-legal velocity along the player's aim vector.
 */
public final class GrimFireworkBox {
    public static final double GRIM_ROCKET_BOOST_RESCALE = 1.65;

    private GrimFireworkBox() {
    }

    public static double[] getFireworkBounds(
        Vec3 lastKnownClientVelocity,
        Vec3 currentRotation,
        boolean lastMovementIncludedPosition,
        double rescaleAmount
    ) {
        if (mc.player == null || rescaleAmount <= 0.0) return null;

        Vec3 simulatedVelocity = calcGlidingVelocity(lastKnownClientVelocity, currentRotation, mc.player.getGravity());

        Vec3 currentLook = currentRotation.normalize();
        float serverYaw = Rotations.rotating ? Rotations.serverYaw : mc.player.getYRot();
        float serverPitch = Rotations.rotating ? Rotations.serverPitch : mc.player.getXRot();
        Vec3 lastLook = Vec3.directionFromRotation(serverPitch, serverYaw).normalize();
        double antiTickSkipping = lastMovementIncludedPosition ? 0.05 : 0.0;

        double minX = Math.min(-antiTickSkipping, currentLook.x) + Math.min(-antiTickSkipping, lastLook.x);
        double minY = Math.min(-antiTickSkipping, currentLook.y) + Math.min(-antiTickSkipping, lastLook.y);
        double minZ = Math.min(-antiTickSkipping, currentLook.z) + Math.min(-antiTickSkipping, lastLook.z);
        double maxX = Math.max(antiTickSkipping, currentLook.x) + Math.max(antiTickSkipping, lastLook.x);
        double maxY = Math.max(antiTickSkipping, currentLook.y) + Math.max(antiTickSkipping, lastLook.y);
        double maxZ = Math.max(antiTickSkipping, currentLook.z) + Math.max(antiTickSkipping, lastLook.z);

        minX = Math.max(-rescaleAmount, minX * rescaleAmount);
        minY = Math.max(-rescaleAmount, minY * rescaleAmount);
        minZ = Math.max(-rescaleAmount, minZ * rescaleAmount);
        maxX = Math.min(rescaleAmount, maxX * rescaleAmount);
        maxY = Math.min(rescaleAmount, maxY * rescaleAmount);
        maxZ = Math.min(rescaleAmount, maxZ * rescaleAmount);

        return new double[]{
            simulatedVelocity.x + Math.min(0.0, minX - lastKnownClientVelocity.x),
            simulatedVelocity.y + Math.min(0.0, minY - lastKnownClientVelocity.y),
            simulatedVelocity.z + Math.min(0.0, minZ - lastKnownClientVelocity.z),
            simulatedVelocity.x + Math.max(0.0, maxX - lastKnownClientVelocity.x),
            simulatedVelocity.y + Math.max(0.0, maxY - lastKnownClientVelocity.y),
            simulatedVelocity.z + Math.max(0.0, maxZ - lastKnownClientVelocity.z)
        };
    }

    public static Vec3 calcGlidingVelocity(Vec3 oldVelocity, Vec3 rotation, double gravity) {
        double horizontalLookLength = rotation.horizontalDistance();
        double horizontalSpeed = oldVelocity.horizontalDistance();
        float pitch = (float) Math.asin(Mth.clamp(-rotation.y, -1.0, 1.0));
        double pitchCos = Math.cos(pitch);
        double pitchCosSquared = pitchCos * pitchCos;

        Vec3 velocity = oldVelocity.add(0.0, gravity * (pitchCosSquared * 0.75 - 1.0), 0.0);

        if (velocity.y < 0.0 && horizontalLookLength > 0.0) {
            double lift = velocity.y * -0.1 * pitchCosSquared;
            velocity = velocity.add(rotation.x * lift / horizontalLookLength, lift, rotation.z * lift / horizontalLookLength);
        }

        if (pitch < 0.0f && horizontalLookLength > 0.0) {
            double dive = horizontalSpeed * -Math.sin(pitch) * 0.04;
            velocity = velocity.add(-rotation.x * dive / horizontalLookLength, dive * 3.2, -rotation.z * dive / horizontalLookLength);
        }

        if (horizontalLookLength > 0.0) {
            double targetScale = horizontalSpeed / horizontalLookLength;
            velocity = velocity.add((rotation.x * targetScale - velocity.x) * 0.1, 0.0, (rotation.z * targetScale - velocity.z) * 0.1);
        }

        return velocity.multiply(0.99, 0.98, 0.99);
    }

    public static Vec3 farthestPointInBox(double[] bounds, Vec3 aim) {
        Vec3 center = new Vec3(
            (bounds[0] + bounds[3]) * 0.5,
            (bounds[1] + bounds[4]) * 0.5,
            (bounds[2] + bounds[5]) * 0.5
        );
        Vec3 direction = aim.normalize();
        double near = Double.NEGATIVE_INFINITY;
        double far = Double.POSITIVE_INFINITY;

        for (int axis = 0; axis < 3; axis++) {
            double origin = axis == 0 ? center.x : (axis == 1 ? center.y : center.z);
            double min = bounds[axis];
            double max = bounds[axis + 3];
            double d = axis == 0 ? direction.x : (axis == 1 ? direction.y : direction.z);

            if (Math.abs(d) < 1e-12) {
                if (origin < min || origin > max) return null;
                continue;
            }

            double entry = (min - origin) / d;
            double exit = (max - origin) / d;
            if (entry > exit) {
                double tmp = entry;
                entry = exit;
                exit = tmp;
            }
            near = Math.max(near, entry);
            far = Math.min(far, exit);
        }

        if (near > far) return null;
        return center.add(direction.scale(far));
    }
}
