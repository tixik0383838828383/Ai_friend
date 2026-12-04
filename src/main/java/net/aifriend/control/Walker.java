package net.aifriend.control;

import java.util.List;
import net.aifriend.Bot;
import net.aifriend.control.Pathfinder.Caps;
import net.aifriend.control.Pathfinder.Move;
import net.aifriend.control.Pathfinder.PStep;
import net.aifriend.task.Inv;
import net.aifriend.task.Place;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Идёт по пути A*, выставляя виртуальные клавиши: ходит, плывёт, открывает двери, строит мосты и столбы,
 * пробивает туннели. Перепланирует путь, если застрял.
 */
public final class Walker {
    public enum State { IDLE, RUNNING, ARRIVED, FAILED }

    private List<PStep> path = List.of();
    private int idx;
    private BlockPos goal;
    private double reach;
    private Caps caps = Caps.basic();
    private boolean partial;
    private int stuckChecks;
    private int replans;
    private int age;
    private long doorTick = -100;
    private long stepStart;
    private Vec3 lastPos = Vec3.ZERO;
    private State state = State.IDLE;
    public String failWhy = "";

    public State state() {
        return state;
    }

    public BlockPos goal() {
        return goal;
    }

    public void cancel() {
        state = State.IDLE;
        path = List.of();
        goal = null;
    }

    public void goTo(Bot b, BlockPos goal, double reach) {
        goTo(b, goal, reach, b.capsBasic());
    }

    public void goTo(Bot b, BlockPos goal, double reach, Caps caps) {
        this.goal = goal;
        this.reach = reach;
        this.caps = caps;
        this.replans = 0;
        this.age = 0;
        this.stuckChecks = 0;
        this.failWhy = "";
        this.lastPos = b.p.position();
        plan(b);
    }

    private void plan(Bot b) {
        Pathfinder.Result r = Pathfinder.find(b.level, b.p.blockPosition(), goal, reach, caps);
        path = r.path();
        partial = !r.complete();
        idx = 0;
        stepStart = b.tick;
        if (r.path().isEmpty() && !r.complete()) {
            state = reached(b) ? State.ARRIVED : State.FAILED;
            if (state == State.FAILED) failWhy = "нет пути";
        } else {
            state = State.RUNNING;
        }
    }

    private boolean reached(Bot b) {
        return goal != null && b.p.getEyePosition().distanceTo(Vec3.atCenterOf(goal)) <= reach;
    }

    public State tick(Bot b) {
        if (state != State.RUNNING) return state;
        LocalPlayer p = b.p;
        if (reached(b)) {
            state = State.ARRIVED;
            return state;
        }
        if (++age > 1200) {
            failWhy = "слишком долго";
            state = State.FAILED;
            return state;
        }
        if (age % 20 == 0) {
            boolean working = idx < path.size() && (path.get(idx).move() == Move.TUNNEL || path.get(idx).move() == Move.BRIDGE
                    || path.get(idx).move() == Move.PILLAR);
            if (!working && p.position().distanceTo(lastPos) < 0.3) {
                stuckChecks++;
                if (stuckChecks >= 2) {
                    stuckChecks = 0;
                    if (++replans > 6) {
                        failWhy = "застрял";
                        state = State.FAILED;
                        return state;
                    }
                    plan(b);
                    if (state != State.RUNNING) return state;
                }
            } else {
                stuckChecks = 0;
            }
            lastPos = p.position();
        }
        while (idx < path.size()) {
            PStep s = path.get(idx);
            BlockPos n = s.pos();
            double dh = Math.hypot(p.getX() - (n.getX() + 0.5), p.getZ() - (n.getZ() + 0.5));
            boolean closeEnough = dh < 0.4 && Math.abs(p.getY() - n.getY()) < 1.0;
            if (s.move() == Move.SWIM) closeEnough = dh < 0.6 && Math.abs(p.getY() - n.getY()) < 1.2;
            if (closeEnough) {
                idx++;
                stepStart = b.tick;
            } else {
                break;
            }
        }
        if (idx >= path.size()) {
            if (partial && ++replans <= 8) {
                plan(b);
                return state;
            }
            state = reached(b) ? State.ARRIVED : State.FAILED;
            if (state == State.FAILED) failWhy = "путь кончился";
            return state;
        }
        PStep s = path.get(idx);
        BlockPos n = s.pos();
        double dh = Math.hypot(p.getX() - (n.getX() + 0.5), p.getZ() - (n.getZ() + 0.5));
        if (dh > 3.5 && s.move() != Move.PILLAR) { // сбило с пути
            plan(b);
            return state;
        }
        if (b.tick - stepStart > 400) { // на одном шаге слишком долго
            failWhy = "шаг " + s.move() + " не выходит";
            state = State.FAILED;
            return state;
        }
        switch (s.move()) {
            case BRIDGE -> bridge(b, s);
            case PILLAR -> pillar(b, s);
            case TUNNEL -> tunnel(b, s);
            default -> stepTo(b, s);
        }
        return state;
    }

