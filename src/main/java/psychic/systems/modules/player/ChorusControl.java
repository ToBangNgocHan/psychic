/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's ChorusControl module.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import psychic.events.entity.player.FinishUsingItemEvent;
import psychic.events.game.GameLeftEvent;
import psychic.events.packets.PacketEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.misc.Keybind;
import psychic.utils.render.RenderUtils;
import psychic.utils.render.color.SettingColor;

public class ChorusControl extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> acceptOnSneak = sgGeneral.add(new BoolSetting.Builder()
        .name("accept-on-sneak")
        .description("Releases the held Chorus Fruit teleport when you press Sneak.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Keybind> acceptKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("accept-key")
        .description("Optional keybind to release the held Chorus Fruit teleport.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Integer> windowTicks = sgGeneral.add(new IntSetting.Builder()
        .name("listen-ticks")
        .description("Ticks after eating a Chorus Fruit to intercept the incoming teleport packet.")
        .defaultValue(15)
        .range(5, 40)
        .sliderRange(8, 25)
        .build()
    );

    private final Setting<Boolean> renderBox = sgRender.add(new BoolSetting.Builder()
        .name("box")
        .description("Highlights the pending teleport destination with a 3D box.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> renderTracer = sgRender.add(new BoolSetting.Builder()
        .name("tracer")
        .description("Draws a tracer line to the pending teleport destination.")
        .defaultValue(true)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Destination box fill color.")
        .defaultValue(new SettingColor(195, 90, 255, 55))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Destination box and tracer line color.")
        .defaultValue(new SettingColor(195, 90, 255, 230))
        .build()
    );

    private int chorusListenTicks;
    private ClientboundPlayerPositionPacket pendingPacket;
    private Vec3 pendingPos;
    private boolean flushing;

    public ChorusControl() {
        super(Categories.Player, "chorus-ctrl", "Previews and holds Chorus Fruit teleports until you choose to accept them.", "chorus-control");
    }

    @Override
    public void onActivate() {
        clearPending(false);
    }

    @Override
    public void onDeactivate() {
        clearPending(true);
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        clearPending(false);
    }

    @EventHandler
    private void onFinishUsing(FinishUsingItemEvent event) {
        if (event.itemStack.is(Items.CHORUS_FRUIT)) {
            chorusListenTicks = windowTicks.get();
        }
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (flushing || mc.player == null) return;
        if (chorusListenTicks <= 0) return;

        if (event.packet instanceof ClientboundPlayerPositionPacket packet) {
            PositionMoveRotation current = PositionMoveRotation.of(mc.player);
            PositionMoveRotation target = PositionMoveRotation.calculateAbsolute(current, packet.change(), packet.relatives());
            pendingPacket = packet;
            pendingPos = target.position();
            chorusListenTicks = 0;
            event.cancel();
            info("Holding Chorus teleport to %.1f, %.1f, %.1f (sneak to accept).", pendingPos.x, pendingPos.y, pendingPos.z);
        }
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (flushing || pendingPacket == null) return;
        if (event.packet instanceof ServerboundMovePlayerPacket || event.packet instanceof ServerboundAcceptTeleportationPacket) {
            event.cancel();
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (chorusListenTicks > 0) chorusListenTicks--;

        if (pendingPacket == null || mc.player == null) return;

        boolean shouldAccept = (acceptOnSneak.get() && mc.options.keyShift.isDown())
            || (acceptKey.get().isSet() && acceptKey.get().isPressed());

        if (shouldAccept) {
            clearPending(true);
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (pendingPos == null) return;

        if (renderBox.get()) {
            double hw = 0.3;
            event.renderer.box(
                pendingPos.x - hw, pendingPos.y, pendingPos.z - hw,
                pendingPos.x + hw, pendingPos.y + 1.8, pendingPos.z + hw,
                sideColor.get(), lineColor.get(), ShapeMode.Both, 0
            );
        }

        if (renderTracer.get()) {
            event.renderer.line(
                RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z,
                pendingPos.x, pendingPos.y + 0.9, pendingPos.z,
                lineColor.get()
            );
        }
    }

    private void clearPending(boolean applyTeleport) {
        ClientboundPlayerPositionPacket packet = pendingPacket;
        pendingPacket = null;
        pendingPos = null;
        chorusListenTicks = 0;

        if (applyTeleport && packet != null && mc.player != null && mc.getConnection() != null) {
            flushing = true;
            try {
                PositionMoveRotation target = PositionMoveRotation.calculateAbsolute(
                    PositionMoveRotation.of(mc.player), packet.change(), packet.relatives()
                );
                mc.player.setPos(target.position().x, target.position().y, target.position().z);
                if (!packet.relatives().contains(Relative.Y_ROT)) mc.player.setYRot(target.yRot());
                if (!packet.relatives().contains(Relative.X_ROT)) mc.player.setXRot(target.xRot());
                mc.getConnection().send(new ServerboundAcceptTeleportationPacket(packet.id()));
                mc.getConnection().send(new ServerboundMovePlayerPacket.PosRot(
                    target.position().x, target.position().y, target.position().z,
                    mc.player.getYRot(), mc.player.getXRot(), false, false
                ));
            } finally {
                flushing = false;
            }
        }
    }

    @Override
    public String getInfoString() {
        return pendingPos != null ? "Held" : null;
    }
}
