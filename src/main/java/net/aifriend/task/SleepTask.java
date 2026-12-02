package net.aifriend.task;

import net.aifriend.Bot;
import net.aifriend.control.Look;
import net.aifriend.control.Walker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Ночью идёт к ближайшей кровати и ложится спать. */
public final class SleepTask implements Task {
    private long lastUse = -100;
    private int attempts;

    @Override
    public double score(Bot b) {
        if (b.p.isSleeping()) return 100;
        if (!b.isNightOrStorm() || !b.enemies.isEmpty()) return 0;
        return b.bedPos() != null ? 60 : 0;
    }

    @Override
    public void start(Bot b) {
        attempts = 0;
    }

    @Override
    public void tick(Bot b) {
        if (b.p.isSleeping()) return;
        BlockPos bed = b.bedPos();
        if (bed == null) return;
        Walker w = b.walker;
        if (w.state() == Walker.State.IDLE) w.goTo(b, bed, 2.8);
        Walker.State st = w.tick(b);
        if (st == Walker.State.ARRIVED) {
            Vec3 c = Vec3.atCenterOf(bed);
            Look.at(b.p, c, 60.0f);
            if (b.tick - lastUse > 20) {
                lastUse = b.tick;
                b.mc.gameMode.useItemOn(b.p, InteractionHand.MAIN_HAND, new BlockHitResult(c, Direction.UP, bed, false));
                b.p.swing(InteractionHand.MAIN_HAND);
                if (++attempts >= 3) {
                    b.badBed(bed);
                    attempts = 0;
                    w.cancel();
                }
            }
        } else if (st == Walker.State.FAILED) {
            b.badBed(bed);
            w.cancel();
        }
    }
}
