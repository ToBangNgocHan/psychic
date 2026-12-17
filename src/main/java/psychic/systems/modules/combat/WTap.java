/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's WTapRecodeModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.misc.TickJitter;

import java.util.concurrent.ThreadLocalRandom;

public class WTap extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("How sprint-reset is performed after landing a melee hit.")
        .defaultValue(Mode.Legit)
        .build()
    );

    private final Setting<Boolean> onlyPlayers = sgGeneral.add(new BoolSetting.Builder()
        .name("only-players")
        .description("Only triggers W-Tap against players.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> chance = sgGeneral.add(new IntSetting.Builder()
        .name("chance")
        .description("Probability (%) to perform a sprint-reset on hit.")
        .defaultValue(90)
        .range(10, 100)
        .sliderRange(20, 100)
        .build()
    );

    private final Setting<Integer> releaseTicks = sgGeneral.add(new IntSetting.Builder()
        .name("release-ticks")
        .description("Ticks to pause sprint/forward movement in Legit mode.")
        .defaultValue(2)
        .range(1, 6)
        .sliderRange(1, 4)
        .visible(() -> mode.get() == Mode.Legit)
        .build()
    );

    private final Setting<Boolean> requireFullCharge = sgGeneral.add(new BoolSetting.Builder()
        .name("require-charge")
        .description("Only triggers when attack cooldown is at least 85% charged.")
        .defaultValue(true)
        .build()
    );

    private int pauseTicks;
    private boolean holdingForwardBefore;

    public WTap() {
        super(Categories.Combat, "w-tap", "Resets sprint on melee hits to deal consistent maximum knockback.", "wtap", "sprint-reset");
    }

    @Override
    public void onDeactivate() {
        releaseOverride();
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (mc.player == null || mc.getConnection() == null) return;
        if (!(event.entity instanceof LivingEntity living) || !living.isAlive()) return;
        if (onlyPlayers.get() && !(living instanceof Player)) return;
        if (!mc.player.isSprinting()) return;
        if (requireFullCharge.get() && mc.player.getAttackStrengthScale(0.5f) < 0.85f) return;
        if (chance.get() < 100 && ThreadLocalRandom.current().nextInt(100) >= chance.get()) return;

        switch (mode.get()) {
            case Packet -> {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
                mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
            }
            case Legit -> {
                holdingForwardBefore = mc.options.keyUp.isDown();
                mc.player.setSprinting(false);
                if (holdingForwardBefore) mc.options.keyUp.setDown(false);
                pauseTicks = TickJitter.apply(releaseTicks.get());
            }
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) {
            pauseTicks = 0;
            holdingForwardBefore = false;
            return;
        }

        if (pauseTicks > 0) {
            if (--pauseTicks == 0) {
                releaseOverride();
            } else {
                mc.player.setSprinting(false);
            }
        }
    }

    private void releaseOverride() {
        if (pauseTicks > 0 && holdingForwardBefore) {
            mc.options.keyUp.setDown(true);
            if (mc.player != null) mc.player.setSprinting(true);
        }
        pauseTicks = 0;
        holdingForwardBefore = false;
    }

    public enum Mode {
        Legit,
        Packet
    }
}
