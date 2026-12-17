/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 * Upgraded with RusherHack-style survival & highway autopilot: Cardinal/Highway/TargetCoords
 * yaw lock, auto-jump over 1-block steps, lava/fire/cliff hazard avoidance, and eat pause.
 */

package psychic.systems.modules.movement;

import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import psychic.events.entity.player.PlayerMoveEvent;
import psychic.events.meteor.KeyInputEvent;
import psychic.events.meteor.MouseClickEvent;
import psychic.events.world.TickEvent;
import psychic.mixininterface.IVec3;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.systems.modules.player.AutoEat;
import psychic.systems.modules.player.AutoGap;
import psychic.utils.misc.input.KeyAction;

public class AutoWalk extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgHighway = settings.createGroup("Highway & Safety");

    private final Setting<Direction> direction = sgGeneral.add(new EnumSetting.Builder<Direction>()
        .name("direction")
        .description("The direction to walk.")
        .defaultValue(Direction.Forwards)
        .onChanged(_ -> {
            if (isActive()) unpress();
        })
        .build()
    );

    private final Setting<Boolean> disableOnInput = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-on-input")
        .description("Disable module on manual movement input.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> disableOnY = sgGeneral.add(new BoolSetting.Builder()
        .name("disable-on-y-change")
        .description("Disable module if player moves vertically.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> waitForChunks = sgGeneral.add(new BoolSetting.Builder()
        .name("no-unloaded-chunks")
        .description("Do not allow movement into unloaded chunks.")
        .defaultValue(true)
        .build()
    );

    // Highway & Safety (RusherHack survival travel)

    private final Setting<SnapMode> snapYaw = sgHighway.add(new EnumSetting.Builder<SnapMode>()
        .name("yaw-lock")
        .description("Locks yaw to cardinal axes (90°), highways (45°), or steers toward target X/Z coordinates.")
        .defaultValue(SnapMode.None)
        .build()
    );

    private final Setting<Integer> targetX = sgHighway.add(new IntSetting.Builder()
        .name("target-x")
        .description("Destination X coordinate when Yaw Lock is set to Target Coords.")
        .defaultValue(0)
        .noSlider()
        .visible(() -> snapYaw.get() == SnapMode.TargetCoords)
        .build()
    );

    private final Setting<Integer> targetZ = sgHighway.add(new IntSetting.Builder()
        .name("target-z")
        .description("Destination Z coordinate when Yaw Lock is set to Target Coords.")
        .defaultValue(0)
        .noSlider()
        .visible(() -> snapYaw.get() == SnapMode.TargetCoords)
        .build()
    );

    private final Setting<Integer> stopRadius = sgHighway.add(new IntSetting.Builder()
        .name("stop-radius")
        .description("Stops AutoWalk when within this many blocks of target coordinates.")
        .defaultValue(4)
        .range(1, 64)
        .sliderRange(2, 32)
        .visible(() -> snapYaw.get() == SnapMode.TargetCoords)
        .build()
    );

    private final Setting<Boolean> autoJump = sgHighway.add(new BoolSetting.Builder()
        .name("auto-jump")
        .description("Automatically jumps over 1-block obstacles while walking.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> avoidHazards = sgHighway.add(new BoolSetting.Builder()
        .name("avoid-hazards")
        .description("Pauses or stops AutoWalk when Lava, Fire, Powder Snow, Cactus, or a deep cliff drop is directly ahead.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> maxDrop = sgHighway.add(new IntSetting.Builder()
        .name("max-drop")
        .description("Maximum safe drop height (blocks) ahead before hazard stop triggers.")
        .defaultValue(3)
        .range(2, 12)
        .sliderRange(2, 8)
        .visible(avoidHazards::get)
        .build()
    );

    private final Setting<Boolean> disableOnHazard = sgHighway.add(new BoolSetting.Builder()
        .name("disable-on-hazard")
        .description("Disables AutoWalk instead of merely pausing when a hazard is detected ahead.")
        .defaultValue(false)
        .visible(avoidHazards::get)
        .build()
    );

    private final Setting<Boolean> pauseOnEat = sgHighway.add(new BoolSetting.Builder()
        .name("pause-on-eat")
        .description("Temporarily pauses walking while AutoEat or AutoGap is eating.")
        .defaultValue(false)
        .build()
    );

    private boolean hazardPaused;

    public AutoWalk() {
        super(Categories.Movement, "walk", "Automatically walks with RusherHack-style highway yaw lock, auto-jump, and hazard avoidance.", "auto-walk");
    }

    @Override
    public void onActivate() {
        hazardPaused = false;
    }

    @Override
    public void onDeactivate() {
        unpress();
        hazardPaused = false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;

        if (disableOnY.get() && mc.player.yo != mc.player.getY()) {
            toggle();
            return;
        }

        // Yaw lock / Target Coords steering
        switch (snapYaw.get()) {
            case Cardinal -> mc.player.setYRot(Math.round(mc.player.getYRot() / 90.0f) * 90.0f);
            case Highway -> mc.player.setYRot(Math.round(mc.player.getYRot() / 45.0f) * 45.0f);
            case TargetCoords -> {
                double dx = targetX.get() + 0.5 - mc.player.getX();
                double dz = targetZ.get() + 0.5 - mc.player.getZ();
                double r = stopRadius.get();
                if (dx * dx + dz * dz <= r * r) {
                    info("Reached target coordinates (%d, %d).", targetX.get(), targetZ.get());
                    toggle();
                    return;
                }
                float desiredYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI) - 90.0);
                mc.player.setYRot(desiredYaw);
            }
            case None -> {}
        }

        if (pauseOnEat.get()) {
            AutoEat autoEat = Modules.get().get(AutoEat.class);
            AutoGap autoGap = Modules.get().get(AutoGap.class);
            if ((autoEat != null && autoEat.eating) || (autoGap != null && autoGap.isEating())) {
                unpress();
                return;
            }
        }

        if (avoidHazards.get() && isHazardAhead()) {
            unpress();
            if (!hazardPaused) {
                warning("Hazard detected ahead!");
                hazardPaused = true;
            }
            if (disableOnHazard.get()) toggle();
            return;
        }
        hazardPaused = false;

        switch (direction.get()) {
            case Forwards -> mc.options.keyUp.setDown(true);
            case Backwards -> mc.options.keyDown.setDown(true);
            case Left -> mc.options.keyLeft.setDown(true);
            case Right -> mc.options.keyRight.setDown(true);
        }

        if (autoJump.get() && mc.player.onGround() && mc.player.horizontalCollision) {
            mc.player.jumpFromGround();
        }
    }

    private boolean isHazardAhead() {
        float yaw = mc.player.getYRot();
        switch (direction.get()) {
            case Backwards -> yaw += 180.0f;
            case Left -> yaw -= 90.0f;
            case Right -> yaw += 90.0f;
            case Forwards -> {}
        }

        double rad = Math.toRadians(yaw);
        double dirX = -Math.sin(rad);
        double dirZ = Math.cos(rad);

        double checkX = mc.player.getX() + dirX * 1.15;
        double checkZ = mc.player.getZ() + dirZ * 1.15;
        int bx = Mth.floor(checkX);
        int by = Mth.floor(mc.player.getY());
        int bz = Mth.floor(checkZ);

        // Check head/feet/floor block hazards
        for (int dy = -1; dy <= 1; dy++) {
            BlockPos pos = new BlockPos(bx, by + dy, bz);
            BlockState state = mc.level.getBlockState(pos);
            if (state.getFluidState().is(FluidTags.LAVA)
                || state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.CACTUS)) {
                return true;
            }
        }

        // Check steep cliff / void drop when grounded
        if (mc.player.onGround()) {
            int dropLimit = maxDrop.get();
            boolean foundFloor = false;
            for (int dy = 1; dy <= dropLimit; dy++) {
                BlockPos below = new BlockPos(bx, by - dy, bz);
                BlockState state = mc.level.getBlockState(below);
                if (!state.getCollisionShape(mc.level, below).isEmpty() || state.getFluidState().is(FluidTags.WATER)) {
                    foundFloor = true;
                    break;
                }
            }
            if (!foundFloor) return true;
        }

        return false;
    }

    private void onMovement() {
        if (!disableOnInput.get()) return;
        if (mc.gui.screen() != null) {
            GUIMove guiMove = Modules.get().get(GUIMove.class);
            if (!guiMove.isActive()) return;
            if (guiMove.skip()) return;
        }
        toggle();
    }

    @EventHandler
    private void onKey(KeyInputEvent event) {
        if (isMovementKey(event.input) && event.action == KeyAction.Press) onMovement();
    }

    @EventHandler
    private void onMouseClick(MouseClickEvent event) {
        if (isMovementButton(event.click) && event.action == KeyAction.Press) onMovement();
    }

    @EventHandler
    private void onPlayerMove(PlayerMoveEvent event) {
        if (waitForChunks.get()) {
            int chunkX = (int) ((mc.player.getX() + event.movement.x * 2) / 16);
            int chunkZ = (int) ((mc.player.getZ() + event.movement.z * 2) / 16);
            if (!mc.level.getChunkSource().hasChunk(chunkX, chunkZ)) {
                ((IVec3) event.movement).meteor$set(0, event.movement.y, 0);
            }
        }
    }

    private void unpress() {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
    }

    private boolean isMovementKey(KeyEvent input) {
        return mc.options.keyUp.matches(input)
            || mc.options.keyDown.matches(input)
            || mc.options.keyLeft.matches(input)
            || mc.options.keyRight.matches(input)
            || mc.options.keyShift.matches(input)
            || mc.options.keyJump.matches(input);
    }

    private boolean isMovementButton(MouseButtonEvent click) {
        return mc.options.keyUp.matchesMouse(click)
            || mc.options.keyDown.matchesMouse(click)
            || mc.options.keyLeft.matchesMouse(click)
            || mc.options.keyRight.matchesMouse(click)
            || mc.options.keyShift.matchesMouse(click)
            || mc.options.keyJump.matchesMouse(click);
    }

    @Override
    public String getInfoString() {
        if (hazardPaused) return "Hazard";
        if (snapYaw.get() == SnapMode.TargetCoords && mc.player != null) {
            double dist = Math.hypot(targetX.get() - mc.player.getX(), targetZ.get() - mc.player.getZ());
            return Math.round(dist) + "m";
        }
        return snapYaw.get() == SnapMode.None ? direction.get().name() : snapYaw.get().name();
    }

    public enum Direction {
        Forwards,
        Backwards,
        Left,
        Right
    }

    public enum SnapMode {
        None,
        Cardinal,
        Highway,
        TargetCoords;

        @Override
        public String toString() {
            return this == TargetCoords ? "Target Coords" : super.toString();
        }
    }
}
