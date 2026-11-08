package me.flashyreese.mods.sodiumextra.compat;

import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** A slowly moving point expressed relative to the current target's hitbox. */
final class AuraAimPoint {
    private Vec3d current;
    private Vec3d destination;
    private int remainingTicks;

    Vec3d next(Box box, Vec3d lead) {
        var random = ThreadLocalRandom.current();
        if (remainingTicks-- <= 0) {
            double y = random.nextDouble() < 0.25
                    ? random.nextDouble(0.78, 0.94)
                    : random.nextDouble(0.25, 0.78);
            destination = new Vec3d(random.nextDouble(0.18, 0.82), y, random.nextDouble(0.18, 0.82));
            remainingTicks = random.nextInt(6, 13);
        }
        current = current == null ? destination : current.lerp(destination, 0.22);
        return new Vec3d(
                MathHelper.clamp(box.minX + box.getLengthX() * current.x + lead.x,
                        box.minX + box.getLengthX() * 0.08, box.maxX - box.getLengthX() * 0.08),
                box.minY + box.getLengthY() * current.y,
                MathHelper.clamp(box.minZ + box.getLengthZ() * current.z + lead.z,
                        box.minZ + box.getLengthZ() * 0.08, box.maxZ - box.getLengthZ() * 0.08));
    }

    void reset() {
        current = null;
        destination = null;
        remainingTicks = 0;
    }
}
