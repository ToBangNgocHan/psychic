/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's HoleSnap.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import psychic.events.entity.player.PlayerMoveEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.mixininterface.IVec3;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.world.Timer;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.HoleUtils;

public class HoleSnap extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Integer> horizontalRange = sgGeneral.add(new IntSetting.Builder()
        .name("horizontal-range")
        .description("Horizontal search radius for holes.")
        .defaultValue(5)
        .range(1, 12)
        .sliderRange(1, 10)
        .build()
    );

    private final Setting<Integer> verticalRange = sgGeneral.add(new IntSetting.Builder()
        .name("vertical-range")
        .description("Vertical downward search depth for holes.")
        .defaultValue(4)
        .range(1, 8)
        .sliderRange(1, 8)
        .build()
    );

    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Horizontal pull speed toward the target hole.")
        .defaultValue(0.29)
        .min(0.05)
        .sliderRange(0.1, 0.8)
        .build()
    );

    private final Setting<Boolean> onlyBedrock = sgGeneral.add(new BoolSetting.Builder()
        .name("only-bedrock")
        .description("Only snaps into pure bedrock holes.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> allowDoubles = sgGeneral.add(new BoolSetting.Builder()
        .name("allow-doubles")
        .description("Allows snapping into 2x1 double holes.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoJump = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-jump")
        .description("Automatically jumps over 1-block obstacles while snapping.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> useTimer = sgGeneral.add(new BoolSetting.Builder()
        .name("use-timer")
        .description("Boosts game timer while snapping to a hole.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> timerMultiplier = sgGeneral.add(new DoubleSetting.Builder()
        .name("timer-multiplier")
        .description("Timer speed multiplier while snapping.")
        .defaultValue(1.8)
        .min(1.0)
        .sliderRange(1.0, 5.0)
        .visible(useTimer::get)
        .build()
    );

    private final Setting<Boolean> disableInHole = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-in-hole")
        .description("Automatically disables once inside the target hole.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> disableNoHole = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-no-hole")
        .description("Automatically disables if no hole is found.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> renderTarget = sgRender.add(new BoolSetting.Builder()
        .name("render-target")
        .description("Highlights the target hole.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline color for the target hole.")
        .defaultValue(new SettingColor(0, 255, 160, 220))
        .visible(renderTarget::get)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color for the target hole.")
        .defaultValue(new SettingColor(0, 255, 160, 50))
        .visible(renderTarget::get)
        .build()
    );

    private BlockPos targetHole;
    private int rescanTicks;

    public HoleSnap() {
        super(Categories.Movement, "hole-snap", "Smoothly pulls you into the nearest safe hole.");
    }

    @Override
    public void onActivate() {
        rescanTicks = 0;
        targetHole = mc.player != null
            ? HoleUtils.findNearestHole(mc.player.blockPosition(), horizontalRange.get(), verticalRange.get(), onlyBedrock.get(), allowDoubles.get())
            : null;

        if (targetHole == null && disableNoHole.get()) {
            info("No safe hole found, disabling.");
            toggle();
            return;
        }

        if (useTimer.get()) {
            Modules.get().get(Timer.class).setOverride(timerMultiplier.get());
        }
    }

    @Override
    public void onDeactivate() {
        targetHole = null;
        Modules.get().get(Timer.class).setOverride(Timer.OFF);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;

        if (mc.player.isDeadOrDying() || mc.player.getHealth() <= 0) {
            toggle();
            return;
        }

        BlockPos playerPos = mc.player.blockPosition();
        if (disableInHole.get() && HoleUtils.isHole(playerPos, allowDoubles.get(), onlyBedrock.get())) {
            toggle();
            return;
        }

        if (targetHole == null || ++rescanTicks >= 10 || !HoleUtils.isHole(targetHole, allowDoubles.get(), onlyBedrock.get())) {
            rescanTicks = 0;
            targetHole = HoleUtils.findNearestHole(playerPos, horizontalRange.get(), verticalRange.get(), onlyBedrock.get(), allowDoubles.get());
            if (targetHole == null && disableNoHole.get()) {
                toggle();
            }
        }
    }

    @EventHandler
    private void onPlayerMove(PlayerMoveEvent event) {
        if (mc.player == null || targetHole == null) return;

        if (autoJump.get() && mc.player.horizontalCollision && mc.player.onGround()) {
            mc.player.jumpFromGround();
        }

        Vec3 center = Vec3.atBottomCenterOf(targetHole);
        double diffX = center.x - mc.player.getX();
        double diffZ = center.z - mc.player.getZ();
        double dist = Math.hypot(diffX, diffZ);

        if (dist < 0.08) {
            ((IVec3) event.movement).meteor$setXZ(0, 0);
            return;
        }

        double step = Math.min(speed.get(), dist);
        double vx = (diffX / dist) * step;
        double vz = (diffZ / dist) * step;
        ((IVec3) event.movement).meteor$setXZ(vx, vz);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!renderTarget.get() || targetHole == null) return;
        event.renderer.box(targetHole, sideColor.get(), lineColor.get(), ShapeMode.Both, 0);
    }
}
