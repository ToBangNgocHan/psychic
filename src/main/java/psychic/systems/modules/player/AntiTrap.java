/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's AntiTrapModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.Rotations;
import psychic.utils.world.BlockUtils;

public class AntiTrap extends Module {
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<EscapeMode> mode = sgGeneral.add(new EnumSetting.Builder<EscapeMode>()
        .name("mode")
        .description("Preferred method to escape when trapped in blocks or cobwebs.")
        .defaultValue(EscapeMode.Auto)
        .build()
    );

    private final Setting<Boolean> detectWebs = sgGeneral.add(new BoolSetting.Builder()
        .name("escape-webs")
        .description("Also triggers when caught inside cobwebs.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates toward the block/direction when escaping.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> cooldownTicks = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown")
        .description("Cooldown in ticks after using an escape item (pearl/chorus).")
        .defaultValue(20)
        .range(5, 80)
        .sliderRange(10, 40)
        .build()
    );

    private int cooldown;
    private boolean eatingChorus;
    private int prevSlot = -1;

    public AntiTrap() {
        super(Categories.Player, "anti-trap", "Automatically escapes when trapped inside obsidian boxes or cobwebs using Chorus, Pearl, or mining.", "escape-trap");
    }

    @Override
    public void onDeactivate() {
        stopEatingChorus();
        cooldown = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        if (eatingChorus) {
            if (!mc.player.getMainHandItem().is(Items.CHORUS_FRUIT) || !isTrapped()) {
                stopEatingChorus();
            } else {
                mc.options.keyUse.setDown(true);
            }
            return;
        }

        if (cooldown > 0) {
            cooldown--;
            return;
        }

        BlockPos feet = mc.player.blockPosition();
        boolean inWeb = detectWebs.get() && (isWeb(feet) || isWeb(feet.above()));
        boolean boxed = isBoxed(feet);
        if (!inWeb && !boxed) return;

        EscapeMode selected = mode.get();
        if (selected == EscapeMode.Chorus || selected == EscapeMode.Auto) {
            if (tryChorus()) return;
        }
        if (selected == EscapeMode.Pearl || selected == EscapeMode.Auto) {
            if (tryPearl()) return;
        }
        if (selected == EscapeMode.Mine || selected == EscapeMode.Auto) {
            tryMineEscape(feet, inWeb);
        }
    }

    private boolean isTrapped() {
        if (mc.player == null || mc.level == null) return false;
        BlockPos feet = mc.player.blockPosition();
        return (detectWebs.get() && (isWeb(feet) || isWeb(feet.above()))) || isBoxed(feet);
    }

    private boolean isWeb(BlockPos pos) {
        return mc.level.getBlockState(pos).is(Blocks.COBWEB);
    }

    private boolean isBoxed(BlockPos feet) {
        BlockPos head = feet.above();
        BlockPos roof = head.above();
        if (mc.level.getBlockState(roof).getCollisionShape(mc.level, roof).isEmpty()) return false;

        int blockedSides = 0;
        for (Direction dir : HORIZONTAL) {
            BlockPos sideHead = head.relative(dir);
            BlockPos sideFeet = feet.relative(dir);
            boolean headBlocked = !mc.level.getBlockState(sideHead).getCollisionShape(mc.level, sideHead).isEmpty();
            boolean feetBlocked = !mc.level.getBlockState(sideFeet).getCollisionShape(mc.level, sideFeet).isEmpty();
            if (headBlocked || feetBlocked) blockedSides++;
        }
        return blockedSides == 4;
    }

    private boolean tryChorus() {
        FindItemResult chorus = InvUtils.findInHotbar(Items.CHORUS_FRUIT);
        if (!chorus.found() || chorus.isOffhand()) return false;

        prevSlot = mc.player.getInventory().getSelectedSlot();
        InvUtils.swap(chorus.slot(), false);
        mc.options.keyUse.setDown(true);
        eatingChorus = true;
        cooldown = cooldownTicks.get();
        return true;
    }

    private void stopEatingChorus() {
        if (eatingChorus) {
            mc.options.keyUse.setDown(false);
            if (prevSlot >= 0 && prevSlot < 9 && mc.player != null) {
                InvUtils.swap(prevSlot, false);
            }
            prevSlot = -1;
            eatingChorus = false;
        }
    }

    private boolean tryPearl() {
        FindItemResult pearl = InvUtils.findInHotbar(Items.ENDER_PEARL);
        if (!pearl.found()) return false;

        Runnable throwAction = () -> {
            if (pearl.isOffhand()) {
                mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
                mc.player.swing(InteractionHand.OFF_HAND);
            } else {
                int old = mc.player.getInventory().getSelectedSlot();
                InvUtils.swap(pearl.slot(), false);
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                mc.player.swing(InteractionHand.MAIN_HAND);
                InvUtils.swap(old, false);
            }
        };

        if (rotate.get()) {
            Rotations.rotate(mc.player.getYRot(), -85.0, 60, throwAction);
        } else {
            throwAction.run();
        }
        cooldown = cooldownTicks.get();
        return true;
    }

    private void tryMineEscape(BlockPos feet, boolean inWeb) {
        BlockPos target = inWeb ? (isWeb(feet) ? feet : feet.above()) : feet.above(2);
        BlockState state = mc.level.getBlockState(target);
        if (!BlockUtils.canBreak(target, state)) return;

        int bestTool = findFastestHotbarTool(state);
        if (bestTool != -1 && mc.player.getInventory().getSelectedSlot() != bestTool) {
            InvUtils.swap(bestTool, false);
        }

        if (rotate.get()) {
            Rotations.rotate(Rotations.getYaw(target), Rotations.getPitch(target), 50, () -> BlockUtils.breakBlock(target, true));
        } else {
            BlockUtils.breakBlock(target, true);
        }
    }

    private int findFastestHotbarTool(BlockState state) {
        int best = -1;
        float bestSpeed = 1.0f;
        for (int i = 0; i < 9; i++) {
            float spd = mc.player.getInventory().getItem(i).getDestroySpeed(state);
            if (spd > bestSpeed) {
                bestSpeed = spd;
                best = i;
            }
        }
        return best;
    }

    public enum EscapeMode {
        Auto,
        Chorus,
        Pearl,
        Mine
    }
}
