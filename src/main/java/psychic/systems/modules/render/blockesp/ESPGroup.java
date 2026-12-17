/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.render.blockesp;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import psychic.events.render.Render3DEvent;
import psychic.systems.modules.Modules;
import psychic.utils.misc.PerformanceBudget;
import psychic.utils.misc.UnorderedArrayList;
import psychic.utils.render.BlockClusterGeometry;
import psychic.utils.render.RenderUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Set;

import static psychic.Psychic.mc;

public class ESPGroup {
    private static final BlockESP blockEsp = Modules.get().get(BlockESP.class);

    private final Block block;

    public final UnorderedArrayList<ESPBlock> blocks = new UnorderedArrayList<>();

    private double sumX, sumY, sumZ;
    private BlockClusterGeometry.Mesh clusterMesh = BlockClusterGeometry.Mesh.EMPTY;
    private boolean meshDirty = true;
    private boolean fullCubeEligible = true;

    public ESPGroup(Block block) {
        this.block = block;
        this.fullCubeEligible = isFullCubeBlock(block);
    }

    private static boolean isFullCubeBlock(Block block) {
        if (mc == null || mc.level == null) return true;
        VoxelShape shape = block.defaultBlockState().getShape(mc.level, BlockPos.ZERO);
        return shape.isEmpty() || shape.equals(Shapes.block());
    }

    public boolean isFullCubeEligible() {
        return fullCubeEligible;
    }

    public void invalidateMesh() {
        meshDirty = true;
    }

    public boolean isMeshDirty() {
        return meshDirty;
    }

    public void rebuildClusterMesh() {
        if (!fullCubeEligible || blocks.isEmpty()) {
            clusterMesh = BlockClusterGeometry.Mesh.EMPTY;
            meshDirty = false;
            return;
        }

        long start = System.nanoTime();
        List<BlockPos> positions = new ArrayList<>(blocks.size());
        for (ESPBlock b : blocks) {
            positions.add(new BlockPos(b.x, b.y, b.z));
        }
        clusterMesh = BlockClusterGeometry.build(positions);
        meshDirty = false;
        PerformanceBudget.record(System.nanoTime() - start);
    }

    public void renderCluster(Render3DEvent event) {
        if (!fullCubeEligible) {
            for (ESPBlock b : blocks) b.render(event);
            return;
        }
        if (meshDirty) {
            if (PerformanceBudget.hasRemaining() || clusterMesh.isEmpty()) {
                rebuildClusterMesh();
            }
        }
        if (!clusterMesh.isEmpty()) {
            ESPBlockData blockData = blockEsp.getBlockData(block);
            clusterMesh.render(event.renderer, blockData.sideColor, blockData.lineColor, blockData.shapeMode);
        }
    }

    public void add(ESPBlock block, boolean removeFromOld, boolean splitGroup) {
        blocks.add(block);
        sumX += block.x;
        sumY += block.y;
        sumZ += block.z;
        meshDirty = true;

        if (block.group != null && removeFromOld) block.group.remove(block, splitGroup);
        block.group = this;
    }

    public void add(ESPBlock block) {
        add(block, true, true);
    }

    public void remove(ESPBlock block, boolean splitGroup) {
        blocks.remove(block);
        sumX -= block.x;
        sumY -= block.y;
        sumZ -= block.z;
        meshDirty = true;

        if (blocks.isEmpty()) blockEsp.removeGroup(block.group);
        else if (splitGroup) {
            trySplit(block);
        }
    }

    public void remove(ESPBlock block) {
        remove(block, true);
    }

    private void trySplit(ESPBlock block) {
        Set<ESPBlock> neighbours = new ObjectOpenHashSet<>(6);

        for (int side : ESPBlock.SIDES) {
            if ((block.neighbours & side) == side) {
                ESPBlock neighbour = block.getSideBlock(side);
                if (neighbour != null) neighbours.add(neighbour);
            }
        }
        if (neighbours.size() <= 1) return;

        Set<ESPBlock> remainingBlocks = new ObjectOpenHashSet<>(blocks);
        Queue<ESPBlock> blocksToCheck = new ArrayDeque<>();

        blocksToCheck.offer(blocks.getFirst());
        remainingBlocks.remove(blocks.getFirst());
        neighbours.remove(blocks.getFirst());

        loop:
        {
            while (!blocksToCheck.isEmpty()) {
                ESPBlock b = blocksToCheck.poll();

                for (int side : ESPBlock.SIDES) {
                    if ((b.neighbours & side) != side) continue;
                    ESPBlock neighbour = b.getSideBlock(side);

                    if (neighbour != null && remainingBlocks.contains(neighbour)) {
                        blocksToCheck.offer(neighbour);
                        remainingBlocks.remove(neighbour);

                        neighbours.remove(neighbour);
                        if (neighbours.isEmpty()) break loop;
                    }
                }
            }
        }

        if (!neighbours.isEmpty()) {
            ESPGroup group = blockEsp.newGroup(this.block);
            group.blocks.ensureCapacity(remainingBlocks.size());

            blocks.removeIf(remainingBlocks::contains);

            for (ESPBlock b : remainingBlocks) {
                group.add(b, false, false);

                sumX -= b.x;
                sumY -= b.y;
                sumZ -= b.z;
            }
            meshDirty = true;

            if (neighbours.size() > 1) {
                block.neighbours = 0;

                for (ESPBlock b : neighbours) {
                    int x = b.x - block.x;
                    if (x == 1) block.neighbours |= ESPBlock.RI;
                    else if (x == -1) block.neighbours |= ESPBlock.LE;

                    int y = b.y - block.y;
                    if (y == 1) block.neighbours |= ESPBlock.TO;
                    else if (y == -1) block.neighbours |= ESPBlock.BO;

                    int z = b.z - block.z;
                    if (z == 1) block.neighbours |= ESPBlock.FO;
                    else if (z == -1) block.neighbours |= ESPBlock.BA;
                }

                group.trySplit(block);
            }
        }
    }

    public void merge(ESPGroup group) {
        blocks.ensureCapacity(blocks.size() + group.blocks.size());
        for (ESPBlock block : group.blocks) add(block, false, false);
        meshDirty = true;
        blockEsp.removeGroup(group);
    }

    public void render(Render3DEvent event) {
        ESPBlockData blockData = blockEsp.getBlockData(block);

        if (blockData.tracer) {
            event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, sumX / blocks.size() + 0.5, sumY / blocks.size() + 0.5, sumZ / blocks.size() + 0.5, blockData.tracerColor);
        }
    }
}
