/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's DubCounter HUD element.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.Utils;
import psychic.utils.render.color.SettingColor;

import static psychic.Psychic.mc;

public class DubCounterHud extends HudElement {
    public static final HudElementInfo<DubCounterHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "dub-counter",
        "Counts double chests (dubs), single chests, shulkers, and barrels within render distance.",
        DubCounterHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Text scale.")
        .defaultValue(1.0)
        .range(0.6, 2.5)
        .sliderRange(0.75, 2.0)
        .build()
    );

    private final Setting<Boolean> includeShulkers = sgGeneral.add(new BoolSetting.Builder()
        .name("shulkers")
        .description("Also counts placed shulker boxes.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> includeBarrels = sgGeneral.add(new BoolSetting.Builder()
        .name("barrels")
        .description("Also counts barrels.")
        .defaultValue(false)
        .build()
    );

    private final Setting<SettingColor> labelColor = sgColors.add(new ColorSetting.Builder()
        .name("label-color")
        .description("Label color.")
        .defaultValue(new SettingColor(175, 185, 210, 255))
        .build()
    );

    private final Setting<SettingColor> valueColor = sgColors.add(new ColorSetting.Builder()
        .name("value-color")
        .description("Counter value color.")
        .defaultValue(new SettingColor(255, 215, 95, 255))
        .build()
    );

    private int dubs;
    private int singles;
    private int shulkers;
    private int barrels;
    private int scanTick;

    public DubCounterHud() {
        super(INFO);
    }

    @Override
    public void tick(HudRenderer renderer) {
        if (mc.level != null && ++scanTick >= 10) {
            scanTick = 0;
            int doubleHalves = 0;
            int singleCount = 0;
            int shulkerCount = 0;
            int barrelCount = 0;

            for (BlockEntity be : Utils.blockEntities()) {
                if (be instanceof ChestBlockEntity) {
                    BlockState state = be.getBlockState();
                    if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                        doubleHalves++;
                    } else {
                        singleCount++;
                    }
                } else if (be instanceof ShulkerBoxBlockEntity) {
                    shulkerCount++;
                } else if (be instanceof BarrelBlockEntity) {
                    barrelCount++;
                }
            }

            dubs = doubleHalves / 2;
            singles = singleCount;
            shulkers = shulkerCount;
            barrels = barrelCount;
        }

        double s = scale.get();
        String text = formatSummary();
        setSize(renderer.textWidth(text, true, s) + 4.0, renderer.textHeight(true, s) + 2.0);
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = scale.get();
        double cx = this.x + 2.0;
        double cy = this.y + 1.0;

        cx = drawPart(renderer, "Dubs: ", String.valueOf(dubs), cx, cy, s);
        if (singles > 0) cx = drawPart(renderer, "  Chests: ", String.valueOf(singles), cx, cy, s);
        if (includeShulkers.get()) cx = drawPart(renderer, "  Shulkers: ", String.valueOf(shulkers), cx, cy, s);
        if (includeBarrels.get()) drawPart(renderer, "  Barrels: ", String.valueOf(barrels), cx, cy, s);
    }

    private double drawPart(HudRenderer renderer, String label, String value, double x, double y, double s) {
        x = renderer.text(label, x, y, labelColor.get(), true, s);
        return renderer.text(value, x, y, valueColor.get(), true, s);
    }

    private String formatSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Dubs: ").append(dubs);
        if (singles > 0) sb.append("  Chests: ").append(singles);
        if (includeShulkers.get()) sb.append("  Shulkers: ").append(shulkers);
        if (includeBarrels.get()) sb.append("  Barrels: ").append(barrels);
        return sb.toString();
    }
}
