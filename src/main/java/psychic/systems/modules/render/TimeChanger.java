/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.render;

import psychic.events.packets.PacketEvent;
import psychic.events.world.TickEvent;
import psychic.settings.DoubleSetting;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;

public class TimeChanger extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> time = sgGeneral.add(new DoubleSetting.Builder()
        .name("time")
        .description("The specified time to be set.")
        .defaultValue(0)
        .sliderRange(-20000, 20000)
        .build()
    );

    long oldTime;

    public TimeChanger() {
        super(Categories.Render, "time", "Makes you able to set a custom time.", "time-changer");
    }

    @Override
    public void onActivate() {
        oldTime = mc.level.getGameTime();
    }

    @Override
    public void onDeactivate() {
        mc.level.getLevelData().setGameTime(oldTime);
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundSetTimePacket packet) {
            oldTime = packet.gameTime();
            event.cancel();
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        mc.level.getLevelData().setGameTime(time.get().longValue());
    }
}
