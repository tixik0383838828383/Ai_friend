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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Добыча камня и руд. Ломает только то, до чего дотягивается взглядом: если на пути другой блок —
 * сначала пробивает его (так получается туннель к руде). Не трогает чужие регионы, лаву, воду и сыпучие блоки над головой.
 */
public final class MineTask implements Task {
    private enum Phase { FIND, GO, DIG, COLLECT }

    private Phase phase = Phase.FIND;
    private BlockPos target;
    private final Map<Long, Long> bad = new HashMap<>();
    private long phaseStart;
    private long lastScan;
    private int broken;

    @Override
    public double score(Bot b) {
        if (b.order != Order.MINE) return 0;
        if (!b.region.canModify()) {
            b.talker.say(b, "region_refuse", true, 1200); // приказ не снимаем: выйдем из региона и продолжим
            return 0;
        }
        return 29;
    }

    @Override
    public void start(Bot b) {
        phase = Phase.FIND;
        target = null;
        broken = 0;
        b.talker.say(b, "ab_mine_start", true, 100, Map.of());
    }

    private void set(Bot b, Phase p) {
        phase = p;
        phaseStart = b.tick;
        b.walker.cancel();
    }

    private boolean enough(Bot b) {
        if (b.mineKind == MineKind.STONE) {
            int n = 0;
            for (int i = 0; i < 36; i++) {
                ItemStack s = b.p.getInventory().getItem(i);
                if (s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) n += s.getCount();
            }
            return n >= b.mineCount;
        }
        return broken >= b.mineCount;
    }

    @Override
    public void tick(Bot b) {
        if (enough(b)) {
            b.talker.say(b, "ab_mine_done", true, 100, Map.of());
            b.finishOrder();
            return;
        }
        if (Inv.full(b.p)) {
            b.talker.say(b, "wood_bag_full", true);
            b.finishOrder();
            return;
        }
        switch (phase) {
            case FIND -> find(b);
            case GO -> go(b);
            case DIG -> dig(b);
            case COLLECT -> collect(b);
        }
    }

    private boolean hasToolFor(Bot b, BlockState s) {
        for (int i = 0; i < 36; i++) {
            if (b.p.getInventory().getItem(i).isCorrectToolForDrops(s)) return true;
        }
        return false;
    }

    private void find(Bot b) {
        if (b.tick - lastScan < 10) return;
        lastScan = b.tick;
        BlockPos c = b.p.blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -14; dx <= 14; dx++) {
            for (int dz = -14; dz <= 14; dz++) {
                for (int dy = -8; dy <= 8; dy++) {
                    BlockPos q = c.offset(dx, dy, dz);
                    if (!b.level.hasChunkAt(q)) continue;
                    BlockState s = b.level.getBlockState(q);
                    if (!b.mineKind.matches(s)) continue;
                    Long until = bad.get(q.asLong());
                    if (until != null && b.tick < until) continue;
                    if (b.region.isProtectedBlock(b, q)) continue;
                    double d = q.distSqr(c);
                    if (d < bd) {
                        bd = d;
                        best = q;
                    }
                }
            }
        }
        if (best == null) {
            b.talker.say(b, "ab_mine_none", true, 100, Map.of());
            b.finishOrder();
            return;
        }
        BlockState s = b.level.getBlockState(best);
        if (!hasToolFor(b, s)) {
            if (!b.toolsTried) { // сначала сделаем инструмент, потом вернёмся к добыче
                b.toolsTried = true;
                b.chain(Order.TOOLS, Order.MINE);
            } else {
                b.talker.say(b, "ab_mine_notool", true, 100, Map.of());
                b.finishOrder();
            }
            return;
        }
        target = best;
        b.walker.goTo(b, target, 4.0);
        set(b, Phase.GO);
        b.walker.goTo(b, target, 4.0);
    }

    private void go(Bot b) {
        if (target == null || !b.mineKind.matches(b.level.getBlockState(target))) {
            set(b, Phase.FIND);
            return;
        }
        Walker.State st = b.walker.tick(b);
        if (st == Walker.State.ARRIVED) set(b, Phase.DIG);
        else if (st == Walker.State.FAILED) {
            bad.put(target.asLong(), b.tick + 3000);
            set(b, Phase.FIND);
        }
    }

    private boolean safe(Bot b, BlockPos pos) {
        BlockState s = b.level.getBlockState(pos);
        if (s.getDestroySpeed(b.level, pos) < 0 || s.hasBlockEntity()) return false;
        if (b.region.isProtectedBlock(b, pos)) return false;
        for (Direction d : Direction.values()) {
            BlockState n = b.level.getBlockState(pos.relative(d));
            if (!n.getFluidState().isEmpty()) return false; // лава или вода рядом — не открываем
        }
        return !(b.level.getBlockState(pos.above()).getBlock() instanceof FallingBlock);
    }

    private void dig(Bot b) {
        if (target == null || !b.mineKind.matches(b.level.getBlockState(target))) {
            if (target != null) broken++;
            set(b, Phase.COLLECT);
            return;
        }
        if (b.tick - phaseStart > 400 || b.region.ticksSinceDenied(b) < 40) {
            bad.put(target.asLong(), b.tick + 3000);
            set(b, Phase.FIND);
            return;
        }
        Vec3 eye = b.p.getEyePosition();
        Vec3 center = Vec3.atCenterOf(target);
        if (eye.distanceTo(center) > 4.6) { // отошли — подойти снова
            set(b, Phase.GO);
            b.walker.goTo(b, target, 4.0);
            return;
        }
        BlockHitResult hit = b.level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, b.p));
        BlockPos dig = target;
        if (hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(target)) dig = hit.getBlockPos(); // пробиваем преграду
        if (!safe(b, dig)) {
            bad.put(target.asLong(), b.tick + 3000);
            set(b, Phase.FIND);
            return;
        }
        BlockState ds = b.level.getBlockState(dig);
        Look.at(b.p, Vec3.atCenterOf(dig), 90.0f);
        Inv.equipBestTool(b, ds);
        Direction face = Direction.getNearest(eye.x - dig.getX() - 0.5, eye.y - dig.getY() - 0.5, eye.z - dig.getZ() - 0.5);
        b.mc.gameMode.continueDestroyBlock(dig, face);
        b.p.swing(InteractionHand.MAIN_HAND);
    }

    private void collect(Bot b) {
        if (b.tick - phaseStart > 120) {
            set(b, Phase.FIND);
            return;
        }
        List<ItemEntity> items = b.level.getEntitiesOfClass(ItemEntity.class, b.p.getBoundingBox().inflate(7.0), ItemEntity::isAlive);
        if (items.isEmpty()) {
            set(b, Phase.FIND);
            return;
        }
        ItemEntity nearest = items.get(0);
        for (ItemEntity i : items) {
            if (b.p.distanceToSqr(i) < b.p.distanceToSqr(nearest)) nearest = i;
        }
        Walker w = b.walker;
        if (w.state() == Walker.State.IDLE || w.state() == Walker.State.ARRIVED || b.tick % 20 == 0) w.goTo(b, nearest.blockPosition(), 1.2);
        w.tick(b);
    }
}
