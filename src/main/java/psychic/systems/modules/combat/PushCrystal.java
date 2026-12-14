/*
 * This file is part of the Psychic client.
 * Inspired by LeavesHack's PushCrystal (Piston Crystal) for Crystal PvP.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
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

public class PushCrystal extends Module {
    private static final Direction[] HORIZONTAL = {
        Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("target-range")
        .description("Maximum distance to search for an enemy player.")
        .defaultValue(6.0)
        .min(2.0)
        .sliderRange(2.0, 10.0)
        .build()
    );

    private final Setting<Double> placeRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("place-range")
        .description("Maximum reach distance for placing piston, crystal, and redstone.")
        .defaultValue(4.5)
        .min(2.0)
        .sliderRange(2.0, 6.0)
        .build()
    );

    private final Setting<Double> minDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-damage")
        .description("Minimum estimated crystal damage to the enemy.")
        .defaultValue(5.0)
        .min(0.0)
        .sliderRange(0.0, 20.0)
        .build()
    );

    private final Setting<Double> maxSelfDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-self-damage")
        .description("Maximum allowed self damage.")
        .defaultValue(10.0)
        .min(0.0)
        .sliderRange(0.0, 20.0)
        .build()
    );

    private final Setting<Boolean> antiSuicide = sgGeneral.add(new BoolSetting.Builder()
        .name("anti-suicide")
        .description("Prevents detonating crystals that would kill you.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> actionDelay = sgGeneral.add(new IntSetting.Builder()
        .name("action-delay")
        .description("Delay in ticks between each placement step.")
        .defaultValue(2)
        .min(0)
        .sliderRange(0, 8)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates toward blocks and aligns yaw for piston facing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseOnUse = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-on-use")
        .description("Pauses while eating or using an item.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("render")
        .description("Highlights planned piston, crystal, and redstone positions.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How setup positions are rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> crystalColor = sgRender.add(new ColorSetting.Builder()
        .name("crystal-color")
        .description("Color for the crystal placement spot.")
        .defaultValue(new SettingColor(255, 80, 150, 90))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> pistonColor = sgRender.add(new ColorSetting.Builder()
        .name("piston-color")
        .description("Color for the piston placement spot.")
        .defaultValue(new SettingColor(120, 145, 255, 90))
        .visible(render::get)
        .build()
    );

    private Setup activeSetup;
    private int delayTicks;

    public PushCrystal() {
        super(Categories.Combat, "push-crystal", "Uses a Piston and Redstone to push an End Crystal into an enemy's hole.");
    }

    @Override
    public void onActivate() {
        activeSetup = null;
        delayTicks = 0;
    }

    @Override
    public void onDeactivate() {
        activeSetup = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (pauseOnUse.get() && mc.player.isUsingItem()) return;

        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        Player target = TargetUtils.getPlayerTarget(targetRange.get(), SortPriority.LowestDistance);
        if (target == null) {
            activeSetup = null;
            return;
        }

        // First check if a crystal is already pushed into target's head/body and detonate it
        EndCrystal readyCrystal = findCrystalNear(target.blockPosition().above());
        if (readyCrystal != null) {
            if (isSafeToDetonate(readyCrystal.position())) {
                mc.gameMode.attack(mc.player, readyCrystal);
                mc.player.swing(InteractionHand.MAIN_HAND);
                delayTicks = actionDelay.get();
            }
            return;
        }

        activeSetup = findBestSetup(target);
        if (activeSetup == null) return;

        FindItemResult piston = InvUtils.findInHotbar(Items.PISTON, Items.STICKY_PISTON);
        FindItemResult crystal = InvUtils.findInHotbar(Items.END_CRYSTAL);
        FindItemResult redstone = InvUtils.findInHotbar(Items.REDSTONE_BLOCK, Items.REDSTONE_TORCH);
        if (!piston.found() || !crystal.found() || !redstone.found()) return;

        // Step 1: Place obsidian base under crystal if missing
        BlockState baseState = mc.level.getBlockState(activeSetup.crystalBase);
        if (!baseState.is(Blocks.OBSIDIAN) && !baseState.is(Blocks.BEDROCK)) {
            FindItemResult obsidian = InvUtils.findInHotbar(Items.OBSIDIAN);
            if (!obsidian.found()) return;
            if (BlockUtils.place(activeSetup.crystalBase, obsidian, rotate.get(), 60)) {
                delayTicks = actionDelay.get();
            }
            return;
        }

        // Step 2: Place piston facing toward crystalPos (player must look opposite to pushDir)
        BlockState pistonState = mc.level.getBlockState(activeSetup.pistonPos);
        if (!pistonState.is(Blocks.PISTON) && !pistonState.is(Blocks.STICKY_PISTON)) {
            float yaw = directionToYaw(activeSetup.pushDir.getOpposite());
            Rotations.rotate(yaw, 0, 70, () -> BlockUtils.place(activeSetup.pistonPos, piston, false, 0));
            delayTicks = actionDelay.get();
            return;
        }

        // Step 3: Place End Crystal on crystalBase
        EndCrystal placedCrystal = findCrystalNear(activeSetup.crystalPos);
        if (placedCrystal == null) {
            Runnable placeCrystal = () -> {
                InvUtils.swap(crystal.slot(), true);
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(activeSetup.crystalBase).add(0, 0.5, 0), Direction.UP, activeSetup.crystalBase, false);
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                mc.player.swing(InteractionHand.MAIN_HAND);
                InvUtils.swapBack();
            };
            if (rotate.get()) {
                Rotations.rotate(Rotations.getYaw(activeSetup.crystalBase), Rotations.getPitch(activeSetup.crystalBase), 65, placeCrystal);
            } else {
                placeCrystal.run();
            }
            delayTicks = actionDelay.get();
            return;
        }

        // Step 4: Place Redstone next to piston to push crystal into target
        if (mc.level.getBlockState(activeSetup.redstonePos).isAir()) {
            if (BlockUtils.place(activeSetup.redstonePos, redstone, rotate.get(), 65)) {
                delayTicks = actionDelay.get();
            }
        }
    }

    private Setup findBestSetup(Player target) {
        BlockPos targetHead = target.blockPosition().above();
        Setup best = null;
        double bestDmg = minDamage.get();

        for (Direction pushDir : HORIZONTAL) {
            BlockPos crystalPos = targetHead.relative(pushDir.getOpposite());
            BlockPos crystalBase = crystalPos.below();
            BlockPos pistonPos = crystalPos.relative(pushDir.getOpposite());

            if (!inRange(crystalBase) || !inRange(pistonPos)) continue;
            if (!mc.level.getBlockState(crystalPos).isAir()) continue;
            BlockState pState = mc.level.getBlockState(pistonPos);
            if (!pState.isAir() && !pState.is(Blocks.PISTON) && !pState.is(Blocks.STICKY_PISTON)) continue;

            // Find an open spot adjacent to pistonPos for redstone
            BlockPos redstonePos = findRedstoneSpot(pistonPos, crystalPos);
            if (redstonePos == null) continue;

            Vec3 pushedPos = Vec3.atBottomCenterOf(targetHead);
            double dmg = DamageUtils.crystalDamage(target, pushedPos);
            if (dmg < bestDmg) continue;
            if (!isSafeToDetonate(pushedPos)) continue;

            bestDmg = dmg;
            best = new Setup(crystalBase, crystalPos, pistonPos, redstonePos, pushDir);
        }

        return best;
    }

    private BlockPos findRedstoneSpot(BlockPos pistonPos, BlockPos crystalPos) {
        for (Direction dir : Direction.values()) {
            BlockPos cand = pistonPos.relative(dir);
            if (cand.equals(crystalPos)) continue;
            if (!inRange(cand)) continue;
            BlockState state = mc.level.getBlockState(cand);
            if (state.is(Blocks.REDSTONE_BLOCK) || state.is(Blocks.REDSTONE_TORCH)) return cand;
            if (state.isAir() && BlockUtils.canPlace(cand)) return cand;
        }
        return null;
    }

    private EndCrystal findCrystalNear(BlockPos pos) {
        AABB box = new AABB(pos).inflate(0.25);
        for (Entity e : mc.level.getEntities(null, box)) {
            if (e instanceof EndCrystal ec && ec.isAlive()) return ec;
        }
        return null;
    }

    private boolean isSafeToDetonate(Vec3 explosionPos) {
        double selfDmg = DamageUtils.crystalDamage(mc.player, explosionPos);
        if (selfDmg > maxSelfDamage.get()) return false;
        if (antiSuicide.get() && selfDmg >= mc.player.getHealth() + mc.player.getAbsorptionAmount() - 1.0) return false;
        return true;
    }

    private boolean inRange(BlockPos pos) {
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= placeRange.get() * placeRange.get();
    }

    private float directionToYaw(Direction dir) {
        return switch (dir) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> -90f;
            default -> mc.player.getYRot();
        };
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || activeSetup == null) return;
        event.renderer.box(activeSetup.crystalPos, crystalColor.get(), crystalColor.get(), shapeMode.get(), 0);
        event.renderer.box(activeSetup.pistonPos, pistonColor.get(), pistonColor.get(), shapeMode.get(), 0);
    }

    private record Setup(BlockPos crystalBase, BlockPos crystalPos, BlockPos pistonPos, BlockPos redstonePos, Direction pushDir) {
    }
}
