package net.aifriend.control;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Компактный A*: шаг на 4 стороны, подъём на 1 блок, спуск до 3 блоков.
 * Обходит воду, лаву, огонь, кактусы и т.п. Цель считается достигнутой, когда глаза ближе reach к центру цели.
 */
public final class Pathfinder {
    public record Result(List<BlockPos> path, boolean complete) {}

    private record Step(BlockPos pos, double cost) {}

    private static final class Node {
        final BlockPos pos;
        final Node parent;
        final double g;
        final double h;

        Node(BlockPos pos, Node parent, double g, double h) {
            this.pos = pos;
            this.parent = parent;
            this.g = g;
            this.h = h;
        }
    }

    private static final Direction[] DIRS = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    private static final int MAX_NODES = 5000;

    private Pathfinder() {}

    public static double h(BlockPos pos, Vec3 goalCenter, double reach) {
        Vec3 eye = new Vec3(pos.getX() + 0.5, pos.getY() + 1.62, pos.getZ() + 0.5);
        return Math.max(0.0, eye.distanceTo(goalCenter) - reach);
    }

    public static Result find(Level level, BlockPos start, BlockPos goal, double reach) {
        Vec3 gc = Vec3.atCenterOf(goal);
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble((Node n) -> n.g + n.h * 1.3));
        Map<Long, Node> best = new HashMap<>();
        Node s = new Node(start, null, 0, h(start, gc, reach));
        open.add(s);
        best.put(start.asLong(), s);
        Node bestNode = s;
        int expanded = 0;
        while (!open.isEmpty() && expanded < MAX_NODES) {
            Node cur = open.poll();
            if (best.get(cur.pos.asLong()) != cur) continue;
            expanded++;
            if (cur.h <= 0) return new Result(build(cur), true);
            if (cur.h < bestNode.h) bestNode = cur;
            for (Step st : neighbours(level, cur.pos)) {
                double g = cur.g + st.cost();
                Node old = best.get(st.pos().asLong());
                if (old != null && old.g <= g) continue;
                Node n = new Node(st.pos(), cur, g, h(st.pos(), gc, reach));
                best.put(st.pos().asLong(), n);
                open.add(n);
            }
        }
        if (bestNode != s && bestNode.h < s.h - 1.5) return new Result(build(bestNode), false);
        return new Result(List.of(), false);
    }

    private static List<BlockPos> build(Node end) {
        List<BlockPos> out = new ArrayList<>();
        for (Node n = end; n != null && n.parent != null; n = n.parent) out.add(n.pos);
        Collections.reverse(out);
        return out;
    }

    private static List<Step> neighbours(Level level, BlockPos p) {
        List<Step> out = new ArrayList<>(8);
        for (Direction d : DIRS) {
            BlockPos a = p.relative(d);
            if (canStand(level, a)) {
                out.add(new Step(a, 1.0));
                continue;
            }
            // подъём на 1 блок
            BlockPos u = a.above();
            if (passable(level, p.above(2)) && canStand(level, u)) {
                out.add(new Step(u, 1.7));
                continue;
            }
            // спуск до 3 блоков
            if (passable(level, a) && passable(level, a.above())) {
                for (int k = 1; k <= 3; k++) {
                    BlockPos b = a.below(k);
                    if (!passable(level, b)) break;
                    if (solidFloor(level, b.below())) {
                        out.add(new Step(b, 1.0 + 0.6 * k));
                        break;
                    }
                }
            }
        }
        return out;
    }

    public static boolean canStand(Level level, BlockPos pos) {
        return passable(level, pos) && passable(level, pos.above()) && solidFloor(level, pos.below());
    }

    public static boolean passable(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState s = level.getBlockState(pos);
        if (hazard(s)) return false;
        return s.getCollisionShape(level, pos).isEmpty() && s.getFluidState().isEmpty();
    }

    public static boolean solidFloor(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState s = level.getBlockState(pos);
        return !hazard(s) && s.getFluidState().isEmpty() && s.isFaceSturdy(level, pos, Direction.UP);
    }

    public static boolean hazard(BlockState s) {
        return s.is(BlockTags.FIRE) || s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.COBWEB)
                || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CAMPFIRE)
                || s.is(Blocks.SOUL_CAMPFIRE) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POINTED_DRIPSTONE)
                || s.is(Blocks.LAVA) || s.is(Blocks.TNT);
    }

    /** Ближайшая точка, где можно стоять, в столбце (x,z) около высоты y. */
    public static BlockPos standableNear(Level level, int x, int y, int z) {
        for (int dy = 0; dy <= 4; dy++) {
            BlockPos up = new BlockPos(x, y + dy, z);
            if (canStand(level, up)) return up;
            BlockPos down = new BlockPos(x, y - dy, z);
            if (canStand(level, down)) return down;
        }
        return null;
    }
}
