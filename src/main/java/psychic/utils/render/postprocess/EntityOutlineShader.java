package psychic.utils.render.postprocess;

import net.minecraft.world.entity.Entity;
import psychic.renderer.MeshRenderer;
import psychic.renderer.MeteorRenderPipelines;
import psychic.systems.modules.Modules;
import psychic.systems.modules.render.ESP;

public class EntityOutlineShader extends EntityShader {
    private static ESP esp;

    public EntityOutlineShader() {
        super(MeteorRenderPipelines.POST_OUTLINE);
    }

    @Override
    protected boolean shouldDraw() {
        if (esp == null) esp = Modules.get().get(ESP.class);
        return esp.isShader();
    }

    @Override
    public boolean shouldDraw(Entity entity) {
        if (!shouldDraw()) return false;
        return !esp.shouldSkip(entity);
    }

    @Override
    protected void setupPass(MeshRenderer renderer) {
        renderer.uniform("OutlineData", OutlineUniforms.write(
            esp.outlineWidth.get(),
            esp.fillOpacity.get().floatValue(),
            esp.shapeMode.get().ordinal(),
            esp.glowMultiplier.get().floatValue(),
            esp.sheenIntensity.get().floatValue(),
            esp.sheenSpeed.get().floatValue(),
            esp.shaderFillPattern.get().ordinal(),
            esp.patternScale.get().floatValue(),
            esp.rainbowGradient.get(),
            esp.rainbowSpeed.get().floatValue(),
            esp.rainbowScale.get().floatValue(),
            esp.outlineFade.get().floatValue()
        ));
    }
}
