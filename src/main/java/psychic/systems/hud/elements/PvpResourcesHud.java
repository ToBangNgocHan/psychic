/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's PVPResources HUD.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayList;
import java.util.List;

import static psychic.Psychic.mc;

public class PvpResourcesHud extends HudElement {
    public static final HudElementInfo<PvpResourcesHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "pvp-resources",
        "Displays a compact counter of your key PvP items (totems, crystals, obsidian, gapples, XP, pearls).",
        PvpResourcesHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> showEmpty = sgGeneral.add(new BoolSetting.Builder()
        .name("show-empty")
        .description("Still shows items with 0 count.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> includeObsidian = sgGeneral.add(new BoolSetting.Builder()
        .name("include-obsidian")
        .description("Includes obsidian in the resource grid.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> includePearls = sgGeneral.add(new BoolSetting.Builder()
        .name("include-pearls")
        .description("Includes ender pearls in the resource grid.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Scale of the PvP Resources HUD.")
        .defaultValue(1.0)
        .min(0.6)
        .sliderRange(0.6, 2.0)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgGeneral.add(new ColorSetting.Builder()
        .name("background")
        .description("Background color.")
        .defaultValue(new SettingColor(18, 18, 24, 175))
        .build()
    );

    private final Setting<SettingColor> textColor = sgGeneral.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Count text color.")
        .defaultValue(new SettingColor(245, 245, 250, 255))
        .build()
    );

    public PvpResourcesHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        List<Item> tracked = new ArrayList<>();
        tracked.add(Items.TOTEM_OF_UNDYING);
        tracked.add(Items.END_CRYSTAL);
        tracked.add(Items.ENCHANTED_GOLDEN_APPLE);
        tracked.add(Items.EXPERIENCE_BOTTLE);
        if (includeObsidian.get()) tracked.add(Items.OBSIDIAN);
        if (includePearls.get()) tracked.add(Items.ENDER_PEARL);

        List<ResourceSlot> slots = new ArrayList<>();
        for (Item item : tracked) {
            int count = isInEditor() && mc.player == null ? 16 : countItem(item);
            if (count > 0 || showEmpty.get() || isInEditor()) {
                slots.add(new ResourceSlot(item, count));
            }
        }

        double s = scale.get();
        int cols = 2;
        int rows = Math.max(1, (int) Math.ceil(slots.size() / (double) cols));
        double cellSize = 24 * s;
        double pad = 4 * s;

        double width = cols * cellSize + pad * 2;
        double height = rows * cellSize + pad * 2;
        setSize(width, height);

        renderer.quad(x, y, width, height, backgroundColor.get());

        for (int i = 0; i < slots.size(); i++) {
            ResourceSlot slot = slots.get(i);
            int col = i % cols;
            int row = i / cols;

            double cx = x + pad + col * cellSize;
            double cy = y + pad + row * cellSize;

            ItemStack stack = new ItemStack(slot.item);
            renderer.item(stack, (int) (cx + 2 * s), (int) (cy + 1 * s), (float) s, false, null);

            String label = String.valueOf(slot.count);
            double tw = renderer.textWidth(label, true, s * 0.72);
            renderer.text(label, cx + cellSize - tw - 2 * s, cy + cellSize - renderer.textHeight(true, s * 0.72) - 1 * s, textColor.get(), true, s * 0.72);
        }
    }

    private int countItem(Item item) {
        if (mc.player == null) return 0;
        int total = 0;
        int size = mc.player.getInventory().getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.is(item)) total += stack.getCount();
        }
        if (mc.player.getOffhandItem().is(item)) {
            // Avoid double counting if offhand is already in container slots
            boolean countedInContainer = false;
            for (int i = 36; i < size; i++) {
                if (mc.player.getInventory().getItem(i) == mc.player.getOffhandItem()) {
                    countedInContainer = true;
                    break;
                }
            }
            if (!countedInContainer) total += mc.player.getOffhandItem().getCount();
        }
        return total;
    }

    private record ResourceSlot(Item item, int count) {
    }
}
