package net.aifriend.persona;

import java.util.EnumSet;
import java.util.Set;

/**
 * Характер бота. Влияет на страхи, поведение в бою, болтливость и набор реплик
 * (реплики лежат в assets/aifriend/lines/&lt;id&gt;/).
 */
public record Persona(
        String id,
        String title,
        Set<Fear> fears,
        float fleeHp,          // доля здоровья, ниже которой убегает от врагов
        int maxEnemies,        // сколько врагов одновременно он выдерживает
        double chatter,        // 0..1 — шанс сказать реплику, когда повод есть
        double creeperDistance,// на каком расстоянии от крипера начинает отходить
        boolean meleeCreepers, // бьёт ли крипера мечом
        int eatBelow,          // ест, когда голод ≤ этого значения
        double followDistance  // насколько близко держится к владельцу
) {
    public boolean fears(Fear f) {
        return fears.contains(f);
    }

    /** Оригинал: трусливый, болтливый, прячется от дождя и грозы. */
    public static final Persona BORYA = new Persona("borya", "Боря",
            EnumSet.of(Fear.CREEPER, Fear.DARK, Fear.LIGHTNING, Fear.RAIN, Fear.FIRE, Fear.WATER),
            0.6f, 2, 1.0, 7.0, false, 14, 2.6);

    /** Обычный игрок: смелый, немногословный, бьёт всё подряд. */
    public static final Persona PLAYER = new Persona("player", "Игрок",
            EnumSet.of(Fear.FIRE),
            0.3f, 4, 0.35, 0.0, true, 12, 3.5);

    /** Клод: осторожный и расчётливый, любит держать дистанцию и комментировать. */
    public static final Persona CLAUDE = new Persona("claude", "Клод",
            EnumSet.of(Fear.CREEPER, Fear.FIRE),
            0.45f, 3, 0.6, 6.0, false, 14, 3.0);

    public static final Persona[] ALL = {BORYA, PLAYER, CLAUDE};

    public static Persona byId(String id) {
        for (Persona p : ALL) {
            if (p.id.equalsIgnoreCase(id)) return p;
        }
        return BORYA;
    }

    public Persona next() {
        for (int i = 0; i < ALL.length; i++) {
            if (ALL[i] == this) return ALL[(i + 1) % ALL.length];
        }
        return BORYA;
    }
}
