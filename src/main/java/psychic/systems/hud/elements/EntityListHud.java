/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's EntityList HUD element.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.entity.CombatTracker;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.*;

import static psychic.Psychic.mc;

public class EntityListHud extends HudElement {
    public static final HudElementInfo<EntityListHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "entity-list",
        "Shows a compact grouped list of nearby players, hostiles, crystals, and dropped items.",
        EntityListHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Text scale.")
        .defaultValue(1.0)
        .range(0.6, 2.0)
        .sliderRange(0.75, 1.5)
        .build()
    );

    private final Setting<Boolean> players = sgGeneral.add(new BoolSetting.Builder()
        .name("players")
        .description("Lists nearby players individually with distance, HP, and totem pops.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> hostiles = sgGeneral.add(new BoolSetting.Builder()
        .name("hostiles")
        .description("Includes grouped hostile mobs.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> crystals = sgGeneral.add(new BoolSetting.Builder()
        .name("end-crystals")
        .description("Includes nearby End Crystals.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> items = sgGeneral.add(new BoolSetting.Builder()
        .name("items")
        .description("Includes grouped dropped items.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> maxLines = sgGeneral.add(new IntSetting.Builder()
        .name("max-entries")
        .description("Maximum rows rendered.")
        .defaultValue(12)
        .range(3, 30)
        .sliderRange(5, 20)
        .build()
    );

    private final Setting<SettingColor> backgroundColor = sgColors.add(new ColorSetting.Builder()
        .name("background")
        .description("Panel background color.")
        .defaultValue(new SettingColor(14, 16, 24, 165))
        .build()
    );

    private final Setting<SettingColor> playerColor = sgColors.add(new ColorSetting.Builder()
        .name("player-color")
        .description("Color for enemy players.")
        .defaultValue(new SettingColor(255, 105, 115, 255))
        .build()
    );

    private final Setting<SettingColor> friendColor = sgColors.add(new ColorSetting.Builder()
        .name("friend-color")
        .description("Color for friends.")
        .defaultValue(new SettingColor(90, 235, 255, 255))
        .build()
    );

    private final Setting<SettingColor> mobColor = sgColors.add(new ColorSetting.Builder()
        .name("entity-color")
        .description("Color for mobs, crystals, and items.")
        .defaultValue(new SettingColor(225, 225, 240, 235))
        .build()
    );

    private final List<Entry> entries = new ArrayList<>();

    public EntityListHud() {
        super(INFO);
    }

    @Override
    public void tick(HudRenderer renderer) {
        entries.clear();

        if (mc.level != null && mc.player != null) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            Map<String, Double> nearest = new HashMap<>();

            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity == mc.player || !entity.isAlive()) continue;
                double dist = mc.player.distanceTo(entity);

                if (entity instanceof Player p && players.get()) {
                    int pops = CombatTracker.getPops(p);
                    String meta = String.format("%.0fHP %.0fm%s", p.getHealth() + p.getAbsorptionAmount(), dist, pops > 0 ? " -" + pops : "");
                    Color col = Friends.get().isFriend(p) ? friendColor.get() : playerColor.get();
                    entries.add(new Entry(p.getName().getString(), meta, col, dist));
                } else if (entity instanceof EndCrystal && crystals.get()) {
                    recordGroup(counts, nearest, "End Crystal", dist);
                } else if (entity instanceof ItemEntity item && items.get()) {
                    String name = item.getItem().getHoverName().getString();
                    recordGroup(counts, nearest, name, dist);
                } else if (entity instanceof Enemy && hostiles.get()) {
                    String name = entity.getType().getDescription().getString();
                    recordGroup(counts, nearest, name, dist);
                }
            }

            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                double d = nearest.getOrDefault(e.getKey(), 0.0);
                String meta = "x" + e.getValue() + " " + String.format("%.0fm", d);
                entries.add(new Entry(e.getKey(), meta, mobColor.get(), d));
            }

            entries.sort(Comparator.comparingDouble(Entry::distance));
            if (entries.size() > maxLines.get()) {
                entries.subList(maxLines.get(), entries.size()).clear();
            }
        } else if (isInEditor()) {
            entries.add(new Entry("Steve", "20HP 14m", playerColor.get(), 14.0));
            entries.add(new Entry("End Crystal", "x4 6m", mobColor.get(), 6.0));
        }

        if (entries.isEmpty()) {
            setSize(0, 0);
            return;
        }

        double s = scale.get();
        double pad = 5.0 * s;
        double lineH = renderer.textHeight(true, s) + 2.0 * s;
        double maxW = 0.0;
        for (Entry e : entries) {
            double w = renderer.textWidth(e.label + "  " + e.meta, true, s);
            if (w > maxW) maxW = w;
        }
        setSize(maxW + pad * 2.0, entries.size() * lineH + pad * 1.4);
    }

    private static void recordGroup(Map<String, Integer> counts, Map<String, Double> nearest, String name, double dist) {
        counts.merge(name, 1, Integer::sum);
        nearest.merge(name, dist, Math::min);
    }

    @Override
    public void render(HudRenderer renderer) {
        if (entries.isEmpty()) return;

        double s = scale.get();
        double pad = 5.0 * s;
        double lineH = renderer.textHeight(true, s) + 2.0 * s;
        double w = getWidth();

        renderer.quad(this.x, this.y, w, getHeight(), backgroundColor.get());

        double cy = this.y + pad * 0.7;
        for (Entry e : entries) {
            renderer.text(e.label, this.x + pad, cy, e.color, true, s);
            double mw = renderer.textWidth(e.meta, true, s);
            renderer.text(e.meta, this.x + w - pad - mw, cy, Color.LIGHT_GRAY, true, s);
            cy += lineH;
        }
    }

    private record Entry(String label, String meta, Color color, double distance) {
    }
}
