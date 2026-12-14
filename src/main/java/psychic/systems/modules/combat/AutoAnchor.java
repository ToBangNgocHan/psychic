/*
 * This file is part of the Psychic client.
 * Inspired by LeavesHack's AutoAnchor for fast Overworld/End Crystal PvP.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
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

public class AutoAnchor extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("target-range")
        .description("Maximum distance to search for enemy players.")
        .defaultValue(8.0)
        .min(2.0)
        .sliderRange(2.0, 12.0)
        .build()
    );

    private final Setting<Double> placeRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("place-range")
        .description("Maximum distance to place and detonate anchors.")
        .defaultValue(4.5)
        .min(2.0)
        .sliderRange(2.0, 6.0)
        .build()
    );

    private final Setting<Double> minDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-damage")
        .description("Minimum anchor explosion damage to target.")
        .defaultValue(6.0)
        .min(0.0)
        .sliderRange(0.0, 20.0)
        .build()
    );

    private final Setting<Double> maxSelfDamage = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-self-damage")
        .description("Maximum allowed self damage from an anchor explosion.")
        .defaultValue(8.0)
        .min(0.0)
        .sliderRange(0.0, 20.0)
        .build()
    );

    private final Setting<Boolean> antiSuicide = sgGeneral.add(new BoolSetting.Builder()
        .name("anti-suicide")
        .description("Prevents detonating an anchor that would kill you.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay")
        .description("Tick delay between anchor actions (place, charge, detonate).")
        .defaultValue(1)
        .min(0)
        .sliderRange(0, 6)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates toward the anchor when placing, charging, and detonating.")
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
        .description("Renders the active anchor placement position.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the anchor box is rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color for active anchor position.")
        .defaultValue(new SettingColor(255, 165, 45, 70))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline color for active anchor position.")
        .defaultValue(new SettingColor(255, 190, 65, 240))
        .visible(render::get)
        .build()
    );

    private BlockPos activeAnchor;
    private Player currentTarget;
    private int delayTicks;

    public AutoAnchor() {
        super(Categories.Combat, "auto-anchor", "Fast CPVP Respawn Anchor aura that places, charges with glowstone, and detonates safely.");
    }

    @Override
    public void onActivate() {
        activeAnchor = null;
        currentTarget = null;
        delayTicks = 0;
    }

    @Override
    public void onDeactivate() {
        activeAnchor = null;
        currentTarget = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        // Respawn Anchors do not explode in the Nether
        if (mc.level.dimension() == Level.NETHER) return;
        if (pauseOnUse.get() && mc.player.isUsingItem()) return;

        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        currentTarget = TargetUtils.getPlayerTarget(targetRange.get(), SortPriority.LowestDistance);
        if (currentTarget == null) {
            activeAnchor = null;
            return;
        }

        FindItemResult anchor = InvUtils.findInHotbar(Items.RESPAWN_ANCHOR);
        FindItemResult glowstone = InvUtils.findInHotbar(Items.GLOWSTONE);
        if (!glowstone.found()) return;

        // If we already have a placed anchor in range, charge or detonate it
        if (activeAnchor != null && inRange(activeAnchor)) {
            BlockState state = mc.level.getBlockState(activeAnchor);
            if (state.is(Blocks.RESPAWN_ANCHOR)) {
                int charges = state.getValue(RespawnAnchorBlock.CHARGE);
                if (charges == 0) {
                    interactAnchor(activeAnchor, glowstone.slot());
                } else {
                    int detonateSlot = findDetonateSlot();
                    interactAnchor(activeAnchor, detonateSlot);
                    activeAnchor = null;
                }
                delayTicks = delay.get();
                return;
            } else {
                activeAnchor = null;
            }
        }

        if (!anchor.found()) return;

        BlockPos best = findBestAnchorPos(currentTarget);
        if (best == null) return;

        if (BlockUtils.place(best, anchor, rotate.get(), 65)) {
            activeAnchor = best.immutable();
            delayTicks = delay.get();
        }
    }

    private void interactAnchor(BlockPos pos, int slot) {
        Runnable action = () -> {
            InvUtils.swap(slot, true);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
            mc.player.swing(InteractionHand.MAIN_HAND);
            InvUtils.swapBack();
        };
        if (rotate.get()) {
            Rotations.rotate(Rotations.getYaw(pos), Rotations.getPitch(pos), 65, action);
        } else {
            action.run();
        }
    }

    private int findDetonateSlot() {
        int current = mc.player.getInventory().getSelectedSlot();
        if (!mc.player.getInventory().getItem(current).is(Items.GLOWSTONE)) return current;
        for (int i = 0; i < 9; i++) {
            if (!mc.player.getInventory().getItem(i).is(Items.GLOWSTONE)) return i;
        }
        return current;
    }

    private BlockPos findBestAnchorPos(Player target) {
        BlockPos center = target.blockPosition();
        BlockPos best = null;
        double bestScore = -1.0;

        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (!inRange(pos)) continue;

                    BlockState state = mc.level.getBlockState(pos);
                    boolean existingAnchor = state.is(Blocks.RESPAWN_ANCHOR);
                    if (!existingAnchor && !BlockUtils.canPlace(pos)) continue;

                    Vec3 explosionPos = Vec3.atCenterOf(pos);
                    double targetDmg = DamageUtils.anchorDamage(target, target.position(), target.getBoundingBox(), explosionPos, DamageUtils.HIT_FACTORY);
                    if (targetDmg < minDamage.get()) continue;

                    double selfDmg = DamageUtils.anchorDamage(mc.player, mc.player.position(), mc.player.getBoundingBox(), explosionPos, DamageUtils.HIT_FACTORY);
                    if (selfDmg > maxSelfDamage.get()) continue;
                    if (antiSuicide.get() && selfDmg >= mc.player.getHealth() + mc.player.getAbsorptionAmount() - 1.0) continue;

                    double score = targetDmg - selfDmg * 0.5 + (existingAnchor ? 2.0 : 0.0);
                    if (score > bestScore) {
                        bestScore = score;
                        best = pos;
                    }
                }
            }
        }
        return best;
    }

    private boolean inRange(BlockPos pos) {
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= placeRange.get() * placeRange.get();
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || activeAnchor == null) return;
        event.renderer.box(activeAnchor, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
    }

    @Override
    public String getInfoString() {
        return currentTarget != null ? currentTarget.getName().getString() : null;
    }
}
