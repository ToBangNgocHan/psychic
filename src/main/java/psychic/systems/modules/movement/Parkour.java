/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's Parkour module.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.phys.AABB;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.PlayerUtils;

public class Parkour extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> onlySprinting = sgGeneral.add(new BoolSetting.Builder()
        .name("only-sprinting")
        .description("Only auto-jumps when you are sprinting.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> edgeDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("edge-distance")
        .description("How close to the block ledge before triggering a jump.")
        .defaultValue(0.08)
        .range(0.01, 0.35)
        .sliderRange(0.02, 0.2)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Double> dropDepth = sgGeneral.add(new DoubleSetting.Builder()
        .name("drop-depth")
        .description("Minimum empty drop below the ledge (0.6 ignores half slabs).")
        .defaultValue(0.6)
        .range(0.1, 2.0)
        .sliderRange(0.2, 1.2)
        .decimalPlaces(2)
        .build()
    );

    public Parkour() {
        super(Categories.Movement, "parkour", "Automatically jumps right as you reach the edge of a block.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;
        if (!mc.player.onGround() || mc.player.isShiftKeyDown() || mc.options.keyJump.isDown()) return;
        if (!PlayerUtils.isMoving()) return;
        if (onlySprinting.get() && !mc.player.isSprinting()) return;

        double edge = edgeDistance.get();
        double drop = dropDepth.get();
        AABB probe = mc.player.getBoundingBox()
            .move(mc.player.getDeltaMovement().x, -drop, mc.player.getDeltaMovement().z)
            .inflate(-edge, 0.0, -edge);

        if (mc.level.noCollision(mc.player, probe)) {
            mc.player.jumpFromGround();
        }
    }
}
