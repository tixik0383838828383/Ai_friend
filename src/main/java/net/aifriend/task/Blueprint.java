package net.aifriend.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Чертежи построек. Координаты считаются от центра и направления двери. */
public final class Blueprint {
    private Blueprint() {}

    /** Хижина: внутри 3x3 и высота 2, снаружи 5x5, крыша на высоте 3, дверной проём 1x2 со стороны doorSide. */
    public static List<BlockPos> hut(BlockPos center, Direction doorSide) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos door = center.relative(doorSide, 2);
        for (int y = 0; y < 3; y++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) continue;
                    BlockPos p = center.offset(dx, y, dz);
                    if (y < 2 && p.getX() == door.getX() && p.getZ() == door.getZ()) continue;
                    out.add(p);
                }
            }
        }
        List<BlockPos> roof = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) roof.add(center.offset(dx, 3, dz));
        }
        roof.sort(Comparator.comparingInt((BlockPos p) -> -Math.max(Math.abs(p.getX() - center.getX()), Math.abs(p.getZ() - center.getZ()))));
        out.addAll(roof);
        return out;
    }

    /** Лежит ли колонка (x,z) внутри габаритов хижины (там стоять при строительстве нельзя). */
    public static boolean inFootprint(BlockPos center, BlockPos q) {
        return Math.abs(q.getX() - center.getX()) <= 2 && Math.abs(q.getZ() - center.getZ()) <= 2;
    }
}
