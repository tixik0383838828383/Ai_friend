package net.aifriend.control;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Поворот головы напрямую, без мыши. */
public final class Look {
    private Look() {}

    public static void at(LocalPlayer p, Vec3 target, float maxStep) {
        Vec3 e = p.getEyePosition();
        double dx = target.x - e.x;
        double dy = target.y - e.y;
        double dz = target.z - e.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) -(Mth.atan2(dy, h) * (180.0 / Math.PI));
        p.setYRot(step(p.getYRot(), yaw, maxStep));
        p.setXRot(Mth.clamp(step(p.getXRot(), pitch, maxStep), -90.0f, 90.0f));
    }

    /** Только по горизонтали (для ходьбы), взгляд плавно выравнивается к горизонту. */
    public static void yawTo(LocalPlayer p, double x, double z, float maxStep) {
        float yaw = (float) (Mth.atan2(z - p.getZ(), x - p.getX()) * (180.0 / Math.PI)) - 90.0f;
        p.setYRot(step(p.getYRot(), yaw, maxStep));
        p.setXRot(step(p.getXRot(), 10.0f, 10.0f));
    }

    private static float step(float cur, float target, float max) {
        float d = Mth.wrapDegrees(target - cur);
        return cur + Mth.clamp(d, -max, max);
    }
}
