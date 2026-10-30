package me.flashyreese.mods.sodiumextra.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Renders the actual bundled Bedrock cosmetics for the local player. */
final class CosmeticWorldRenderer {
    private static final String[] WINGS = {"angel-wings", "baby-dragon-wings", "bro9i-trident-wings", "dark-wings",
            "dragon-wings-blue", "easter-wings", "fluger-wings", "ghoul-wings", "wings", "rocker-wings",
            "spider-wings", "vulcano-wings", "wota-wings"};
    private static final String[] CAPES = {"akvi4-cape", "bro9i-cape", "dark-cape", "diamond-sword-cape",
            "fluger-fluger2-cape", "glitch-cape", "sweatgod-cape", "cape"};
    private static final String[] HATS = {"akvi4-penguin-hat", "armadillo-hat", "bear-hat", "bro9i-hat-mask",
            "chicken-hat", "frog-hat-53", "leaf-hat", "nimb", "sheep-hat"};
    private static final String[] PETS = {"angel-pet", "bee", "bro9i-diamond-pet", "cake-pet",
            "demon-pet", "radish-pet", "fluger-pet"};
    private static final String[] BODYWEAR = {"katana-back", "frog-backpack", "backpack-1",
            "backpack-2", "backpack-3"};
    private static final Map<String, Model> CACHE = new HashMap<>();

    private CosmeticWorldRenderer() {}

