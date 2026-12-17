/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's Hitmarkers module.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.render.Render2DEvent;
import psychic.renderer.Renderer2D;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

public class Hitmarkers extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> durationSec = sgGeneral.add(new DoubleSetting.Builder()
        .name("duration")
        .description("How long (seconds) the hitmarker stays visible after a hit.")
        .defaultValue(0.24)
        .range(0.08, 1.0)
        .sliderRange(0.1, 0.5)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Hitmarker arm length scale.")
        .defaultValue(1.0)
        .range(0.5, 2.5)
        .sliderRange(0.6, 2.0)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<Boolean> playSound = sgGeneral.add(new BoolSetting.Builder()
        .name("sound")
        .description("Plays a subtle high-pitched tick sound on hits.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> normalColor = sgGeneral.add(new ColorSetting.Builder()
        .name("color")
        .description("Hitmarker color for normal hits.")
        .defaultValue(new SettingColor(255, 255, 255, 240))
        .build()
    );

    private final Setting<SettingColor> critColor = sgGeneral.add(new ColorSetting.Builder()
        .name("crit-color")
        .description("Hitmarker color for critical hits.")
        .defaultValue(new SettingColor(255, 75, 75, 255))
        .build()
    );

    private final Color drawColor = new Color();
    private long lastHitMs;
    private boolean lastWasCrit;

    public Hitmarkers() {
        super(Categories.Render, "hitmarkers", "Displays a crisp animated crosshair hitmarker when attacking entities.");
    }

    @Override
    public void onDeactivate() {
        lastHitMs = 0L;
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (mc.player == null || mc.level == null) return;
        if (!(event.entity instanceof LivingEntity living) || !living.isAlive()) return;

        lastHitMs = System.currentTimeMillis();
        lastWasCrit = mc.player.fallDistance > 0.0f && !mc.player.onGround() && !mc.player.onClimbable() && !mc.player.isInWater();

        if (playSound.get()) {
            float pitch = lastWasCrit ? 1.85f : 1.55f;
            mc.level.playSound(mc.player, mc.player, SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 0.35f, pitch);
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (lastHitMs == 0L || mc.gui.screen() != null) return;

        long durMs = (long) (durationSec.get() * 1000.0);
        long elapsed = System.currentTimeMillis() - lastHitMs;
        if (elapsed >= durMs) {
            lastHitMs = 0L;
            return;
        }

        double progress = (double) elapsed / durMs;
        double remain = 1.0 - progress;

        SettingColor base = lastWasCrit ? critColor.get() : normalColor.get();
        int alpha = (int) Math.clamp(base.a * remain, 0, 255);
        if (alpha <= 2) return;
        drawColor.set(base.r, base.g, base.b, alpha);

        double cx = event.screenWidth / 2.0;
        double cy = event.screenHeight / 2.0;
        double s = scale.get() * (1.0 + progress * 0.25);
        double inner = 4.0 * s;
        double outer = 10.5 * s;

        Renderer2D.COLOR.begin();
        // Four diagonal ticks around the crosshair
        Renderer2D.COLOR.line(cx - outer, cy - outer, cx - inner, cy - inner, drawColor);
        Renderer2D.COLOR.line(cx + inner, cy - inner, cx + outer, cy - outer, drawColor);
        Renderer2D.COLOR.line(cx - outer, cy + outer, cx - inner, cy + inner, drawColor);
        Renderer2D.COLOR.line(cx + inner, cy + inner, cx + outer, cy + outer, drawColor);
        Renderer2D.COLOR.render();
    }
}
