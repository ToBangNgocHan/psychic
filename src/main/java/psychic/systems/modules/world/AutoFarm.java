/*
 * This file is part of the Psychic client.
 * Inspired by RusherHack & meteor-rejects survival AutoFarm: supports standard crops,
 * Nether Wart, tall crops (Sugar Cane, Bamboo, Cactus), Melons/Pumpkins, Cocoa, Sweet Berries,
 * Bone Meal acceleration, auto-tilling near water, and 3D render highlights.
 */

package psychic.systems.modules.world;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.Rotations;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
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
    private final SettingGroup sgCrops = settings.createGroup("Crops");
    private final SettingGroup sgRender = settings.createGroup("Render");

    // General

    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder()
        .name("range")
        .description("Horizontal radius to farm crops.")
        .defaultValue(4)
        .min(1)
        .sliderRange(1, 6)
        .build()
    );

    private final Setting<Integer> actionsPerTick = sgGeneral.add(new IntSetting.Builder()
        .name("actions-per-tick")
        .description("Maximum harvest, replant, bonemeal, or till actions per tick.")
        .defaultValue(2)
        .min(1)
        .sliderRange(1, 6)
        .build()
    );

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay")
        .description("Ticks to wait between farm cycles.")
        .defaultValue(1)
        .range(0, 10)
        .sliderRange(0, 6)
        .build()
    );

    private final Setting<Boolean> harvest = sgGeneral.add(new BoolSetting.Builder()
        .name("harvest")
        .description("Automatically harvests mature crops.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> replant = sgGeneral.add(new BoolSetting.Builder()
        .name("replant")
        .description("Automatically replants seeds on farmland, soul sand, or jungle logs.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> bonemeal = sgGeneral.add(new BoolSetting.Builder()
        .name("bonemeal")
        .description("Applies Bone Meal from your hotbar to immature crops.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> autoTill = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-till")
        .description("Automatically tills nearby dirt or grass blocks hydrated by water using a hoe in hotbar.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates towards crops and soil when farming.")
        .defaultValue(true)
        .build()
    );

    // Crops

    private final Setting<Boolean> standardCrops = sgCrops.add(new BoolSetting.Builder()
        .name("standard-crops")
        .description("Farms Wheat, Carrots, Potatoes, Beetroots, and Nether Wart.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> tallCrops = sgCrops.add(new BoolSetting.Builder()
        .name("tall-crops")
        .description("Harvests Sugar Cane, Bamboo, and Cactus above the base block so they keep regrowing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> melonsAndPumpkins = sgCrops.add(new BoolSetting.Builder()
        .name("melons-and-pumpkins")
        .description("Harvests grown Melon and Pumpkin blocks while leaving stems intact.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> cocoa = sgCrops.add(new BoolSetting.Builder()
        .name("cocoa")
        .description("Harvests mature Cocoa pods on jungle logs and replants Cocoa Beans.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> sweetBerries = sgCrops.add(new BoolSetting.Builder()
        .name("sweet-berries")
        .description("Right-clicks fully grown Sweet Berry bushes without breaking the bush.")
        .defaultValue(true)
        .build()
    );

    // Render

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("render")
        .description("Highlights the active crop or soil block.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> renderColor = sgRender.add(new ColorSetting.Builder()
        .name("color")
        .description("Highlight color for the active farmed block.")
        .defaultValue(new SettingColor(90, 235, 130, 160))
        .visible(render::get)
        .build()
    );

    private final Color sideColor = new Color();
    private int delayLeft;
    private BlockPos lastTarget;
    private int lastTargetTimer;

    public AutoFarm() {
        super(Categories.World, "farm", "Comprehensive survival auto-farmer (crops, tall crops, melons, cocoa, berries, bonemeal, till).", "auto-farm");
    }

    @Override
    public void onActivate() {
        delayLeft = 0;
        lastTarget = null;
        lastTargetTimer = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        if (lastTargetTimer > 0) lastTargetTimer--;
        else lastTarget = null;

        if (delayLeft > 0) {
            delayLeft--;
            return;
        }

        BlockPos center = mc.player.blockPosition();
        int r = range.get();
        double maxDistSq = (r + 0.5) * (r + 0.5);
        int actions = 0;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (actions >= actionsPerTick.get()) {
                        delayLeft = delay.get();
                        return;
                    }

                    BlockPos pos = center.offset(dx, dy, dz);
                    if (mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > maxDistSq) continue;

                    BlockState state = mc.level.getBlockState(pos);

                    // 1. Sweet Berries (right-click harvest without breaking)
                    if (harvest.get() && sweetBerries.get() && state.getBlock() instanceof SweetBerryBushBlock
                        && state.getValue(SweetBerryBushBlock.AGE) >= 3) {
                        interactBlock(pos, Direction.UP, -1);
                        markTarget(pos);
                        actions++;
                        continue;
                    }

                    // 2. Harvest mature standard crops, cocoa, tall crops, or melons/pumpkins
                    if (harvest.get() && shouldHarvest(pos, state)) {
                        breakBlock(pos);
                        markTarget(pos);
                        actions++;
                        continue;
                    }

                    // 3. Bonemeal immature crops
                    if (bonemeal.get() && isImmatureBonemealable(state)) {
                        FindItemResult meal = InvUtils.findInHotbar(Items.BONE_MEAL);
                        if (meal.found()) {
                            interactBlock(pos, Direction.UP, meal.slot());
                            markTarget(pos);
                            actions++;
                            continue;
                        }
                    }

                    // 4. Replant seeds on farmland / soul sand / cocoa on jungle log
                    if (replant.get() && state.isAir()) {
                        BlockPos belowPos = pos.below();
                        BlockState below = mc.level.getBlockState(belowPos);
                        FindItemResult seed = findSeedForSoil(below);
                        if (seed.found()) {
                            interactBlock(belowPos, Direction.UP, seed.slot());
                            markTarget(pos);
                            actions++;
                            continue;
                        }

                        if (cocoa.get()) {
                            FindItemResult beans = InvUtils.findInHotbar(Items.COCOA_BEANS);
                            if (beans.found()) {
                                Direction logDir = findAdjacentJungleLog(pos);
                                if (logDir != null) {
                                    interactBlock(pos.relative(logDir), logDir.getOpposite(), beans.slot());
                                    markTarget(pos);
                                    actions++;
                                    continue;
                                }
                            }
                        }
                    }

                    // 5. Auto-till hydrated dirt/grass near water
                    if (autoTill.get() && isTillableSoil(state) && mc.level.getBlockState(pos.above()).isAir() && hasNearbyWater(pos)) {
                        FindItemResult hoe = InvUtils.findInHotbar(stack -> stack.is(ItemTags.HOES));
                        if (hoe.found()) {
                            interactBlock(pos, Direction.UP, hoe.slot());
                            markTarget(pos);
                            actions++;
                        }
                    }
                }
            }
        }

        if (actions > 0) delayLeft = delay.get();
    }

    private void breakBlock(BlockPos pos) {
        if (rotate.get()) {
            Rotations.rotate(Rotations.getYaw(pos), Rotations.getPitch(pos), () -> BlockUtils.breakBlock(pos, true));
        } else {
            BlockUtils.breakBlock(pos, true);
        }
    }

    private void interactBlock(BlockPos pos, Direction face, int hotbarSlot) {
        Runnable action = () -> {
            if (hotbarSlot != -1) InvUtils.swap(hotbarSlot, true);
            Vec3 hitPos = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            BlockHitResult hit = new BlockHitResult(hitPos, face, pos, false);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            mc.player.swing(InteractionHand.MAIN_HAND);
            if (hotbarSlot != -1) InvUtils.swapBack();
        };

        if (rotate.get()) {
            Rotations.rotate(Rotations.getYaw(pos), Rotations.getPitch(pos), action);
        } else {
            action.run();
        }
    }

    private boolean shouldHarvest(BlockPos pos, BlockState state) {
        Block block = state.getBlock();

        if (standardCrops.get()) {
            if (block instanceof CropBlock crop && crop.isMaxAge(state)) return true;
            if (block instanceof NetherWartBlock && state.getValue(NetherWartBlock.AGE) >= 3) return true;
        }

        if (cocoa.get() && block instanceof CocoaBlock && state.getValue(CocoaBlock.AGE) >= 2) {
            return true;
        }

        if (melonsAndPumpkins.get() && (block == Blocks.MELON || block == Blocks.PUMPKIN)) {
            return true;
        }

        if (tallCrops.get() && (block == Blocks.SUGAR_CANE || block == Blocks.CACTUS || block == Blocks.BAMBOO)) {
            // Only harvest if the block directly below is the same crop (keeps the base block planted!)
            return mc.level.getBlockState(pos.below()).is(block);
        }

        return false;
    }

    private boolean isImmatureBonemealable(BlockState state) {
        Block block = state.getBlock();
        if (standardCrops.get() && block instanceof CropBlock crop && !crop.isMaxAge(state)) return true;
        if (cocoa.get() && block instanceof CocoaBlock && state.getValue(CocoaBlock.AGE) < 2) return true;
        if (sweetBerries.get() && block instanceof SweetBerryBushBlock && state.getValue(SweetBerryBushBlock.AGE) < 3) return true;
        return false;
    }

    private boolean isTillableSoil(BlockState state) {
        return state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT_PATH);
    }

    private boolean hasNearbyWater(BlockPos pos) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    if (mc.level.getFluidState(pos.offset(dx, dy, dz)).is(FluidTags.WATER)) return true;
                }
            }
        }
        return false;
    }

    private Direction findAdjacentJungleLog(BlockPos airPos) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockState adj = mc.level.getBlockState(airPos.relative(dir));
            if (adj.is(Blocks.JUNGLE_LOG) || adj.is(Blocks.STRIPPED_JUNGLE_LOG) || adj.is(Blocks.JUNGLE_WOOD)) {
                return dir;
            }
        }
        return null;
    }

    private FindItemResult findSeedForSoil(BlockState soil) {
        if (!standardCrops.get()) return new FindItemResult(-1, 0);
        if (soil.is(Blocks.SOUL_SAND)) {
            return InvUtils.findInHotbar(Items.NETHER_WART);
        }
        if (soil.is(Blocks.FARMLAND)) {
            return InvUtils.findInHotbar(stack -> CROP_SEEDS.containsValue(stack.getItem()) && !stack.is(Items.NETHER_WART));
        }
        return new FindItemResult(-1, 0);
    }

    private void markTarget(BlockPos pos) {
        lastTarget = pos.immutable();
        lastTargetTimer = 8;
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!render.get() || lastTarget == null) return;
        Color line = renderColor.get();
        sideColor.set(line.r, line.g, line.b, Math.max(20, line.a / 3));
        event.renderer.box(lastTarget, sideColor, line, ShapeMode.Both, 0);
    }
}
