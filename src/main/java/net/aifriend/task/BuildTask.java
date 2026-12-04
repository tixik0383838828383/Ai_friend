package net.aifriend.task;

import java.util.List;
import java.util.Map;
import net.aifriend.Bot;
import net.aifriend.Order;
import net.aifriend.control.Pathfinder;
import net.aifriend.control.Walker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Строит хижину по чертежу: для каждого блока выбирает место вне габаритов, подходит и ставит блок,
 * кликая по соседнему. Не строит в чужих регионах. Если блоков не хватает — идёт добывать камень.
 */
public final class BuildTask implements Task {
    private enum Phase { PLAN, MOVE, PLACE }

    private Phase phase = Phase.PLAN;
    private List<BlockPos> plan;
    private BlockPos center;
    private int idx;
    private int tries;
    private int skipped;
    private long phaseStart;

    @Override
    public double score(Bot b) {
        if (b.order != Order.BUILD) return 0;
        if (!b.region.canModify()) {
            b.talker.say(b, "region_refuse", true, 1200); // приказ не снимаем: выйдем из региона и продолжим
            return 0;
        }
        return 26;
    }

    @Override
    public void start(Bot b) {
        phase = Phase.PLAN;
        plan = null;
        idx = 0;
        skipped = 0;
        b.talker.say(b, "ab_build_start", true, 100, Map.of());
    }

    private void go(Bot b, Phase p) {
        phase = p;
        phaseStart = b.tick;
        b.walker.cancel();
    }

    private int missing(Bot b) {
        int n = 0;
        for (BlockPos p : plan) {
            if (b.level.getBlockState(p).canBeReplaced()) n++;
        }
        return n;
    }

    @Override
    public void tick(Bot b) {
        switch (phase) {
            case PLAN -> {
                if (plan == null) {
                    Direction f = b.p.getDirection();
                    center = b.p.blockPosition().relative(f, 4);
                    plan = Blueprint.hut(center, f.getOpposite());
                    for (BlockPos p : plan) {
                        if (b.region.isProtectedBlock(b, p)) {
                            b.talker.say(b, "region_refuse", true, 1200);
                            b.finishOrder();
                            return;
                        }
                    }
                }
                int need = missing(b);
                int have = Inv.buildCount(b);
                if (have < need) {
                    if (!b.gatherTried) {
                        b.gatherTried = true;
                        b.talker.say(b, "ab_build_blocks", true, 100, Map.of());
                        b.mineKind = MineKind.STONE;
                        b.mineCount = Math.max(8, need - have + 8);
                        b.toolsTried = false;
                        b.chain(Order.MINE, Order.BUILD);
                        return;
                    }
                    if (have == 0) {
                        b.talker.say(b, "ab_build_fail", true, 100, Map.of());
                        b.finishOrder();
                        return;
                    }
                }
                go(b, Phase.MOVE);
            }
            case MOVE -> {
                if (idx >= plan.size()) {
                    b.talker.say(b, skipped > plan.size() / 3 ? "ab_build_fail" : "ab_build_done", true, 100, Map.of());
                    b.finishOrder();
                    return;
                }
                BlockPos target = plan.get(idx);
                if (!b.level.getBlockState(target).canBeReplaced()) {
                    idx++;
                    return;
                }
                BlockPos stand = standFor(b, target);
                if (stand == null) {
                    skipped++;
                    idx++;
                    return;
                }
                b.walker.goTo(b, stand, 1.3);
                go(b, Phase.PLACE);
                b.walker.goTo(b, stand, 1.3);
                tries = 0;
            }
            case PLACE -> {
                BlockPos target = plan.get(idx);
                if (!b.level.getBlockState(target).canBeReplaced()) {
                    idx++;
                    go(b, Phase.MOVE);
                    return;
                }
                Walker.State st = b.walker.tick(b);
                if (st == Walker.State.FAILED) {
                    skipped++;
                    idx++;
                    go(b, Phase.MOVE);
                    return;
                }
                if (st == Walker.State.RUNNING) return;
                int slot = Inv.buildSlot(b);
                if (slot < 0) {
                    b.talker.say(b, "ab_build_fail", true, 100, Map.of());
                    b.finishOrder();
                    return;
                }
                if (!Inv.select(b, slot)) return;
                if (b.tick % 3 == 0) Place.at(b, target);
                if (++tries > 40) { // не ставится — пропускаем
                    skipped++;
                    idx++;
                    go(b, Phase.MOVE);
                }
            }
        }
    }

    /** Подходящая точка вне габаритов, откуда до блока достаёт рука. */
    private BlockPos standFor(Bot b, BlockPos target) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        BlockPos me = b.p.blockPosition();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int dy = -2; dy <= 1; dy++) {
                    BlockPos q = target.offset(dx, dy, dz);
                    if (Blueprint.inFootprint(center, q)) continue;
                    if (!Pathfinder.canStand(b.level, q)) continue;
                    double eye = Math.sqrt(Math.pow(q.getX() - target.getX(), 2) + Math.pow(q.getY() + 1.62 - target.getY() - 0.5, 2)
                            + Math.pow(q.getZ() - target.getZ(), 2));
                    if (eye > 4.2) continue;
                    double d = q.distSqr(me);
                    if (d < bd) {
                        bd = d;
                        best = q;
                    }
                }
            }
        }
        return best;
    }
}
