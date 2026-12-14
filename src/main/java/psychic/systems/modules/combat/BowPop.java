/*
 * This file is part of the Psychic client.
 * Inspired by ThunderHack-Recode's BowPop.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import psychic.events.packets.PacketEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class BowPop extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgItems = settings.createGroup("Projectiles");

    private final Setting<ExploitMode> exploitMode = sgGeneral.add(new EnumSetting.Builder<ExploitMode>()
        .name("mode")
        .description("Packet sequence used to boost projectile velocity.")
        .defaultValue(ExploitMode.Strong)
        .build()
    );

    private final Setting<Integer> packets = sgGeneral.add(new IntSetting.Builder()
        .name("packets")
        .description("Number of spoof packet pairs to send.")
        .defaultValue(30)
        .range(5, 150)
        .sliderRange(10, 100)
        .build()
    );

    private final Setting<Double> delaySeconds = sgGeneral.add(new DoubleSetting.Builder()
        .name("delay")
        .description("Cooldown in seconds between boosts.")
        .defaultValue(4.0)
        .min(0.0)
        .sliderRange(0.0, 10.0)
        .build()
    );

    private final Setting<Boolean> bow = sgItems.add(new BoolSetting.Builder()
        .name("bows")
        .description("Boosts bow arrow velocity.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pearls = sgItems.add(new BoolSetting.Builder()
        .name("ender-pearls")
        .description("Boosts ender pearl throw velocity.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> eggs = sgItems.add(new BoolSetting.Builder()
        .name("eggs")
        .description("Boosts egg throw velocity.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> snowballs = sgItems.add(new BoolSetting.Builder()
        .name("snowballs")
        .description("Boosts snowball throw velocity.")
        .defaultValue(false)
        .build()
    );

    private long lastBoostTime;

    public BowPop() {
        super(Categories.Combat, "bow-pop", "Sends velocity spoof packets when firing bows or throwing projectiles for extra damage/range.");
    }

    @EventHandler
    private void onSendPacket(PacketEvent.Send event) {
        if (mc.player == null || mc.getConnection() == null) return;

        long now = System.currentTimeMillis();
        if (now - lastBoostTime < (long) (delaySeconds.get() * 1000.0)) return;

        boolean trigger = false;
        if (event.packet instanceof ServerboundPlayerActionPacket packet
            && packet.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM
            && bow.get()
            && mc.player.getUseItem().is(Items.BOW)) {
            trigger = true;
        } else if (event.packet instanceof ServerboundUseItemPacket packet
            && packet.getHand() == InteractionHand.MAIN_HAND) {
            Item item = mc.player.getMainHandItem().getItem();
            if ((item == Items.ENDER_PEARL && pearls.get())
                || (item == Items.EGG && eggs.get())
                || (item == Items.SNOWBALL && snowballs.get())) {
                trigger = true;
            }
        }

        if (!trigger) return;

        mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));

        double x = mc.player.getX();
        double y = mc.player.getY();
        double z = mc.player.getZ();
        int count = packets.get();

        for (int i = 0; i < count; i++) {
            switch (exploitMode.get()) {
                case Fast -> {
                    sendPos(x, y - 1e-10, z, true);
                    sendPos(x, y + 1e-10, z, false);
                }
                case Strong -> {
                    sendPos(x, y + 1e-10, z, false);
                    sendPos(x, y - 1e-10, z, true);
                }
                case Minimal -> {
                    sendPos(x, y + 1.3e-13, z, true);
                    sendPos(x, y + 2.7e-13, z, false);
                }
            }
        }

        lastBoostTime = now;
    }

    private void sendPos(double x, double y, double z, boolean onGround) {
        mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y, z, onGround, mc.player.horizontalCollision));
    }

    public enum ExploitMode {
        Fast,
        Strong,
        Minimal
    }
}