    // ---------- виды шагов ----------

    private void stepTo(Bot b, PStep s) {
        LocalPlayer p = b.p;
        BlockPos n = s.pos();
        if (openDoors(b, n)) return; // ждём, пока дверь откроется
        Look.yawTo(p, n.getX() + 0.5, n.getZ() + 0.5, 45.0f);
        Input.forward = true;
        boolean water = p.isInWater();
        if (water) {
            Input.jump = n.getY() >= p.getY() - 0.3; // держимся на плаву / всплываем
            if (n.getY() < p.getY() - 0.6) {
                Input.jump = false;
                Input.sneak = true; // погружаемся
            }
        } else {
            Input.sprint = (path.size() - idx) > 5 && p.getFoodData().getFoodLevel() > 6 && s.move() != Move.SWIM;
            if (p.onGround() && (n.getY() > p.getY() + 0.4 || p.horizontalCollision)) Input.jump = true;
        }
    }

    /** Закрытая деревянная дверь на пути — открыть. true, если сейчас стоим и ждём. */
    private boolean openDoors(Bot b, BlockPos n) {
        for (BlockPos c : new BlockPos[]{n, n.above()}) {
            BlockState st = b.level.getBlockState(c);
            if (st.getBlock() instanceof DoorBlock && !st.getValue(DoorBlock.OPEN) && st.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)) {
                if (b.p.getEyePosition().distanceTo(Vec3.atCenterOf(c)) < 4.0) {
                    if (b.tick - doorTick > 10) {
                        doorTick = b.tick;
                        Look.at(b.p, Vec3.atCenterOf(c), 90.0f);
                        b.mc.gameMode.useItemOn(b.p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(c), Direction.UP, c, false));
                        b.p.swing(InteractionHand.MAIN_HAND);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    /** Мост: ставим блок в клетку под следующим шагом, стоя на краю (с шифтом, чтобы не упасть). */
    private void bridge(Bot b, PStep s) {
        BlockPos place = s.place();
        if (b.level.getBlockState(place).canBeReplaced()) {
            int slot = Inv.buildSlot(b);
            if (slot < 0) {
                failWhy = "кончились блоки для моста";
                state = State.FAILED;
                return;
            }
            Input.sneak = true;
            if (Inv.select(b, slot) && b.tick % 2 == 0) Place.at(b, place);
        } else {
            stepTo(b, s);
        }
    }

    /** Столб: прыгаем и ставим блок под себя. */
    private void pillar(Bot b, PStep s) {
        BlockPos base = s.place();
        LocalPlayer p = b.p;
        int slot = Inv.buildSlot(b);
        if (slot < 0) {
            failWhy = "кончились блоки для столба";
            state = State.FAILED;
            return;
        }
        if (!Inv.select(b, slot)) return;
        if (!b.level.getBlockState(base).canBeReplaced()) { // блок уже стоит, поднялись
            if (p.getY() >= base.getY() + 0.95) return;
        }
        if (p.onGround()) Input.jump = true;
        if (p.getY() > base.getY() + 1.1 && b.level.getBlockState(base).canBeReplaced()) Place.at(b, base);
    }

    /** Туннель: ломаем всё, что мешает, потом идём. */
    private void tunnel(Bot b, PStep s) {
        for (BlockPos c : s.breaks()) {
            BlockState st = b.level.getBlockState(c);
            if (!passableNow(b, c)) {
                if (!Pathfinder.diggable(b.level, c, caps)) {
                    failWhy = "нельзя ломать " + c.toShortString();
                    state = State.FAILED;
                    return;
                }
                Look.at(b.p, Vec3.atCenterOf(c), 90.0f);
                Inv.equipBestTool(b, st);
                Vec3 eye = b.p.getEyePosition();
                Direction face = Direction.getNearest(eye.x - c.getX() - 0.5, eye.y - c.getY() - 0.5, eye.z - c.getZ() - 0.5);
                b.mc.gameMode.continueDestroyBlock(c, face);
                b.p.swing(InteractionHand.MAIN_HAND);
                return;
            }
        }
        stepTo(b, s);
    }

    private static boolean passableNow(Bot b, BlockPos c) {
        return b.level.getBlockState(c).getCollisionShape(b.level, c).isEmpty();
    }
}
