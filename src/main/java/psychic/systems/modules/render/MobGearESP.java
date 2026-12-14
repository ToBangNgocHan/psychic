/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's MobGearESP.
 */

package psychic.systems.modules.render;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import psychic.events.game.GameLeftEvent;
import psychic.events.render.Render3DEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NotificationManager;
import psychic.utils.render.RenderUtils;
import psychic.utils.render.color.SettingColor;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class MobGearESP extends Module {
    private static final EquipmentSlot[] GEAR_SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
        EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
    };

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> enchantedOnly = sgGeneral.add(new BoolSetting.Builder()
        .name("enchanted-only")
        .description("Only highlight mobs wearing or holding enchanted gear.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> chatAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("chat-alert")
        .description("Logs coordinates when a geared mob is spotted.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> toastAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("toast-alert")
        .description("Shows a toast notification when a geared mob is spotted.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> tracers = sgRender.add(new BoolSetting.Builder()
        .name("tracers")
        .description("Draws tracer lines to geared mobs.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the bounding box is rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Box fill color for geared mobs.")
        .defaultValue(new SettingColor(180, 75, 255, 65))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Box outline & tracer color for geared mobs.")
        .defaultValue(new SettingColor(200, 100, 255, 240))
        .build()
    );

    private final Set<UUID> notified = new HashSet<>();

    public MobGearESP() {
        super(Categories.Render, "mob-gear-esp", "Highlights mobs wearing armor or holding enchanted/notable gear.");
    }

    @Override
    public void onDeactivate() {
        notified.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        notified.clear();
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || entity instanceof Player || !living.isAlive()) continue;

            if (!hasNotableGear(living)) continue;

            if (notified.add(living.getUUID())) {
                String name = living.getType().getDescription().getString();
                if (chatAlert.get()) {
                    info("Geared mob: (highlight)%s(default) at %d, %d, %d.",
                        name, living.getBlockX(), living.getBlockY(), living.getBlockZ());
                }
                if (toastAlert.get()) {
                    NotificationManager.post("Mob Gear ESP", name + " spotted nearby", NotificationManager.Type.INFO, 3500L);
                }
            }

            AABB box = living.getBoundingBox();
            event.renderer.box(box, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
            if (tracers.get()) {
                event.renderer.line(
                    RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z,
                    box.getCenter().x, box.getCenter().y, box.getCenter().z,
                    lineColor.get()
                );
            }
        }
    }

    private boolean hasNotableGear(LivingEntity living) {
        for (EquipmentSlot slot : GEAR_SLOTS) {
            ItemStack stack = living.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            if (enchantedOnly.get()) {
                if (stack.isEnchanted()) return true;
            } else {
                return true;
            }
        }
        return false;
    }
}
