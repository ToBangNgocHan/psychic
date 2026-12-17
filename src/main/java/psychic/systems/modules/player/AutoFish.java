/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-style AFK survival fishing: splash-sound backup detection,
 * configurable anti-break durability, inventory rod refill, stuck-cast timeout recast,
 * anti-AFK micro-aim jitter, AutoEat pause, and catch counter.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.mixin.FishingHookAccessor;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.Utils;
import psychic.utils.player.InvUtils;
import psychic.utils.player.SlotUtils;
import psychic.utils.world.TickRate;

@NullMarked
public class AutoFish extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSafety = settings.createGroup("AFK & Safety");

    private final Setting<Boolean> autoSwitch = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-switch")
        .description("Automatically switches to the best fishing rod in your hotbar.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> inventoryRefill = sgGeneral.add(new BoolSetting.Builder()
        .name("inventory-refill")
        .description("Pulls a fresh fishing rod from your main inventory when hotbar rods run out or hit anti-break.")
        .defaultValue(true)
        .visible(autoSwitch::get)
        .build()
    );

    private final Setting<Boolean> antiBreak = sgGeneral.add(new BoolSetting.Builder()
        .name("anti-break")
        .description("Avoids using fishing rods at or below the minimum durability threshold.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> antiBreakDurability = sgGeneral.add(new IntSetting.Builder()
        .name("min-durability")
        .description("Minimum remaining durability required to keep using a fishing rod.")
        .defaultValue(3)
        .range(1, 20)
        .sliderRange(1, 10)
        .visible(antiBreak::get)
        .build()
    );

    private final Setting<Boolean> autoCast = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-cast")
        .description("Automatically casts the fishing rod.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> castDelay = sgGeneral.add(new IntSetting.Builder()
        .name("cast-delay")
        .description("How long to wait between recasts in ticks.")
        .defaultValue(14)
        .min(1)
        .sliderMax(60)
        .build()
    );

    private final Setting<Integer> castDelayVariance = sgGeneral.add(new IntSetting.Builder()
        .name("cast-delay-variance")
        .description("Maximum amount of randomness added to cast delay.")
        .defaultValue(3)
        .min(0)
        .sliderMax(30)
        .build()
    );

    private final Setting<Integer> catchDelay = sgGeneral.add(new IntSetting.Builder()
        .name("catch-delay")
        .description("How long to wait after hooking a fish to reel it in.")
        .defaultValue(6)
        .min(1)
        .sliderMax(20)
        .build()
    );

    private final Setting<Integer> catchDelayVariance = sgGeneral.add(new IntSetting.Builder()
        .name("catch-delay-variance")
        .description("Maximum amount of randomness added to catch delay.")
        .defaultValue(2)
        .min(0)
        .sliderMax(10)
        .build()
    );

    // AFK & Safety

    private final Setting<Boolean> soundBackup = sgSafety.add(new BoolSetting.Builder()
        .name("sound-detection")
        .description("Uses splash sound packets near the bobber as backup bite detection.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> timeoutSeconds = sgSafety.add(new IntSetting.Builder()
        .name("timeout-recast")
        .description("Reels in and recasts if no bite occurs after this many seconds (0 to disable).")
        .defaultValue(45)
        .range(0, 120)
        .sliderRange(0, 90)
        .build()
    );

    private final Setting<Boolean> pauseOnEat = sgSafety.add(new BoolSetting.Builder()
        .name("pause-on-eat")
        .description("Pauses casting while AutoEat or AutoGap is eating.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> antiAfk = sgSafety.add(new BoolSetting.Builder()
        .name("anti-afk")
        .description("Applies subtle randomized yaw/pitch micro-jitter between casts.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> antiAfkRange = sgSafety.add(new DoubleSetting.Builder()
        .name("anti-afk-range")
        .description("Maximum rotation offset (degrees) around your starting aim.")
        .defaultValue(1.5)
        .range(0.3, 6.0)
        .sliderRange(0.5, 4.0)
        .decimalPlaces(1)
        .visible(antiAfk::get)
        .build()
    );

    private enum State {
        IDLE,
        WAITING_FOR_BITE,
        WAITING_TO_REEL
    }

    private State state = State.IDLE;
    private double castDelayLeft = 0.0;
    private double catchDelayLeft = 0.0;
    private int waitTicks = 0;
    private int catches = 0;
    private float anchorYaw;
    private float anchorPitch;
    private boolean hasAnchor;

    public AutoFish() {
        super(Categories.Player, "fish", "Automatically fishes with sound backup, rod refill, timeout recast, and anti-AFK.", "auto-fish");
    }

    @Override
    public void onActivate() {
        state = State.IDLE;
        castDelayLeft = 0.0;
        catchDelayLeft = 0.0;
        waitTicks = 0;
        catches = 0;
        hasAnchor = false;
        if (mc.player != null) {
            anchorYaw = mc.player.getYRot();
            anchorPitch = mc.player.getXRot();
            hasAnchor = true;
        }
    }

    @Override
    public void onDeactivate() {
        state = State.IDLE;
        hasAnchor = false;
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!soundBackup.get() || state != State.WAITING_FOR_BITE) return;
        if (mc.player == null || mc.player.fishing == null) return;
        if (!(event.packet instanceof ClientboundSoundPacket packet)) return;
        if (packet.getSound().value() != SoundEvents.FISHING_BOBBER_SPLASH) return;

        FishingHook hook = mc.player.fishing;
        double dx = packet.getX() - hook.getX();
        double dy = packet.getY() - hook.getY();
        double dz = packet.getZ() - hook.getZ();
        if (dx * dx + dy * dy + dz * dz <= 12.25) {
            catchDelayLeft = randomizeDelay(catchDelay.get(), catchDelayVariance.get());
            state = State.WAITING_TO_REEL;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.gameMode == null) return;

        if (!hasAnchor) {
            anchorYaw = mc.player.getYRot();
            anchorPitch = mc.player.getXRot();
            hasAnchor = true;
        }

        if (pauseOnEat.get()) {
            AutoEat autoEat = Modules.get().get(AutoEat.class);
            AutoGap autoGap = Modules.get().get(AutoGap.class);
            if ((autoEat != null && autoEat.eating) || (autoGap != null && autoGap.isEating())) return;
        }

        if (mc.player.fishing != null) handleFishing();
        else handleIdle();
    }

    private void handleIdle() {
        if (state != State.IDLE) state = State.IDLE;
        waitTicks = 0;

        RodCandidate candidate = findBestRodCandidate();
        if (candidate == null) return;
        if (!prepareRod(candidate)) return;
        if (!autoCast.get()) return;

        if (castDelayLeft > 0) {
            castDelayLeft -= TickRate.INSTANCE.getTickRate() / 20.0;
            return;
        }

        if (antiAfk.get()) {
            float range = antiAfkRange.get().floatValue();
            float yawOffset = (float) Utils.random(-range, range);
            float pitchOffset = (float) Utils.random(-range * 0.6, range * 0.6);
            mc.player.setYRot(anchorYaw + yawOffset);
            mc.player.setXRot(Math.clamp(anchorPitch + pitchOffset, -89.0f, 89.0f));
        }

        cast();
    }

    private void handleFishing() {
        switch (state) {
            case IDLE -> {
                state = State.WAITING_FOR_BITE;
                waitTicks = 0;
            }
            case WAITING_FOR_BITE -> {
                waitTicks++;

                if (mc.player.fishing.getHookedIn() != null) {
                    reel(false);
                    return;
                }

                int timeout = timeoutSeconds.get();
                if (timeout > 0 && waitTicks >= timeout * 20) {
                    reel(false);
                    return;
                }

                if (mc.player.fishing.currentState != FishingHook.FishHookState.BOBBING) return;
                if (((FishingHookAccessor) mc.player.fishing).meteor$hasCaughtFish()) {
                    catchDelayLeft = randomizeDelay(catchDelay.get(), catchDelayVariance.get());
                    state = State.WAITING_TO_REEL;
                }
            }
            case WAITING_TO_REEL -> {
                if (mc.player.fishing.getHookedIn() != null) {
                    reel(false);
                    return;
                }

                if (catchDelayLeft > 0) {
                    catchDelayLeft -= TickRate.INSTANCE.getTickRate() / 20.0;
                    return;
                }

                reel(true);
            }
        }
    }

    private void cast() {
        if (useRod()) {
            state = State.WAITING_FOR_BITE;
            waitTicks = 0;
        }
    }

    private void reel(boolean caught) {
        if (useRod()) {
            state = State.IDLE;
            waitTicks = 0;
            if (caught) catches++;
        }
    }

    private boolean useRod() {
        RodCandidate candidate = findBestRodCandidate();
        if (candidate == null) return false;
        if (!prepareRod(candidate)) return false;

        mc.gameMode.useItem(mc.player, candidate.hand());
        castDelayLeft = randomizeDelay(castDelay.get(), castDelayVariance.get());
        return true;
    }

    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    private boolean prepareRod(RodCandidate candidate) {
        if (candidate.hand() == InteractionHand.OFF_HAND) return true;
        if (candidate.hotbarSlot() == mc.player.getInventory().getSelectedSlot()) return true;
        if (!autoSwitch.get()) return false;

        InvUtils.swap(candidate.hotbarSlot(), false);
        return candidate.hotbarSlot() == mc.player.getInventory().getSelectedSlot();
    }

    private boolean isUsableRod(ItemStack stack) {
        if (!(stack.getItem() instanceof FishingRodItem)) return false;
        if (!antiBreak.get()) return true;
        int remaining = stack.getMaxDamage() - stack.getDamageValue();
        return remaining > antiBreakDurability.get();
    }

    private int scoreRod(ItemStack stack) {
        int score = 0;

        score += Utils.getEnchantmentLevel(stack, Enchantments.LUCK_OF_THE_SEA) * 2;
        score += Utils.getEnchantmentLevel(stack, Enchantments.LURE) * 2;
        score += Utils.getEnchantmentLevel(stack, Enchantments.MENDING);
        score += Utils.getEnchantmentLevel(stack, Enchantments.UNBREAKING);

        return score;
    }

    private @Nullable RodCandidate findBestRodCandidate() {
        int selectedSlot = mc.player.getInventory().getSelectedSlot();
        RodCandidate best = null;

        ItemStack mainHandStack = mc.player.getMainHandItem();
        if (isUsableRod(mainHandStack)) {
            best = new RodCandidate(InteractionHand.MAIN_HAND, selectedSlot, scoreRod(mainHandStack));
        }

        for (int i = 0; i < 9; i++) {
            if (i == selectedSlot) continue;

            ItemStack stack = mc.player.getInventory().getItem(i);
            if (!isUsableRod(stack)) continue;

            int score = scoreRod(stack);
            if (best == null || score > best.score()) {
                best = new RodCandidate(InteractionHand.MAIN_HAND, i, score);
            }
        }

        ItemStack offhandStack = mc.player.getOffhandItem();
        if (isUsableRod(offhandStack)) {
            int score = scoreRod(offhandStack);
            if (best == null || score > best.score()) {
                best = new RodCandidate(InteractionHand.OFF_HAND, -1, score);
            }
        }

        // Pull a fresh rod from main inventory if none found in hotbar/offhand
        if (best == null && autoSwitch.get() && inventoryRefill.get()) {
            int invBestSlot = -1;
            int invBestScore = -1;
            for (int i = SlotUtils.MAIN_START; i <= SlotUtils.MAIN_END; i++) {
                ItemStack stack = mc.player.getInventory().getItem(i);
                if (!isUsableRod(stack)) continue;
                int score = scoreRod(stack);
                if (invBestSlot == -1 || score > invBestScore) {
                    invBestSlot = i;
                    invBestScore = score;
                }
            }
            if (invBestSlot != -1) {
                int targetHotbar = InvUtils.find(ItemStack::isEmpty, SlotUtils.HOTBAR_START, SlotUtils.HOTBAR_END).slot();
                if (targetHotbar == -1) targetHotbar = selectedSlot;
                InvUtils.move().from(invBestSlot).toHotbar(targetHotbar);
                return new RodCandidate(InteractionHand.MAIN_HAND, targetHotbar, invBestScore);
            }
        }

        return best;
    }

    @Override
    public @Nullable String getInfoString() {
        return catches > 0 ? Integer.toString(catches) : null;
    }

    private record RodCandidate(InteractionHand hand, int hotbarSlot, int score) {
    }

    private double randomizeDelay(int delay, int variance) {
        if (variance == 0) return delay;

        double scale = Math.sqrt(-2 * Math.log(Utils.random(0.0001, 1.0)));
        double angle = Math.TAU * Utils.random(0.0, 1.0);
        double norm = scale * Math.cos(angle);

        final double MAX_SD = 3.0;
        norm = Math.clamp(norm, -MAX_SD, MAX_SD) / MAX_SD;

        delay += Math.round((float) (norm * variance));
        return Math.max(1, delay);
    }
}
