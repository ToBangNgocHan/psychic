/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-inspired BossStack support.
 */

package psychic.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import psychic.systems.modules.Modules;
import psychic.systems.modules.render.BossStack;
import psychic.systems.modules.render.NoRender;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Mixin(BossHealthOverlay.class)
public abstract class BossHealthOverlayMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private Map<UUID, LerpingBossEvent> events;

    @Shadow
    protected abstract void extractBar(GuiGraphicsExtractor graphics, int x, int y, BossEvent bossEvent);

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void onRender(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        Modules modules = Modules.get();
        if (modules == null) return;

        if (modules.get(NoRender.class).noBossBar()) {
            ci.cancel();
            return;
        }

        BossStack bossStack = modules.get(BossStack.class);
        if (bossStack == null || !bossStack.isActive() || events.isEmpty()) return;

        ci.cancel();
        graphics.nextStratum();
        ProfilerFiller profiler = Profiler.get();
        profiler.push("bossHealth");

        int width = graphics.guiWidth();
        int y = 12;

        if (bossStack.mode.get() == BossStack.Mode.Minimize) {
            LerpingBossEvent first = events.values().iterator().next();
            int total = events.size();
            Component title = total > 1
                ? first.getName().copy().append(Component.literal(" (+" + (total - 1) + ")"))
                : first.getName();
            renderSingleBar(graphics, width, y, first, title);
        } else {
            Map<String, LerpingBossEvent> unique = new LinkedHashMap<>();
            Map<String, Integer> counts = new LinkedHashMap<>();

            for (LerpingBossEvent event : events.values()) {
                String key = event.getName().getString();
                unique.putIfAbsent(key, event);
                counts.merge(key, 1, Integer::sum);
            }

            for (Map.Entry<String, LerpingBossEvent> entry : unique.entrySet()) {
                LerpingBossEvent event = entry.getValue();
                int count = counts.getOrDefault(entry.getKey(), 1);
                Component title = count > 1
                    ? event.getName().copy().append(Component.literal(" x" + count))
                    : event.getName();
                renderSingleBar(graphics, width, y, event, title);
                y += 19;
                if (y >= graphics.guiHeight() / 3) break;
            }
        }

        profiler.pop();
    }

    private void renderSingleBar(GuiGraphicsExtractor graphics, int width, int y, LerpingBossEvent event, Component title) {
        int barX = width / 2 - 91;
        extractBar(graphics, barX, y, event);
        int textW = minecraft.font.width(title);
        int textX = width / 2 - textW / 2;
        graphics.text(minecraft.font, title, textX, y - 9, -1);
    }
}
