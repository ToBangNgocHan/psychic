/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ResourceLoadStateTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Accessor("fps")
    static int meteor$getFps() {
        return 0;
    }

    @Accessor("reloadStateTracker")
    ResourceLoadStateTracker meteor$getReloadStateTracker();

    @Accessor("missTime")
    int meteor$getMissTime();

    @Accessor("missTime")
    void meteor$setMissTime(int attackCooldown);

    @Invoker("startAttack")
    boolean meteor$leftClick();

    @Invoker("handleKeybinds")
    void meteor$handleInputEvents();
}
