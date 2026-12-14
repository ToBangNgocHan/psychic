/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's SoundESP.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import org.joml.Vector3d;
import psychic.events.render.Render2DEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.PlaySoundEvent;
import psychic.events.world.TickEvent;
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

public class SoundESP extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> durationSeconds = sgGeneral.add(new DoubleSetting.Builder()
        .name("duration")
        .description("How long sound markers remain visible in seconds.")
        .defaultValue(2.5)
        .min(0.5)
        .sliderRange(0.5, 6.0)
        .build()
    );

    private final Setting<Double> maxDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-distance")
        .description("Maximum distance to display sound events.")
        .defaultValue(48.0)
        .min(5.0)
        .sliderRange(10.0, 100.0)
        .build()
    );

    private final Setting<Boolean> renderBox = sgGeneral.add(new BoolSetting.Builder()
        .name("render-box")
        .description("Renders a 3D box at the sound origin.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> renderLabel = sgGeneral.add(new BoolSetting.Builder()
        .name("render-label")
        .description("Renders the sound name label on screen.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> labelScale = sgGeneral.add(new DoubleSetting.Builder()
        .name("label-scale")
        .description("Scale of the 2D sound label.")
        .defaultValue(0.85)
        .min(0.4)
        .sliderRange(0.5, 2.0)
        .visible(renderLabel::get)
        .build()
    );

    private final Setting<SettingColor> boxColor = sgGeneral.add(new ColorSetting.Builder()
        .name("box-color")
        .description("Color of the 3D sound indicator.")
        .defaultValue(new SettingColor(80, 210, 255, 180))
        .visible(renderBox::get)
        .build()
    );

    private final Setting<SettingColor> textColor = sgGeneral.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Color of the sound label text.")
        .defaultValue(new SettingColor(255, 255, 255, 255))
        .visible(renderLabel::get)
        .build()
    );

    private final List<SoundEntry> sounds = new ArrayList<>();
    private final Vector3d pos = new Vector3d();
    private final Color tempColor = new Color();
    private final Color tempBg = new Color();

    public SoundESP() {
        super(Categories.Render, "sound-esp", "Highlights the 3D location and name of nearby sounds.");
    }

    @Override
    public void onActivate() {
        sounds.clear();
    }

    @Override
    public void onDeactivate() {
        sounds.clear();
    }

    @EventHandler
    private void onPlaySound(PlaySoundEvent event) {
        if (mc.player == null || event.sound == null) return;

        double x = event.sound.getX();
        double y = event.sound.getY();
        double z = event.sound.getZ();
        if (mc.player.distanceToSqr(x, y, z) > maxDistance.get() * maxDistance.get()) return;

        String path = event.sound.getIdentifier().getPath();
        String label = path.replace("block.", "").replace("entity.", "").replace('.', ' ');

        synchronized (sounds) {
            if (sounds.size() > 64) sounds.removeFirst();
            sounds.add(new SoundEntry(x, y, z, label, System.currentTimeMillis()));
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        long now = System.currentTimeMillis();
        long maxAge = (long) (durationSeconds.get() * 1000.0);
        synchronized (sounds) {
            sounds.removeIf(s -> now - s.time > maxAge);
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!renderBox.get()) return;

        long now = System.currentTimeMillis();
        double maxAge = durationSeconds.get() * 1000.0;
        SettingColor base = boxColor.get();

        synchronized (sounds) {
            for (SoundEntry s : sounds) {
                double alpha = Math.max(0.0, 1.0 - (now - s.time) / maxAge);
                tempColor.set(base.r, base.g, base.b, (int) (base.a * alpha));
                double r = 0.18;
                event.renderer.box(s.x - r, s.y - r, s.z - r, s.x + r, s.y + r, s.z + r, tempColor, tempColor, ShapeMode.Lines, 0);
            }
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!renderLabel.get()) return;

        long now = System.currentTimeMillis();
        double maxAge = durationSeconds.get() * 1000.0;
        SettingColor tc = textColor.get();
        TextRenderer text = TextRenderer.get();

        synchronized (sounds) {
            for (SoundEntry s : sounds) {
                pos.set(s.x, s.y + 0.3, s.z);
                if (!NametagUtils.to2D(pos, labelScale.get())) continue;

                double alpha = Math.max(0.0, 1.0 - (now - s.time) / maxAge);
                tempColor.set(tc.r, tc.g, tc.b, (int) (tc.a * alpha));
                tempBg.set(15, 15, 20, (int) (150 * alpha));

                NametagUtils.begin(pos, event.graphics);
                text.beginBig(event.graphics);

                double w = text.getWidth(s.label);
                double h = text.getHeight();
                double pad = 3;

                Renderer2D.COLOR.begin();
                Renderer2D.COLOR.quad(-w / 2.0 - pad, -h / 2.0 - pad, w + pad * 2, h + pad * 2, tempBg);
                Renderer2D.COLOR.render();

                text.render(s.label, -w / 2.0, -h / 2.0, tempColor, true);

                text.end();
                NametagUtils.end();
            }
        }
    }

    private record SoundEntry(double x, double y, double z, String label, long time) {
    }
}
