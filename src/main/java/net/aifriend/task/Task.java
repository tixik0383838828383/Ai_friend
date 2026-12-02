package net.aifriend.task;

import net.aifriend.Bot;

/** Задача бота. Побеждает та, у которой выше score (0 = не хочет работать). */
public interface Task {
    double score(Bot b);

    default void start(Bot b) {}

    void tick(Bot b);

    default void stop(Bot b) {}
}
