package net.aifriend.control;

import java.util.List;
import net.aifriend.Bot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Идёт по пути A*, выставляя виртуальные клавиши. Перепланирует путь, если застрял. */
public final class Walker {
    public enum State { IDLE, RUNNING, ARRIVED, FAILED }

    private List<BlockPos> path = List.of();
    private int idx;
    private BlockPos goal;
    private double reach;
    private boolean partial;
    private int stuckChecks;
    private int replans;
    private int age;
    private Vec3 lastPos = Vec3.ZERO;
    private State state = State.IDLE;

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
        this.goal = goal;
        this.reach = reach;
        this.replans = 0;
        this.age = 0;
        this.stuckChecks = 0;
        this.lastPos = b.p.position();
        plan(b);
    }

    private void plan(Bot b) {
        Pathfinder.Result r = Pathfinder.find(b.level, b.p.blockPosition(), goal, reach);
        path = r.path();
        partial = !r.complete();
        idx = 0;
        if (r.path().isEmpty() && !r.complete()) {
            state = reached(b) ? State.ARRIVED : State.FAILED;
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
        if (++age > 900) {
            state = State.FAILED;
            return state;
        }
        if (age % 20 == 0) {
            if (p.position().distanceTo(lastPos) < 0.3) {
                stuckChecks++;
                if (stuckChecks >= 2) {
                    stuckChecks = 0;
                    if (++replans > 6) {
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
            BlockPos n = path.get(idx);
            double dh = Math.hypot(p.getX() - (n.getX() + 0.5), p.getZ() - (n.getZ() + 0.5));
            if (dh < 0.4 && Math.abs(p.getY() - n.getY()) < 1.0) idx++;
            else break;
        }
        if (idx >= path.size()) {
            if (partial && ++replans <= 8) {
                plan(b);
                return state;
            }
            state = reached(b) ? State.ARRIVED : State.FAILED;
            return state;
        }
        BlockPos n = path.get(idx);
        double dh = Math.hypot(p.getX() - (n.getX() + 0.5), p.getZ() - (n.getZ() + 0.5));
        if (dh > 3.5) { // сбило с пути
            plan(b);
            return state;
        }
        Look.yawTo(p, n.getX() + 0.5, n.getZ() + 0.5, 45.0f);
        Input.forward = true;
        Input.sprint = (path.size() - idx) > 5 && p.getFoodData().getFoodLevel() > 6;
        if (p.onGround() && (n.getY() > p.getY() + 0.4 || p.horizontalCollision)) Input.jump = true;
        return state;
    }
}
