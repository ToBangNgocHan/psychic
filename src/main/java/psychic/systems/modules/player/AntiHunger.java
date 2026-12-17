/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-style survival & anticheat-safe AntiHunger:
 * Packet / SprintOnly modes, initial STOP_SPRINTING sync, combat/eat/mine/elytra/liquid guards,
 * and configurable hunger activation threshold.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.entity.player.SendMovementPacketsEvent;
import psychic.events.packets.PacketEvent;
import psychic.mixin.ServerboundMovePlayerPacketAccessor;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class AntiHunger extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSafety = settings.createGroup("Safety");

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Packet: spoofs sprint + onGround. SprintOnly: Grim/2b2t-safe sprint exhaustion prevention only.")
        .defaultValue(Mode.Packet)
        .build()
    );

    private final Setting<Boolean> sprint = sgGeneral.add(new BoolSetting.Builder()
        .name("sprint")
        .description("Cancels START_SPRINTING packets to eliminate sprint hunger drain.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Packet)
        .build()
    );

    private final Setting<Boolean> onGround = sgGeneral.add(new BoolSetting.Builder()
        .name("on-ground")
        .description("Spoofs onGround=false on movement packets when walking safely.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Packet)
        .build()
    );

    private final Setting<Integer> onlyBelowHunger = sgGeneral.add(new IntSetting.Builder()
        .name("only-below-hunger")
        .description("Only activates when your hunger level is at or below this value (20 = always active).")
        .defaultValue(20)
        .range(1, 20)
        .sliderRange(1, 20)
        .build()
    );

    // Safety

    private final Setting<Boolean> pauseOnInteract = sgSafety.add(new BoolSetting.Builder()
        .name("pause-on-interact")
        .description("Pauses onGround spoofing while mining blocks or using/eating items so mining speed is never penalized.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseOnAttack = sgSafety.add(new BoolSetting.Builder()
        .name("pause-on-attack")
        .description("Briefly pauses sprint spoofing after attacking so sprint-knockback works properly in PvP.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pauseInLiquids = sgSafety.add(new BoolSetting.Builder()
        .name("pause-in-liquids")
        .description("Pauses spoofing while swimming, in lava, climbing, or Elytra gliding.")
        .defaultValue(true)
        .build()
    );

    private boolean lastOnGround;
    private boolean ignorePacket;
    private int attackPauseTicks;

    public AntiHunger() {
        super(Categories.Player, "no-hunger", "Reduces hunger consumption with RusherHack-style Packet & Grim-safe SprintOnly modes.", "anti-hunger");
    }

    @Override
    public void onActivate() {
        ignorePacket = false;
        attackPauseTicks = 0;
        if (mc.player != null) {
            lastOnGround = mc.player.onGround();
            if (shouldSpoofSprint() && mc.player.isSprinting() && mc.getConnection() != null) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
            }
        }
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (pauseOnAttack.get()) {
            attackPauseTicks = 6;
        }
    }

    @EventHandler
    private void onSendPacket(PacketEvent.Send event) {
        if (mc.player == null) return;

        if (ignorePacket && event.packet instanceof ServerboundMovePlayerPacket) {
            ignorePacket = false;
            return;
        }

        if (mc.player.getFoodData().getFoodLevel() > onlyBelowHunger.get()) return;
        if (mc.player.isPassenger() || mc.player.getAbilities().flying) return;

        if (pauseInLiquids.get() && (mc.player.isInWater() || mc.player.isUnderWater() || mc.player.isInLava() || mc.player.onClimbable() || mc.player.isFallFlying())) {
            return;
        }

        if (event.packet instanceof ServerboundPlayerCommandPacket packet && shouldSpoofSprint() && attackPauseTicks <= 0) {
            if (packet.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
                event.cancel();
            }
        }

        if (event.packet instanceof ServerboundMovePlayerPacket packet && shouldSpoofGround()) {
            boolean interacting = pauseOnInteract.get()
                && ((mc.gameMode != null && mc.gameMode.isDestroying()) || mc.player.isUsingItem());

            if (mc.player.onGround() && mc.player.fallDistance <= 0.0 && !interacting) {
                ((ServerboundMovePlayerPacketAccessor) packet).meteor$setOnGround(false);
            }
        }
    }

    @EventHandler
    private void onTick(SendMovementPacketsEvent.Pre event) {
        if (mc.player == null) return;

        if (attackPauseTicks > 0) attackPauseTicks--;

        if (mc.player.onGround() && !lastOnGround && shouldSpoofGround()) {
            ignorePacket = true; // prevents taking extra fall damage / NoFall desync on landing
        }

        lastOnGround = mc.player.onGround();
    }

    private boolean shouldSpoofSprint() {
        return mode.get() == Mode.SprintOnly || sprint.get();
    }

    private boolean shouldSpoofGround() {
        return mode.get() == Mode.Packet && onGround.get();
    }

    @Override
    public String getInfoString() {
        return mode.get().toString();
    }

    public enum Mode {
        Packet,
        SprintOnly;

        @Override
        public String toString() {
            return this == SprintOnly ? "Sprint Only" : super.toString();
        }
    }
}
