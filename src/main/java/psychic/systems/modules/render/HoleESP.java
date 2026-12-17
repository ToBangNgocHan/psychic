/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.render;

import psychic.events.render.Render3DEvent;
import psychic.events.world.TickEvent;
import psychic.mixin.BlockBehaviourAccessor;
import psychic.renderer.Renderer3D;
import psychic.renderer.ShapeMode;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;
import psychic.utils.misc.Pool;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.SettingColor;
import psychic.utils.world.BlockIterator;
import psychic.utils.world.Dir;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import psychic.systems.friends.Friends;

import java.util.ArrayList;
import java.util.List;

public class HoleESP extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");
    private final SettingGroup sgRusher = settings.createGroup("City & Void ESP");

    // General

    private final Setting<Integer> horizontalRadius = sgGeneral.add(new IntSetting.Builder()
        .name("horizontal-radius")
        .description("Horizontal radius in which to search for holes.")
        .defaultValue(10)
        .min(0)
        .sliderMax(32)
        .build()
    );

    private final Setting<Integer> verticalRadius = sgGeneral.add(new IntSetting.Builder()
        .name("vertical-radius")
        .description("Vertical radius in which to search for holes.")
        .defaultValue(5)
        .min(0)
        .sliderMax(32)
        .build()
    );

    private final Setting<Integer> holeHeight = sgGeneral.add(new IntSetting.Builder()
        .name("min-height")
        .description("Minimum hole height required to be rendered.")
        .defaultValue(3)
        .min(1)
        .sliderMin(1)
        .build()
    );

    private final Setting<Boolean> doubles = sgGeneral.add(new BoolSetting.Builder()
        .name("doubles")
        .description("Highlights double holes that can be stood across.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreOwn = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-own")
        .description("Ignores rendering the hole you are currently standing in.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> webs = sgGeneral.add(new BoolSetting.Builder()
        .name("webs")
        .description("Whether to show holes that have webs inside of them.")
        .defaultValue(false)
        .build()
    );

    // Render

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the shapes are rendered.")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<Double> height = sgRender.add(new DoubleSetting.Builder()
        .name("height")
        .description("The height of rendering.")
        .defaultValue(0.2)
        .min(0)
        .build()
    );

    private final Setting<Boolean> topQuad = sgRender.add(new BoolSetting.Builder()
        .name("top-quad")
        .description("Whether to render a quad at the top of the hole.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> bottomQuad = sgRender.add(new BoolSetting.Builder()
        .name("bottom-quad")
        .description("Whether to render a quad at the bottom of the hole.")
        .defaultValue(false)
        .build()
    );

    private final Setting<SettingColor> bedrockColorTop = sgRender.add(new ColorSetting.Builder()
        .name("bedrock-top")
        .description("The top color for holes that are completely bedrock.")
        .defaultValue(new SettingColor(100, 255, 0, 200))
        .build()
    );

    private final Setting<SettingColor> bedrockColorBottom = sgRender.add(new ColorSetting.Builder()
        .name("bedrock-bottom")
        .description("The bottom color for holes that are completely bedrock.")
        .defaultValue(new SettingColor(100, 255, 0, 0))
        .build()
    );

    private final Setting<SettingColor> obsidianColorTop = sgRender.add(new ColorSetting.Builder()
        .name("obsidian-top")
        .description("The top color for holes that are completely obsidian.")
        .defaultValue(new SettingColor(255, 0, 0, 200))
        .build()
    );

    private final Setting<SettingColor> obsidianColorBottom = sgRender.add(new ColorSetting.Builder()
        .name("obsidian-bottom")
        .description("The bottom color for holes that are completely obsidian.")
        .defaultValue(new SettingColor(255, 0, 0, 0))
        .build()
    );

    private final Setting<SettingColor> mixedColorTop = sgRender.add(new ColorSetting.Builder()
        .name("mixed-top")
        .description("The top color for holes that have mixed bedrock and obsidian.")
        .defaultValue(new SettingColor(255, 127, 0, 200))
        .build()
    );

    private final Setting<SettingColor> mixedColorBottom = sgRender.add(new ColorSetting.Builder()
        .name("mixed-bottom")
        .description("The bottom color for holes that have mixed bedrock and obsidian.")
        .defaultValue(new SettingColor(255, 127, 0, 0))
        .build()
    );

    // RusherHack-style CityESP & VoidESP

    private final Setting<Boolean> cityEsp = sgRusher.add(new BoolSetting.Builder()
        .name("city-esp")
        .description("RusherHack-style CityESP: highlights mineable obsidian surround blocks around nearby enemies.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> cityRange = sgRusher.add(new DoubleSetting.Builder()
        .name("city-range")
        .description("Maximum enemy range for CityESP.")
        .defaultValue(8.0)
        .range(3.0, 20.0)
        .sliderRange(4.0, 12.0)
        .visible(cityEsp::get)
        .build()
    );

    private final Setting<SettingColor> cityColor = sgRusher.add(new ColorSetting.Builder()
        .name("city-color")
        .description("Highlight color for mineable enemy surround blocks.")
        .defaultValue(new SettingColor(255, 55, 165, 130))
        .visible(cityEsp::get)
        .build()
    );

    private final Setting<Boolean> voidEsp = sgRusher.add(new BoolSetting.Builder()
        .name("void-esp")
        .description("RusherHack-style VoidESP: highlights missing-bedrock void holes at world bottom.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> voidRange = sgRusher.add(new IntSetting.Builder()
        .name("void-range")
        .description("Horizontal scan radius for VoidESP.")
        .defaultValue(14)
        .range(4, 32)
        .sliderRange(6, 24)
        .visible(voidEsp::get)
        .build()
    );

    private final Setting<SettingColor> voidColor = sgRusher.add(new ColorSetting.Builder()
        .name("void-color")
        .description("Highlight color for void holes.")
        .defaultValue(new SettingColor(165, 45, 255, 150))
        .visible(voidEsp::get)
        .build()
    );

    private final Pool<Hole> holePool = new Pool<>(Hole::new);
    private final List<Hole> holes = new ArrayList<>();
    private final List<BlockPos> cityBlocks = new ArrayList<>();
    private final List<BlockPos> voidHoles = new ArrayList<>();
    private final Color outlineWork = new Color();

    private final byte NULL = 0;

    public HoleESP() {
        super(Categories.Render, "hole-esp", "Displays holes that you will take less damage in.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        holePool.freeAll(holes);
        holes.clear();
        cityBlocks.clear();
        voidHoles.clear();

        if (mc.level == null || mc.player == null) return;

        // RusherHack-style CityESP: find mineable obsidian surround blocks around enemies
        if (cityEsp.get()) {
            double maxSq = cityRange.get() * cityRange.get();
            Direction[] horiz = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
            for (Player player : mc.level.players()) {
                if (player == mc.player || !player.isAlive() || Friends.get().isFriend(player)) continue;
                if (mc.player.distanceToSqr(player) > maxSq) continue;

                BlockPos feet = player.blockPosition();
                for (Direction dir : horiz) {
                    BlockPos wall = feet.relative(dir);
                    Block b = mc.level.getBlockState(wall).getBlock();
                    if (b == Blocks.OBSIDIAN || b == Blocks.ENDER_CHEST || b == Blocks.CRYING_OBSIDIAN) {
                        BlockPos outside = wall.relative(dir);
                        if (mc.level.getBlockState(outside).isAir() && mc.level.getBlockState(outside.above()).isAir()) {
                            cityBlocks.add(wall);
                        }
                    }
                }
            }
        }

        // RusherHack-style VoidESP: detect open holes at world bottom
        if (voidEsp.get()) {
            int minY = mc.level.getMinY();
            if (mc.player.getY() <= minY + 32) {
                int r = voidRange.get();
                int px = mc.player.blockPosition().getX();
                int pz = mc.player.blockPosition().getZ();
                BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        probe.set(px + dx, minY, pz + dz);
                        if (mc.level.getBlockState(probe).isAir()) {
                            voidHoles.add(probe.immutable());
                        }
                    }
                }
            }
        }

        // Probe for holes
        BlockIterator.register(horizontalRadius.get(), verticalRadius.get(), (blockPos, _) -> {
            if (!validHole(blockPos)) return;

            int bedrock = 0, obsidian = 0;
            Direction air = null;

            for (Direction direction : Direction.values()) {
                if (direction == Direction.UP) continue;
                BlockPos offsetPos = blockPos.relative(direction);
                Block block = mc.level.getBlockState(offsetPos).getBlock();
                boolean breakable = block.defaultDestroyTime() >= 0;

                if (((BlockBehaviourAccessor) block).meteor$isHasCollision() && !breakable) bedrock++;
                else if (block.getExplosionResistance() >= 600 && breakable) obsidian++;
                else if (direction == Direction.DOWN) return;
                else if (doubles.get() && air == null && validHole(offsetPos)) {
                    for (Direction dir : Direction.values()) {
                        if (dir == direction.getOpposite() || dir == Direction.UP) continue;

                        block = mc.level.getBlockState(offsetPos.relative(dir)).getBlock();
                        breakable = block.defaultDestroyTime() >= 0;

                        if (((BlockBehaviourAccessor) block).meteor$isHasCollision() && !breakable) bedrock++;
                        else if (block.getExplosionResistance() >= 600 && breakable) obsidian++;
                        else return;
                    }

                    air = direction;
                }
            }

            if (obsidian + bedrock == 5 && air == null) {
                holes.add(holePool.get().set(blockPos, obsidian == 5 ? Hole.Type.Obsidian : (bedrock == 5 ? Hole.Type.Bedrock : Hole.Type.Mixed), NULL));
            } else if (obsidian + bedrock == 8 && doubles.get() && air != null) {
                holes.add(holePool.get().set(blockPos, obsidian == 8 ? Hole.Type.Obsidian : (bedrock == 8 ? Hole.Type.Bedrock : Hole.Type.Mixed), Dir.get(air)));
            }
        });
    }

    private boolean validHole(BlockPos pos) {
        if (ignoreOwn.get() && mc.player.blockPosition().equals(pos)) return false;

        LevelChunk chunk = mc.level.getChunk(SectionPos.posToSectionCoord(pos.getX()), SectionPos.posToSectionCoord(pos.getZ()));
        Block block = chunk.getBlockState(pos).getBlock();
        if (!webs.get() && block == Blocks.COBWEB) return false;

        if (((BlockBehaviourAccessor) block).meteor$isHasCollision()) return false;

        for (int i = 0; i < holeHeight.get(); i++) {
            if (((BlockBehaviourAccessor) chunk.getBlockState(pos.above(i)).getBlock()).meteor$isHasCollision())
                return false;
        }

        return true;
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        for (Hole hole : holes)
            hole.render(event.renderer, shapeMode.get(), height.get(), topQuad.get(), bottomQuad.get());

        if (cityEsp.get() && !cityBlocks.isEmpty()) {
            Color c = cityColor.get();
            outlineWork.set(c.r, c.g, c.b, Math.min(255, c.a + 90));
            for (BlockPos pos : cityBlocks) {
                event.renderer.box(pos, c, outlineWork, shapeMode.get(), 0);
            }
        }

        if (voidEsp.get() && !voidHoles.isEmpty()) {
            Color c = voidColor.get();
            outlineWork.set(c.r, c.g, c.b, Math.min(255, c.a + 90));
            for (BlockPos pos : voidHoles) {
                event.renderer.box(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 0.12, pos.getZ() + 1, c, outlineWork, shapeMode.get(), 0);
            }
        }
    }

    private static class Hole {
        public BlockPos.MutableBlockPos blockPos = new BlockPos.MutableBlockPos();
        public byte exclude;
        public Type type;

        public Hole set(BlockPos blockPos, Type type, byte exclude) {
            this.blockPos.set(blockPos);
            this.exclude = exclude;
            this.type = type;

            return this;
        }

        public Color getTopColor() {
            return switch (this.type) {
                case Obsidian -> Modules.get().get(HoleESP.class).obsidianColorTop.get();
                case Bedrock -> Modules.get().get(HoleESP.class).bedrockColorTop.get();
                default -> Modules.get().get(HoleESP.class).mixedColorTop.get();
            };
        }

        public Color getBottomColor() {
            return switch (this.type) {
                case Obsidian -> Modules.get().get(HoleESP.class).obsidianColorBottom.get();
                case Bedrock -> Modules.get().get(HoleESP.class).bedrockColorBottom.get();
                default -> Modules.get().get(HoleESP.class).mixedColorBottom.get();
            };
        }

        public void render(Renderer3D renderer, ShapeMode mode, double height, boolean topQuad, boolean bottomQuad) {
            int x = blockPos.getX();
            int y = blockPos.getY();
            int z = blockPos.getZ();

            Color top = getTopColor();
            Color bottom = getBottomColor();

            int originalTopA = top.a;
            int originalBottompA = bottom.a;

            if (mode.lines()) {
                if (Dir.isNot(exclude, Dir.WEST) && Dir.isNot(exclude, Dir.NORTH))
                    renderer.line(x, y, z, x, y + height, z, bottom, top);
                if (Dir.isNot(exclude, Dir.WEST) && Dir.isNot(exclude, Dir.SOUTH))
                    renderer.line(x, y, z + 1, x, y + height, z + 1, bottom, top);
                if (Dir.isNot(exclude, Dir.EAST) && Dir.isNot(exclude, Dir.NORTH))
                    renderer.line(x + 1, y, z, x + 1, y + height, z, bottom, top);
                if (Dir.isNot(exclude, Dir.EAST) && Dir.isNot(exclude, Dir.SOUTH))
                    renderer.line(x + 1, y, z + 1, x + 1, y + height, z + 1, bottom, top);

                if (Dir.isNot(exclude, Dir.NORTH)) renderer.line(x, y, z, x + 1, y, z, bottom);
                if (Dir.isNot(exclude, Dir.NORTH)) renderer.line(x, y + height, z, x + 1, y + height, z, top);
                if (Dir.isNot(exclude, Dir.SOUTH)) renderer.line(x, y, z + 1, x + 1, y, z + 1, bottom);
                if (Dir.isNot(exclude, Dir.SOUTH)) renderer.line(x, y + height, z + 1, x + 1, y + height, z + 1, top);

                if (Dir.isNot(exclude, Dir.WEST)) renderer.line(x, y, z, x, y, z + 1, bottom);
                if (Dir.isNot(exclude, Dir.WEST)) renderer.line(x, y + height, z, x, y + height, z + 1, top);
                if (Dir.isNot(exclude, Dir.EAST)) renderer.line(x + 1, y, z, x + 1, y, z + 1, bottom);
                if (Dir.isNot(exclude, Dir.EAST)) renderer.line(x + 1, y + height, z, x + 1, y + height, z + 1, top);
            }

            if (mode.sides()) {
                top.a = originalTopA / 2;
                bottom.a = originalBottompA / 2;

                if (Dir.isNot(exclude, Dir.UP) && topQuad)
                    renderer.quad(x, y + height, z, x, y + height, z + 1, x + 1, y + height, z + 1, x + 1, y + height, z, top); // Top
                if (Dir.isNot(exclude, Dir.DOWN) && bottomQuad)
                    renderer.quad(x, y, z, x, y, z + 1, x + 1, y, z + 1, x + 1, y, z, bottom); // Bottom

                if (Dir.isNot(exclude, Dir.NORTH))
                    renderer.gradientQuadVertical(x, y, z, x + 1, y + height, z, top, bottom); // North
                if (Dir.isNot(exclude, Dir.SOUTH))
                    renderer.gradientQuadVertical(x, y, z + 1, x + 1, y + height, z + 1, top, bottom); // South

                if (Dir.isNot(exclude, Dir.WEST))
                    renderer.gradientQuadVertical(x, y, z, x, y + height, z + 1, top, bottom); // West
                if (Dir.isNot(exclude, Dir.EAST))
                    renderer.gradientQuadVertical(x + 1, y, z, x + 1, y + height, z + 1, top, bottom); // East

                top.a = originalTopA;
                bottom.a = originalBottompA;
            }
        }

        public enum Type {
            Bedrock,
            Obsidian,
            Mixed
        }
    }
}
