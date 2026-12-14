/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's HoleManager.
 */

package psychic.utils.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import static psychic.Psychic.mc;

public class HoleUtils {
    private static final Direction[] HORIZONTAL = {
        Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private HoleUtils() {
    }

    public static boolean isBedrock(BlockPos pos) {
        return mc.level != null && mc.level.getBlockState(pos).is(Blocks.BEDROCK);
    }

    public static boolean isIndestructible(BlockPos pos) {
        if (mc.level == null) return false;
        Block block = mc.level.getBlockState(pos).getBlock();
        return block == Blocks.BEDROCK
            || block == Blocks.OBSIDIAN
            || block == Blocks.CRYING_OBSIDIAN
            || block == Blocks.RESPAWN_ANCHOR
            || block == Blocks.ENDER_CHEST
            || block == Blocks.REINFORCED_DEEPSLATE;
    }

    public static boolean isReplaceable(BlockPos pos) {
        if (mc.level == null) return false;
        BlockState state = mc.level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced();
    }

    public static boolean isSingleBedrockHole(BlockPos pos) {
        if (!isReplaceable(pos) || !isReplaceable(pos.above()) || !isReplaceable(pos.above(2))) return false;
        if (!isBedrock(pos.below())) return false;
        for (Direction dir : HORIZONTAL) {
            if (!isBedrock(pos.relative(dir))) return false;
        }
        return true;
    }

    public static boolean isSingleHole(BlockPos pos) {
        if (!isReplaceable(pos) || !isReplaceable(pos.above()) || !isReplaceable(pos.above(2))) return false;
        if (!isIndestructible(pos.below())) return false;
        for (Direction dir : HORIZONTAL) {
            if (!isIndestructible(pos.relative(dir))) return false;
        }
        return true;
    }

    public static boolean isDoubleHole(BlockPos pos) {
        if (!isReplaceable(pos) || !isReplaceable(pos.above()) || !isReplaceable(pos.above(2))) return false;
        if (!isIndestructible(pos.below())) return false;

        Direction openDir = null;
        for (Direction dir : HORIZONTAL) {
            BlockPos adj = pos.relative(dir);
            if (isIndestructible(adj)) continue;
            if (openDir != null) return false;
            if (!isReplaceable(adj) || !isReplaceable(adj.above()) || !isReplaceable(adj.above(2))) return false;
            openDir = dir;
        }
        if (openDir == null) return false;

        BlockPos pair = pos.relative(openDir);
        if (!isIndestructible(pair.below())) return false;
        for (Direction dir : HORIZONTAL) {
            if (dir == openDir.getOpposite()) continue;
            if (!isIndestructible(pair.relative(dir))) return false;
        }
        return true;
    }

    public static boolean isHole(BlockPos pos, boolean allowDoubles, boolean onlyBedrock) {
        if (onlyBedrock) return isSingleBedrockHole(pos);
        return isSingleHole(pos) || (allowDoubles && isDoubleHole(pos));
    }

    public static @Nullable BlockPos findNearestHole(BlockPos center, int horizontalRange, int verticalRange, boolean onlyBedrock, boolean allowDoubles) {
        if (mc.level == null || mc.player == null) return null;

        BlockPos nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int dx = -horizontalRange; dx <= horizontalRange; dx++) {
            for (int dz = -horizontalRange; dz <= horizontalRange; dz++) {
                for (int dy = -verticalRange; dy <= 2; dy++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!isHole(cursor, allowDoubles, onlyBedrock)) continue;

                    double cx = cursor.getX() + 0.5;
                    double cy = cursor.getY();
                    double cz = cursor.getZ() + 0.5;
                    double distSq = mc.player.distanceToSqr(cx, cy, cz);
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        nearest = cursor.immutable();
                    }
                }
            }
        }

        return nearest;
    }
}
