/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's AutoWeb module.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.entity.SortPriority;
import psychic.utils.entity.TargetUtils;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.BlockUtils;

import java.util.ArrayList;
import java.util.List;

public class AutoWeb extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("range")
        .description("Maximum target and placement range.")
        .defaultValue(4.5)
        .range(1.0, 6.0)
        .sliderRange(2.0, 5.5)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<SortPriority> priority = sgGeneral.add(new EnumSetting.Builder<SortPriority>()
        .name("priority")
        .description("How to pick the enemy to web.")
        .defaultValue(SortPriority.LowestDistance)
        .build()
    );

    private final Setting<Boolean> doubles = sgGeneral.add(new BoolSetting.Builder()
        .name("doubles")
        .description("Places a second cobweb at the target's head position as well.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> ignoreOwnPos = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-self")
        .description("Never places a cobweb inside your own block position.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay")
        .description("Tick delay between cobweb placements.")
        .defaultValue(2)
        .range(0, 20)
        .sliderRange(0, 10)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates towards placed cobwebs.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("render")
        .description("Highlights targeted cobweb positions.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color.")
        .defaultValue(new SettingColor(220, 220, 255, 45))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline color.")
        .defaultValue(new SettingColor(220, 220, 255, 200))
        .visible(render::get)
        .build()
    );

    private final List<BlockPos> renderPositions = new ArrayList<>();
    private int timer;

    public AutoWeb() {
        super(Categories.Combat, "auto-web", "Automatically places cobwebs on nearby enemies to trap their movement.", "web");
    }

    @Override
    public void onActivate() {
        timer = 0;
        renderPositions.clear();
    }

    @Override
    public void onDeactivate() {
        renderPositions.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        renderPositions.clear();
        if (mc.player == null || mc.level == null) return;

        Player target = TargetUtils.getPlayerTarget(range.get(), priority.get());
        if (target == null) return;

        FindItemResult web = InvUtils.findInHotbar(Items.COBWEB);
        if (!web.found()) return;

        BlockPos feet = target.blockPosition();
        BlockPos selfPos = mc.player.blockPosition();

        List<BlockPos> targets = new ArrayList<>(2);
        if (canPlaceWeb(feet, selfPos)) targets.add(feet);
        if (doubles.get()) {
            BlockPos head = feet.above();
            if (canPlaceWeb(head, selfPos)) targets.add(head);
        }

        renderPositions.addAll(targets);

        if (timer > 0) {
            timer--;
            return;
        }

        for (BlockPos pos : targets) {
            if (BlockUtils.place(pos, web, rotate.get(), 50, true)) {
                timer = delay.get();
                break;
            }
        }
    }

    private boolean canPlaceWeb(BlockPos pos, BlockPos selfPos) {
        if (ignoreOwnPos.get() && (pos.equals(selfPos) || pos.equals(selfPos.above()))) return false;
        if (mc.level.getBlockState(pos).is(Blocks.COBWEB)) return false;
        if (mc.player.getEyePosition().distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > range.get() * range.get()) {
            return false;
        }
        return BlockUtils.canPlace(pos, false);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!render.get() || renderPositions.isEmpty()) return;
        for (BlockPos pos : renderPositions) {
            event.renderer.box(pos, sideColor.get(), lineColor.get(), ShapeMode.Both, 0);
        }
    }
}
