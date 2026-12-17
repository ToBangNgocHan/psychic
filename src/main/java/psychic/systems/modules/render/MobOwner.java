/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's MobOwner module.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import org.joml.Vector3d;
import psychic.events.render.Render2DEvent;
import psychic.renderer.Renderer2D;
import psychic.renderer.text.TextRenderer;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NametagUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;

import java.util.UUID;

public class MobOwner extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> includePearls = sgGeneral.add(new BoolSetting.Builder()
        .name("ender-pearls")
        .description("Also shows the thrower's name above flying Ender Pearls.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Floating owner label scale.")
        .defaultValue(0.9)
        .range(0.5, 2.0)
        .sliderRange(0.6, 1.5)
        .decimalPlaces(2)
        .build()
    );

    private final Setting<SettingColor> textColor = sgGeneral.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Owner name text color.")
        .defaultValue(new SettingColor(145, 235, 255, 255))
        .build()
    );

    private final Setting<SettingColor> bgColor = sgGeneral.add(new ColorSetting.Builder()
        .name("background-color")
        .description("Tag background color.")
        .defaultValue(new SettingColor(12, 14, 22, 165))
        .build()
    );

    private final Vector3d pos3d = new Vector3d();

    public MobOwner() {
        super(Categories.Render, "mob-owner", "Displays the owner's name above tamed mobs (wolves, horses, cats, parrots) and thrown Ender Pearls.");
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (mc.level == null || mc.player == null) return;

        double s = scale.get();
        Color fg = textColor.get();
        Color bg = bgColor.get();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!entity.isAlive()) continue;

            String ownerName = resolveOwnerName(entity);
            if (ownerName == null) continue;

            double x = Mth.lerp(event.tickDelta, entity.xOld, entity.getX());
            double y = Mth.lerp(event.tickDelta, entity.yOld, entity.getY()) + entity.getBbHeight() + 0.45;
            double z = Mth.lerp(event.tickDelta, entity.zOld, entity.getZ());

            pos3d.set(x, y, z);
            if (!NametagUtils.to2D(pos3d, s, false)) continue;

            String label = "Owner: " + ownerName;
            NametagUtils.begin(pos3d, event.graphics);
            TextRenderer tr = TextRenderer.get();
            tr.begin(event.graphics, 1.0, false, true);

            double tw = tr.getWidth(label);
            double th = tr.getHeight();
            double pad = 3.0;

            Renderer2D.COLOR.begin();
            Renderer2D.COLOR.quad(-tw / 2.0 - pad, -th - pad * 2.0, tw + pad * 2.0, th + pad * 2.0, bg);
            Renderer2D.COLOR.render();

            tr.render(label, -tw / 2.0, -th - pad, fg, true);
            tr.end();
            NametagUtils.end(event.graphics);
        }
    }

    private String resolveOwnerName(Entity entity) {
        if (entity instanceof OwnableEntity ownable) {
            LivingEntity owner = ownable.getOwner();
            if (owner != null) return owner.getName().getString();

            EntityReference<LivingEntity> ref = ownable.getOwnerReference();
            if (ref != null) {
                UUID uuid = ref.getUUID();
                if (uuid != null) return lookupUuidName(uuid);
            }
            return null;
        }

        if (includePearls.get() && entity instanceof ThrownEnderpearl pearl) {
            Entity owner = pearl.getOwner();
            if (owner != null) return owner.getName().getString();
        }
        return null;
    }

    private String lookupUuidName(UUID uuid) {
        if (mc.level != null) {
            Player player = mc.level.getPlayerByUUID(uuid);
            if (player != null) return player.getName().getString();
        }
        if (mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(uuid);
            if (info != null && info.getProfile() != null && info.getProfile().name() != null) {
                return info.getProfile().name();
            }
        }
        return uuid.toString().substring(0, 8);
    }
}
