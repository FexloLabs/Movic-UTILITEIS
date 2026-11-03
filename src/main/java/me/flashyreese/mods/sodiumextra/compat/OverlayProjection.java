package me.flashyreese.mods.sodiumextra.compat;

import org.joml.Matrix4fc;
import org.joml.Vector2f;
import org.joml.Vector4f;

public final class OverlayProjection {
    private OverlayProjection() {}
    public static Vector2f project(float x, float y, float z, Matrix4fc view, Matrix4fc projection, int width, int height) {
        if (width <= 0 || height <= 0) return null;
        Vector4f clip = new Vector4f(x,y,z,1);
        view.transform(clip); projection.transform(clip);
        if (!Float.isFinite(clip.w) || clip.w <= 0.001f) return null;
        float sx=clip.x/clip.w, sy=clip.y/clip.w, depth=clip.z/clip.w;
        if (!Float.isFinite(sx) || !Float.isFinite(sy) || sx < -1.3 || sx > 1.3 || sy < -1.3 || sy > 1.3 || depth < -1 || depth > 1) return null;
        return new Vector2f((sx+1)*width*.5f, (1-sy)*height*.5f);
    }
}
