/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's PearlTrajectoryModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import psychic.events.render.Render2DEvent;
import psychic.events.render.Render3DEvent;
import psychic.renderer.Renderer2D;
import psychic.renderer.ShapeMode;
import psychic.renderer.text.TextRenderer;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NametagUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayList;
import java.util.List;

public class PearlTrajectory extends Module {
    private static final int MAX_SIM_TICKS = 160;
    private static final double DRAG = 0.99;
    private static final double GRAVITY = 0.03;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> showLabels = sgGeneral.add(new BoolSetting.Builder()
        .name("landing-labels")
        .description("Shows a 2D ETA and owner tag at the predicted landing spot.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> landingBox = sgGeneral.add(new BoolSetting.Builder()
        .name("landing-marker")
        .description("Renders a 3D box at the predicted pearl landing location.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgGeneral.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Trajectory arc color.")
        .defaultValue(new SettingColor(180, 90, 255, 230))
        .build()
    );

    private final Setting<SettingColor> markerColor = sgGeneral.add(new ColorSetting.Builder()
        .name("marker-color")
        .description("Landing box fill color.")
        .defaultValue(new SettingColor(180, 90, 255, 70))
        .build()
    );

    private final List<LandingInfo> predictedLandings = new ArrayList<>();
    private final Vector3d pos3d = new Vector3d();
    private final Color labelBg = new Color(12, 14, 22, 170);

    public PearlTrajectory() {
        super(Categories.Render, "pearl-trajectory", "Predicts live landing spots, arcs, and flight ETA for thrown ender pearls.", "pearl-predict");
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        predictedLandings.clear();
        if (mc.level == null) return;

        Color line = lineColor.get();
        Color fill = markerColor.get();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ThrownEnderpearl pearl)) continue;

            Vec3 pos = pearl.position();
            Vec3 vel = pearl.getDeltaMovement();
            Vec3 landing = pos;
            int ticks = 0;

            for (int t = 1; t <= MAX_SIM_TICKS; t++) {
                Vec3 next = pos.add(vel);
                HitResult hit = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pearl));

                if (hit.getType() != HitResult.Type.MISS) {
                    Vec3 hitPos = hit.getLocation();
                    event.renderer.line(pos.x, pos.y, pos.z, hitPos.x, hitPos.y, hitPos.z, line);
                    landing = hitPos;
                    ticks = t;
                    break;
                }

                event.renderer.line(pos.x, pos.y, pos.z, next.x, next.y, next.z, line);
                pos = next;
                landing = next;
                ticks = t;

                vel = vel.scale(DRAG).add(0.0, -GRAVITY, 0.0);
                if (pos.y < mc.level.getMinY() - 16) break;
            }

            if (landingBox.get()) {
                double r = 0.25;
                event.renderer.box(landing.x - r, landing.y - r, landing.z - r, landing.x + r, landing.y + r, landing.z + r, fill, line, ShapeMode.Both, 0);
            }

            Entity owner = pearl.getOwner();
            String ownerName = owner != null ? owner.getName().getString() : "Pearl";
            predictedLandings.add(new LandingInfo(landing, ownerName, ticks / 20.0));
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!showLabels.get() || predictedLandings.isEmpty()) return;

        Color textColor = lineColor.get();
        for (LandingInfo info : predictedLandings) {
            pos3d.set(info.pos.x, info.pos.y + 0.55, info.pos.z);
            if (!NametagUtils.to2D(pos3d, 0.9, false)) continue;

            String label = String.format("%s (%.1fs)", info.owner, info.etaSec);

            NametagUtils.begin(pos3d, event.graphics);
            TextRenderer tr = TextRenderer.get();
            tr.begin(event.graphics, 1.0, false, true);

            double tw = tr.getWidth(label);
            double th = tr.getHeight();
            double pad = 3.0;

            Renderer2D.COLOR.begin();
            Renderer2D.COLOR.quad(-tw / 2.0 - pad, -th - pad * 2.0, tw + pad * 2.0, th + pad * 2.0, labelBg);
            Renderer2D.COLOR.render();

            tr.render(label, -tw / 2.0, -th - pad, textColor, true);
            tr.end();
            NametagUtils.end(event.graphics);
        }
    }

    private record LandingInfo(Vec3 pos, String owner, double etaSec) {
    }
}
