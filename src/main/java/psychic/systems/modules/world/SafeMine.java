/*
 * This file is part of the Psychic client.
 * Inspired by MeteorPlus' SafeMine.
 */

package psychic.systems.modules.world;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import psychic.events.entity.player.StartBreakingBlockEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class SafeMine extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> preventDiggingDown = sgGeneral.add(new BoolSetting.Builder()
        .name("prevent-dig-down")
        .description("Prevents breaking the block directly beneath your feet.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> preventLavaExpose = sgGeneral.add(new BoolSetting.Builder()
        .name("prevent-lava-expose")
        .description("Prevents breaking blocks directly adjacent to lava.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> allowWhileSneaking = sgGeneral.add(new BoolSetting.Builder()
        .name("allow-while-sneaking")
        .description("Bypass SafeMine protection while holding Sneak.")
        .defaultValue(true)
        .build()
    );

    public SafeMine() {
        super(Categories.World, "safe-mine", "Prevents accidentally mining blocks beneath your feet or exposing lava.");
    }

    @EventHandler
    private void onStartBreaking(StartBreakingBlockEvent event) {
        if (mc.player == null || mc.level == null) return;
        if (allowWhileSneaking.get() && mc.player.isShiftKeyDown()) return;

        BlockPos target = event.blockPos;
        BlockPos underFeet = mc.player.blockPosition().below();

        if (preventDiggingDown.get() && target.equals(underFeet)) {
            event.cancel();
            return;
        }

        if (preventLavaExpose.get()) {
            for (Direction dir : Direction.values()) {
                BlockState neighbor = mc.level.getBlockState(target.relative(dir));
                if (neighbor.is(Blocks.LAVA) || !neighbor.getFluidState().isEmpty() && neighbor.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
                    event.cancel();
                    return;
                }
            }
        }
    }
}
