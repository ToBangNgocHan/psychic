/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's AntiWeb.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import psychic.events.world.CollisionShapeEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.world.Timer;
import psychic.utils.player.PlayerUtils;

public class AntiWeb extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("How to handle cobwebs.")
        .defaultValue(Mode.Solid)
        .build()
    );

    private final Setting<Double> timerSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("timer-speed")
        .description("Timer multiplier when stuck in a cobweb.")
        .defaultValue(8.0)
        .min(1.0)
        .sliderRange(1.0, 20.0)
        .visible(() -> mode.get() == Mode.Timer)
        .build()
    );

    private final Setting<Double> flySpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("fly-speed")
        .description("Movement speed inside cobwebs in Fly mode.")
        .defaultValue(0.35)
        .min(0.05)
        .sliderRange(0.1, 1.5)
        .visible(() -> mode.get() == Mode.Fly)
        .build()
    );

    private boolean timerActive;

    public AntiWeb() {
        super(Categories.Movement, "anti-web", "Prevents cobwebs from slowing you down.");
    }

    @Override
    public void onDeactivate() {
        if (timerActive) {
            Modules.get().get(Timer.class).setOverride(Timer.OFF);
            timerActive = false;
        }
    }

    @EventHandler
    private void onCollisionShape(CollisionShapeEvent event) {
        if (mode.get() == Mode.Solid && event.state.is(Blocks.COBWEB)) {
            if (mc.player != null && !mc.player.isShiftKeyDown()) {
                event.shape = Shapes.block();
            }
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;

        boolean inWeb = isInWeb();
        if (mode.get() == Mode.Timer) {
            if (inWeb && !mc.player.onGround()) {
                Modules.get().get(Timer.class).setOverride(timerSpeed.get());
                timerActive = true;
            } else if (timerActive) {
                Modules.get().get(Timer.class).setOverride(Timer.OFF);
                timerActive = false;
            }
        } else if (mode.get() == Mode.Fly && inWeb) {
            Vec3 vel = PlayerUtils.getHorizontalVelocity(flySpeed.get() * 20.0);
            double vy = 0;
            if (mc.options.keyJump.isDown()) vy += flySpeed.get();
            if (mc.options.keyShift.isDown()) vy -= flySpeed.get();
            mc.player.setDeltaMovement(vel.x, vy, vel.z);
        }
    }

    private boolean isInWeb() {
        return mc.level.getBlockState(mc.player.blockPosition()).is(Blocks.COBWEB)
            || mc.level.getBlockState(mc.player.blockPosition().above()).is(Blocks.COBWEB);
    }

    public enum Mode {
        Solid,
        Timer,
        Fly
    }
}
