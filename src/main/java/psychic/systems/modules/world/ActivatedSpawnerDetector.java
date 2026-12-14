/*
 * This file is part of the Psychic client.
 * Inspired by Trouser-Streak's ActivatedSpawnerDetector.
 */

package psychic.systems.modules.world;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import psychic.events.game.GameLeftEvent;
import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.render.NotificationManager;
import psychic.utils.render.RenderUtils;
import psychic.utils.render.color.SettingColor;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class ActivatedSpawnerDetector extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> includeTrialSpawners = sgGeneral.add(new BoolSetting.Builder()
        .name("trial-spawners")
        .description("Also detects activated Trial Spawners.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> chatAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("chat-alert")
        .description("Logs coordinates of activated spawners in chat.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> toastAlert = sgGeneral.add(new BoolSetting.Builder()
        .name("toast-alert")
        .description("Shows a toast notification when an activated spawner is found.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> tracers = sgRender.add(new BoolSetting.Builder()
        .name("tracers")
        .description("Draws tracer lines to activated spawners.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the spawner highlight box is rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Fill color for activated spawners.")
        .defaultValue(new SettingColor(255, 60, 120, 75))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Outline & tracer color for activated spawners.")
        .defaultValue(new SettingColor(255, 80, 140, 240))
        .build()
    );

    private final Set<BlockPos> activatedSpawners = Collections.synchronizedSet(new HashSet<>());
    private int scanTimer;

    public ActivatedSpawnerDetector() {
        super(Categories.World, "activated-spawner-detector", "Detects monster and trial spawners that have been activated by players.");
    }

    @Override
    public void onActivate() {
        activatedSpawners.clear();
        scanTimer = 0;
    }

    @Override
    public void onDeactivate() {
        activatedSpawners.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        activatedSpawners.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;
        if (++scanTimer < 10) return;
        scanTimer = 0;

        for (BlockEntity be : psychic.utils.Utils.blockEntities()) {
            BlockPos pos = be.getBlockPos();
            if (activatedSpawners.contains(pos)) continue;

            boolean activated = false;
            if (be instanceof SpawnerBlockEntity spawner) {
                // Spawners spin when activated by a nearby player or carry a non-default delay in update NBT
                int delay = spawner.getUpdateTag(mc.level.registryAccess()).getShortOr("Delay", (short) 20);
                if (delay != 20 || spawner.getSpawner().getSpin() > 0.0) {
                    activated = true;
                }
            } else if (includeTrialSpawners.get() && be instanceof TrialSpawnerBlockEntity trialSpawner) {
                if (trialSpawner.getTrialSpawner().getState().hasSpinningMob()) {
                    activated = true;
                }
            }

            if (activated) {
                BlockPos immutable = pos.immutable();
                activatedSpawners.add(immutable);
                if (chatAlert.get()) {
                    info("Activated spawner at (highlight)%d, %d, %d(default).", immutable.getX(), immutable.getY(), immutable.getZ());
                }
                if (toastAlert.get()) {
                    NotificationManager.post("Spawner Alert", "Activated at " + immutable.toShortString(), NotificationManager.Type.WARNING, 4000L);
                }
            }
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        synchronized (activatedSpawners) {
            for (BlockPos pos : activatedSpawners) {
                event.renderer.box(pos, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
                if (tracers.get()) {
                    event.renderer.line(
                        RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z,
                        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        lineColor.get()
                    );
                }
            }
        }
    }

    @Override
    public String getInfoString() {
        return String.valueOf(activatedSpawners.size());
    }
}
