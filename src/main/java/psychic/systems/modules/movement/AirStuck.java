/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's AirStuckModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class AirStuck extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> allowLook = sgGeneral.add(new BoolSetting.Builder()
        .name("allow-look")
        .description("Still allows rotation-only packets so you can aim while frozen mid-air.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> disableOnGround = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-on-ground")
        .description("Automatically disables if you touch the ground.")
        .defaultValue(false)
        .build()
    );

    public AirStuck() {
        super(Categories.Movement, "air-stuck", "Freezes your player mid-air by holding outgoing position packets.", "freeze");
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (isActive()) toggle();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;
        if (disableOnGround.get() && mc.player.onGround()) {
            toggle();
            return;
        }
        mc.player.setDeltaMovement(Vec3.ZERO);
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (!(event.packet instanceof ServerboundMovePlayerPacket packet)) return;
        if (allowLook.get() && packet instanceof ServerboundMovePlayerPacket.Rot) return;
        event.cancel();
    }
}
