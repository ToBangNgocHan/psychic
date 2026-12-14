/*
 * This file is part of the Psychic client.
 * Inspired by MeteorPlus' Freeze module.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class Freeze extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> cancelPackets = sgGeneral.add(new BoolSetting.Builder()
        .name("cancel-packets")
        .description("Cancels outgoing player movement packets while frozen.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> disableOnDamage = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-on-damage")
        .description("Automatically disables Freeze when you take damage.")
        .defaultValue(true)
        .build()
    );

    private Vec3 frozenPos;
    private int lastHurtTime;

    public Freeze() {
        super(Categories.Movement, "freeze", "Freezes your position and velocity in place.");
    }

    @Override
    public void onActivate() {
        if (mc.player != null) {
            frozenPos = mc.player.position();
            lastHurtTime = mc.player.hurtTime;
        }
    }

    @Override
    public void onDeactivate() {
        frozenPos = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || frozenPos == null) return;

        if (disableOnDamage.get() && mc.player.hurtTime > lastHurtTime) {
            toggle();
            return;
        }
        lastHurtTime = mc.player.hurtTime;

        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.setPos(frozenPos.x, frozenPos.y, frozenPos.z);
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (cancelPackets.get() && event.packet instanceof ServerboundMovePlayerPacket) {
            event.cancel();
        }
    }
}
