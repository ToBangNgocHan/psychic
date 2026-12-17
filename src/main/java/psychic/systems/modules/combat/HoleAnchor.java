/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's Anchor module.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class HoleAnchor extends Module {
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> scanHeight = sgGeneral.add(new IntSetting.Builder()
        .name("height")
        .description("How many blocks below you to scan for a safe hole.")
        .defaultValue(3)
        .range(1, 8)
        .sliderRange(1, 6)
        .build()
    );

    private final Setting<Boolean> doubles = sgGeneral.add(new BoolSetting.Builder()
        .name("doubles")
        .description("Also pulls you into 2x1 double holes.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> centerSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("center-speed")
        .description("Horizontal pull strength toward the hole center.")
        .defaultValue(0.22)
        .range(0.05, 0.6)
        .sliderRange(0.08, 0.4)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Boolean> descend = sgGeneral.add(new BoolSetting.Builder()
        .name("descend")
        .description("Applies gentle downward pull when directly over a hole.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> descendSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("descend-speed")
        .description("Downward velocity applied when descending into a hole.")
        .defaultValue(0.45)
        .range(0.1, 2.0)
        .sliderRange(0.15, 1.0)
        .decimalPlaces(2)
        .visible(descend::get)
        .build()
    );

    private final Setting<Boolean> pitchControl = sgGeneral.add(new BoolSetting.Builder()
        .name("pitch-control")
        .description("Only activates when looking down past the configured pitch.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> minPitch = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-pitch")
        .description("Minimum downward pitch (degrees) required to anchor.")
        .defaultValue(60.0)
        .range(-90.0, 90.0)
        .sliderRange(20.0, 85.0)
        .visible(pitchControl::get)
        .build()
    );

    private final Setting<Boolean> autoDisable = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-disable")
        .description("Automatically disables once you have landed inside the hole.")
        .defaultValue(false)
        .build()
    );

    public HoleAnchor() {
        super(Categories.Combat, "hole-anchor", "Stops horizontal drift and pulls you cleanly into safe obsidian/bedrock holes.", "h-anchor");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;
        if (mc.player.isFallFlying() || mc.player.isInWater() || mc.player.isInLava()) return;
        if (pitchControl.get() && mc.player.getXRot() < minPitch.get()) return;

        BlockPos playerPos = mc.player.blockPosition();

        // Already standing inside a hole
        if (isHole(playerPos)) {
            if (autoDisable.get()) toggle();
            return;
        }

        int maxDepth = scanHeight.get();
        BlockPos foundHole = null;
        for (int dy = 1; dy <= maxDepth; dy++) {
            BlockPos candidate = playerPos.below(dy);
            if (!mc.level.getBlockState(candidate).getCollisionShape(mc.level, candidate).isEmpty()) {
                break;
            }
            if (isHole(candidate)) {
                foundHole = candidate;
                break;
            }
        }

        if (foundHole == null) return;

        double targetX = foundHole.getX() + 0.5;
        double targetZ = foundHole.getZ() + 0.5;
        double dx = targetX - mc.player.getX();
        double dz = targetZ - mc.player.getZ();
        double dist = Math.hypot(dx, dz);

        Vec3 vel = mc.player.getDeltaMovement();
        double pull = centerSpeed.get();
        double vx = dist > 0.04 ? (dx / dist) * Math.min(dist, pull) : 0.0;
        double vz = dist > 0.04 ? (dz / dist) * Math.min(dist, pull) : 0.0;
        double vy = descend.get() && dist < 0.35 ? Math.min(vel.y, -descendSpeed.get()) : vel.y;

        mc.player.setDeltaMovement(vx, vy, vz);
    }

    private boolean isHole(BlockPos pos) {
        if (!isPassable(pos) || !isPassable(pos.above()) || !isBlastResistant(pos.below())) return false;

        int airSides = 0;
        Direction openDir = null;

        for (Direction dir : HORIZONTAL) {
            BlockPos side = pos.relative(dir);
            if (isBlastResistant(side)) continue;

            if (doubles.get() && isPassable(side) && isPassable(side.above()) && isBlastResistant(side.below())) {
                airSides++;
                openDir = dir;
            } else {
                return false;
            }
        }

        if (airSides == 0) return true;
        if (airSides == 1 && openDir != null) {
            BlockPos twin = pos.relative(openDir);
            for (Direction dir : HORIZONTAL) {
                if (dir == openDir.getOpposite()) continue;
                if (!isBlastResistant(twin.relative(dir))) return false;
            }
            return true;
        }

        return false;
    }

    private boolean isPassable(BlockPos pos) {
        return mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
    }

    private boolean isBlastResistant(BlockPos pos) {
        Block block = mc.level.getBlockState(pos).getBlock();
        return block == Blocks.OBSIDIAN
            || block == Blocks.BEDROCK
            || block == Blocks.CRYING_OBSIDIAN
            || block == Blocks.NETHERITE_BLOCK
            || block == Blocks.RESPAWN_ANCHOR
            || block == Blocks.ANCIENT_DEBRIS
            || block == Blocks.ENDER_CHEST;
    }
}
