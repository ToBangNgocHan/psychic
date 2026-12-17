/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Shader passes adapted from Anubis Client (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.utils.render.postprocess;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.renderer.DynamicUniformStorage;
import org.jspecify.annotations.NonNull;
import psychic.Psychic;
import psychic.renderer.MeshRenderer;
import psychic.renderer.MeteorRenderPipelines;
import psychic.systems.modules.Modules;
import psychic.systems.modules.render.ColorGrading;
import psychic.systems.modules.render.MotionBlur;

import java.nio.ByteBuffer;

import static psychic.Psychic.mc;

/**
 * Full-screen post-processing manager for {@link MotionBlur} and {@link ColorGrading}.
 * Snapshots the main framebuffer into offscreen {@link TextureTarget}s before sampling back
 * onto the main render target to avoid GPU read/write hazards.
 */
public final class ScreenPostProcessor {
    private static RenderTarget scratchTarget;
    private static RenderTarget historyTarget;
    private static boolean historyValid;
    private static long frameCounter;

    private static ColorGrading colorGrading;
    private static MotionBlur motionBlur;

    private ScreenPostProcessor() {
    }

    public static void init() {
        int w = Math.max(1, mc.getWindow().getWidth());
        int h = Math.max(1, mc.getWindow().getHeight());
        scratchTarget = new TextureTarget(Psychic.NAME + " Post Scratch", w, h, false, GpuFormat.RGBA8_UNORM);
        historyTarget = new TextureTarget(Psychic.NAME + " MotionBlur History", w, h, false, GpuFormat.RGBA8_UNORM);
        historyValid = false;
    }

    public static void invalidateHistory() {
        historyValid = false;
    }

    public static void onResized(int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        if (scratchTarget != null) scratchTarget.resize(w, h);
        if (historyTarget != null) historyTarget.resize(w, h);
        historyValid = false;
    }

    public static void render() {
        if (mc == null || mc.level == null || scratchTarget == null || historyTarget == null) return;

        if (colorGrading == null) colorGrading = Modules.get().get(ColorGrading.class);
        if (motionBlur == null) motionBlur = Modules.get().get(MotionBlur.class);

        boolean doBlur = motionBlur != null && motionBlur.isActive();
        boolean doGrade = colorGrading != null && colorGrading.isActive();

        if (!doBlur) {
            historyValid = false;
        }
        if (!doBlur && !doGrade) return;

        RenderTarget main = mc.gameRenderer.mainRenderTarget();
        var linearSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        GpuBufferSlice postData = POST_STORAGE.writeUniform(new PostUniformData(
            (float) mc.getWindow().getWidth(),
            (float) mc.getWindow().getHeight(),
            (float) ((System.nanoTime() % 1_000_000_000_000L) / 1e9)
        ));

        // 1. Motion Blur: blend previous accumulated frame onto live frame, then snapshot result as new history.
        if (doBlur) {
            if (historyValid) {
                float retention = motionBlur.strength.get().floatValue();
                float seed = (float) ((frameCounter++ % 1024) * 1.6180339);

                MeshRenderer.begin()
                    .attachments(main)
                    .pipeline(MeteorRenderPipelines.POST_MOTION_BLUR)
                    .fullscreen()
                    .uniform("PostData", postData)
                    .uniform("MotionBlurData", BLUR_STORAGE.writeUniform(new BlurUniformData(retention, seed)))
                    .sampler("u_Texture", historyTarget.getColorTextureView(), linearSampler)
                    .end();
            }

            // Copy blended live frame into historyTarget for the next frame.
            MeshRenderer.begin()
                .attachments(historyTarget)
                .pipeline(MeteorRenderPipelines.POST_BLIT)
                .fullscreen()
                .uniform("PostData", postData)
                .sampler("u_Texture", main.getColorTextureView(), linearSampler)
                .end();
            historyValid = true;
        }

        // 2. Color Grading: snapshot live frame to scratchTarget, then grade back onto main.
        if (doGrade) {
            MeshRenderer.begin()
                .attachments(scratchTarget)
                .pipeline(MeteorRenderPipelines.POST_BLIT)
                .fullscreen()
                .uniform("PostData", postData)
                .sampler("u_Texture", main.getColorTextureView(), linearSampler)
                .end();

            MeshRenderer.begin()
                .attachments(main)
                .pipeline(MeteorRenderPipelines.POST_COLOR_GRADING)
                .fullscreen()
                .uniform("PostData", postData)
                .uniform("ColorGradingData", GRADE_STORAGE.writeUniform(new GradeUniformData(
                    colorGrading.vibrance.get().floatValue(),
                    colorGrading.contrast.get().floatValue(),
                    colorGrading.exposure.get().floatValue(),
                    colorGrading.warmth.get().floatValue(),
                    colorGrading.vignette.get().floatValue()
                )))
                .sampler("u_Texture", scratchTarget.getColorTextureView(), linearSampler)
                .end();
        }
    }

    public static void flipFrame() {
        POST_STORAGE.endFrame();
        GRADE_STORAGE.endFrame();
        BLUR_STORAGE.endFrame();
    }

    // Uniform Buffers

    private static final int POST_SIZE = new Std140SizeCalculator()
        .putVec2()
        .putFloat()
        .get();

    private static final int GRADE_SIZE = new Std140SizeCalculator()
        .putFloat()
        .putFloat()
        .putFloat()
        .putFloat()
        .putFloat()
        .get();

    private static final int BLUR_SIZE = new Std140SizeCalculator()
        .putFloat()
        .putFloat()
        .get();

    private static final DynamicUniformStorage<PostUniformData> POST_STORAGE =
        new DynamicUniformStorage<>("Psychic - ScreenPost UBO", POST_SIZE, 8);

    private static final DynamicUniformStorage<GradeUniformData> GRADE_STORAGE =
        new DynamicUniformStorage<>("Psychic - ColorGrading UBO", GRADE_SIZE, 8);

    private static final DynamicUniformStorage<BlurUniformData> BLUR_STORAGE =
        new DynamicUniformStorage<>("Psychic - MotionBlur UBO", BLUR_SIZE, 8);

    private record PostUniformData(float sizeX, float sizeY, float time) implements DynamicUniformStorage.DynamicUniform {
        @Override
        public void write(@NonNull ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer).putVec2(sizeX, sizeY).putFloat(time);
        }
    }

    private record GradeUniformData(float vibrance, float contrast, float exposure, float warmth, float vignette)
        implements DynamicUniformStorage.DynamicUniform {
        @Override
        public void write(@NonNull ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                .putFloat(vibrance)
                .putFloat(contrast)
                .putFloat(exposure)
                .putFloat(warmth)
                .putFloat(vignette);
        }
    }

    private record BlurUniformData(float retention, float seed) implements DynamicUniformStorage.DynamicUniform {
        @Override
        public void write(@NonNull ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                .putFloat(retention)
                .putFloat(seed);
        }
    }
}
