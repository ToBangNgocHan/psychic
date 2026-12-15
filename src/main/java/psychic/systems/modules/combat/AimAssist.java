/*
 * This file is part of the Psychic client.
 * Upgraded with LiquidBounce-inspired GCD quantization, smooth aim curves, and closest-point hitbox aiming.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import psychic.events.render.Render3DEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.entity.SortPriority;
import psychic.utils.entity.Target;
import psychic.utils.entity.TargetUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.player.Rotations;

import java.util.Set;

public class AimAssist extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSpeed = settings.createGroup("Speed & Bypass");

    private final Setting<Set<EntityType<?>>> entities = sgGeneral.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Entities to aim toward.")
        .defaultValue(EntityTypes.PLAYER)
        .build()
    );

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Maximum targeting range in blocks.")
        .defaultValue(5.0)
        .min(1.0)
        .sliderRange(1.0, 8.0)
        .build()
    );

    private final Setting<Double> fov = sgGeneral.add(new DoubleSetting.Builder()
        .name("fov")
        .description("Maximum angle from crosshair to engage aim assist.")
        .defaultValue(90.0)
        .min(5.0)
        .sliderRange(5.0, 180.0)
        .build()
    );

    private final Setting<Boolean> onlyWhileClicking = sgGeneral.add(new BoolSetting.Builder()
        .name("only-while-clicking")
        .description("Only assists aim while holding the attack button.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseWhenBreaking = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-when-breaking")
        .description("Pauses aim assist while breaking a block.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> weaponOnly = sgGeneral.add(new BoolSetting.Builder()
        .name("weapon-only")
        .description("Only assist aim while holding a sword or axe.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreWalls = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-walls")
        .description("Allow aiming at targets behind walls.")
        .defaultValue(false)
        .build()
    );

    private final Setting<SortPriority> priority = sgGeneral.add(new EnumSetting.Builder<SortPriority>()
        .name("priority")
        .description("How to select the target.")
        .defaultValue(SortPriority.ClosestAngle)
        .build()
    );

    private final Setting<Boolean> smartAim = sgGeneral.add(new BoolSetting.Builder()
        .name("smart-aim")
        .description("Smoothly aims toward the closest point on the target hitbox instead of snapping to center.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Target> bodyTarget = sgGeneral.add(new EnumSetting.Builder<Target>()
        .name("target-part")
        .description("Which part of the target to aim at.")
        .defaultValue(Target.Body)
        .visible(() -> !smartAim.get())
        .build()
    );

    // Speed & Bypass

    private final Setting<SmoothCurve> smoothCurve = sgSpeed.add(new EnumSetting.Builder<SmoothCurve>()
        .name("smooth-curve")
        .description("Aiming acceleration/deceleration curve (LiquidBounce style).")
        .defaultValue(SmoothCurve.EaseOut)
        .build()
    );

    private final Setting<Double> horizontalSpeed = sgSpeed.add(new DoubleSetting.Builder()
        .name("horizontal-speed")
        .description("Horizontal camera smoothing speed.")
        .defaultValue(6.0)
        .min(0.5)
        .sliderRange(0.5, 20.0)
        .build()
    );

    private final Setting<Double> verticalSpeed = sgSpeed.add(new DoubleSetting.Builder()
        .name("vertical-speed")
        .description("Vertical camera smoothing speed.")
        .defaultValue(4.0)
        .min(0.0)
        .sliderRange(0.0, 20.0)
        .build()
    );

    private final Setting<Boolean> gcdFix = sgSpeed.add(new BoolSetting.Builder()
        .name("gcd-fix")
        .description("Quantizes camera aim deltas to exact Minecraft mouse sensitivity steps.")
        .defaultValue(true)
        .build()
    );

    private Entity target;

    public AimAssist() {
        super(Categories.Combat, "aim", "Smoothly assists your camera aim toward nearby targets (LiquidBounce style).", "aim-assist");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null || mc.level == null || mc.gui.screen() != null) return;
        if (onlyWhileClicking.get() && !mc.options.keyAttack.isDown()) return;
        if (pauseWhenBreaking.get() && mc.gameMode != null && mc.gameMode.isDestroying()) return;

        if (weaponOnly.get()) {
            ItemStack main = mc.player.getMainHandItem();
            if (!main.is(ItemTags.SWORDS) && !main.is(ItemTags.AXES)) return;
        }

        target = TargetUtils.get(entity -> {
            if (entity == mc.player || !entity.isAlive()) return false;
            if (!entities.get().contains(entity.getType())) return false;
            if (!PlayerUtils.isWithin(entity, range.get())) return false;
            if (!ignoreWalls.get() && !PlayerUtils.canSeeEntity(entity)) return false;
            if (entity instanceof Player p) {
                if (!Friends.get().shouldAttack(p)) return false;
                if (AntiBot.isBot(p) || Teams.isTeammate(p)) return false;
            }
            double yawDiff = Math.abs(Mth.wrapDegrees((float) (Rotations.getYaw(entity) - mc.player.getYRot())));
            return yawDiff <= fov.get() / 2.0;
        }, priority.get());

        if (target == null) return;

        double targetYaw;
        double targetPitch;
        if (smartAim.get()) {
            Vec3 eye = mc.player.getEyePosition();
            AABB box = target.getBoundingBox().deflate(0.05);
            Vec3 closest = new Vec3(
                Mth.clamp(eye.x, box.minX, box.maxX),
                Mth.clamp(eye.y, box.minY, box.maxY),
                Mth.clamp(eye.z, box.minZ, box.maxZ)
            );
            targetYaw = Rotations.getYaw(closest);
            targetPitch = Rotations.getPitch(closest);
        } else {
            targetYaw = Rotations.getYaw(target);
            targetPitch = Rotations.getPitch(target, bodyTarget.get());
        }

        double deltaYaw = Mth.wrapDegrees((float) (targetYaw - mc.player.getYRot()));
        double deltaPitch = targetPitch - mc.player.getXRot();

        double maxStepX = horizontalSpeed.get() * event.frameTime * 10.0;
        double maxStepY = verticalSpeed.get() * event.frameTime * 10.0;

        float moveYaw = (float) applyCurve(deltaYaw, maxStepX);
        float movePitch = (float) applyCurve(deltaPitch, maxStepY);

        if (gcdFix.get()) {
            float gcd = Rotations.getGcdStep();
            if (gcd > 1e-6f) {
                moveYaw -= moveYaw % gcd;
                movePitch -= movePitch % gcd;
            }
        }

        mc.player.setYRot(mc.player.getYRot() + moveYaw);
        mc.player.setXRot(Mth.clamp(mc.player.getXRot() + movePitch, -90f, 90f));
    }

    private double applyCurve(double delta, double maxStep) {
        double abs = Math.abs(delta);
        if (abs < 0.05 || maxStep <= 0.0) return 0.0;

        double factor = switch (smoothCurve.get()) {
            case Linear -> 1.0;
            case EaseOut -> Math.min(1.0, Math.sqrt(abs / 30.0));
            case Sigmoid -> 1.0 / (1.0 + Math.exp(-0.15 * (abs - 12.0)));
        };

        double step = Math.min(abs, Math.max(maxStep * 0.15, maxStep * factor));
        return Math.copySign(step, delta);
    }

    @Override
    public String getInfoString() {
        if (target instanceof LivingEntity living) return living.getName().getString();
        return null;
    }

    public enum SmoothCurve {
        Linear,
        EaseOut,
        Sigmoid
    }
}
