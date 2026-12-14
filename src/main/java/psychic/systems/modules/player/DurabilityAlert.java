/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's DurabilityAlert.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.ChatUtils;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class DurabilityAlert extends Module {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> threshold = sgGeneral.add(new IntSetting.Builder()
        .name("threshold")
        .description("Armor durability percentage below which to alert.")
        .defaultValue(20)
        .range(1, 90)
        .sliderRange(5, 50)
        .build()
    );

    private final Setting<Integer> cooldownSeconds = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown")
        .description("Seconds between repeated alerts for the same armor piece.")
        .defaultValue(15)
        .min(1)
        .sliderRange(5, 60)
        .build()
    );

    private final Setting<Boolean> playSound = sgGeneral.add(new BoolSetting.Builder()
        .name("play-sound")
        .description("Plays a warning sound when your armor is low.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> warnFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("warn-friends")
        .description("Messages nearby friends via /msg when their armor is low.")
        .defaultValue(false)
        .build()
    );

    private final Map<EquipmentSlot, Long> selfAlertTimes = new EnumMap<>(EquipmentSlot.class);
    private final Map<UUID, Long> friendAlertTimes = new HashMap<>();

    public DurabilityAlert() {
        super(Categories.Player, "durability-alert", "Alerts you when your armor (or friends' armor) drops to low durability.");
    }

    @Override
    public void onActivate() {
        selfAlertTimes.clear();
        friendAlertTimes.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) return;

        long now = System.currentTimeMillis();
        long cooldownMs = cooldownSeconds.get() * 1000L;

        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = mc.player.getItemBySlot(slot);
            if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) continue;

            int percent = getPercent(stack);
            if (percent <= threshold.get()) {
                long last = selfAlertTimes.getOrDefault(slot, 0L);
                if (now - last >= cooldownMs) {
                    selfAlertTimes.put(slot, now);
                    warning("Your %s is at %d%% durability!", stack.getHoverName().getString(), percent);
                    if (playSound.get()) {
                        mc.player.playSound(SoundEvents.ANVIL_LAND, 0.5f, 1.4f);
                    }
                }
            }
        }

        if (warnFriends.get()) {
            for (Player player : mc.level.players()) {
                if (player == mc.player || !Friends.get().isFriend(player)) continue;
                long last = friendAlertTimes.getOrDefault(player.getUUID(), 0L);
                if (now - last < 30_000L) continue;

                for (EquipmentSlot slot : ARMOR_SLOTS) {
                    ItemStack stack = player.getItemBySlot(slot);
                    if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) continue;
                    if (getPercent(stack) <= threshold.get()) {
                        friendAlertTimes.put(player.getUUID(), now);
                        ChatUtils.sendPlayerMsg("/msg " + player.getName().getString() + " Your armor is low durability, repair it!");
                        break;
                    }
                }
            }
        }
    }

    private int getPercent(ItemStack stack) {
        int remaining = stack.getMaxDamage() - stack.getDamageValue();
        return (int) Math.floor((remaining * 100.0) / stack.getMaxDamage());
    }
}
