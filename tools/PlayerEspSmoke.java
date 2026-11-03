package me.flashyreese.mods.sodiumextra.compat;

import net.minecraft.client.render.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.Properties;
import javax.imageio.ImageIO;

/** Uses actual compiled settings/vertex classes. Run with the project's named compile classpath. */
public class PlayerEspSmoke {
    public static void main(String[] args) throws Exception {
        Properties properties = new Properties();
        PlayerEspOptions.distance = 121;
        PlayerEspOptions.topColor = 0xABCDEF;
        PlayerEspOptions.bottomColor = 0x123456;
        PlayerEspOptions.write(properties);
        PlayerEspOptions.distance = 4;
        PlayerEspOptions.topColor = 0;
        PlayerEspOptions.bottomColor = 0;
        PlayerEspOptions.read(properties);
        check(PlayerEspOptions.distance == 121 && PlayerEspOptions.topColor == 0xABCDEF && PlayerEspOptions.bottomColor == 0x123456, "profile round trip");
        properties.setProperty("playeresp.distance", "9999");
        properties.setProperty("playeresp.top", "#00FF55");
        properties.setProperty("playeresp.bottom", "garbage");
        PlayerEspOptions.read(properties);
        check(PlayerEspOptions.distance == 256 && PlayerEspOptions.topColor == 0x00FF55 && PlayerEspOptions.bottomColor == 0xBC6DFF, "clamp and malformed profile");
        properties.setProperty("playeresp.distance", "NaN");
        PlayerEspOptions.read(properties);
        check(PlayerEspOptions.distance == 64, "invalid distance fallback");
        PlayerEspOptions.read(new Properties());
        checkOutlineProvider();
        checkCachedOutlineRendering();
        check(PlayerEspOptions.gradient(0x0000FF, 0xFF0000, 0.5f) == 0xFF800080, "RGB midpoint");
        check(PlayerEspOptions.gradient(0x0000FF, 0xFF0000, Float.NaN) == 0xFF0000FF, "finite gradient fallback");
        Recording recorder = new Recording();
        Matrix4f frame = new Matrix4f().rotationX(0.8f).translate(1, 4, -2);
        GradientOutlineVertices vertices = new GradientOutlineVertices(recorder, new Matrix4f(frame).invert(), 2, 2, 0x0000FF, 0xFF0000);
        for (float y : new float[]{2, 3, 4}) {
            Vector3f position = frame.transformPosition(new Vector3f(0, y, 0));
            vertices.vertex(position.x, position.y, position.z).color(0).texture(0.25f, 0.75f);
            int expected = PlayerEspOptions.gradient(0x0000FF, 0xFF0000, (y - 2) / 2);
            for (int shift : new int[]{0, 8, 16}) check(Math.abs((recorder.color >>> shift & 255) - (expected >>> shift & 255)) <= 1,
                    "height gradient with camera rotation at " + y);
            check(recorder.u == 0.25f && recorder.v == 0.75f, "texture alpha UV preserved");
        }
        BufferedImage preview = new BufferedImage(430, 365, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = preview.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setColor(new Color(15, 21, 30)); graphics.fillRect(0, 0, 430, 365);
        graphics.setColor(Color.WHITE); graphics.setFont(new Font("Segoe UI", Font.BOLD, 18)); graphics.drawString("Player ESP", 28, 27);
        PlayerEspSettings.draw(graphics, 28, 374, 53);
        graphics.dispose();
        Path output = Path.of(args[0]).toAbsolutePath();
        Files.createDirectories(output.getParent());
        ImageIO.write(preview, "PNG", output.toFile());
        PlayerEspSettings.click(28, 61, 0, 28, 374, 53);
        check(PlayerEspOptions.distance == 4, "distance slider minimum");
        PlayerEspSettings.drag(402, 28, 374);
        check(PlayerEspOptions.distance == 256, "distance slider maximum");
        PlayerEspSettings.release();
        int previousBottom = PlayerEspOptions.bottomColor;
        PlayerEspSettings.click(210, 53 + 78 + 8, 0, 28, 374, 53);
        PlayerEspSettings.release();
        check(PlayerEspOptions.topColor != 0x55D6FF && PlayerEspOptions.bottomColor == previousBottom, "independent top color control");
        check(!PlayerEspSettings.click(210, 61, 1, 28, 374, 53), "right click does not drag");
        System.out.println("PASS: cached outline rendering, profiles, camera-relative gradient, UVs, distance slider, independent colors. Preview: " + output);
    }
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    private static void checkOutlineProvider() throws Exception {
        var original = new net.minecraft.client.render.OutlineVertexConsumerProvider();
        var type = Class.forName("me.flashyreese.mods.sodiumextra.compat.PlayerEspFeature$OutlineProvider");
        var constructor = type.getDeclaredConstructor(net.minecraft.client.render.OutlineVertexConsumerProvider.class);
        constructor.setAccessible(true);
        var wrapped = (net.minecraft.client.render.OutlineVertexConsumerProvider) constructor.newInstance(original);
        wrapped.setColor(0xFF00FF55);
        wrapped.draw();
        // Verify the wrapper does not retain an extra unused native buffer allocation.
        java.lang.reflect.Field drawerField = java.util.Arrays.stream(net.minecraft.client.render.OutlineVertexConsumerProvider.class.getDeclaredFields())
                .filter(f -> f.getType() == net.minecraft.client.render.VertexConsumerProvider.Immediate.class).findFirst().orElseThrow();
        drawerField.setAccessible(true);
        java.lang.reflect.Field allocatorField = java.util.Arrays.stream(net.minecraft.client.render.VertexConsumerProvider.Immediate.class.getDeclaredFields())
                .filter(f -> f.getType() == net.minecraft.client.util.BufferAllocator.class).findFirst().orElseThrow();
        allocatorField.setAccessible(true);
        var unused = (net.minecraft.client.util.BufferAllocator) allocatorField.get(drawerField.get(wrapped));
        boolean closed = false;
        try { unused.clear(); } catch (IllegalStateException expected) { closed = true; }
        check(closed, "unused wrapper native allocation released");
        var active = (net.minecraft.client.util.BufferAllocator) allocatorField.get(drawerField.get(original));
        active.allocate(1);
        active.close();
    }
    private static final class Recording implements VertexConsumer {
        int color; float u, v;
        public VertexConsumer vertex(float x, float y, float z) { return this; }
        public VertexConsumer color(int value) { color = value; return this; }
        public VertexConsumer color(int r, int g, int b, int a) { return color(a << 24 | r << 16 | g << 8 | b); }
        public VertexConsumer texture(float u, float v) { this.u = u; this.v = v; return this; }
        public VertexConsumer overlay(int u, int v) { return this; }
        public VertexConsumer light(int u, int v) { return this; }
        public VertexConsumer normal(float x, float y, float z) { return this; }
        public VertexConsumer lineWidth(float width) { return this; }
    }

    private static void checkCachedOutlineRendering() throws Exception {
        Recording recording=new Recording();
        Class<?> recordType=java.util.Arrays.stream(net.minecraft.client.render.OutlineVertexConsumerProvider.class.getDeclaredClasses())
                .filter(VertexConsumer.class::isAssignableFrom).findFirst().orElseThrow();
        var fixedConstructor=recordType.getDeclaredConstructor(VertexConsumer.class,int.class);fixedConstructor.setAccessible(true);
        class FixedProvider extends net.minecraft.client.render.OutlineVertexConsumerProvider {
            int color;
            @Override public void setColor(int value){color=value;}
            @Override public VertexConsumer getBuffer(net.minecraft.client.render.RenderLayer layer){
                try{return (VertexConsumer)fixedConstructor.newInstance(recording,color);}catch(Exception failure){throw new RuntimeException(failure);}
            }
            @Override public void draw(){}
        }
        class Owner {
            private final net.minecraft.client.render.OutlineVertexConsumerProvider provider;
            Owner(net.minecraft.client.render.OutlineVertexConsumerProvider value){provider=value;}
            void emit(int token,float y){provider.setColor(token);provider.getBuffer(null).vertex(0,y,0).color(0xFFFFFFFF).texture(0,0);}
        }
        FixedProvider original=new FixedProvider();
        var wrapperType=Class.forName("me.flashyreese.mods.sodiumextra.compat.PlayerEspFeature$OutlineProvider");
        var constructor=wrapperType.getDeclaredConstructor(net.minecraft.client.render.OutlineVertexConsumerProvider.class);constructor.setAccessible(true);
        var wrapped=(net.minecraft.client.render.OutlineVertexConsumerProvider)constructor.newInstance(original);
        Owner storage=new Owner(original), dispatcher=new Owner(original);
        int token=0xFE00000A;
        var boundsType=Class.forName("me.flashyreese.mods.sodiumextra.compat.PlayerEspFeature$Bounds");
        var boundsConstructor=boundsType.getDeclaredConstructor(float.class,float.class,int.class,int.class);boundsConstructor.setAccessible(true);
        var featureType=Class.forName("me.flashyreese.mods.sodiumextra.compat.PlayerEspFeature");
        var mapField=featureType.getDeclaredField("BOUNDS");mapField.setAccessible(true);
        @SuppressWarnings("unchecked") var bounds=(java.util.Map<Integer,Object>)mapField.get(null);
        var previous=FeatureConfiguration.PLAYER_ESP;
        FeatureConfiguration.PLAYER_ESP=new FeatureConfiguration.FeatureEntry(FeatureIds.PLAYER_ESP,FeatureConfiguration.Category.VISUALS,true,-1,null);
        bounds.put(token,boundsConstructor.newInstance(0f,2f,0x0000FF,0xFF0000));
        var patch=ScopedReferencePatch.install(net.minecraft.client.render.OutlineVertexConsumerProvider.class,original,wrapped,storage,dispatcher);
        try {
            dispatcher.emit(token,0);check(recording.color==0xFF0000FF,"cached dispatcher emits gradient bottom, not marker RGB");
            dispatcher.emit(token,2);check(recording.color==0xFFFF0000,"cached dispatcher emits gradient top");
            dispatcher.emit(0xFF11AA55,1);check(recording.color==0xFF11AA55,"ordinary glowing entities keep their color");
            patch.restore();dispatcher.emit(token,0);check(recording.color==token,"original dispatcher behavior restored");
        } finally {
            patch.restore();bounds.clear();FeatureConfiguration.PLAYER_ESP=previous;
            var drawer=java.util.Arrays.stream(net.minecraft.client.render.OutlineVertexConsumerProvider.class.getDeclaredFields()).filter(f->f.getType()==net.minecraft.client.render.VertexConsumerProvider.Immediate.class).findFirst().orElseThrow();drawer.setAccessible(true);
            var allocator=java.util.Arrays.stream(net.minecraft.client.render.VertexConsumerProvider.Immediate.class.getDeclaredFields()).filter(f->f.getType()==net.minecraft.client.util.BufferAllocator.class).findFirst().orElseThrow();allocator.setAccessible(true);
            ((net.minecraft.client.util.BufferAllocator)allocator.get(drawer.get(original))).close();
        }
    }
}
