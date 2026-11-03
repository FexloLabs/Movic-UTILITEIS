package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.render.VertexConsumer;
import org.joml.Matrix4f;

/** Recolors only the outline mask; skin colors and texture alpha remain untouched. */
public final class GradientOutlineVertices implements VertexConsumer {
    private final VertexConsumer delegate;
    private final Matrix4f inverseFrame;
    private final float bottom, height;
    private final int lowColor, highColor;

    public GradientOutlineVertices(VertexConsumer delegate, Matrix4f inverseFrame, float bottom, float height, int lowColor, int highColor) {
        this.delegate = delegate;
        this.inverseFrame = new Matrix4f(inverseFrame);
        this.bottom = bottom;
        this.height = Math.max(0.01f, height);
        this.lowColor = lowColor;
        this.highColor = highColor;
    }

    @Override public VertexConsumer vertex(float x, float y, float z) {
        float worldY = inverseFrame.m01() * x + inverseFrame.m11() * y + inverseFrame.m21() * z + inverseFrame.m31();
        delegate.vertex(x, y, z).color(PlayerEspOptions.gradient(lowColor, highColor, (worldY - bottom) / height));
        return this;
    }
    @Override public VertexConsumer texture(float u, float v) { delegate.texture(u, v); return this; }
    @Override public VertexConsumer color(int red, int green, int blue, int alpha) { return this; }
    @Override public VertexConsumer color(int color) { return this; }
    @Override public VertexConsumer overlay(int u, int v) { return this; }
    @Override public VertexConsumer light(int u, int v) { return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { return this; }
    @Override public VertexConsumer lineWidth(float width) { return this; }
}
