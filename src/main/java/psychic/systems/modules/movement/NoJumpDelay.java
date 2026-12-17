/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's NoJumpDelayModule & RusherHack's NoJumpDelay.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import psychic.events.world.TickEvent;
import psychic.mixin.LivingEntityAccessor;
import psychic.settings.IntSetting;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class NoJumpDelay extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> delayTicks = sgGeneral.add(new IntSetting.Builder()
        .name("delay-ticks")
        .description("Maximum jump cooldown in ticks (0 = instant re-jump, 1-3 = closet feel).")
        .defaultValue(0)
        .range(0, 8)
        .sliderRange(0, 5)
        .build()
    );

    public NoJumpDelay() {
        super(Categories.Movement, "no-jump-delay", "Removes or reduces the vanilla cooldown between consecutive jumps.", "jump-delay");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;
        LivingEntityAccessor accessor = (LivingEntityAccessor) mc.player;
        int cap = delayTicks.get();
        if (accessor.meteor$getJumpCooldown() > cap) {
            accessor.meteor$setJumpCooldown(cap);
        }
    }
}
