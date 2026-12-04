package net.aifriend.task;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.aifriend.Bot;
import net.aifriend.Order;
import net.aifriend.control.Look;
import net.aifriend.control.Walker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** По просьбе владельца рубит ближайшие деревья, подбирает брёвна и возвращается к нему. */
public final class WoodTask implements Task {
    private enum Phase { FIND, GO, BREAK, COLLECT }

    private Phase phase = Phase.FIND;
    private BlockPos log;
    private final Map<Long, Long> bad = new HashMap<>();
    private long phaseStart;
    private long lastScan;

    @Override
    public double score(Bot b) {
        if (b.order != Order.WOOD) return 0;
        if (!b.region.canModify()) { // чужой регион: ничего не ломаем
            b.talker.say(b, "region_refuse", true, 1200); // приказ не снимаем: выйдем из региона и продолжим
            return 0;
        }
        if (b.wantsCover() && !b.level.canSeeSky(b.p.blockPosition())) return 0;
        return 30;
    }

    @Override
    public void start(Bot b) {
        set(b, Phase.FIND);
        log = null;
        b.talker.say(b, "wood_help_start", true);
    }

    private void set(Bot b, Phase ph) {
        phase = ph;
        phaseStart = b.tick;
        b.walker.cancel();
    }

    private void finish(Bot b, String line) {
        b.finishOrder();
        b.talker.say(b, line, true);
    }

    @Override
    public void tick(Bot b) {
        if (Inv.countLogs(b.p) >= b.woodTarget) {
            finish(b, "wood_enough");
            return;
        }
        if (Inv.full(b.p)) {
            finish(b, "wood_bag_full");
            return;
        }
        switch (phase) {
            case FIND -> find(b);
            case GO -> go(b);
            case BREAK -> breakLog(b);
            case COLLECT -> collect(b);
        }
    }

    private void find(Bot b) {
        if (b.tick - lastScan < 10) return;
        lastScan = b.tick;
        BlockPos c = b.p.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -16; dx <= 16; dx++) {
            for (int dz = -16; dz <= 16; dz++) {
                for (int dy = -4; dy <= 6; dy++) {
                    BlockPos q = c.offset(dx, dy, dz);
                    if (!b.level.hasChunkAt(q)) continue;
                    if (!b.level.getBlockState(q).is(BlockTags.LOGS)) continue;
                    if (b.region.isProtectedBlock(b, q)) continue;
                    Long until = bad.get(q.asLong());
                    if (until != null && b.tick < until) continue;
                    double d = q.distSqr(c);
                    if (d < bestDist) {
                        bestDist = d;
                        best = q;
                    }
                }
            }
        }
        if (best == null) {
            if (Inv.countLogs(b.p) > 0) finish(b, "wood_enough");
            else finish(b, "wood_help_no_trees");
            return;
        }
        log = best;
        b.walker.goTo(b, log, 3.8);
        set(b, Phase.GO);
        b.walker.goTo(b, log, 3.8);
    }

    private void go(Bot b) {
        if (log == null || !b.level.getBlockState(log).is(BlockTags.LOGS)) {
            set(b, Phase.FIND);
            return;
        }
        Walker.State st = b.walker.tick(b);
        if (st == Walker.State.ARRIVED) {
            set(b, Phase.BREAK);
        } else if (st == Walker.State.FAILED) {
            bad.put(log.asLong(), b.tick + 3000);
            log = null;
            set(b, Phase.FIND);
        }
    }

    private void breakLog(Bot b) {
        BlockState s = log == null ? null : b.level.getBlockState(log);
        if (s == null || !s.is(BlockTags.LOGS)) {
            set(b, Phase.COLLECT);
            return;
        }
        if (b.tick - phaseStart > 200 || b.region.ticksSinceDenied(b) < 40) {
            bad.put(log.asLong(), b.tick + 3000);
            set(b, Phase.FIND);
            return;
        }
        Vec3 c = Vec3.atCenterOf(log);
        Look.at(b.p, c, 60.0f);
        Inv.equipBestTool(b, s);
        Vec3 eye = b.p.getEyePosition();
        Direction face = Direction.getNearest(eye.x - c.x, eye.y - c.y, eye.z - c.z);
        b.mc.gameMode.continueDestroyBlock(log, face);
        b.p.swing(InteractionHand.MAIN_HAND);
    }

    private void collect(Bot b) {
        if (b.tick - phaseStart > 200) {
            set(b, Phase.FIND);
            return;
        }
        List<ItemEntity> items = b.level.getEntitiesOfClass(ItemEntity.class, b.p.getBoundingBox().inflate(10.0), ItemEntity::isAlive);
        if (items.isEmpty()) {
            set(b, Phase.FIND);
            return;
        }
        ItemEntity nearest = items.get(0);
        for (ItemEntity i : items) {
            if (b.p.distanceToSqr(i) < b.p.distanceToSqr(nearest)) nearest = i;
        }
        Walker w = b.walker;
        if (w.state() == Walker.State.IDLE || w.state() == Walker.State.ARRIVED || b.tick % 20 == 0) {
            w.goTo(b, nearest.blockPosition(), 1.2);
        }
        w.tick(b);
    }
}