    static void render(WorldRenderContext context) {
        MinecraftClient mc = MinecraftClient.getInstance();
        PlayerEntity player = mc.player;
        if (player == null || context.matrices() == null || context.consumers() == null ||
                mc.options.getPerspective().isFirstPerson()) return;
        boolean wings = enabled(FeatureConfiguration.COSMETICS_WINGS);
        boolean cape = enabled(FeatureConfiguration.COSMETICS_CAPES);
        boolean hat = enabled(FeatureConfiguration.COSMETICS_HATS);
        boolean pet = enabled(FeatureConfiguration.COSMETICS_PETS);
        boolean body = enabled(FeatureConfiguration.COSMETICS_BODYWEAR);
        if (!(wings || cape || hat || pet || body)) return;

        MatrixStack matrices = context.matrices();
        Vec3d camera = mc.gameRenderer.getCamera().getCameraPos();
        float tickDelta = mc.getRenderTickCounter().getTickProgress(true);
        Vec3d pos = player.getLerpedPos(tickDelta);
        matrices.push();
        matrices.translate(pos.x - camera.x, pos.y - camera.y, pos.z - camera.z);
        float bodyYaw = MathHelper.lerpAngleDegrees(tickDelta, player.lastBodyYaw, player.bodyYaw);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180f - bodyYaw));

        if (cape) renderCape(context, matrices);
        if (wings) {
            float flap = (float) Math.sin(System.nanoTime() * 0.0000000025 * FeatureConfiguration.wingSpeed);
            matrices.push();
            matrices.translate(0, 0.1f, 0);
            matrices.scale(FeatureConfiguration.wingScale * (1f + flap * 0.04f),
                    FeatureConfiguration.wingScale, FeatureConfiguration.wingScale);
            renderModel(context, matrices, "wings", chosen(WINGS, FeatureConfiguration.selectedWingIndex));
            matrices.pop();
        }
        if (hat) {
            matrices.push();
            matrices.scale(FeatureConfiguration.hatScale, FeatureConfiguration.hatScale, FeatureConfiguration.hatScale);
            renderModel(context, matrices, "hat", chosen(HATS, FeatureConfiguration.selectedHatIndex));
            matrices.pop();
        }
        if (body) renderModel(context, matrices, "bodywear", chosen(BODYWEAR, FeatureConfiguration.selectedBodywearIndex));
        if (pet) {
            matrices.push();
            float phase = (float) (System.nanoTime() * 0.0000000006);
            matrices.translate(Math.cos(phase) * FeatureConfiguration.petDistance, 0.2 + Math.sin(phase * 2) * 0.12,
                    Math.sin(phase) * FeatureConfiguration.petDistance);
            renderModel(context, matrices, "pet", chosen(PETS, FeatureConfiguration.selectedPetIndex));
            matrices.pop();
        }
        matrices.pop();
        if (context.consumers() instanceof VertexConsumerProvider.Immediate immediate) immediate.draw();
    }

    private static boolean enabled(FeatureConfiguration.FeatureEntry entry) {
        return entry != null && entry.isEnabled();
    }

    private static String chosen(String[] names, int index) {
        return names[Math.floorMod(index, names.length)];
    }

    private static void renderModel(WorldRenderContext context, MatrixStack matrices, String category, String name) {
        String key = category + "/" + name;
        Model model = CACHE.computeIfAbsent(key, CosmeticWorldRenderer::load);
        if (model == null || model.faces.isEmpty()) return;
        matrices.push();
        VertexConsumer consumer = context.consumers().getBuffer(RenderLayers.entityCutoutNoCull(model.texture));
        MatrixStack.Entry entry = matrices.peek();
        for (Face face : model.faces) {
            for (int i = 0; i < 4; i++) {
                float[] p = face.positions[i];
                consumer.vertex(entry, p[0], p[1], p[2]).color(-1).texture(face.uv[i][0], face.uv[i][1])
                        .overlay(0).light(0xF000F0).normal(entry, face.normal[0], face.normal[1], face.normal[2]);
            }
        }
        matrices.pop();
    }

    private static void renderCape(WorldRenderContext context, MatrixStack matrices) {
        String name = chosen(CAPES, FeatureConfiguration.selectedCapeIndex);
        Identifier texture = Identifier.of("movic", "cosmetics/cape/" + name + "/texture.png");
        VertexConsumer out = context.consumers().getBuffer(RenderLayers.entityCutoutNoCull(texture));
        matrices.push();
        float wave = FeatureConfiguration.capePhysics ? (float) Math.sin(System.nanoTime() * 0.000000002) * 0.08f : 0f;
        matrices.translate(0, 1.43, 0.16);
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(8f + wave * 80f));
        MatrixStack.Entry entry = matrices.peek();
        float[][] p = {{-0.34f, 0f, 0f}, {0.34f, 0f, 0f}, {0.34f, -1f, 0.1f}, {-0.34f, -1f, 0.1f}};
        float[][] uv = {{1f/64f, 1f/32f}, {11f/64f, 1f/32f}, {11f/64f, 17f/32f}, {1f/64f, 17f/32f}};
        for (int i = 0; i < 4; i++) {
            out.vertex(entry, p[i][0], p[i][1], p[i][2]).color(-1).texture(uv[i][0], uv[i][1])
                    .overlay(0).light(0xF000F0).normal(entry, 0f, 0f, 1f);
        }
        matrices.pop();
    }

    private static Model load(String key) {
        String path = "/assets/movic/cosmetics/" + key + "/model.json";
        try (var stream = CosmeticWorldRenderer.class.getResourceAsStream(path)) {
            if (stream == null) return Model.EMPTY;
            JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject geometry = root.getAsJsonObject("model").getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            JsonObject description = geometry.getAsJsonObject("description");
            float textureW = number(description, "texture_width", 64f);
            float textureH = number(description, "texture_height", 64f);
            Map<String, JsonObject> bones = new HashMap<>();
            for (JsonElement element : geometry.getAsJsonArray("bones")) {
                JsonObject bone = element.getAsJsonObject();
                if (bone.has("name")) bones.put(bone.get("name").getAsString(), bone);
            }
            List<Face> faces = new ArrayList<>();
            for (JsonObject bone : bones.values()) {
                if (!bone.has("cubes")) continue;
                Matrix4f transform = boneTransform(bone, bones, 0);
                for (JsonElement element : bone.getAsJsonArray("cubes")) {
                    JsonObject cube = element.getAsJsonObject();
                    Matrix4f cubeTransform = new Matrix4f(transform);
                    rotation(cubeTransform, cube);
                    addCube(faces, cube, cubeTransform, textureW, textureH);
                }
            }
            normalize(faces, key.substring(0, key.indexOf('/')));
            return new Model(Identifier.of("movic", "cosmetics/" + key + "/texture.png"), faces);
        } catch (Exception ex) {
            System.err.println("[Movic] Cosmetic model failed: " + key + " (" + ex + ")");
            return Model.EMPTY;
        }
    }

    private static Matrix4f boneTransform(JsonObject bone, Map<String, JsonObject> bones, int depth) {
        Matrix4f matrix = new Matrix4f();
        if (depth < 16 && bone.has("parent")) {
            JsonObject parent = bones.get(bone.get("parent").getAsString());
            if (parent != null) matrix.set(boneTransform(parent, bones, depth + 1));
        }
        rotation(matrix, bone);
        return matrix;
    }

    private static void rotation(Matrix4f matrix, JsonObject object) {
        if (!object.has("rotation")) return;
        float[] pivot = vector(object, "pivot");
        float[] rot = vector(object, "rotation");
        matrix.translate(pivot[0]/16f, pivot[1]/16f, pivot[2]/16f);
        matrix.rotateXYZ((float) Math.toRadians(rot[0]), (float) Math.toRadians(rot[1]), (float) Math.toRadians(rot[2]));
        matrix.translate(-pivot[0]/16f, -pivot[1]/16f, -pivot[2]/16f);
    }

    private static void addCube(List<Face> output, JsonObject cube, Matrix4f transform, float textureW, float textureH) {
        float[] origin = vector(cube, "origin");
        float[] size = vector(cube, "size");
        float x0 = origin[0]/16f, y0 = origin[1]/16f, z0 = origin[2]/16f;
        float x1 = (origin[0] + size[0])/16f, y1 = (origin[1] + size[1])/16f, z1 = (origin[2] + size[2])/16f;
        if (!cube.has("uv") || !cube.get("uv").isJsonObject()) return;
        JsonObject uv = cube.getAsJsonObject("uv");
        addFace(output, uv, "north", transform, textureW, textureH, new float[][]{{x1,y0,z0},{x0,y0,z0},{x0,y1,z0},{x1,y1,z0}}, 0,0,-1);
        addFace(output, uv, "south", transform, textureW, textureH, new float[][]{{x0,y0,z1},{x1,y0,z1},{x1,y1,z1},{x0,y1,z1}}, 0,0,1);
        addFace(output, uv, "east", transform, textureW, textureH, new float[][]{{x1,y0,z1},{x1,y0,z0},{x1,y1,z0},{x1,y1,z1}}, 1,0,0);
        addFace(output, uv, "west", transform, textureW, textureH, new float[][]{{x0,y0,z0},{x0,y0,z1},{x0,y1,z1},{x0,y1,z0}}, -1,0,0);
        addFace(output, uv, "up", transform, textureW, textureH, new float[][]{{x0,y1,z1},{x1,y1,z1},{x1,y1,z0},{x0,y1,z0}}, 0,1,0);
        addFace(output, uv, "down", transform, textureW, textureH, new float[][]{{x0,y0,z0},{x1,y0,z0},{x1,y0,z1},{x0,y0,z1}}, 0,-1,0);
    }

    private static void addFace(List<Face> output, JsonObject uvMap, String side, Matrix4f transform,
                                float textureW, float textureH, float[][] points, float nx, float ny, float nz) {
        if (!uvMap.has(side) || !uvMap.get(side).isJsonObject()) return;
        JsonObject face = uvMap.getAsJsonObject(side);
        float[] base = vector(face, "uv");
        float[] span = vector(face, "uv_size");
        float u0 = base[0]/textureW, v0 = base[1]/textureH;
        float u1 = (base[0] + span[0])/textureW, v1 = (base[1] + span[1])/textureH;
        float[][] coords = {{u0,v1},{u1,v1},{u1,v0},{u0,v0}};
        float[][] result = new float[4][3];
        for (int i = 0; i < 4; i++) {
            Vector3f vertex = new Vector3f(points[i][0], points[i][1], points[i][2]);
            transform.transformPosition(vertex);
            result[i] = new float[]{vertex.x, vertex.y, vertex.z};
        }
        output.add(new Face(result, coords, new float[]{nx,ny,nz}));
    }

    private static float[] vector(JsonObject object, String key) {
        float[] out = new float[3];
        if (object.has(key) && object.get(key).isJsonArray()) {
            JsonArray array = object.getAsJsonArray(key);
            for (int i = 0; i < Math.min(3, array.size()); i++) out[i] = array.get(i).getAsFloat();
        }
        return out;
    }

    private static float number(JsonObject object, String key, float fallback) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsFloat() : fallback;
    }

    private static void normalize(List<Face> faces, String category) {
        if (faces.isEmpty()) return;
        float[] min = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        float[] max = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (Face face : faces) for (float[] point : face.positions) {
            for (int axis = 0; axis < 3; axis++) {
                min[axis] = Math.min(min[axis], point[axis]);
                max[axis] = Math.max(max[axis], point[axis]);
            }
        }
        float longest = Math.max(max[0] - min[0], Math.max(max[1] - min[1], max[2] - min[2]));
        if (longest < 0.001f) return;
        float size, y, z;
        switch (category) {
            case "wings" -> { size = 1.45f; y = 1.15f; z = 0.37f; }
            case "hat" -> { size = 0.68f; y = 1.88f; z = 0f; }
            case "pet" -> { size = 0.52f; y = 1.30f; z = 0f; }
            default -> { size = 0.78f; y = 1.10f; z = 0.33f; }
        }
        float scale = size / longest;
        float[] center = {(min[0] + max[0]) * 0.5f, (min[1] + max[1]) * 0.5f,
                (min[2] + max[2]) * 0.5f};
        for (Face face : faces) for (float[] point : face.positions) {
            point[0] = (point[0] - center[0]) * scale;
            point[1] = (point[1] - center[1]) * scale + y;
            point[2] = (point[2] - center[2]) * scale + z;
        }
    }

    private record Face(float[][] positions, float[][] uv, float[] normal) {}
    private record Model(Identifier texture, List<Face> faces) {
        static final Model EMPTY = new Model(Identifier.of("movic", "missing"), List.of());
    }
}
