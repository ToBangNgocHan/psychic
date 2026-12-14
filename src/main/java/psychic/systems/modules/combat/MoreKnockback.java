/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's MoreKnockback.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Blocks;
import psychic.events.packets.PacketEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.player.PlayerUtils;

import java.util.concurrent.ThreadLocalRandom;

public class MoreKnockback extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> onlyMoving = sgGeneral.add(new BoolSetting.Builder()
        .name("only-moving")
        .description("Only performs sprint-reset packets when moving.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> skipCrits = sgGeneral.add(new BoolSetting.Builder()
        .name("skip-crits")
        .description("Skips sprint-reset when performing a critical hit so crits are not cancelled.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> maxHurtTime = sgGeneral.add(new IntSetting.Builder()
        .name("max-hurt-time")
        .description("Maximum target hurtTime to trigger extra knockback.")
        .defaultValue(10)
        .range(0, 10)
        .sliderRange(0, 10)
        .build()
    );

    private final Setting<Integer> chance = sgGeneral.add(new IntSetting.Builder()
        .name("chance")
        .description("Percentage chance to trigger sprint-reset knockback.")
        .defaultValue(100)
        .range(1, 100)
        .sliderRange(1, 100)
        .build()
    );

    public MoreKnockback() {
        super(Categories.Combat, "more-knockback", "Resets sprint via packets on attack to deal extra knockback (W-Tap).");
    }

    @EventHandler
    private void onSendPacket(PacketEvent.Send event) {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        if (!(event.packet instanceof ServerboundAttackPacket(int entityId))) return;
        if (onlyMoving.get() && !PlayerUtils.isMoving()) return;

        Entity target = mc.level.getEntity(entityId);
        if (!(target instanceof LivingEntity living) || target instanceof EndCrystal) return;
        if (living.hurtTime > maxHurtTime.get()) return;
        if (chance.get() < 100 && ThreadLocalRandom.current().nextInt(100) >= chance.get()) return;
        if (skipCrits.get() && willCrit()) return;

        if (mc.player.isSprinting()) {
            mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
        }
        mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
        mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
        mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
        mc.player.setSprinting(true);
    }

    private boolean willCrit() {
        if (mc.player.getAttackStrengthScale(0.5f) < 0.9f) return false;
        if (Modules.get().isActive(Criticals.class)) return true;

        boolean blocked = mc.player.getAbilities().flying
            || mc.player.isFallFlying()
            || mc.player.hasEffect(MobEffects.BLINDNESS)
            || mc.player.isInLava()
            || mc.player.isInWater()
            || mc.level.getBlockState(mc.player.blockPosition()).is(Blocks.COBWEB);

        return !blocked && !mc.player.onGround() && mc.player.fallDistance > 0.0f;
    }
}
