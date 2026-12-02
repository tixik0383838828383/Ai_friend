package net.aifriend.task;

import net.aifriend.Bot;
import net.aifriend.control.Pathfinder;
import net.aifriend.control.Walker;
import net.minecraft.core.BlockPos;

/** Прячется под крышу от дождя/грозы, если характер этого боится. */
public final class ShelterTask implements Task {
    private BlockPos cover;
    private long coverChecked = -1000;

    private BlockPos findCover(Bot b) {
        if (b.tick - coverChecked < 40) return cover;
        coverChecked = b.tick;
        cover = null;
        double best = Double.MAX_VALUE;
        BlockPos c = b.p.blockPosition();
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos q = c.offset(dx, dy, dz);
                    if (!b.level.hasChunkAt(q) || b.level.canSeeSky(q)) continue;
                    if (!Pathfinder.canStand(b.level, q)) continue;
                    double d = q.distSqr(c);
                    if (d < best) {
                        best = d;
                        cover = q;
                    }
                }
            }
        }
        return cover;
    }

    @Override
    public double score(Bot b) {
        if (!b.wantsCover() || !b.level.canSeeSky(b.p.blockPosition())) return 0;
        return findCover(b) != null ? 40 : 0;
    }

    @Override
    public void start(Bot b) {
        b.talker.say(b, "rain_run", false, 1200);
    }

    @Override
    public void tick(Bot b) {
        BlockPos c = findCover(b);
        if (c == null) return;
        Walker w = b.walker;
        if (w.state() == Walker.State.IDLE) w.goTo(b, c, 1.2);
        w.tick(b);
    }

    @Override
    public void stop(Bot b) {
        if (!b.level.canSeeSky(b.p.blockPosition())) b.talker.say(b, "rain_hid", false, 1200);
    }
}
