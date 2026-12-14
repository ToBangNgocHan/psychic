/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's CrosshairArrows HUD.
 */

package psychic.systems.hud.elements;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.systems.modules.combat.AntiBot;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import static psychic.Psychic.mc;

public class CrosshairArrowsHud extends HudElement {
    public static final HudElementInfo<CrosshairArrowsHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "crosshair-arrows",
        "Renders 2D directional arrows around the crosshair pointing to nearby players.",
        CrosshairArrowsHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> radius = sgGeneral.add(new DoubleSetting.Builder()
        .name("radius")
        .description("Distance of arrows from the center.")
        .defaultValue(60.0)
        .min(20.0)
        .sliderRange(25.0, 140.0)
        .build()
    );

    private final Setting<Double> arrowSize = sgGeneral.add(new DoubleSetting.Builder()
        .name("arrow-size")
        .description("Size of each directional triangle.")
        .defaultValue(7.0)
        .min(3.0)
        .sliderRange(4.0, 16.0)
        .build()
    );

    private final Setting<Double> maxDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-distance")
        .description("Maximum player distance to show arrows for.")
        .defaultValue(80.0)
        .min(10.0)
        .sliderRange(15.0, 150.0)
        .build()
    );

    private final Setting<SettingColor> enemyColor = sgGeneral.add(new ColorSetting.Builder()
        .name("enemy-color")
        .description("Arrow color for enemy players.")
        .defaultValue(new SettingColor(255, 70, 95, 220))
        .build()
    );

    private final Setting<SettingColor> friendColor = sgGeneral.add(new ColorSetting.Builder()
        .name("friend-color")
        .description("Arrow color for friends.")
        .defaultValue(new SettingColor(70, 235, 110, 220))
        .build()
    );

    public CrosshairArrowsHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        double r = radius.get();
        double size = arrowSize.get();
        double boxSize = (r + size) * 2.0;
        setSize(boxSize, boxSize);

        double cx = x + boxSize / 2.0;
        double cy = y + boxSize / 2.0;

        if (isInEditor() && (mc.player == null || mc.level == null)) {
            drawArrow(renderer, cx, cy, 0.0, r, size, enemyColor.get());
            drawArrow(renderer, cx, cy, Math.PI * 0.65, r, size, friendColor.get());
            return;
        }

        if (mc.player == null || mc.level == null) return;

        double maxDistSq = maxDistance.get() * maxDistance.get();
        float playerYaw = mc.player.getYRot();

        for (Player player : mc.level.players()) {
            if (player == mc.player || player.isDeadOrDying() || AntiBot.isBot(player)) continue;
            if (mc.player.distanceToSqr(player) > maxDistSq) continue;

            double dx = player.getX() - mc.player.getX();
            double dz = player.getZ() - mc.player.getZ();
            float targetYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f;
            float relDeg = Mth.wrapDegrees(targetYaw - playerYaw);
            double relRad = Math.toRadians(relDeg);

            Color col = Friends.get().isFriend(player) ? friendColor.get() : enemyColor.get();
            drawArrow(renderer, cx, cy, relRad, r, size, col);
        }
    }

    private void drawArrow(HudRenderer renderer, double cx, double cy, double angleRad, double r, double size, Color color) {
        // Angle 0 points straight up (0, -1)
        double dirX = Math.sin(angleRad);
        double dirY = -Math.cos(angleRad);
        double perpX = -dirY;
        double perpY = dirX;

        double tipX = cx + dirX * (r + size);
        double tipY = cy + dirY * (r + size);

        double baseX = cx + dirX * (r - size * 0.4);
        double baseY = cy + dirY * (r - size * 0.4);

        double leftX = baseX + perpX * (size * 0.65);
        double leftY = baseY + perpY * (size * 0.65);

        double rightX = baseX - perpX * (size * 0.65);
        double rightY = baseY - perpY * (size * 0.65);

        renderer.triangle(tipX, tipY, leftX, leftY, rightX, rightY, color);
    }
}
