/*
 * This file is part of the Psychic client.
 * Inspired by LeavesHack's AutoMine for Crystal PvP.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.entity.DamageUtils;
import psychic.utils.entity.SortPriority;
import psychic.utils.entity.TargetUtils;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.Rotations;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.BlockUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class AutoMine extends Module {
    private static final Direction[] HORIZONTAL = {
        Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("target-range")
        .description("Maximum distance to search for an enemy player.")
        .defaultValue(6.5)
        .min(2.0)
        .sliderRange(2.0, 10.0)
        .build()
    );

    private final Setting<Double> mineRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("mine-range")
        .description("Maximum reach distance to packet-mine enemy blocks.")
        .defaultValue(5.0)
        .min(2.0)
        .sliderRange(2.0, 6.0)
        .build()
    );

    private final Setting<Boolean> mineBurrow = sgGeneral.add(new BoolSetting.Builder()
        .name("burrow")
        .description("Prioritizes mining the block inside the enemy's feet (burrow).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> mineSurround = sgGeneral.add(new BoolSetting.Builder()
        .name("surround")
        .description("Mines enemy surround blocks ranked by resulting crystal damage.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> mineHead = sgGeneral.add(new BoolSetting.Builder()
        .name("head-trap")
        .description("Mines the block directly above the enemy's head when surround is unavailable.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> silentSwitch = sgGeneral.add(new BoolSetting.Builder()
        .name("silent-switch")
        .description("Silently swaps to the fastest pickaxe when the block is ready to break.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates toward the block when starting and finishing the packet mine.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> instantRemine = sgGeneral.add(new BoolSetting.Builder()
        .name("instant-remine")
        .description("Immediately re-mines the same position if the enemy replaces the block.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("render")
        .description("Renders animated break progress on the active AutoMine target.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the target block is rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color while mining.")
        .defaultValue(new SettingColor(255, 85, 85, 55))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline color while mining.")
        .defaultValue(new SettingColor(255, 85, 85, 235))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> readyColor = sgRender.add(new ColorSetting.Builder()
        .name("ready-color")
        .description("Outline color when block is ready to finish breaking.")
        .defaultValue(new SettingColor(75, 235, 130, 240))
        .visible(render::get)
        .build()
    );

    private BlockPos currentPos;
    private Direction currentDir = Direction.UP;
    private double progress;
    private boolean started;
    private Player currentTarget;

    public AutoMine() {
        super(Categories.Combat, "auto-mine", "Automatically packet-mines enemy burrow and surround blocks ranked by crystal damage.");
    }

    @Override
    public void onActivate() {
        reset();
    }

    @Override
    public void onDeactivate() {
        reset();
    }

    private void reset() {
        currentPos = null;
        progress = 0;
        started = false;
        currentTarget = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;

        currentTarget = TargetUtils.getPlayerTarget(targetRange.get(), SortPriority.LowestDistance);
        if (currentTarget == null) {
            if (currentPos != null && !isValidMineBlock(currentPos)) reset();
            return;
        }

        // Validate active mine target
        if (currentPos != null) {
            if (!inRange(currentPos)) {
                reset();
            } else if (mc.level.getBlockState(currentPos).isAir()) {
                if (!instantRemine.get()) {
                    reset();
                } else {
                    // Wait briefly or switch if enemy moved away
                    if (currentTarget.blockPosition().distManhattan(currentPos) > 2) reset();
                    return;
                }
            }
        }

        // Pick new target block if needed
        if (currentPos == null) {
            BlockPos next = findBestBlock(currentTarget);
            if (next == null) return;
            currentPos = next.immutable();
            currentDir = Direction.UP;
            progress = 0;
            started = false;
        }

        BlockState state = mc.level.getBlockState(currentPos);
        if (state.isAir()) return;

        FindItemResult tool = InvUtils.findFastestTool(state);
        int toolSlot = tool.found() ? tool.slot() : mc.player.getInventory().getSelectedSlot();

        if (!started) {
            Runnable startAction = () -> mc.getConnection().send(
                new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, currentPos, currentDir)
            );
            if (rotate.get()) {
                Rotations.rotate(Rotations.getYaw(currentPos), Rotations.getPitch(currentPos), 50, startAction);
            } else {
                startAction.run();
            }
            started = true;
        }

        progress += BlockUtils.getBreakDelta(toolSlot, state);

        if (progress >= 1.0) {
            Runnable finishAction = () -> {
                boolean swapped = false;
                if (silentSwitch.get() && tool.isHotbar() && tool.slot() != mc.player.getInventory().getSelectedSlot()) {
                    InvUtils.swap(tool.slot(), true);
                    swapped = true;
                }
                mc.getConnection().send(
                    new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, currentPos, currentDir)
                );
                if (swapped) InvUtils.swapBack();
            };

            if (rotate.get()) {
                Rotations.rotate(Rotations.getYaw(currentPos), Rotations.getPitch(currentPos), 60, finishAction);
            } else {
                finishAction.run();
            }

            if (!instantRemine.get()) {
                reset();
            } else {
                progress = 0;
                started = false;
            }
        }
    }

    private BlockPos findBestBlock(Player enemy) {
        BlockPos enemyFeet = enemy.blockPosition();

        // 1. Burrow block takes top priority
        if (mineBurrow.get() && isValidMineBlock(enemyFeet) && inRange(enemyFeet)) {
            return enemyFeet;
        }

        // 2. Surround blocks ranked by crystal damage if broken
        if (mineSurround.get()) {
            List<BlockPos> candidates = new ArrayList<>();
            for (Direction dir : HORIZONTAL) {
                BlockPos pos = enemyFeet.relative(dir);
                if (isValidMineBlock(pos) && inRange(pos)) {
                    candidates.add(pos);
                }
            }

            if (!candidates.isEmpty()) {
                candidates.sort(Comparator.comparingDouble((BlockPos p) -> scoreSurroundBlock(enemy, p)).reversed());
                return candidates.getFirst();
            }
        }

        // 3. Head-trap block fallback
        if (mineHead.get()) {
            BlockPos headAbove = enemyFeet.above(2);
            if (isValidMineBlock(headAbove) && inRange(headAbove)) {
                return headAbove;
            }
        }

        return null;
    }

    private double scoreSurroundBlock(Player enemy, BlockPos surroundPos) {
        double score = 0;
        BlockState below = mc.level.getBlockState(surroundPos.below());
        if (below.is(Blocks.OBSIDIAN) || below.is(Blocks.BEDROCK)) {
            score += 6.0;
        }
        Vec3 crystalCenter = new Vec3(surroundPos.getX() + 0.5, surroundPos.getY(), surroundPos.getZ() + 0.5);
        score += DamageUtils.crystalDamage(enemy, crystalCenter, false, surroundPos.below());
        // Prefer closer blocks slightly on tie
        score -= mc.player.getEyePosition().distanceTo(Vec3.atCenterOf(surroundPos)) * 0.25;
        return score;
    }

    private boolean isValidMineBlock(BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(mc.level, pos) < 0) return false;
        return !state.is(Blocks.BEDROCK) && !state.is(Blocks.WATER) && !state.is(Blocks.LAVA);
    }

    private boolean inRange(BlockPos pos) {
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= mineRange.get() * mineRange.get();
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || currentPos == null) return;

        double p = Math.min(1.0, Math.max(0.05, progress));
        double half = 0.5 * p;
        double cx = currentPos.getX() + 0.5;
        double cy = currentPos.getY() + 0.5;
        double cz = currentPos.getZ() + 0.5;
        AABB box = new AABB(cx - half, cy - half, cz - half, cx + half, cy + half, cz + half);

        event.renderer.box(box, sideColor.get(), p >= 0.95 ? readyColor.get() : lineColor.get(), shapeMode.get(), 0);
    }

    @Override
    public String getInfoString() {
        return currentTarget != null ? currentTarget.getName().getString() : null;
    }
}
