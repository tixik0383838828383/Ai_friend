package net.aifriend.control;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A*: ходьба, подъём на 1 блок, спуск до 3, плавание, двери, а при разрешении — мосты (ставит блок под ноги),
 * столбы (прыжок + блок вниз) и туннели (пробивает природные блоки: земля, камень, листва).
 * Цель достигнута, когда глаза ближе reach к центру цели.
 */
public final class Pathfinder {
    public enum Move { WALK, UP, FALL, SWIM, BRIDGE, PILLAR, TUNNEL }

    /** Шаг пути: куда встать, как туда попасть, что поставить и что сломать. */
    public record PStep(BlockPos pos, Move move, BlockPos place, List<BlockPos> breaks) {}

    public record Result(List<PStep> path, boolean complete) {}

    /** Что бот имеет право делать по пути. */
    public static final class Caps {
        public boolean swim;
        public boolean place;
        public boolean dig;
        public Predicate<BlockPos> protect = p -> false;

        public static Caps basic() {
            return new Caps();
        }
    }

    private record Cand(PStep step, double cost) {}

    private static final class Node {
        final PStep step;
        final BlockPos pos;
        final Node parent;
        final double g;
        final double h;

        Node(PStep step, BlockPos pos, Node parent, double g, double h) {
            this.step = step;
            this.pos = pos;
            this.parent = parent;
            this.g = g;
            this.h = h;
        }
    }

    private static final Direction[] DIRS = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    private static final int MAX_NODES = 6000;

    private Pathfinder() {}

    public static double h(BlockPos pos, Vec3 goalCenter, double reach) {
        Vec3 eye = new Vec3(pos.getX() + 0.5, pos.getY() + 1.62, pos.getZ() + 0.5);
        return Math.max(0.0, eye.distanceTo(goalCenter) - reach);
    }

