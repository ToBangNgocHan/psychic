/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's TickShift.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.world.Timer;
import psychic.utils.player.PlayerUtils;

public class TickShift extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> timerMultiplier = sgGeneral.add(new DoubleSetting.Builder()
        .name("timer")
        .description("Timer burst speed when discharging stored ticks.")
        .defaultValue(2.0)
        .min(1.1)
        .sliderRange(1.2, 6.0)
        .build()
    );

    private final Setting<Integer> maxTicks = sgGeneral.add(new IntSetting.Builder()
        .name("max-ticks")
        .description("Maximum number of idle ticks that can be charged.")
        .defaultValue(24)
        .range(5, 100)
        .sliderRange(10, 60)
        .build()
    );

    private final Setting<Integer> lagCooldownMs = sgGeneral.add(new IntSetting.Builder()
        .name("lag-cooldown-ms")
        .description("Milliseconds to pause TickShift after a server rubberband.")
        .defaultValue(1000)
        .range(0, 5000)
        .sliderRange(0, 3000)
        .build()
    );

    private final Setting<Boolean> allowSneaking = sgGeneral.add(new BoolSetting.Builder()
        .name("sneaking")
        .description("Allows bursting ticks while sneaking.")
        .defaultValue(false)
        .build()
    );

    private int chargedTicks;
    private long lastLagTime;
    private double prevX, prevY, prevZ;

    public TickShift() {
        super(Categories.Movement, "tick-shift", "Charges idle ticks while standing still and bursts speed when moving.");
    }

    @Override
    public void onActivate() {
        reset();
    }

    @Override
    public void onDeactivate() {
        reset();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;

        if (System.currentTimeMillis() - lastLagTime < lagCooldownMs.get()) {
            reset();
            return;
        }

        boolean stationary = prevX == mc.player.getX() && prevY == mc.player.getY() && prevZ == mc.player.getZ();
        prevX = mc.player.getX();
        prevY = mc.player.getY();
        prevZ = mc.player.getZ();

        if (stationary) {
            Modules.get().get(Timer.class).setOverride(Timer.OFF);
            if (chargedTicks < maxTicks.get()) chargedTicks++;
            return;
        }

        if (chargedTicks <= 0 || !PlayerUtils.isMoving() || (!allowSneaking.get() && mc.player.isShiftKeyDown())) {
            Modules.get().get(Timer.class).setOverride(Timer.OFF);
        }
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundPlayerPositionPacket) {
            lastLagTime = System.currentTimeMillis();
            reset();
        }
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (mc.player == null || event.isCancelled()) return;
        if (event.packet instanceof ServerboundMovePlayerPacket.Pos || event.packet instanceof ServerboundMovePlayerPacket.PosRot) {
            if (PlayerUtils.isMoving() && chargedTicks > 0 && (allowSneaking.get() || !mc.player.isShiftKeyDown())) {
                Modules.get().get(Timer.class).setOverride(timerMultiplier.get());
                chargedTicks--;
            }
        }
    }

    private void reset() {
        chargedTicks = 0;
        Timer t = Modules.get().get(Timer.class);
        if (t != null) t.setOverride(Timer.OFF);
    }

    @Override
    public String getInfoString() {
        return String.valueOf(chargedTicks);
    }
}
