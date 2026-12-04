package net.aifriend.task;

import net.aifriend.Bot;
import net.aifriend.Order;
import net.aifriend.control.Look;
import net.aifriend.control.Walker;
import net.minecraft.client.player.AbstractClientPlayer;

/** Ходит за владельцем на дистанции, зависящей от характера. */
public final class FollowTask implements Task {
    private long lastPlan = -100;

    @Override
    public double score(Bot b) {
        if (b.order == Order.STAY) return 0;
        if (b.order != Order.FOLLOW && b.region.canModify()) return 0; // другие приказы делают свои задачи
        if (b.wantsCover() && !b.level.canSeeSky(b.p.blockPosition())) return 0; // пересиживает непогоду под крышей
        return b.owner() != null ? 10 : 0;
    }

    @Override
    public void tick(Bot b) {
        AbstractClientPlayer o = b.owner();
        if (o == null) return;
        double d = b.p.distanceTo(o);
        double want = b.persona.followDistance();
        Walker w = b.walker;
        if (d > want + 1.5) {
            boolean running = w.state() == Walker.State.RUNNING;
            boolean goalOld = w.goal() == null || w.goal().distSqr(o.blockPosition()) > 9;
            if ((!running || goalOld) && b.tick - lastPlan >= 20) {
                lastPlan = b.tick;
                w.goTo(b, o.blockPosition(), want, b.caps());
            }
            w.tick(b);
        } else {
            w.cancel();
            if (d < 8) Look.at(b.p, o.getEyePosition(), 12.0f);
        }
    }
}