    public static Result find(Level level, BlockPos start, BlockPos goal, double reach, Caps caps) {
        Vec3 gc = Vec3.atCenterOf(goal);
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble((Node n) -> n.g + n.h * 1.3));
        Map<Long, Node> best = new HashMap<>();
        Node s = new Node(null, start, null, 0, h(start, gc, reach));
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
            List<Cand> next = new ArrayList<>(10);
            expand(level, cur.pos, caps, next);
            for (Cand c : next) {
                double g = cur.g + c.cost();
                Node old = best.get(c.step().pos().asLong());
                if (old != null && old.g <= g) continue;
                Node n = new Node(c.step(), c.step().pos(), cur, g, h(c.step().pos(), gc, reach));
                best.put(n.pos.asLong(), n);
                open.add(n);
            }
        }
        if (bestNode != s && bestNode.h < s.h - 1.5) return new Result(build(bestNode), false);
        return new Result(List.of(), false);
    }

    private static List<PStep> build(Node end) {
        List<PStep> out = new ArrayList<>();
        for (Node n = end; n != null && n.parent != null; n = n.parent) out.add(n.step);
        Collections.reverse(out);
        return out;
    }

    private static void add(List<Cand> out, BlockPos pos, Move m, double cost, BlockPos place, List<BlockPos> breaks) {
        out.add(new Cand(new PStep(pos, m, place, breaks), cost));
    }

    private static void expand(Level level, BlockPos p, Caps caps, List<Cand> out) {
        boolean inWater = isWater(level, p);
        for (Direction d : DIRS) {
            BlockPos a = p.relative(d);
            if (canStand(level, a)) {
                add(out, a, Move.WALK, 1.0, null, List.of());
                continue;
            }
            if (caps.swim && swimOk(level, a)) add(out, a, Move.SWIM, 2.2, null, List.of());

            BlockPos u = a.above();
            if (passable(level, p.above(2)) && canStand(level, u)) {
                add(out, u, Move.UP, 1.7, null, List.of());
                continue;
            }
            if (passable(level, a) && passable(level, a.above())) {
                boolean landed = false;
                for (int k = 1; k <= 3; k++) {
                    BlockPos b = a.below(k);
                    if (!passable(level, b)) {
                        if (caps.swim && swimOk(level, b)) {
                            add(out, b, Move.SWIM, 1.5 + k, null, List.of()); // прыжок в воду
                            landed = true;
                        }
                        break;
                    }
                    if (solidFloor(level, b.below())) {
                        add(out, b, Move.FALL, 1.0 + 0.6 * k, null, List.of());
                        landed = true;
                        break;
                    }
                }
                if (!landed && caps.place && solidFloor(level, p.below())) {
                    BlockPos under = a.below();
                    BlockState us = level.getBlockState(under);
                    if (us.isAir() || us.canBeReplaced()) add(out, a, Move.BRIDGE, 4.5, under, List.of());
                }
            }
            if (caps.dig) {
                // туннель по прямой: ломаем ноги и голову, пол остаётся
                List<BlockPos> br = new ArrayList<>(2);
                boolean ok = solidFloor(level, a.below());
                for (BlockPos c : new BlockPos[]{a, a.above()}) {
                    if (passable(level, c)) continue;
                    if (diggable(level, c, caps)) br.add(c);
                    else ok = false;
                }
                if (ok && !br.isEmpty()) add(out, a, Move.TUNNEL, 3.0 + 3.0 * br.size(), null, br);
                // туннель вверх по склону: пол — блок a
                if (!canStand(level, u) && solidFloor(level, a)) {
                    List<BlockPos> up = new ArrayList<>(3);
                    boolean ok2 = true;
                    for (BlockPos c : new BlockPos[]{p.above(2), u, u.above()}) {
                        if (passable(level, c)) continue;
                        if (diggable(level, c, caps)) up.add(c);
                        else ok2 = false;
                    }
                    if (ok2 && !up.isEmpty()) add(out, u, Move.TUNNEL, 4.0 + 3.0 * up.size(), null, up);
                }
            }
        }
        if (caps.swim && inWater) {
            if (swimOk(level, p.above())) add(out, p.above(), Move.SWIM, 2.0, null, List.of());
            if (swimOk(level, p.below())) add(out, p.below(), Move.SWIM, 2.0, null, List.of());
        }
        if (caps.place && passable(level, p.above()) && passable(level, p.above(2)) && solidFloor(level, p.below())) {
            add(out, p.above(), Move.PILLAR, 5.5, p, List.of()); // прыжок и блок под себя
        }
    }

    // ---------- проверки клеток ----------

    public static boolean canStand(Level level, BlockPos pos) {
        return passable(level, pos) && passable(level, pos.above()) && solidFloor(level, pos.below());
    }

    public static boolean isWater(Level level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockState(pos).getFluidState().is(FluidTags.WATER);
    }

    /** Клетка, в которой можно плыть: вода (не лава), голова в воде или в воздухе. */
    public static boolean swimOk(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState s = level.getBlockState(pos);
        if (hazard(s) || !s.getFluidState().is(FluidTags.WATER)) return false;
        if (!s.getCollisionShape(level, pos).isEmpty()) return false;
        BlockPos head = pos.above();
        return isWater(level, head) || passable(level, head);
    }

    public static boolean passable(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState s = level.getBlockState(pos);
        if (hazard(s)) return false;
        if (s.getBlock() instanceof DoorBlock && s.is(BlockTags.WOODEN_DOORS)) return true; // Walker откроет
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

    /** Блоки, которые можно пробивать по пути: только природные (не постройки игроков). */
    public static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(BlockTags.BASE_STONE_NETHER) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
                || s.is(BlockTags.LEAVES) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SNOW);
    }

    public static boolean diggable(Level level, BlockPos pos, Caps caps) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState s = level.getBlockState(pos);
        if (!natural(s) || caps.protect.test(pos)) return false;
        if (s.getDestroySpeed(level, pos) < 0) return false;
        if (level.getBlockState(pos.above()).getBlock() instanceof FallingBlock) return false;
        for (Direction d : Direction.values()) {
            if (!level.getBlockState(pos.relative(d)).getFluidState().isEmpty()) return false;
        }
        return true;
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
