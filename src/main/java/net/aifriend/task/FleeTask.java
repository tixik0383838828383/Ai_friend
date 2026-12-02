package net.aifriend.task;

import net.aifriend.Bot;
import net.aifriend.control.Input;
import net.aifriend.control.Pathfinder;
import net.aifriend.control.Walker;
import net.aifriend.persona.Fear;
import net.aifriend.persona.Persona;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Убегает от крипера, превосходящих сил и при низком здоровье — порог зависит от характера. */
public final class FleeTask implements Task {
    private long latchUntil;
    private long lastPlan = -100;

    @Override
    public double score(Bot b) {
        if (b.enemies.isEmpty()) return 0;
        Persona ch = b.persona;
        LivingEntity nearest = b.enemies.get(0);
        boolean flee = false;
        if (b.creeper != null) {
            double d = b.p.distanceTo(b.creeper);
            if (b.creeper.isIgnited() && d < 6) flee = true;
            if (!ch.meleeCreepers() && ch.fears(Fear.CREEPER) && d < ch.creeperDistance()) flee = true;
        }
        if (b.p.getHealth() / b.p.getMaxHealth() <= ch.fleeHp() && b.p.distanceTo(nearest) < 10) flee = true;
        int close = 0;
        for (LivingEntity e : b.enemies) {
            if (b.p.distanceTo(e) < 10) close++;
        }
        if (close > ch.maxEnemies()) flee = true;
        if (flee) latchUntil = b.tick + 40;
        return (flee || b.tick < latchUntil) ? 90 : 0;
    }

    @Override
    public void start(Bot b) {
        lastPlan = -100;
        b.talker.say(b, b.creeper != null ? "foe_creeper" : "fight_quit", true, 300);
    }

    @Override
    public void tick(Bot b) {
        LivingEntity threat = b.creeper != null ? b.creeper : b.enemies.get(0);
        Walker w = b.walker;
        if ((w.state() != Walker.State.RUNNING) && b.tick - lastPlan >= 15) {
            lastPlan = b.tick;
            BlockPos target = escapePoint(b, threat.position());
            if (target != null) w.goTo(b, target, 1.5);
        }
        w.tick(b);
        Input.sprint = true;
    }


    private static BlockPos escapePoint(Bot b, Vec3 threat) {
        BlockPos best = null;
        double bestDist = -1;
        for (int i = 0; i < 12; i++) {
            double a = i * (Math.PI * 2 / 12);
            int x = (int) Math.floor(b.p.getX() + Math.cos(a) * 12);
            int z = (int) Math.floor(b.p.getZ() + Math.sin(a) * 12);
            BlockPos c = Pathfinder.standableNear(b.level, x, b.p.getBlockY(), z);
            if (c == null) continue;
            double d = Vec3.atCenterOf(c).distanceTo(threat);
            if (d > bestDist) {
                bestDist = d;
                best = c;
            }
        }
        return best;
    }
}
