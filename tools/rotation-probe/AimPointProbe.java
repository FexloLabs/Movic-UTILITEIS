package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public final class AimPointProbe {
    public static void main(String[] args) {
        var sampler = new AuraAimPoint();
        for (Box box : new Box[]{
                new Box(-0.3, 0, -0.3, 0.3, 1.8, 0.3),
                new Box(10, 40, 10, 10.02, 40.05, 10.02),
                new Box(-10, -20, -30, -8, -17, -28)}) {
            sampler.reset();
            Vec3d previous = null;
            for (int tick = 0; tick < 1000; tick++) {
                Vec3d point = sampler.next(box, Vec3d.ZERO);
                if (!box.contains(point)) throw new AssertionError("Point escaped hitbox");
                if (previous != null && Math.abs(point.y - previous.y) > box.getLengthY() * 0.16)
                    throw new AssertionError("Vertical transition jumped");
                previous = point;
            }
            for (Vec3d lead : new Vec3d[]{new Vec3d(100, 100, 100), new Vec3d(-100, -100, -100)})
                if (!box.contains(sampler.next(box, lead))) throw new AssertionError("Lead escaped hitbox");
        }
        System.out.println("Aim points passed: moving points stay within normal and small hitboxes, transitions and lead bounded.");
    }
}
