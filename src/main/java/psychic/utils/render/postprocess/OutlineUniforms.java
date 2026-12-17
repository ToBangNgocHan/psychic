/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.utils.render.postprocess;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import net.minecraft.client.renderer.DynamicUniformStorage;
import org.jspecify.annotations.NonNull;

import java.nio.ByteBuffer;

public class OutlineUniforms {
    private static final int UNIFORM_SIZE = new Std140SizeCalculator()
        .putInt()
        .putFloat()
        .putInt()
        .putFloat()
        .putFloat()
        .putFloat()
        .putInt()
        .putFloat()
        .putInt()
        .putFloat()
        .putFloat()
        .putFloat()
        .get();

    private static final DynamicUniformStorage<Data> STORAGE = new DynamicUniformStorage<>("Meteor - Outline UBO", UNIFORM_SIZE, 16);

    public static void flipFrame() {
        STORAGE.endFrame();
    }

    public static GpuBufferSlice write(int width, float fillOpacity, int shapeMode, float glowMultiplier) {
        return write(width, fillOpacity, shapeMode, glowMultiplier, 0.0f, 0.0f);
    }

    public static GpuBufferSlice write(int width, float fillOpacity, int shapeMode, float glowMultiplier, float sheenIntensity, float sheenSpeed) {
        return write(width, fillOpacity, shapeMode, glowMultiplier, sheenIntensity, sheenSpeed, 0, 6.0f, false, 0.35f, 1.0f, 1.0f);
    }

    public static GpuBufferSlice write(
        int width,
        float fillOpacity,
        int shapeMode,
        float glowMultiplier,
        float sheenIntensity,
        float sheenSpeed,
        int fillPattern,
        float patternScale,
        boolean rainbowGradient,
        float rainbowSpeed,
        float rainbowScale,
        float outlineFade
    ) {
        return STORAGE.writeUniform(new Data(
            width,
            fillOpacity,
            shapeMode,
            glowMultiplier,
            sheenIntensity,
            sheenSpeed,
            fillPattern,
            patternScale,
            rainbowGradient ? 1 : 0,
            rainbowSpeed,
            rainbowScale,
            outlineFade
        ));
    }

    private record Data(
        int width,
        float fillOpacity,
        int shapeMode,
        float glowMultiplier,
        float sheenIntensity,
        float sheenSpeed,
        int fillPattern,
        float patternScale,
        int rainbowGradient,
        float rainbowSpeed,
        float rainbowScale,
        float outlineFade
    ) implements DynamicUniformStorage.DynamicUniform {
        @Override
        public void write(@NonNull ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                .putInt(width)
                .putFloat(fillOpacity)
                .putInt(shapeMode)
                .putFloat(glowMultiplier)
                .putFloat(sheenIntensity)
                .putFloat(sheenSpeed)
                .putInt(fillPattern)
                .putFloat(patternScale)
                .putInt(rainbowGradient)
                .putFloat(rainbowSpeed)
                .putFloat(rainbowScale)
                .putFloat(outlineFade);
        }
    }
}
