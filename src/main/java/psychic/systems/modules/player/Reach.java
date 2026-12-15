/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with humanized randomized reach range and legit safety checks.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import psychic.events.world.TickEvent;
import psychic.gui.GuiTheme;
import psychic.gui.widgets.WWidget;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.Utils;

import java.util.concurrent.ThreadLocalRandom;

public class Reach extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgLegit = settings.createGroup("Legit");

    private final Setting<Double> blockReach = sgGeneral.add(new DoubleSetting.Builder()
        .name("extra-block-reach")
        .description("The distance to add to your block reach.")
        .defaultValue(0.0)
        .min(0.0)
        .sliderMax(1.0)
        .build()
    );

    private final Setting<Double> minEntityReach = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-entity-reach")
        .description("Minimum extra entity reach added per roll.")
        .defaultValue(0.05)
        .min(0.0)
        .sliderMax(1.0)
        .build()
    );

    private final Setting<Double> entityReach = sgGeneral.add(new DoubleSetting.Builder()
        .name("extra-entity-reach")
        .description("Maximum extra entity reach added per roll.")
        .defaultValue(0.2)
        .min(0.0)
        .sliderMax(1.0)
        .build()
    );

    private final Setting<Integer> chance = sgLegit.add(new IntSetting.Builder()
        .name("chance")
        .description("Probability (%) that extra entity reach applies on each tick/swing.")
        .defaultValue(85)
        .range(1, 100)
        .sliderRange(20, 100)
        .build()
    );

    private final Setting<Boolean> onlySprinting = sgLegit.add(new BoolSetting.Builder()
        .name("only-sprinting")
        .description("Only applies extra entity reach while sprinting.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> disableInWater = sgLegit.add(new BoolSetting.Builder()
        .name("disable-in-water")
        .description("Disables extra entity reach while in water or lava.")
        .defaultValue(true)
        .build()
    );

    private double currentEntityReach;

    public Reach() {
        super(Categories.Player, "reach", "Subtly extends interaction reach with randomized legit variance.");
    }

    @Override
    public void onActivate() {
        rollReach();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        rollReach();
    }

    private void rollReach() {
        if (mc.player == null) {
            currentEntityReach = 0;
            return;
        }
        if (onlySprinting.get() && !mc.player.isSprinting()) {
            currentEntityReach = 0;
            return;
        }
        if (disableInWater.get() && (mc.player.isInWater() || mc.player.isInLava())) {
            currentEntityReach = 0;
            return;
        }
        if (chance.get() < 100 && ThreadLocalRandom.current().nextInt(100) >= chance.get()) {
            currentEntityReach = 0;
            return;
        }

        double lo = Math.min(minEntityReach.get(), entityReach.get());
        double hi = Math.max(minEntityReach.get(), entityReach.get());
        currentEntityReach = hi > lo ? ThreadLocalRandom.current().nextDouble(lo, hi) : lo;
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        return theme.label("Tip: Keep extra entity reach between 0.05 and 0.25 with 75-90% chance for hard-to-detect closet play.", Utils.getWindowWidth() / 3.0);
    }

    public double blockReach() {
        return isActive() ? blockReach.get() : 0;
    }

    public double entityReach() {
        return isActive() ? currentEntityReach : 0;
    }

    @Override
    public String getInfoString() {
        return String.format("+%.2f", entityReach.get());
    }
}
