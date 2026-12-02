package net.aifriend.task;

import net.aifriend.Bot;
import net.aifriend.control.Input;
import net.minecraft.world.InteractionHand;

/** Ест, когда голод ниже порога характера и есть еда. */
public final class EatTask implements Task {
    @Override
    public double score(Bot b) {
        if (b.p.isSleeping() || !b.p.canEat(false)) return 0;
        if (b.p.isUsingItem()) return 70;
        if (b.p.getFoodData().getFoodLevel() > b.persona.eatBelow()) return 0;
        return Inv.findFood(b.p) >= 0 ? 70 : 0;
    }

    @Override
    public void tick(Bot b) {
        Input.use = true; // держим «использовать», чтобы не прервать еду
        if (b.p.isUsingItem()) return;
        int slot = Inv.findFood(b.p);
        if (slot < 0) return;
        if (Inv.select(b, slot)) {
            b.mc.gameMode.useItem(b.p, InteractionHand.MAIN_HAND);
        }
    }

    @Override
    public void stop(Bot b) {
        Input.use = false;
    }
}
