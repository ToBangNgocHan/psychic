/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.movement;

import com.google.common.collect.Streams;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.misc.ListMode;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.RenderUtils;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class Scaffold extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgBypass = settings.createGroup("LiquidBounce Bypass");
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<List<Block>> blocks = sgGeneral.add(new BlockListSetting.Builder()
        .name("blocks")
        .description("Selected blocks.")
        .build()
    );

    private final Setting<ListMode> blocksFilter = sgGeneral.add(new EnumSetting.Builder<ListMode>()
        .name("blocks-filter")
        .description("How to use the block list setting")
        .defaultValue(ListMode.Blacklist)
        .build()
    );

    private final Setting<Boolean> fastTower = sgGeneral.add(new BoolSetting.Builder()
        .name("fast-tower")
        .description("Whether or not to scaffold upwards faster.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> towerSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("tower-speed")
        .description("The speed at which to tower.")
        .defaultValue(0.5)
        .min(0)
        .sliderMax(1)
        .visible(fastTower::get)
        .build()
    );

    private final Setting<Boolean> whileMoving = sgGeneral.add(new BoolSetting.Builder()
        .name("while-moving")
        .description("Allows you to tower while moving.")
        .defaultValue(false)
        .visible(fastTower::get)
        .build()
    );

    private final Setting<Boolean> onlyOnClick = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-click")
        .description("Only places blocks when holding right click.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> renderSwing = sgGeneral.add(new BoolSetting.Builder()
        .name("swing")
        .description("Renders your client-side swing.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> autoSwitch = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-switch")
        .description("Automatically swaps to a block before placing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates towards the blocks being placed.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> airPlace = sgGeneral.add(new BoolSetting.Builder()
        .name("air-place")
        .description("Allow air place. This also allows you to modify scaffold radius.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> aheadDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("ahead-distance")
        .description("How far ahead to place blocks.")
        .defaultValue(0)
        .min(0)
        .sliderMax(1)
        .visible(() -> !airPlace.get())
        .build()
    );

    private final Setting<Double> placeRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("closest-block-range")
        .description("How far can scaffold place blocks when you are in air.")
        .defaultValue(4)
        .min(0)
        .sliderMax(8)
        .visible(() -> !airPlace.get())
        .build()
    );

    private final Setting<Double> radius = sgGeneral.add(new DoubleSetting.Builder()
        .name("radius")
        .description("Scaffold radius.")
        .defaultValue(0)
        .min(0)
        .max(6)
        .visible(airPlace::get)
        .build()
    );

    private final Setting<Integer> blocksPerTick = sgGeneral.add(new IntSetting.Builder()
        .name("blocks-per-tick")
        .description("How many blocks to place in one tick.")
        .defaultValue(3)
        .min(1)
        .visible(airPlace::get)
        .build()
    );

    // LiquidBounce Bypass

    private final Setting<SameYMode> sameY = sgBypass.add(new EnumSetting.Builder<SameYMode>()
        .name("same-y")
        .description("Locks placement Y level while moving horizontally (AutoJump automatically sprint-jumps).")
        .defaultValue(SameYMode.Off)
        .build()
    );

    private final Setting<Boolean> telly = sgBypass.add(new BoolSetting.Builder()
        .name("telly")
        .description("LiquidBounce-style Telly bridging: jumps forward and only places/rotates after a few air ticks.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> tellyTicks = sgBypass.add(new IntSetting.Builder()
        .name("telly-ticks")
        .description("Air ticks to wait before rotating and placing in Telly mode.")
        .defaultValue(3)
        .range(1, 6)
        .sliderRange(1, 6)
        .visible(telly::get)
        .build()
    );

    private final Setting<Boolean> eagle = sgBypass.add(new BoolSetting.Builder()
        .name("eagle")
        .description("Automatically sneaks at block edges while bridging for legit anti-cheat bypass.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> eagleEdgeDistance = sgBypass.add(new DoubleSetting.Builder()
        .name("eagle-edge-distance")
        .description("Distance to edge before Eagle sneaks.")
        .defaultValue(0.25)
        .range(0.05, 0.5)
        .sliderRange(0.05, 0.45)
        .visible(eagle::get)
        .build()
    );

    private final Setting<SprintMode> sprintMode = sgBypass.add(new EnumSetting.Builder<SprintMode>()
        .name("sprint-mode")
        .description("Controls sprinting while scaffolding.")
        .defaultValue(SprintMode.Allow)
        .build()
    );

    // Render

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("render")
        .description("Whether to render blocks that have been placed.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the shapes are rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("The side color of the target block rendering.")
        .defaultValue(new SettingColor(197, 137, 232, 10))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("The line color of the target block rendering.")
        .defaultValue(new SettingColor(197, 137, 232))
        .visible(render::get)
        .build()
    );

    private final BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
    private Integer lockedY;
    private int airTicks;
    private boolean eagleSneaking;

    public Scaffold() {
        super(Categories.Movement, "scaffold", "Automatically places blocks under you.");
    }

    @Override
    public void onActivate() {
        lockedY = mc.player != null ? mc.player.blockPosition().getY() - 1 : null;
        airTicks = 0;
        eagleSneaking = false;
    }

    @Override
    public void onDeactivate() {
        lockedY = null;
        airTicks = 0;
        if (eagleSneaking) {
            mc.options.keyShift.setDown(false);
            eagleSneaking = false;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (onlyOnClick.get() && !mc.options.keyUse.isDown()) {
            releaseEagle();
            return;
        }

        // Sprint control
        if (sprintMode.get() == SprintMode.Deny || (sprintMode.get() == SprintMode.AirOnly && mc.player.onGround())) {
            mc.player.setSprinting(false);
        }

        // Track airborne ticks for Telly & SameY
        if (mc.player.onGround()) {
            airTicks = 0;
            if (!PlayerUtils.isMoving() || mc.options.keyJump.isDown() && !telly.get() && sameY.get() != SameYMode.AutoJump) {
                lockedY = mc.player.blockPosition().getY() - 1;
            } else if (lockedY == null || mc.player.blockPosition().getY() - 1 < lockedY) {
                lockedY = mc.player.blockPosition().getY() - 1;
            }
        } else {
            airTicks++;
        }

        // Telly / SameY AutoJump
        if ((telly.get() || sameY.get() == SameYMode.AutoJump) && PlayerUtils.isMoving() && mc.player.onGround() && !mc.options.keyShift.isDown()) {
            mc.player.jumpFromGround();
        }

        // Eagle edge sneak
        if (eagle.get() && !airPlace.get()) {
            boolean nearEdge = mc.player.onGround() && isNearBlockEdge(eagleEdgeDistance.get());
            if (nearEdge) {
                mc.options.keyShift.setDown(true);
                eagleSneaking = true;
            } else {
                releaseEagle();
            }
        } else {
            releaseEagle();
        }

        // Telly pauses placement/rotations during early jump takeoff ticks
        if (telly.get() && !mc.player.onGround() && airTicks < tellyTicks.get()) {
            return;
        }

        Vec3 vec = mc.player.position().add(mc.player.getDeltaMovement()).add(0, -0.75, 0);
        if (airPlace.get()) {
            bp.set(vec.x(), vec.y(), vec.z());
        } else {
            Vec3 pos = mc.player.position();
            if (aheadDistance.get() != 0 && !towering() && !mc.level.getBlockState(mc.player.blockPosition().below()).getCollisionShape(mc.level, mc.player.blockPosition()).isEmpty()) {
                Vec3 dir = Vec3.directionFromRotation(0, mc.player.getYRot()).multiply(aheadDistance.get(), 0, aheadDistance.get());
                if (mc.options.keyUp.isDown()) pos = pos.add(dir.x, 0, dir.z);
                if (mc.options.keyDown.isDown()) pos = pos.add(-dir.x, 0, -dir.z);
                if (mc.options.keyLeft.isDown()) pos = pos.add(dir.z, 0, -dir.x);
                if (mc.options.keyRight.isDown()) pos = pos.add(-dir.z, 0, dir.x);
            }
            bp.set(pos.x, vec.y, pos.z);
        }

        // Lock Y when SameY or Telly is enabled while moving horizontally
        if ((sameY.get() != SameYMode.Off || telly.get()) && lockedY != null && !towering() && !mc.options.keyShift.isDown()) {
            bp.setY(lockedY);
        } else {
            if (mc.options.keyShift.isDown() && !eagleSneaking && !mc.options.keyJump.isDown() && mc.player.getY() + vec.y > -1) {
                bp.setY(bp.getY() - 1);
            }
            if (bp.getY() >= mc.player.blockPosition().getY()) {
                bp.setY(mc.player.blockPosition().getY() - 1);
            }
        }
        BlockPos targetBlock = bp.immutable();

        if (!airPlace.get() && (BlockUtils.getPlaceSide(bp) == null)) {
            Vec3 pos = mc.player.position();
            pos = pos.add(0, -0.98f, 0);
            pos.add(mc.player.getDeltaMovement());

            List<BlockPos> blockPosArray = new ArrayList<>();
            for (int x = (int) (mc.player.getX() - placeRange.get()); x < mc.player.getX() + placeRange.get(); x++) {
                for (int z = (int) (mc.player.getZ() - placeRange.get()); z < mc.player.getZ() + placeRange.get(); z++) {
                    for (int y = (int) Math.max(mc.level.getMinY(), mc.player.getY() - placeRange.get()); y < Math.min(mc.level.getHeight(), mc.player.getY() + placeRange.get()); y++) {
                        bp.set(x, y, z);
                        if (BlockUtils.getPlaceSide(bp) == null) continue;
                        if (!BlockUtils.canPlace(bp)) continue;
                        if (mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(bp.relative(BlockUtils.getClosestPlaceSide(bp)))) > 36)
                            continue;
                        blockPosArray.add(new BlockPos(bp));
                    }
                }
            }
            if (blockPosArray.isEmpty()) return;

            blockPosArray.sort(Comparator.comparingDouble(blockPos -> blockPos.distSqr(targetBlock)));

            bp.set(blockPosArray.getFirst());
        }

        if (airPlace.get()) {
            List<BlockPos> blocks = new ArrayList<>();
            for (int x = (int) (bp.getX() - radius.get()); x <= bp.getX() + radius.get(); x++) {
                for (int z = (int) (bp.getZ() - radius.get()); z <= bp.getZ() + radius.get(); z++) {
                    BlockPos blockPos = BlockPos.containing(x, bp.getY(), z);
                    if (mc.player.position().distanceTo(Vec3.atCenterOf(blockPos)) <= radius.get() || (x == bp.getX() && z == bp.getZ())) {
                        blocks.add(blockPos);
                    }
                }
            }

            if (!blocks.isEmpty()) {
                blocks.sort(Comparator.comparingDouble(PlayerUtils::squaredDistanceTo));
                int counter = 0;
                for (BlockPos block : blocks) {
                    if (place(block)) {
                        counter++;
                    }

                    if (counter >= blocksPerTick.get()) {
                        break;
                    }
                }
            }
        } else {
            place(bp);
        }

        FindItemResult result = InvUtils.findInHotbar(itemStack -> validItem(itemStack, bp));
        if (fastTower.get() && mc.options.keyJump.isDown() && !mc.options.keyShift.isDown() && result.found() && (autoSwitch.get() || result.getHand() != null)) {
            Vec3 velocity = mc.player.getDeltaMovement();
            AABB playerBox = mc.player.getBoundingBox();
            if (Streams.stream(mc.level.getBlockCollisions(mc.player, playerBox.move(0, 1, 0))).toList().isEmpty()) {
                // If there is no block above the player: move the player up, so he can place another block
                if (whileMoving.get() || !PlayerUtils.isMoving()) {
                    velocity = new Vec3(velocity.x, towerSpeed.get(), velocity.z);
                }
                mc.player.setDeltaMovement(velocity);
            } else {
                // If there is a block above the player: move the player down, so he's on top of the placed block
                mc.player.setDeltaMovement(velocity.x, Math.ceil(mc.player.getY()) - mc.player.getY(), velocity.z);
                mc.player.setOnGround(true);
            }
        }
    }

    private void releaseEagle() {
        if (eagleSneaking) {
            mc.options.keyShift.setDown(false);
            eagleSneaking = false;
        }
    }

    private boolean isNearBlockEdge(double margin) {
        AABB box = mc.player.getBoundingBox().deflate(margin, 0, margin).move(0, -0.5, 0);
        return Streams.stream(mc.level.getBlockCollisions(mc.player, box)).findAny().isEmpty();
    }

    public boolean scaffolding() {
        return isActive() && !eagle.get() && (!onlyOnClick.get() || mc.options.keyUse.isDown());
    }

    public boolean towering() {
        FindItemResult result = InvUtils.findInHotbar(itemStack -> validItem(itemStack, bp));
        return scaffolding() && fastTower.get() && mc.options.keyJump.isDown() && !mc.options.keyShift.isDown() &&
            (whileMoving.get() || !PlayerUtils.isMoving()) && result.found() && (autoSwitch.get() || result.getHand() != null);
    }

    private boolean validItem(ItemStack itemStack, BlockPos pos) {
        if (!(itemStack.getItem() instanceof BlockItem)) return false;

        Block block = ((BlockItem) itemStack.getItem()).getBlock();

        if (!blocksFilter.get().allows(blocks.get().contains(block))) return false;

        if (!Block.isShapeFullBlock(block.defaultBlockState().getCollisionShape(mc.level, pos))) return false;
        return !(block instanceof FallingBlock) || !FallingBlock.isFree(mc.level.getBlockState(pos));
    }

    private boolean place(BlockPos bp) {
        FindItemResult item = InvUtils.findInHotbar(itemStack -> validItem(itemStack, bp));
        if (!item.found()) return false;

        if (item.getHand() == null && !autoSwitch.get()) return false;

        if (BlockUtils.place(bp, item, rotate.get(), 50, renderSwing.get(), true)) {
            if (eagleSneaking) releaseEagle();
            // Render block if was placed
            if (render.get())
                RenderUtils.renderTickingBlock(bp.immutable(), sideColor.get(), lineColor.get(), shapeMode.get(), 0, 8, true, false);
            return true;
        }
        return false;
    }

    @Override
    public String getInfoString() {
        if (mc.player == null) return null;
        int count = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (validItem(stack, bp)) count += stack.getCount();
        }
        return String.valueOf(count);
    }

    public enum SameYMode {
        Off,
        On,
        AutoJump
    }

    public enum SprintMode {
        Allow,
        Deny,
        AirOnly
    }
}
