/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack AutoDisconnect survival & AFK-travel checks:
 * Elytra durability, low fireworks, low totems, low armor %, low hunger,
 * void Y-level guard, and highway target-coordinate arrival disconnect.
 */

package psychic.systems.modules.combat;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.util.CommonColors;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import psychic.Psychic;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.misc.AutoReconnect;
import psychic.utils.Utils;
import psychic.utils.entity.DamageUtils;
import psychic.utils.player.InvUtils;
import psychic.utils.player.PlayerUtils;

import java.util.Set;

public class AutoLog extends Module {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSurvival = settings.createGroup("Survival & Elytra");
    private final SettingGroup sgDestination = settings.createGroup("Destination");
    private final SettingGroup sgEntities = settings.createGroup("Entities");

    // General

    private final Setting<Integer> health = sgGeneral.add(new IntSetting.Builder()
        .name("health")
        .description("Automatically disconnects when health is lower or equal to this value. Set to 0 to disable.")
        .defaultValue(6)
        .range(0, 19)
        .sliderMax(19)
        .build()
    );

    private final Setting<Boolean> smart = sgGeneral.add(new BoolSetting.Builder()
        .name("predict-incoming-damage")
        .description("Disconnects when it detects you're about to take enough damage to set you under the 'health' setting.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> totemPops = sgGeneral.add(new IntSetting.Builder()
        .name("totem-pops")
        .description("Disconnects when you have popped this many totems. Set to 0 to disable.")
        .defaultValue(0)
        .min(0)
        .build()
    );

    private final Setting<Boolean> onlyTrusted = sgGeneral.add(new BoolSetting.Builder()
        .name("only-trusted")
        .description("Disconnects when a player not on your friends list appears in render distance.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> instantDeath = sgGeneral.add(new BoolSetting.Builder()
        .name("32K")
        .description("Disconnects when a player near you can instantly kill you.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> smartToggle = sgGeneral.add(new BoolSetting.Builder()
        .name("smart-toggle")
        .description("Disables Auto Log after a low-health logout. WILL re-enable once you heal.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> toggleOff = sgGeneral.add(new BoolSetting.Builder()
        .name("toggle-off")
        .description("Disables Auto Log after usage.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> toggleAutoReconnect = sgGeneral.add(new BoolSetting.Builder()
        .name("toggle-auto-reconnect")
        .description("Whether to disable Auto Reconnect after a logout.")
        .defaultValue(true)
        .build()
    );

    // Survival & Elytra (RusherHack AutoDisconnect style)

    private final Setting<Integer> lowTotems = sgSurvival.add(new IntSetting.Builder()
        .name("low-totems")
        .description("Disconnects when total Totems of Undying in inventory drop to or below this amount. 0 to disable.")
        .defaultValue(0)
        .range(0, 16)
        .sliderRange(0, 8)
        .build()
    );

    private final Setting<Integer> elytraDurability = sgSurvival.add(new IntSetting.Builder()
        .name("elytra-durability")
        .description("Disconnects when your equipped Elytra remaining durability reaches or falls below this value. 0 to disable.")
        .defaultValue(0)
        .range(0, 200)
        .sliderRange(0, 60)
        .build()
    );

    private final Setting<Integer> lowFireworks = sgSurvival.add(new IntSetting.Builder()
        .name("low-fireworks")
        .description("Disconnects when Firework Rockets in inventory drop to or below this count. 0 to disable.")
        .defaultValue(0)
        .range(0, 128)
        .sliderRange(0, 32)
        .build()
    );

    private final Setting<Boolean> elytraOnlyWhileFlying = sgSurvival.add(new BoolSetting.Builder()
        .name("only-while-flying")
        .description("Only triggers Elytra durability and low firework disconnects while gliding.")
        .defaultValue(true)
        .visible(() -> elytraDurability.get() > 0 || lowFireworks.get() > 0)
        .build()
    );

    private final Setting<Integer> lowArmorPercent = sgSurvival.add(new IntSetting.Builder()
        .name("low-armor-percent")
        .description("Disconnects when any worn armor piece drops to or below this durability percentage. 0 to disable.")
        .defaultValue(0)
        .range(0, 50)
        .sliderRange(0, 30)
        .build()
    );

    private final Setting<Integer> lowHunger = sgSurvival.add(new IntSetting.Builder()
        .name("low-hunger")
        .description("Disconnects when hunger reaches or falls below this value and you have no food left. 0 to disable.")
        .defaultValue(0)
        .range(0, 19)
        .sliderRange(0, 14)
        .build()
    );

    private final Setting<Boolean> voidGuard = sgSurvival.add(new BoolSetting.Builder()
        .name("void-guard")
        .description("Disconnects if your Y coordinate drops below the configured threshold.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> minYLevel = sgSurvival.add(new IntSetting.Builder()
        .name("min-y")
        .description("Minimum safe Y coordinate before disconnecting.")
        .defaultValue(-55)
        .range(-128, 320)
        .sliderRange(-64, 64)
        .visible(voidGuard::get)
        .build()
    );

    // Destination arrival disconnect (RusherHack AFK highway travel)

    private final Setting<Boolean> disconnectAtCoords = sgDestination.add(new BoolSetting.Builder()
        .name("disconnect-at-coords")
        .description("Disconnects automatically when you arrive near the target X/Z coordinates.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> targetX = sgDestination.add(new IntSetting.Builder()
        .name("target-x")
        .description("Destination X coordinate.")
        .defaultValue(0)
        .noSlider()
        .visible(disconnectAtCoords::get)
        .build()
    );

    private final Setting<Integer> targetZ = sgDestination.add(new IntSetting.Builder()
        .name("target-z")
        .description("Destination Z coordinate.")
        .defaultValue(0)
        .noSlider()
        .visible(disconnectAtCoords::get)
        .build()
    );

    private final Setting<Integer> arrivalRadius = sgDestination.add(new IntSetting.Builder()
        .name("arrival-radius")
        .description("Horizontal distance (blocks) to target coordinates that triggers disconnect.")
        .defaultValue(64)
        .range(4, 1000)
        .sliderRange(16, 256)
        .visible(disconnectAtCoords::get)
        .build()
    );

    // Entities

    private final Setting<Set<EntityType<?>>> entities = sgEntities.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Disconnects when a specified entity is present within a specified range.")
        .defaultValue(EntityTypes.END_CRYSTAL)
        .build()
    );

    private final Setting<Boolean> useTotalCount = sgEntities.add(new BoolSetting.Builder()
        .name("use-total-count")
        .description("Toggle between counting the total number of all selected entities or each entity individually.")
        .defaultValue(true)
        .visible(() -> !entities.get().isEmpty())
        .build()
    );

    private final Setting<Integer> combinedEntityThreshold = sgEntities.add(new IntSetting.Builder()
        .name("combined-entity-threshold")
        .description("The minimum total number of selected entities that must be near you before disconnection occurs.")
        .defaultValue(10)
        .min(1)
        .sliderMax(32)
        .visible(() -> useTotalCount.get() && !entities.get().isEmpty())
        .build()
    );

    private final Setting<Integer> individualEntityThreshold = sgEntities.add(new IntSetting.Builder()
        .name("individual-entity-threshold")
        .description("The minimum number of entities individually that must be near you before disconnection occurs.")
        .defaultValue(2)
        .min(1)
        .sliderMax(16)
        .visible(() -> !useTotalCount.get() && !entities.get().isEmpty())
        .build()
    );

    private final Setting<Integer> range = sgEntities.add(new IntSetting.Builder()
        .name("range")
        .description("How close an entity has to be to you before you disconnect.")
        .defaultValue(5)
        .min(1)
        .sliderMax(16)
        .visible(() -> !entities.get().isEmpty())
        .build()
    );

    private final Object2IntMap<EntityType<?>> entityCounts = new Object2IntOpenHashMap<>();

    private int pops;

    public AutoLog() {
        super(Categories.Combat, "log", "Automatically disconnects on low health, survival hazards, Elytra limits, or destination arrival.", "auto-log");
    }

    @Override
    public void onActivate() {
        pops = 0;
    }

    @EventHandler
    private void onReceivePacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundEntityEventPacket p)) return;
        if (p.getEventId() != EntityEvent.PROTECTED_FROM_DEATH) return;

        Entity entity = p.getEntity(mc.level);
        if (entity == null || !entity.equals(mc.player)) return;

        pops++;
        if (totemPops.get() > 0 && pops >= totemPops.get()) {
            disconnect("Popped " + pops + " totems.");
            if (toggleOff.get()) this.toggle();
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) return;

        float playerHealth = mc.player.getHealth();
        if (playerHealth <= 0) {
            this.toggle();
            return;
        }

        if (health.get() > 0 && playerHealth <= health.get()) {
            disconnect("Health was lower than " + health.get() + ".");
            if (smartToggle.get()) {
                if (isActive()) this.toggle();
                enableHealthListener();
            } else if (toggleOff.get()) this.toggle();
            return;
        }

        if (health.get() > 0 && smart.get() && playerHealth + mc.player.getAbsorptionAmount() - PlayerUtils.possibleHealthReductions() < health.get()) {
            disconnect("Health was going to be lower than " + health.get() + ".");
            if (toggleOff.get()) this.toggle();
            return;
        }

        // Survival & Elytra checks (RusherHack AutoDisconnect)
        if (checkSurvivalTriggers()) return;

        // Destination arrival check
        if (disconnectAtCoords.get()) {
            double dx = mc.player.getX() - targetX.get();
            double dz = mc.player.getZ() - targetZ.get();
            double r = arrivalRadius.get();
            if (dx * dx + dz * dz <= r * r) {
                disconnect("Arrived within " + arrivalRadius.get() + " blocks of (" + targetX.get() + ", " + targetZ.get() + ").");
                if (toggleOff.get()) this.toggle();
                return;
            }
        }

        if (!onlyTrusted.get() && !instantDeath.get() && entities.get().isEmpty())
            return;

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Player player && !player.getUUID().equals(mc.player.getUUID())) {
                if (onlyTrusted.get() && player != mc.player && !Friends.get().isFriend(player)) {
                    disconnect(Component.literal("Non-trusted player '" + ChatFormatting.RED + player.getName().getString() + ChatFormatting.WHITE + "' appeared in your render distance."));
                    if (toggleOff.get()) this.toggle();
                    return;
                }

                if (instantDeath.get() && PlayerUtils.isWithin(entity, 8) && DamageUtils.getAttackDamage(player, mc.player)
                    > playerHealth + mc.player.getAbsorptionAmount()) {
                    disconnect("Anti-32k measures.");
                    if (toggleOff.get()) this.toggle();
                    return;
                }
            }
        }

        if (!entities.get().isEmpty()) {
            int totalEntities = 0;
            entityCounts.clear();

            for (Entity entity : mc.level.entitiesForRendering()) {
                if (PlayerUtils.isWithin(entity, range.get()) && entities.get().contains(entity.getType())) {
                    totalEntities++;
                    if (!useTotalCount.get()) {
                        entityCounts.put(entity.getType(), entityCounts.getOrDefault(entity.getType(), 0) + 1);
                    }
                }
            }

            if (useTotalCount.get() && totalEntities >= combinedEntityThreshold.get()) {
                disconnect("Total number of selected entities within range exceeded the limit.");
                if (toggleOff.get()) this.toggle();
            } else if (!useTotalCount.get()) {
                for (Object2IntMap.Entry<EntityType<?>> entry : entityCounts.object2IntEntrySet()) {
                    if (entry.getIntValue() >= individualEntityThreshold.get()) {
                        disconnect("Number of " + entry.getKey().getDescription().getString() + " within range exceeded the limit.");
                        if (toggleOff.get()) this.toggle();
                        return;
                    }
                }
            }
        }
    }

    private boolean checkSurvivalTriggers() {
        // Void Y guard
        if (voidGuard.get() && mc.player.getY() <= minYLevel.get()) {
            disconnect("Y level dropped below " + minYLevel.get() + ".");
            if (toggleOff.get()) this.toggle();
            return true;
        }

        // Low totems
        if (lowTotems.get() > 0) {
            int totems = InvUtils.find(Items.TOTEM_OF_UNDYING).count();
            if (totems <= lowTotems.get()) {
                disconnect("Totem count reached " + totems + " (<= " + lowTotems.get() + ").");
                if (toggleOff.get()) this.toggle();
                return true;
            }
        }

        // Elytra durability & low fireworks
        boolean flyingOk = !elytraOnlyWhileFlying.get() || mc.player.isFallFlying();
        if (flyingOk) {
            if (elytraDurability.get() > 0) {
                ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
                if (chest.is(Items.ELYTRA) && chest.isDamageableItem()) {
                    int remaining = chest.getMaxDamage() - chest.getDamageValue();
                    if (remaining <= elytraDurability.get()) {
                        disconnect("Elytra durability dropped to " + remaining + ".");
                        if (toggleOff.get()) this.toggle();
                        return true;
                    }
                }
            }

            if (lowFireworks.get() > 0) {
                int rockets = InvUtils.find(Items.FIREWORK_ROCKET).count();
                if (rockets <= lowFireworks.get()) {
                    disconnect("Firework Rocket count reached " + rockets + " (<= " + lowFireworks.get() + ").");
                    if (toggleOff.get()) this.toggle();
                    return true;
                }
            }
        }

        // Low armor durability %
        if (lowArmorPercent.get() > 0) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack piece = mc.player.getItemBySlot(slot);
                if (piece.isEmpty() || !piece.isDamageableItem() || piece.is(Items.ELYTRA)) continue;
                int max = Math.max(piece.getMaxDamage(), 1);
                int pct = (int) Math.round(((max - piece.getDamageValue()) * 100.0) / max);
                if (pct <= lowArmorPercent.get()) {
                    disconnect(piece.getHoverName().getString() + " durability dropped to " + pct + "%.");
                    if (toggleOff.get()) this.toggle();
                    return true;
                }
            }
        }

