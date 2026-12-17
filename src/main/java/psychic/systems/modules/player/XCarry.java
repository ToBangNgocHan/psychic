/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's XCarry module.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import psychic.events.packets.PacketEvent;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class XCarry extends Module {
    private boolean invOpened;

    public XCarry() {
        super(Categories.Player, "x-carry", "Allows carrying 4 extra items inside your 2x2 inventory crafting slots.", "xcarry");
    }

    @Override
    public void onActivate() {
        invOpened = false;
    }

    @Override
    public void onDeactivate() {
        if (invOpened && mc.player != null && mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
        }
        invOpened = false;
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (mc.player == null) return;
        if (event.packet instanceof ServerboundContainerClosePacket packet
            && packet.getContainerId() == mc.player.inventoryMenu.containerId) {
            invOpened = true;
            event.cancel();
        }
    }
}
