/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' AimAssist.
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
    private final SettingGroup sgSpeed = settings.createGroup("Speed");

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

    private final Setting<Target> bodyTarget = sgGeneral.add(new EnumSetting.Builder<Target>()
        .name("target-part")
        .description("Which part of the target to aim at.")
        .defaultValue(Target.Body)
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

    private Entity target;

    public AimAssist() {
        super(Categories.Combat, "aim-assist", "Smoothly assists your camera aim toward nearby targets.");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null || mc.level == null || mc.gui.screen() != null) return;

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

        double targetYaw = Rotations.getYaw(target);
        double targetPitch = Rotations.getPitch(target, bodyTarget.get());

        double deltaYaw = Mth.wrapDegrees((float) (targetYaw - mc.player.getYRot()));
        double deltaPitch = targetPitch - mc.player.getXRot();

        double stepX = horizontalSpeed.get() * event.frameTime * 10.0;
        double stepY = verticalSpeed.get() * event.frameTime * 10.0;

        float newYaw = mc.player.getYRot() + (float) Mth.clamp(deltaYaw, -stepX, stepX);
        float newPitch = Mth.clamp(mc.player.getXRot() + (float) Mth.clamp(deltaPitch, -stepY, stepY), -90f, 90f);

        mc.player.setYRot(newYaw);
        mc.player.setXRot(newPitch);
    }

    @Override
    public String getInfoString() {
        if (target instanceof LivingEntity living) return living.getName().getString();
        return null;
    }
}
