package net.aifriend.task;

import net.aifriend.Bot;
import net.aifriend.control.Look;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Ставит блок из руки в нужную клетку, кликая по соседнему твёрдому блоку. */
public final class Place {
    private static final Direction[] ORDER = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};

    private Place() {}

    /** true — клик отправлен (результат проверяй по состоянию блока в следующий тик). */
    public static boolean at(Bot b, BlockPos pos) {
        if (!b.level.getBlockState(pos).canBeReplaced()) return false;
        if (b.p.getBoundingBox().intersects(new AABB(pos))) return false; // стоим в этой клетке
        for (Direction d : ORDER) {
            BlockPos support = pos.relative(d);
            BlockState ss = b.level.getBlockState(support);
            if (ss.isAir() || ss.canBeReplaced() || !ss.getFluidState().isEmpty()) continue;
            if (ss.getCollisionShape(b.level, support).isEmpty()) continue;
            Direction face = d.getOpposite();
            Vec3 hit = Vec3.atCenterOf(support).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            if (b.p.getEyePosition().distanceTo(hit) > 4.5) continue;
            Look.at(b.p, hit, 90.0f);
            InteractionResult r = b.mc.gameMode.useItemOn(b.p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, support, false));
            b.p.swing(InteractionHand.MAIN_HAND);
            return r.consumesAction();
        }
        return false;
    }
}
