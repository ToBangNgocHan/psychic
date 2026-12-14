/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's TargetStrafe.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import psychic.events.entity.player.PlayerMoveEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.mixininterface.IVec3;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.entity.SortPriority;
import psychic.utils.entity.TargetUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.color.SettingColor;

public class TargetStrafe extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Double> radius = sgGeneral.add(new DoubleSetting.Builder()
        .name("radius")
        .description("Orbit distance around the target.")
        .defaultValue(2.0)
        .min(0.5)
        .sliderRange(0.5, 5.0)
        .build()
    );

    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Horizontal strafe speed.")
        .defaultValue(0.28)
        .min(0.05)
        .sliderRange(0.1, 0.8)
        .build()
    );

    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("target-range")
        .description("Maximum range to find a target when KillAura has none.")
        .defaultValue(6.0)
        .min(1.0)
        .sliderRange(1.0, 10.0)
        .build()
    );

    private final Setting<Boolean> onlyKillAura = sgGeneral.add(new BoolSetting.Builder()
        .name("only-killaura")
        .description("Only strafe around KillAura's active target.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> autoJump = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-jump")
        .description("Automatically jumps while strafing around the target.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> onlyOnSpace = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-jump")
        .description("Only strafe while holding the jump key.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> avoidHazards = sgGeneral.add(new BoolSetting.Builder()
        .name("avoid-hazards")
        .description("Reverses direction when approaching walls, lava, fire, or void.")
        .defaultValue(true)
        .build()
    );

    // Render

    private final Setting<Boolean> renderCircle = sgRender.add(new BoolSetting.Builder()
        .name("render-circle")
        .description("Renders the strafe orbit circle around the target.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> circleColor = sgRender.add(new ColorSetting.Builder()
        .name("circle-color")
        .description("Color of the strafe orbit ring.")
        .defaultValue(new SettingColor(140, 100, 255, 200))
        .visible(renderCircle::get)
        .build()
    );

    private int direction = 1;
    private int switchCooldown = 0;
    private Entity currentTarget;

    public TargetStrafe() {
        super(Categories.Combat, "target-strafe", "Automatically orbits around your combat target.");
    }

    @Override
    public void onActivate() {
        direction = 1;
        switchCooldown = 0;
        currentTarget = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;
        if (switchCooldown > 0) switchCooldown--;

        if (mc.options.keyLeft.isDown() && switchCooldown == 0) {
            direction = 1;
            switchCooldown = 6;
        } else if (mc.options.keyRight.isDown() && switchCooldown == 0) {
            direction = -1;
            switchCooldown = 6;
        }

        currentTarget = resolveTarget();
        if (currentTarget != null && canStrafe() && autoJump.get() && mc.player.onGround()) {
            mc.player.jumpFromGround();
        }
    }

    @EventHandler
    private void onPlayerMove(PlayerMoveEvent event) {
        if (mc.player == null || mc.level == null || currentTarget == null || !canStrafe()) return;

        double dx = mc.player.getX() - currentTarget.getX();
        double dz = mc.player.getZ() - currentTarget.getZ();
        double dist = Math.hypot(dx, dz);

        double yawToTarget = Math.atan2(currentTarget.getZ() - mc.player.getZ(), currentTarget.getX() - mc.player.getX()) - Math.PI / 2.0;

        // Combine radial correction and tangential orbit
        double forward = 0;
        if (dist > radius.get() + 0.15) forward = 1.0;
        else if (dist < radius.get() - 0.15) forward = -1.0;

        double strafe = direction;
        double moveAngle = yawToTarget + Math.atan2(-strafe, forward);
        double moveSpeed = speed.get();

        double vx = -Math.sin(moveAngle) * moveSpeed;
        double vz = Math.cos(moveAngle) * moveSpeed;

        if (avoidHazards.get() && switchCooldown == 0 && isHazardAhead(mc.player.getX() + vx * 2.0, mc.player.getZ() + vz * 2.0)) {
            direction = -direction;
            switchCooldown = 10;
            moveAngle = yawToTarget + Math.atan2(-direction, forward);
            vx = -Math.sin(moveAngle) * moveSpeed;
            vz = Math.cos(moveAngle) * moveSpeed;
        }

        ((IVec3) event.movement).meteor$setXZ(vx, vz);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!renderCircle.get() || currentTarget == null || !currentTarget.isAlive()) return;

        double cx = currentTarget.xo + (currentTarget.getX() - currentTarget.xo) * event.tickDelta;
        double cy = currentTarget.yo + (currentTarget.getY() - currentTarget.yo) * event.tickDelta + 0.05;
        double cz = currentTarget.zo + (currentTarget.getZ() - currentTarget.zo) * event.tickDelta;
        double r = radius.get();
        int segments = 48;

        int prev = -1;
        int first = -1;
        for (int i = 0; i < segments; i++) {
            double angle = (2.0 * Math.PI * i) / segments;
            double x = cx + Math.cos(angle) * r;
            double z = cz + Math.sin(angle) * r;
            event.renderer.lines.ensureLineCapacity();
            int idx = event.renderer.lines.vec3(x, cy, z).color(circleColor.get()).next();
            if (first == -1) first = idx;
            if (prev != -1) event.renderer.lines.line(prev, idx);
            prev = idx;
        }
        if (prev != -1 && first != -1) {
            event.renderer.lines.line(prev, first);
        }
    }

    private Entity resolveTarget() {
        KillAura ka = Modules.get().get(KillAura.class);
        if (ka != null && ka.isActive() && ka.getTarget() != null) {
            return ka.getTarget();
        }
        if (onlyKillAura.get()) return null;
        Player nearest = TargetUtils.getPlayerTarget(targetRange.get(), SortPriority.LowestDistance);
        return nearest;
    }

    private boolean canStrafe() {
        if (onlyOnSpace.get() && !mc.options.keyJump.isDown()) return false;
        if (mc.player.isShiftKeyDown() || mc.player.isInLava() || mc.player.isInWater() || mc.player.getAbilities().flying) return false;
        return PlayerUtils.isMoving() || autoJump.get();
    }

    private boolean isHazardAhead(double x, double z) {
        if (mc.player.horizontalCollision) return true;
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int startY = (int) Math.floor(mc.player.getY());

        boolean foundGround = false;
        for (int y = startY + 1; y >= startY - 4; y--) {
            BlockPos pos = new BlockPos(bx, y, bz);
            var state = mc.level.getBlockState(pos);
            if (state.is(Blocks.LAVA) || state.is(Blocks.FIRE)) return true;
            if (!state.isAir()) {
                foundGround = true;
                break;
            }
        }
        return !foundGround;
    }

    @Override
    public String getInfoString() {
        return currentTarget != null ? currentTarget.getName().getString() : null;
    }
}