        // Low hunger with no food left
        if (lowHunger.get() > 0 && mc.player.getFoodData().getFoodLevel() <= lowHunger.get()) {
            boolean hasFood = InvUtils.find(Utils::isFood).found();
            if (!hasFood) {
                disconnect("Hunger dropped to " + mc.player.getFoodData().getFoodLevel() + " with no food left.");
                if (toggleOff.get()) this.toggle();
                return true;
            }
        }

        return false;
    }

    private void disconnect(String reason) {
        disconnect(Component.literal(reason));
    }

    private void disconnect(Component reason) {
        MutableComponent text = Component.literal("[AutoLog] ");
        text.append(reason);

        AutoReconnect autoReconnect = Modules.get().get(AutoReconnect.class);
        if (autoReconnect.isActive() && toggleAutoReconnect.get()) {
            text.append(Component.literal("\n\nINFO - AutoReconnect was disabled").withColor(CommonColors.GRAY));
            autoReconnect.toggle();
        }

        mc.player.connection.handleDisconnect(new ClientboundDisconnectPacket(text));
    }

    private class StaticListener {
        @EventHandler
        private void healthListener(TickEvent.Post event) {
            if (isActive()) disableHealthListener();

            else if (Utils.canUpdate()
                && !mc.player.isDeadOrDying()
                && mc.player.getHealth() > health.get()) {
                info("Player health greater than minimum, re-enabling module.");
                toggle();
                disableHealthListener();
            }
        }
    }

    private final StaticListener staticListener = new StaticListener();

    private void enableHealthListener() {
        Psychic.EVENT_BUS.subscribe(staticListener);
    }

    private void disableHealthListener() {
        Psychic.EVENT_BUS.unsubscribe(staticListener);
    }
}
