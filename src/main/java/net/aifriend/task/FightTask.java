package net.aifriend.task;

import net.aifriend.Bot;
import net.aifriend.control.Look;
import net.aifriend.control.Walker;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;

/** Подходит к ближайшему врагу и бьёт, когда перезарядка готова. */
public final class FightTask implements Task {
    private boolean fought;

    private LivingEntity target(Bot b) {
        for (LivingEntity e : b.enemies) {
            if (e instanceof Creeper && !b.persona.meleeCreepers()) continue;
            if (b.p.distanceTo(e) <= 9) return e;
        }
        return null;
    }

    @Override
    public double score(Bot b) {
        return target(b) != null ? 80 : 0;
    }

    @Override
    public void start(Bot b) {
        fought = true;
        b.talker.say(b, "fight_start", false, 900);
    }

    @Override
    public void tick(Bot b) {
        LivingEntity t = target(b);
        if (t == null) return;
        double d = b.p.distanceTo(t);
        if (d > 3.0) {
            Walker w = b.walker;
            if (w.state() != Walker.State.RUNNING || b.tick % 10 == 0) w.goTo(b, t.blockPosition(), 2.4);
            w.tick(b);
            return;
        }
        b.walker.cancel();
        Look.at(b.p, new Vec3(t.getX(), t.getY() + t.getBbHeight() * 0.6, t.getZ()), 60.0f);
        Inv.equipWeapon(b);
        if (b.p.getAttackStrengthScale(0.5f) >= 0.95f) {
            b.mc.gameMode.attack(b.p, t);
            b.p.swing(InteractionHand.MAIN_HAND);
        }
    }

    @Override
    public void stop(Bot b) {
        if (fought && b.enemies.isEmpty()) b.talker.say(b, "fight_won", false, 900);
        fought = false;
    }
}
