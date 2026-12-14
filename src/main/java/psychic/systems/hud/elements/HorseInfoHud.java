/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's HorseInfo HUD.
 */

package psychic.systems.hud.elements;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.phys.EntityHitResult;
import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.render.color.SettingColor;

import static psychic.Psychic.mc;

public class HorseInfoHud extends HudElement {
    public static final HudElementInfo<HorseInfoHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "horse-info",
        "Displays speed, jump height, and health of the horse or mount you are riding or looking at.",
        HorseInfoHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<SettingColor> textColor = sgGeneral.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Text color for horse stats.")
        .defaultValue(new SettingColor(235, 240, 250, 255))
        .build()
    );

    private final Setting<SettingColor> accentColor = sgGeneral.add(new ColorSetting.Builder()
        .name("accent-color")
        .description("Highlight color for numeric values.")
        .defaultValue(new SettingColor(90, 220, 150, 255))
        .build()
    );

    private final Setting<Boolean> shadow = sgGeneral.add(new BoolSetting.Builder()
        .name("shadow")
        .description("Renders text with a drop shadow.")
        .defaultValue(true)
        .build()
    );

    public HorseInfoHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        AbstractHorse horse = findTargetHorse();

        if (horse == null) {
            if (isInEditor()) {
                renderLine(renderer, "Mount: ", "12.4 b/s | Jump 4.5b | 28 HP");
            } else {
                setSize(0, 0);
            }
            return;
        }

        double speedBps = horse.getAttributeValue(Attributes.MOVEMENT_SPEED) * 43.17;
        double jumpAttr = horse.getAttributeValue(Attributes.JUMP_STRENGTH);
        // Accurate Minecraft horse jump height polynomial approximation
        double jumpBlocks = -0.1817584952 * Math.pow(jumpAttr, 3)
            + 3.689713992 * Math.pow(jumpAttr, 2)
            + 2.128599134 * jumpAttr
            - 0.343930367;

        String name = horse.getDisplayName().getString() + ": ";
        String stats = String.format("%.1f b/s | Jump %.1fb | %.0f/%.0f HP",
            speedBps, Math.max(0, jumpBlocks), horse.getHealth(), horse.getMaxHealth());

        renderLine(renderer, name, stats);
    }

    private void renderLine(HudRenderer renderer, String prefix, String stats) {
        double w1 = renderer.textWidth(prefix, shadow.get());
        double w2 = renderer.textWidth(stats, shadow.get());
        double h = renderer.textHeight(shadow.get());
        setSize(w1 + w2, h);

        renderer.text(prefix, x, y, textColor.get(), shadow.get());
        renderer.text(stats, x + w1, y, accentColor.get(), shadow.get());
    }

    private AbstractHorse findTargetHorse() {
        if (mc.player == null) return null;
        Entity vehicle = mc.player.getVehicle();
        if (vehicle instanceof AbstractHorse horse) return horse;

        if (mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity() instanceof AbstractHorse horse) {
            return horse;
        }
        return null;
    }
}
