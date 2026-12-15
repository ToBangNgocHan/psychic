/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' AutoFarm.
 */

package psychic.systems.modules.world;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.Rotations;
import psychic.utils.world.BlockUtils;

import java.util.Map;

public class AutoFarm extends Module {
    private static final Map<Block, Item> CROP_SEEDS = Map.of(
        Blocks.WHEAT, Items.WHEAT_SEEDS,
        Blocks.CARROTS, Items.CARROT,
        Blocks.POTATOES, Items.POTATO,
        Blocks.BEETROOTS, Items.BEETROOT_SEEDS,
        Blocks.NETHER_WART, Items.NETHER_WART
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder()
        .name("range")
        .description("Horizontal and vertical radius to harvest and replant crops.")
        .defaultValue(4)
        .min(1)
        .sliderRange(1, 6)
        .build()
    );

    private final Setting<Integer> actionsPerTick = sgGeneral.add(new IntSetting.Builder()
        .name("actions-per-tick")
        .description("Maximum harvest or replant actions performed per tick.")
        .defaultValue(2)
        .min(1)
        .sliderRange(1, 6)
        .build()
    );

    private final Setting<Boolean> harvest = sgGeneral.add(new BoolSetting.Builder()
        .name("harvest")
        .description("Automatically breaks fully grown crops.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> replant = sgGeneral.add(new BoolSetting.Builder()
        .name("replant")
        .description("Automatically replants seeds on empty farmland or soul sand.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates towards crops when harvesting or planting.")
        .defaultValue(true)
        .build()
    );

    public AutoFarm() {
        super(Categories.World, "farm", "Automatically harvests mature crops and replants seeds on farmland and soul sand.", "auto-farm");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        BlockPos center = mc.player.blockPosition();
        int r = range.get();
        int actions = 0;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (actions >= actionsPerTick.get()) return;

                    BlockPos pos = center.offset(dx, dy, dz);
                    if (mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > (r + 0.5) * (r + 0.5)) continue;

                    BlockState state = mc.level.getBlockState(pos);

                    if (harvest.get() && isMatureCrop(state)) {
                        if (rotate.get()) {
                            Rotations.rotate(Rotations.getYaw(pos), Rotations.getPitch(pos), () -> BlockUtils.breakBlock(pos, true));
                        } else {
                            BlockUtils.breakBlock(pos, true);
                        }
                        actions++;
                        continue;
                    }

                    if (replant.get() && state.isAir()) {
                        BlockState below = mc.level.getBlockState(pos.below());
                        FindItemResult seed = findSeedForSoil(below);
                        if (seed.found()) {
                            BlockPos soilPos = pos.below();
                            Runnable placeAction = () -> {
                                InvUtils.swap(seed.slot(), true);
                                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(soilPos).add(0, 0.5, 0), Direction.UP, soilPos, false);
                                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                                mc.player.swing(InteractionHand.MAIN_HAND);
                                InvUtils.swapBack();
                            };
                            if (rotate.get()) {
                                Rotations.rotate(Rotations.getYaw(soilPos), Rotations.getPitch(soilPos), placeAction);
                            } else {
                                placeAction.run();
                            }
                            actions++;
                        }
                    }
                }
            }
        }
    }

    private boolean isMatureCrop(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock crop) {
            return crop.isMaxAge(state);
        }
        if (block instanceof NetherWartBlock) {
            return state.getValue(NetherWartBlock.AGE) >= 3;
        }
        return false;
    }

    private FindItemResult findSeedForSoil(BlockState soil) {
        if (soil.is(Blocks.SOUL_SAND)) {
            return InvUtils.findInHotbar(Items.NETHER_WART);
        }
        if (soil.is(Blocks.FARMLAND)) {
            return InvUtils.findInHotbar(stack -> CROP_SEEDS.containsValue(stack.getItem()) && !stack.is(Items.NETHER_WART));
        }
        return new FindItemResult(-1, 0);
    }
}
