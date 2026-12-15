/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with LiquidBounce-inspired humanized CPS click patterns.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.HitResult;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.Utils;

import java.util.concurrent.ThreadLocalRandom;

public class AutoClicker extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgLeft = settings.createGroup("Left Click");
    private final SettingGroup sgRight = settings.createGroup("Right Click");

    private final Setting<Boolean> inScreens = sgGeneral.add(new BoolSetting.Builder()
        .name("while-in-screens")
        .description("Whether to click while a screen is open.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> onlyWhileHolding = sgGeneral.add(new BoolSetting.Builder()
        .name("only-while-holding")
        .description("Only auto-clicks while you hold the corresponding mouse button.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ClickPattern> clickPattern = sgGeneral.add(new EnumSetting.Builder<ClickPattern>()
        .name("click-pattern")
        .description("Humanized click interval distribution inspired by LiquidBounce.")
        .defaultValue(ClickPattern.Gaussian)
        .build()
    );

    // Left Click

    private final Setting<Mode> leftClickMode = sgLeft.add(new EnumSetting.Builder<Mode>()
        .name("mode-left")
        .description("The method of clicking for left clicks.")
        .defaultValue(Mode.Press)
        .build()
    );

    private final Setting<Integer> leftMinCps = sgLeft.add(new IntSetting.Builder()
        .name("min-cps-left")
        .description("Minimum left clicks per second.")
        .defaultValue(9)
        .range(1, 20)
        .sliderRange(1, 20)
        .visible(() -> leftClickMode.get() == Mode.Press)
        .build()
    );

    private final Setting<Integer> leftMaxCps = sgLeft.add(new IntSetting.Builder()
        .name("max-cps-left")
        .description("Maximum left clicks per second.")
        .defaultValue(13)
        .range(1, 20)
        .sliderRange(1, 20)
        .visible(() -> leftClickMode.get() == Mode.Press)
        .build()
    );

    private final Setting<Boolean> weaponOnly = sgLeft.add(new BoolSetting.Builder()
        .name("weapon-only")
        .description("Only left-clicks while holding a melee weapon.")
        .defaultValue(false)
        .visible(() -> leftClickMode.get() != Mode.Disabled)
        .build()
    );

    private final Setting<Boolean> pauseOnBlock = sgLeft.add(new BoolSetting.Builder()
        .name("pause-on-block")
        .description("Pauses left-clicking while aiming at a block so you can mine normally.")
        .defaultValue(true)
        .visible(() -> leftClickMode.get() == Mode.Press)
        .build()
    );

    // Right Click

    private final Setting<Mode> rightClickMode = sgRight.add(new EnumSetting.Builder<Mode>()
        .name("mode-right")
        .description("The method of clicking for right clicks.")
        .defaultValue(Mode.Disabled)
        .build()
    );

    private final Setting<Integer> rightMinCps = sgRight.add(new IntSetting.Builder()
        .name("min-cps-right")
        .description("Minimum right clicks per second.")
        .defaultValue(8)
        .range(1, 20)
        .sliderRange(1, 20)
        .visible(() -> rightClickMode.get() == Mode.Press)
        .build()
    );

    private final Setting<Integer> rightMaxCps = sgRight.add(new IntSetting.Builder()
        .name("max-cps-right")
        .description("Maximum right clicks per second.")
        .defaultValue(12)
        .range(1, 20)
        .sliderRange(1, 20)
        .visible(() -> rightClickMode.get() == Mode.Press)
        .build()
    );

    private long nextLeftClickMs;
    private long nextRightClickMs;

    public AutoClicker() {
        super(Categories.Player, "clicker", "Automatically clicks with humanized CPS curves.", "auto-clicker");
    }

    @Override
    public void onActivate() {
        nextLeftClickMs = 0L;
        nextRightClickMs = 0L;
    }

    @Override
    public void onDeactivate() {
        if (leftClickMode.get() == Mode.Hold) mc.options.keyAttack.setDown(false);
        if (rightClickMode.get() == Mode.Hold) mc.options.keyUse.setDown(false);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) return;
        if (!inScreens.get() && mc.gui.screen() != null) return;

        long now = System.currentTimeMillis();

        // Left click
        switch (leftClickMode.get()) {
            case Disabled -> {
            }
            case Hold -> {
                if (!weaponOnly.get() || isHoldingWeapon()) mc.options.keyAttack.setDown(true);
            }
            case Press -> {
                boolean allowed = (!onlyWhileHolding.get() || mc.options.keyAttack.isDown())
                    && (!weaponOnly.get() || isHoldingWeapon())
                    && (!pauseOnBlock.get() || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.BLOCK);

                if (allowed && now >= nextLeftClickMs) {
                    Utils.leftClick();
                    nextLeftClickMs = now + computeDelayMs(leftMinCps.get(), leftMaxCps.get());
                }
            }
        }

        // Right click
        switch (rightClickMode.get()) {
            case Disabled -> {
            }
            case Hold -> mc.options.keyUse.setDown(true);
            case Press -> {
                boolean allowed = !onlyWhileHolding.get() || mc.options.keyUse.isDown();
                if (allowed && now >= nextRightClickMs) {
                    Utils.rightClick();
                    nextRightClickMs = now + computeDelayMs(rightMinCps.get(), rightMaxCps.get());
                }
            }
        }
    }

    private long computeDelayMs(int minCps, int maxCps) {
        int lo = Math.max(1, Math.min(minCps, maxCps));
        int hi = Math.max(lo, Math.max(minCps, maxCps));

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double cps;

        if (lo == hi) {
            cps = lo;
        } else {
            cps = switch (clickPattern.get()) {
                case Uniform -> rng.nextDouble(lo, hi);
                case Gaussian -> {
                    double mean = (lo + hi) * 0.5;
                    double stdDev = (hi - lo) * 0.25;
                    double sample = mean + rng.nextGaussian() * stdDev;
                    yield Math.max(lo, Math.min(hi, sample));
                }
                case Butterfly -> {
                    // Occasional short double-click burst with natural recovery gap
                    double base = rng.nextDouble(lo, hi);
                    yield rng.nextDouble() < 0.22 ? Math.min(20.0, base * 1.25) : base * 0.92;
                }
            };
        }

        return Math.max(45L, Math.round(1000.0 / Math.max(1.0, cps)));
    }

    private boolean isHoldingWeapon() {
        ItemStack stack = mc.player.getMainHandItem();
        return stack.is(ItemTags.SWORDS)
            || stack.is(ItemTags.AXES)
            || stack.getItem() instanceof MaceItem
            || stack.getItem() instanceof TridentItem;
    }

    @Override
    public String getInfoString() {
        if (leftClickMode.get() == Mode.Press) {
            return leftMinCps.get() + "-" + leftMaxCps.get() + " CPS";
        }
        return clickPattern.get().name();
    }

    public enum Mode {
        Disabled,
        Hold,
        Press
    }

    public enum ClickPattern {
        Gaussian,
        Uniform,
        Butterfly
    }
}
