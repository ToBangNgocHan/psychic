/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.utils.render.postprocess;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.renderer.DynamicUniformStorage;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.NonNull;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import psychic.Psychic;
import psychic.events.game.ResourcePacksReloadedEvent;
import psychic.renderer.MeshRenderer;
import psychic.renderer.MeteorRenderPipelines;
import psychic.renderer.Texture;
import psychic.systems.modules.Modules;
import psychic.systems.modules.render.Chams;
import psychic.utils.render.color.Color;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Optional;

import static psychic.Psychic.mc;

public class ChamsShader extends EntityShader {
    private static final String[] FILE_FORMATS = {"png", "jpg"};

    private static Texture IMAGE_TEX;
    private static Chams chams;

    public ChamsShader() {
        super(MeteorRenderPipelines.POST_IMAGE);
        Psychic.EVENT_BUS.subscribe(ChamsShader.class);
    }

    public static void load() {
        try {
            ByteBuffer data = null;
            for (String fileFormat : FILE_FORMATS) {
                Optional<Resource> optional = mc.getResourceManager().getResource(Psychic.identifier("textures/chams." + fileFormat));
                if (optional.isEmpty() || optional.get().open() == null) {
                    continue;
                }

                data = TextureUtil.readResource(optional.get().open());
                break;
            }
            if (data == null) return;

            data.rewind();

            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer width = stack.mallocInt(1);
                IntBuffer height = stack.mallocInt(1);
                IntBuffer comp = stack.mallocInt(1);

                STBImage.stbi_set_flip_vertically_on_load(true);
                ByteBuffer image = STBImage.stbi_load_from_memory(data, width, height, comp, 4);

                IMAGE_TEX = new Texture(width.get(0), height.get(0), GpuFormat.RGBA8_UNORM, FilterMode.NEAREST, FilterMode.NEAREST);
                IMAGE_TEX.upload(image);

                STBImage.stbi_image_free(image);
                STBImage.stbi_set_flip_vertically_on_load(false);
            }
        } catch (IOException e) {
            Psychic.LOG.error("Error loading the chams shader", e);
        }
    }

    @EventHandler
    private static void onResourcePacksReloaded(ResourcePacksReloadedEvent event) {
        load();
    }

    @Override
    protected void setupPass(MeshRenderer renderer) {
        Color color = chams.fillColor.get();
        Color glint = chams.glintColor.get();
        int shaderMode = chams.getShaderPassMode();
        float alpha = (float) Math.max(0.0, Math.min(1.0, (color.a / 255.0) * chams.fillAlpha.get()));
        float glintOverlayAlpha = (chams.mode.get() == Chams.Mode.Glint || chams.glintOverlay.get())
            ? (glint.a / 255f)
            : 0.0f;

        renderer.uniform("ImageData", UNIFORM_STORAGE.writeUniform(new UniformData(
            color.r / 255f, color.g / 255f, color.b / 255f, alpha,
            (float) shaderMode,
            chams.glintSpeed.get().floatValue(),
            chams.glintScale.get().floatValue(),
            chams.glintIntensity.get().floatValue(),
            glint.r / 255f, glint.g / 255f, glint.b / 255f, glintOverlayAlpha
        )));

        if (IMAGE_TEX != null) {
            renderer.sampler("u_TextureI", IMAGE_TEX.getTextureView(), IMAGE_TEX.getSampler());
        } else {
            renderer.sampler("u_TextureI", framebuffer.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        }
    }

    @Override
    protected boolean shouldDraw() {
        if (chams == null) chams = Modules.get().get(Chams.class);
        return chams.isShader();
    }

    @Override
    public boolean shouldDraw(Entity entity) {
        if (!shouldDraw()) return false;
        return chams.shouldDrawShader(entity);
    }

    // Uniforms

    private static final int UNIFORM_SIZE = new Std140SizeCalculator()
        .putVec4()
        .putVec4()
        .putVec4()
        .get();

    private static final DynamicUniformStorage<UniformData> UNIFORM_STORAGE = new DynamicUniformStorage<>("Meteor - Image UBO", UNIFORM_SIZE, 16);

    public static void flipFrame() {
        UNIFORM_STORAGE.endFrame();
    }

    private record UniformData(
        float r, float g, float b, float a,
        float mode, float speed, float scale, float intensity,
        float gr, float gg, float gb, float ga
    ) implements DynamicUniformStorage.DynamicUniform {
        @Override
        public void write(@NonNull ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                .putVec4(r, g, b, a)
                .putVec4(mode, speed, scale, intensity)
                .putVec4(gr, gg, gb, ga);
        }
    }
}
