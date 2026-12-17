/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's Keystrokes HUD element.
 */

package psychic.systems.hud.elements;

import meteordevelopment.orbit.EventHandler;
import org.lwjgl.glfw.GLFW;
import psychic.Psychic;
import psychic.events.meteor.MouseClickEvent;
import psychic.settings.*;
import psychic.systems.hud.Hud;
import psychic.systems.hud.HudElement;
import psychic.systems.hud.HudElementInfo;
import psychic.systems.hud.HudRenderer;
import psychic.utils.misc.input.KeyAction;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.ArrayDeque;
import java.util.Deque;

import static psychic.Psychic.mc;

public class KeystrokesHud extends HudElement {
    public static final HudElementInfo<KeystrokesHud> INFO = new HudElementInfo<>(
        Hud.GROUP,
        "keystrokes",
        "Displays live WASD, Space, and LMB/RMB key presses with CPS counters.",
        KeystrokesHud::new
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Widget scale.")
        .defaultValue(1.0)
        .range(0.6, 2.5)
        .sliderRange(0.75, 2.0)
        .build()
    );

    private final Setting<Boolean> mouseButtons = sgGeneral.add(new BoolSetting.Builder()
        .name("mouse-buttons")
        .description("Shows LMB and RMB tiles with live CPS.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> spaceButton = sgGeneral.add(new BoolSetting.Builder()
        .name("space-button")
        .description("Shows a wide Jump / Space bar at the bottom.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> idleBg = sgColors.add(new ColorSetting.Builder()
        .name("idle-background")
        .description("Tile background color when not pressed.")
        .defaultValue(new SettingColor(14, 16, 24, 170))
        .build()
    );

    private final Setting<SettingColor> pressedBg = sgColors.add(new ColorSetting.Builder()
        .name("pressed-background")
        .description("Tile background color when pressed.")
        .defaultValue(new SettingColor(135, 95, 255, 215))
        .build()
    );

    private final Setting<SettingColor> textColor = sgColors.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Key label text color.")
        .defaultValue(new SettingColor(245, 245, 255, 255))
        .build()
    );

    private final Setting<SettingColor> pressedTextColor = sgColors.add(new ColorSetting.Builder()
        .name("pressed-text-color")
        .description("Key label text color when pressed.")
        .defaultValue(new SettingColor(255, 255, 255, 255))
        .build()
    );

    private final Deque<Long> leftClicks = new ArrayDeque<>();
    private final Deque<Long> rightClicks = new ArrayDeque<>();
    private boolean subscribed;

    public KeystrokesHud() {
        super(INFO);
    }

    @Override
    public void tick(HudRenderer renderer) {
        if (!subscribed) {
            Psychic.EVENT_BUS.subscribe(this);
            subscribed = true;
        }

        double s = scale.get();
        double keySize = 24.0 * s;
        double gap = 2.0 * s;
        double w = keySize * 3.0 + gap * 2.0;
        double h = keySize * 2.0 + gap;
        if (mouseButtons.get()) h += gap + 20.0 * s;
        if (spaceButton.get()) h += gap + 14.0 * s;

        setSize(w, h);
    }

    @EventHandler
    private void onMouseClick(MouseClickEvent event) {
        if (event.action != KeyAction.Press) return;
        long now = System.currentTimeMillis();
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            synchronized (leftClicks) {
                leftClicks.addLast(now);
            }
        } else if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            synchronized (rightClicks) {
                rightClicks.addLast(now);
            }
        }
    }

    private int countRecent(Deque<Long> deque, long now) {
        synchronized (deque) {
            while (!deque.isEmpty() && now - deque.peekFirst() > 1000L) {
                deque.removeFirst();
            }
            return deque.size();
        }
    }

    @Override
    public void render(HudRenderer renderer) {
        double s = scale.get();
        double keySize = 24.0 * s;
        double gap = 2.0 * s;
        double totalW = keySize * 3.0 + gap * 2.0;

        boolean up = mc.options != null && mc.options.keyUp.isDown();
        boolean left = mc.options != null && mc.options.keyLeft.isDown();
        boolean down = mc.options != null && mc.options.keyDown.isDown();
        boolean right = mc.options != null && mc.options.keyRight.isDown();
        boolean jump = mc.options != null && mc.options.keyJump.isDown();
        boolean lmb = mc.options != null && mc.options.keyAttack.isDown();
        boolean rmb = mc.options != null && mc.options.keyUse.isDown();

        // Row 1: W
        drawKey(renderer, this.x + keySize + gap, this.y, keySize, keySize, "W", null, up, s);

        // Row 2: A S D
        double row2Y = this.y + keySize + gap;
        drawKey(renderer, this.x, row2Y, keySize, keySize, "A", null, left, s);
        drawKey(renderer, this.x + keySize + gap, row2Y, keySize, keySize, "S", null, down, s);
        drawKey(renderer, this.x + (keySize + gap) * 2.0, row2Y, keySize, keySize, "D", null, right, s);

        double curY = row2Y + keySize + gap;

        // Row 3: LMB / RMB with live CPS
        if (mouseButtons.get()) {
            long now = System.currentTimeMillis();
            int lCps = countRecent(leftClicks, now);
            int rCps = countRecent(rightClicks, now);
            double btnW = (totalW - gap) / 2.0;
            double btnH = 20.0 * s;
            drawKey(renderer, this.x, curY, btnW, btnH, "LMB", lCps + " CPS", lmb, s * 0.85);
            drawKey(renderer, this.x + btnW + gap, curY, btnW, btnH, "RMB", rCps + " CPS", rmb, s * 0.85);
            curY += btnH + gap;
        }

        // Row 4: Space
        if (spaceButton.get()) {
            double spaceH = 14.0 * s;
            drawKey(renderer, this.x, curY, totalW, spaceH, "━━━", null, jump, s * 0.85);
        }
    }

    private void drawKey(HudRenderer renderer, double x, double y, double w, double h, String label, String sub, boolean pressed, double textScale) {
        Color bg = pressed ? pressedBg.get() : idleBg.get();
        Color fg = pressed ? pressedTextColor.get() : textColor.get();
        renderer.quad(x, y, w, h, bg);

        if (sub == null) {
            double tw = renderer.textWidth(label, true, textScale);
            double th = renderer.textHeight(true, textScale);
            renderer.text(label, x + (w - tw) / 2.0, y + (h - th) / 2.0, fg, true, textScale);
        } else {
            double subScale = textScale * 0.72;
            double lw = renderer.textWidth(label, true, textScale);
            double lh = renderer.textHeight(true, textScale);
            double sw = renderer.textWidth(sub, true, subScale);
            double sh = renderer.textHeight(true, subScale);
            double totalH = lh + sh + 1.0;
            double startY = y + (h - totalH) / 2.0;
            renderer.text(label, x + (w - lw) / 2.0, startY, fg, true, textScale);
            renderer.text(sub, x + (w - sw) / 2.0, startY + lh + 1.0, fg, true, subScale);
        }
    }
}
