/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import psychic.events.render.ArmRenderEvent;
import psychic.events.render.HeldItemRendererEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.InteractionHand;
import org.joml.Vector3d;

public class HandView extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgMainHand = settings.createGroup("Main Hand");
    private final SettingGroup sgOffHand = settings.createGroup("Off Hand");
    private final SettingGroup sgArm = settings.createGroup("Arm");

    // General

    private final Setting<Boolean> followRotations = sgGeneral.add(new BoolSetting.Builder()
        .name("server-rotations")
        .description("Makes your hands follow your serverside rotations.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> oldAnimations = sgGeneral.add(new BoolSetting.Builder()
        .name("old-animations")
        .description("Changes hit animations to those like 1.8")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> skipSwapping = sgGeneral.add(new BoolSetting.Builder()
        .name("skip-swapping-animation")
        .description("Whether or not to skip the item swapping animation")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> disableFoodAnimation = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-eating-animation")
        .description("Disables the eating animation. Potentially desirable if it goes offscreen.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Boolean> swordSlash = sgGeneral.add(new BoolSetting.Builder()
        .name("sword-slash")
        .description("Replaces the sword swing animation with the offhand idle animation.")
        .defaultValue(false)
        .build()
    );

    public final Setting<SwingMode> swingMode = sgGeneral.add(new EnumSetting.Builder<SwingMode>()
        .name("swing-mode")
        .description("Modifies your client & server hand swinging.")
        .defaultValue(SwingMode.None)
        .build()
    );

    public final Setting<SwingAnimation> swingAnimation = sgGeneral.add(new EnumSetting.Builder<SwingAnimation>()
        .name("swing-animation")
        .description("Custom ThunderHack-style swing animation for the main hand.")
        .defaultValue(SwingAnimation.Default)
        .build()
    );

    private final Setting<Boolean> lowOffhand = sgGeneral.add(new BoolSetting.Builder()
        .name("low-offhand")
        .description("Keeps your offhand item (shield/totem) lowered so it does not obstruct vision.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> offhandHeight = sgGeneral.add(new DoubleSetting.Builder()
        .name("offhand-height")
        .description("Target equip height for the offhand item.")
        .defaultValue(0.55)
        .range(0.0, 1.0)
        .sliderRange(0.1, 1.0)
        .visible(lowOffhand::get)
        .build()
    );

    public final Setting<Integer> swingSpeed = sgGeneral.add(new IntSetting.Builder()
        .name("swing-speed")
        .description("The swing speed of your hands.")
        .defaultValue(6)
        .range(0, 20)
        .sliderMax(20)
        .build()
    );

    public final Setting<Double> mainSwing = sgGeneral.add(new DoubleSetting.Builder()
        .name("main-hand-progress")
        .description("The swing progress of your main hand.")
        .defaultValue(0)
        .range(0, 1)
        .sliderMax(1)
        .build()
    );

    public final Setting<Double> offSwing = sgGeneral.add(new DoubleSetting.Builder()
        .name("off-hand-progress")
        .description("The swing progress of your off hand.")
        .defaultValue(0)
        .range(0, 1)
        .sliderMax(1)
        .build()
    );

    // Main Hand

    private final Setting<Vector3d> scaleMain = sgMainHand.add(new Vector3dSetting.Builder()
        .name("scale")
        .description("The scale of your main hand.")
        .defaultValue(1, 1, 1)
        .sliderMax(5)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Vector3d> posMain = sgMainHand.add(new Vector3dSetting.Builder()
        .name("position")
        .description("The position of your main hand.")
        .defaultValue(0, 0, 0)
        .sliderRange(-3, 3)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Vector3d> rotMain = sgMainHand.add(new Vector3dSetting.Builder()
        .name("rotation")
        .description("The rotation of your main hand.")
        .defaultValue(0, 0, 0)
        .sliderRange(-180, 180)
        .decimalPlaces(0)
        .build()
    );

    // Offhand

    private final Setting<Vector3d> scaleOff = sgOffHand.add(new Vector3dSetting.Builder()
        .name("scale")
        .description("The scale of your off hand.")
        .defaultValue(1, 1, 1)
        .sliderMax(5)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Vector3d> posOff = sgOffHand.add(new Vector3dSetting.Builder()
        .name("position")
        .description("The position of your off hand.")
        .defaultValue(0, 0, 0)
        .sliderRange(-3, 3)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Vector3d> rotOff = sgOffHand.add(new Vector3dSetting.Builder()
        .name("rotation")
        .description("The rotation of your off hand.")
        .defaultValue(0, 0, 0)
        .sliderRange(-180, 180)
        .decimalPlaces(0)
        .build()
    );

    // Arm

    private final Setting<Vector3d> scaleArm = sgArm.add(new Vector3dSetting.Builder()
        .name("scale")
        .defaultValue(1, 1, 1)
        .sliderMax(5)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Vector3d> posArm = sgArm.add(new Vector3dSetting.Builder()
        .name("position")
        .defaultValue(0, 0, 0)
        .sliderRange(-3, 3)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Vector3d> rotArm = sgArm.add(new Vector3dSetting.Builder()
        .name("rotation")
        .defaultValue(0, 0, 0)
        .sliderRange(-180, 180)
        .decimalPlaces(0)
        .build()
    );

    public HandView() {
        super(Categories.Render, "hand-view", "Alters the way items are rendered in your hands.");
    }

    @EventHandler
    private void onHeldItemRender(HeldItemRendererEvent event) {
        if (Rotations.rotating && followRotations.get()) {
            applyServerRotations(event.matrix);
        }

        if (event.hand == InteractionHand.MAIN_HAND) {
            applyCustomSwing(event.matrix);
            rotate(event.matrix, rotMain.get());
            scale(event.matrix, scaleMain.get());
            translate(event.matrix, posMain.get());
        } else {
            rotate(event.matrix, rotOff.get());
            scale(event.matrix, scaleOff.get());
            translate(event.matrix, posOff.get());
        }
    }

    @EventHandler
    private void onRenderArm(ArmRenderEvent event) {
        rotate(event.matrix, rotArm.get());
        scale(event.matrix, scaleArm.get());
        translate(event.matrix, posArm.get());
    }

    private void rotate(PoseStack matrix, Vector3d rotation) {
        matrix.mulPose(Axis.XP.rotationDegrees((float) rotation.x));
        matrix.mulPose(Axis.YP.rotationDegrees((float) rotation.y));
        matrix.mulPose(Axis.ZP.rotationDegrees((float) rotation.z));
    }

    private void scale(PoseStack matrix, Vector3d scale) {
        matrix.scale((float) scale.x, (float) scale.y, (float) scale.z);
    }

    private void translate(PoseStack matrix, Vector3d translation) {
        matrix.translate((float) translation.x, (float) translation.y, (float) translation.z);
    }

    private void applyServerRotations(PoseStack matrix) {
        matrix.mulPose(Axis.XP.rotationDegrees(mc.player.getXRot() - Rotations.serverPitch));
        matrix.mulPose(Axis.YP.rotationDegrees(mc.player.getYRot() - Rotations.serverYaw));
    }

    private void applyCustomSwing(PoseStack matrix) {
        if (mc.player == null || swingAnimation.get() == SwingAnimation.Default) return;
        float swing = mc.player.getAttackAnim(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        if (swing <= 0.0f) return;

        float sin = (float) Math.sin(swing * Math.PI);
        switch (swingAnimation.get()) {
            case Thunder -> {
                matrix.translate(0.0f, 0.08f * sin, -0.15f * sin);
                matrix.mulPose(Axis.XP.rotationDegrees(-45.0f * sin));
                matrix.mulPose(Axis.YP.rotationDegrees(25.0f * sin));
                matrix.mulPose(Axis.ZP.rotationDegrees(-20.0f * sin));
            }
            case BlockHit -> {
                matrix.translate(-0.12f * sin, 0.06f * sin, -0.08f * sin);
                matrix.mulPose(Axis.YP.rotationDegrees(-35.0f * sin));
                matrix.mulPose(Axis.XP.rotationDegrees(-30.0f * sin));
            }
            case Spin -> {
                matrix.mulPose(Axis.XP.rotationDegrees(-360.0f * swing));
            }
            case Default -> {}
        }
    }

    public boolean oldAnimations() {
        return isActive() && oldAnimations.get();
    }

    public boolean skipSwapping() {
        return isActive() && skipSwapping.get();
    }

    public boolean disableFoodAnimation() {
        return isActive() && disableFoodAnimation.get();
    }

    public boolean swordSlash() {
        return isActive() && swordSlash.get();
    }

    public boolean lowOffhand() {
        return isActive() && lowOffhand.get();
    }

    public float getOffhandHeight() {
        return offhandHeight.get().floatValue();
    }

    public enum SwingAnimation {
        Default,
        Thunder,
        BlockHit,
        Spin
    }

    public enum SwingMode {
        Offhand,
        Mainhand,
        None
    }
}
