/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.combat;

import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.mixin.AbstractContainerScreenAccessor;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.misc.TickJitter;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.render.NotificationManager;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;

import java.util.concurrent.ThreadLocalRandom;

public class AutoTotem extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Determines when to hold a totem, strict will always hold.")
        .defaultValue(Mode.Smart)
        .build()
    );

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("delay")
        .description("The ticks between slot movements.")
        .defaultValue(0)
        .min(0)
        .build()
    );

    private final Setting<Integer> health = sgGeneral.add(new IntSetting.Builder()
        .name("health")
        .description("The health to hold a totem at.")
        .defaultValue(10)
        .range(0, 36)
        .sliderMax(36)
        .visible(() -> mode.get() == Mode.Smart)
        .build()
    );

    private final Setting<Boolean> elytra = sgGeneral.add(new BoolSetting.Builder()
        .name("elytra")
        .description("Will always hold a totem when flying with elytra.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Smart)
        .build()
    );

    private final Setting<Boolean> fall = sgGeneral.add(new BoolSetting.Builder()
        .name("fall")
        .description("Will hold a totem when fall damage could kill you.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Smart)
        .build()
    );

    private final Setting<Boolean> explosion = sgGeneral.add(new BoolSetting.Builder()
        .name("explosion")
        .description("Will hold a totem when explosion damage could kill you.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Smart)
        .build()
    );

    private final Setting<Boolean> instantRefill = sgGeneral.add(new BoolSetting.Builder()
        .name("instant-refill")
        .description("Immediately moves a new totem to your offhand when a totem pop packet is received.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> legitRefillDelayMs = sgGeneral.add(new IntSetting.Builder()
        .name("refill-delay-ms")
        .description("Humanized reaction delay (ms) after a totem pops before swapping a new totem.")
        .defaultValue(90)
        .range(0, 400)
        .sliderRange(0, 250)
        .visible(() -> !instantRefill.get())
        .build()
    );

    private final Setting<Boolean> hotbarFirst = sgGeneral.add(new BoolSetting.Builder()
        .name("hotbar-first")
        .description("Prioritizes totems in your hotbar before moving from inner inventory.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> onlyWhenStill = sgGeneral.add(new BoolSetting.Builder()
        .name("only-when-still")
        .description("Only moves totems from inner inventory when stationary (anti-cheat safe).")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> rightClickGapple = sgGeneral.add(new BoolSetting.Builder()
        .name("right-click-gapple")
        .description("Temporarily equips a golden apple in offhand when holding a sword/axe and right-clicking at safe HP.")
        .defaultValue(false)
        .visible(() -> mode.get() == Mode.Smart)
        .build()
    );

    private final Setting<Integer> lowTotemAlert = sgGeneral.add(new IntSetting.Builder()
        .name("low-totem-alert")
        .description("Triggers a warning toast when remaining totems drop to or below this count (0 to disable).")
        .defaultValue(2)
        .range(0, 10)
        .sliderRange(0, 6)
        .build()
    );

    private final Setting<Boolean> doubleHand = sgGeneral.add(new BoolSetting.Builder()
        .name("double-hand")
        .description("Anubis-style DoubleHand: swaps mainhand to a backup totem when lethal danger is detected and restores your slot once safe.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> doubleHandHealth = sgGeneral.add(new DoubleSetting.Builder()
        .name("double-hand-health")
        .description("Effective health threshold at which DoubleHand holds a backup totem in your mainhand.")
        .defaultValue(8.0)
        .range(2.0, 20.0)
        .sliderRange(4.0, 16.0)
        .visible(doubleHand::get)
        .build()
    );

    private final Setting<Boolean> hoverTotem = sgGeneral.add(new BoolSetting.Builder()
        .name("hover-totem")
        .description("Anubis-style HoverTotem: moves a totem to your offhand when your inventory cursor hovers over it.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> hoverDelay = sgGeneral.add(new IntSetting.Builder()
        .name("hover-delay")
        .description("Base tick delay before HoverTotem swaps a hovered totem.")
        .defaultValue(1)
        .range(0, 8)
        .sliderRange(0, 4)
        .visible(hoverTotem::get)
        .build()
    );

    public boolean locked;
    private int totems, ticks;
    private int lastWarnedCount = -1;
    private long refillBlockedUntil;
    private int doubleHandPrevSlot = -1;
    private int hoverTimer;

    public AutoTotem() {
        super(Categories.Combat, "totem", "Automatically equips a totem in your offhand.", "auto-totem");
    }

    @Override
    public void onDeactivate() {
        restoreDoubleHand();
        hoverTimer = 0;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;

        // Anubis-style HoverTotem while inventory screen is open
        if (hoverTotem.get() && mc.gui.screen() instanceof AbstractContainerScreen<?> containerScreen
            && mc.player.getOffhandItem().getItem() != Items.TOTEM_OF_UNDYING) {
            Slot hovered = ((AbstractContainerScreenAccessor) containerScreen).meteor$getHoveredSlot();
            if (hovered != null && hovered.hasItem() && hovered.getItem().is(Items.TOTEM_OF_UNDYING)) {
                if (hoverTimer <= 0) {
                    InvUtils.move().fromId(hovered.index).toOffhand();
                    hoverTimer = TickJitter.apply(hoverDelay.get());
                } else {
                    hoverTimer--;
                }
            } else {
                hoverTimer = 0;
            }
        } else {
            hoverTimer = 0;
        }

        FindItemResult hotbarTotem = hotbarFirst.get() ? InvUtils.findInHotbar(Items.TOTEM_OF_UNDYING) : new FindItemResult(-1, 0);
        FindItemResult allTotems = InvUtils.find(Items.TOTEM_OF_UNDYING);
        FindItemResult result = hotbarTotem.found() ? hotbarTotem : allTotems;
        totems = allTotems.count();

        // Anubis-style DoubleHand backup totem in mainhand under extreme lethal threat
        if (doubleHand.get()) {
            double effectiveHp = mc.player.getHealth() + mc.player.getAbsorptionAmount() - PlayerUtils.possibleHealthReductions(explosion.get(), fall.get());
            boolean lethalDanger = effectiveHp <= doubleHandHealth.get();
            if (lethalDanger) {
                FindItemResult mainTotem = InvUtils.find(stack -> stack.is(Items.TOTEM_OF_UNDYING), 0, 8);
                if (mainTotem.found() && mc.player.getInventory().getSelectedSlot() != mainTotem.slot()) {
                    if (doubleHandPrevSlot == -1) doubleHandPrevSlot = mc.player.getInventory().getSelectedSlot();
                    InvUtils.swap(mainTotem.slot(), false);
                }
            } else if (doubleHandPrevSlot != -1 && effectiveHp > doubleHandHealth.get() + 2.0) {
                restoreDoubleHand();
            }
        } else if (doubleHandPrevSlot != -1) {
            restoreDoubleHand();
        }

        if (totems <= 0) locked = false;
        else if (ticks >= delay.get() && System.currentTimeMillis() >= refillBlockedUntil) {
            boolean low = mc.player.getHealth() + mc.player.getAbsorptionAmount() - PlayerUtils.possibleHealthReductions(explosion.get(), fall.get()) <= health.get();
            boolean ely = elytra.get() && mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA && mc.player.isFallFlying();

            locked = mode.get() == Mode.Strict || (mode.get() == Mode.Smart && (low || ely));

            if (locked && mc.player.getOffhandItem().getItem() != Items.TOTEM_OF_UNDYING) {
                boolean fromInnerInventory = !result.isHotbar() && !result.isOffhand();
                if (!onlyWhenStill.get() || !fromInnerInventory || !PlayerUtils.isMoving()) {
                    InvUtils.move().from(result.slot()).toOffhand();
                }
            } else if (!locked && rightClickGapple.get() && mc.options.keyUse.isDown()
                && (mc.player.getMainHandItem().is(ItemTags.SWORDS) || mc.player.getMainHandItem().is(ItemTags.AXES))
                && mc.player.getOffhandItem().getItem() != Items.ENCHANTED_GOLDEN_APPLE
                && mc.player.getOffhandItem().getItem() != Items.GOLDEN_APPLE) {
                FindItemResult gapple = InvUtils.find(Items.ENCHANTED_GOLDEN_APPLE);
                if (!gapple.found()) gapple = InvUtils.find(Items.GOLDEN_APPLE);
                if (gapple.found()) InvUtils.move().from(gapple.slot()).toOffhand();
            }

            if (lowTotemAlert.get() > 0 && totems <= lowTotemAlert.get() && totems != lastWarnedCount) {
                lastWarnedCount = totems;
                NotificationManager.post("AutoTotem", "Low totems remaining: " + totems, NotificationManager.Type.WARNING, 3000L);
            } else if (totems > lowTotemAlert.get()) {
                lastWarnedCount = -1;
            }

            ticks = 0;
            return;
        }

        ticks++;
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onReceivePacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundEntityEventPacket p)) return;
        if (p.getEventId() != EntityEvent.PROTECTED_FROM_DEATH) return;

        Entity entity = p.getEntity(mc.level);
        if (entity == null || !(entity.equals(mc.player))) return;

        ticks = 0;
        if (instantRefill.get()) {
            mc.execute(() -> {
                if (mc.player == null) return;
                FindItemResult result = hotbarFirst.get() ? InvUtils.findInHotbar(Items.TOTEM_OF_UNDYING) : new FindItemResult(-1, 0);
                if (!result.found()) result = InvUtils.find(Items.TOTEM_OF_UNDYING);
                if (result.found() && mc.player.getOffhandItem().getItem() != Items.TOTEM_OF_UNDYING) {
                    InvUtils.move().from(result.slot()).toOffhand();
                }
            });
        } else if (legitRefillDelayMs.get() > 0) {
            int base = legitRefillDelayMs.get();
            long jitter = ThreadLocalRandom.current().nextInt(base / 2 + 1);
            refillBlockedUntil = System.currentTimeMillis() + base + jitter;
        }
    }

    private void restoreDoubleHand() {
        if (doubleHandPrevSlot >= 0 && doubleHandPrevSlot < 9 && mc.player != null) {
            InvUtils.swap(doubleHandPrevSlot, false);
        }
        doubleHandPrevSlot = -1;
    }

    public boolean isLocked() {
        return isActive() && locked;
    }

    @Override
    public String getInfoString() {
        return String.valueOf(totems);
    }

    public enum Mode {
        Smart,
        Strict
    }
}
