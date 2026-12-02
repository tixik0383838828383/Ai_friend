package net.aifriend.control;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

/**
 * Виртуальные нажатия клавиш. Работает как Baritone: состояние клавиш выставляется изнутри игры,
 * поэтому окно может быть неактивным. Мышь не используется — поворот задаётся напрямую (см. Look),
 * атаки и ломание блоков идут через gameMode.
 */
public final class Input {
    public static boolean forward, back, left, right, jump, sprint, sneak, use;

    private Input() {}

    public static void clear() {
        forward = back = left = right = jump = sprint = sneak = use = false;
    }

    public static void apply(Minecraft mc) {
        Options o = mc.options;
        o.keyUp.setDown(forward);
        o.keyDown.setDown(back);
        o.keyLeft.setDown(left);
        o.keyRight.setDown(right);
        o.keyJump.setDown(jump);
        o.keySprint.setDown(sprint);
        o.keyShift.setDown(sneak);
        o.keyUse.setDown(use);
    }

    public static void releaseAll(Minecraft mc) {
        clear();
        apply(mc);
    }
}
