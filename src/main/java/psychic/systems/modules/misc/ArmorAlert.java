/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's ArmorAlert module.
 */

package psychic.systems.modules.misc;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import psychic.events.game.GameLeftEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NotificationManager;

import java.util.HashSet;
import java.util.Set;

public class ArmorAlert extends Module {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> threshold = sgGeneral.add(new IntSetting.Builder()
        .name("threshold-percent")
        .description("Durability percentage below which an armor alert is triggered.")
        .defaultValue(25)
        .range(5, 80)
        .sliderRange(10, 60)
        .build()
    );

    private final Setting<Boolean> checkSelf = sgGeneral.add(new BoolSetting.Builder()
        .name("self")
        .description("Monitors your own equipped armor pieces.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> checkFriends = sgGeneral.add(new BoolSetting.Builder()
        .name("friends")
        .description("Monitors nearby friends' equipped armor pieces.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> notifyRecovered = sgGeneral.add(new BoolSetting.Builder()
        .name("recovered-alert")
        .description("Notifies when a previously low piece has been repaired or swapped.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> sound = sgGeneral.add(new BoolSetting.Builder()
        .name("sound")
        .description("Plays a warning ding when armor drops below threshold.")
        .defaultValue(true)
        .build()
    );

    private final Set<String> alertedKeys = new HashSet<>();
    private int tickCounter;

    public ArmorAlert() {
        super(Categories.Misc, "armor-alert", "Warns you via toast & chat when your own or a friend's armor durability drops low.", "low-armor");
    }

    @Override
    public void onDeactivate() {
        alertedKeys.clear();
        tickCounter = 0;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        alertedKeys.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) return;
        if (++tickCounter < 10) return;
        tickCounter = 0;

        int minPct = threshold.get();

        if (checkSelf.get()) {
            inspectPlayer(mc.player, true, minPct);
        }

        if (checkFriends.get()) {
            for (Player other : mc.level.players()) {
                if (other == mc.player || !other.isAlive()) continue;
                if (!Friends.get().isFriend(other)) continue;
                if (mc.player.distanceToSqr(other) > 4096.0) continue;
                inspectPlayer(other, false, minPct);
            }
        }
    }

    private void inspectPlayer(Player player, boolean self, int minPct) {
        String owner = self ? "Your" : player.getName().getString() + "'s";

        for (EquipmentSlot slot : ARMOR_SLOTS) {
            String key = player.getUUID() + ":" + slot.getName();
            ItemStack stack = player.getItemBySlot(slot);

            if (stack.isEmpty() || !stack.isDamageableItem()) {
                alertedKeys.remove(key);
                continue;
            }

            int max = stack.getMaxDamage();
            if (max <= 0) continue;
            int pct = (int) Math.round(((max - stack.getDamageValue()) * 100.0) / max);
            String piece = slotName(slot);

            if (pct <= minPct) {
                if (alertedKeys.add(key)) {
                    String msg = owner + " " + piece + " is low (" + pct + "%)!";
                    warning(msg);
                    NotificationManager.post("Armor Alert", msg, NotificationManager.Type.WARNING, 3500L);
                    if (sound.get() && self) {
                        mc.level.playSound(mc.player, mc.player, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.7f, 0.65f);
                    }
                }
            } else if (pct >= minPct + 10 && alertedKeys.remove(key) && notifyRecovered.get()) {
                info("%s %s is safe again (%d%%).", owner, piece, pct);
            }
        }
    }

    private static String slotName(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> "Helmet";
            case CHEST -> "Chestplate";
            case LEGS -> "Leggings";
            case FEET -> "Boots";
            default -> slot.getName();
        };
    }
}
