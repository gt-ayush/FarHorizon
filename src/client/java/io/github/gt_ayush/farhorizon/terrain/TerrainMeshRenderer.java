package io.github.gt_ayush.farhorizon.terrain;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.device.GpuDevice;
import io.github.gt_ayush.farhorizon.FarHorizon;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TerrainMeshRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger(FarHorizon.MOD_ID);
    private static final int MESH_COLOR_RED = 72;
    private static final int MESH_COLOR_GREEN = 160;
    private static final int MESH_COLOR_BLUE = 96;
    private static final int MESH_COLOR_ALPHA = 210;
    private static final double SURFACE_OFFSET = 0.125;
    private static final AtomicBoolean CAPABILITY_WARNING_LOGGED = new AtomicBoolean();

    private static volatile Identifier currentDimension;
    private static volatile TerrainHeightMesh previewMesh;

    private TerrainMeshRenderer() {
    }

    public static void register() {
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> {
            currentDimension = level == null ? null : level.dimension().identifier();
            previewMesh = null;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
        LevelRenderEvents.COLLECT_SUBMITS.register(TerrainMeshRenderer::collectSubmits);
    }

    public static void show(TerrainHeightGrid grid) {
        previewMesh = TerrainHeightMesh.fromGrid(grid);
    }

    private static void clear() {
        currentDimension = null;
        previewMesh = null;
    }

    private static void collectSubmits(
            net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext context) {
        TerrainHeightMesh mesh = previewMesh;
        Identifier dimension = currentDimension;
        if (mesh == null || !mesh.dimension().equals(dimension) || mesh.quads().isEmpty()) {
            return;
        }
        if (!hasRenderCapability()) {
            return;
        }

        PoseStack poseStack = context.poseStack();
        CameraRenderState camera = context.levelState().cameraRenderState;
        if (poseStack == null || camera == null || !camera.initialized || camera.pos == null) {
            return;
        }

        Vec3 cameraPosition = camera.pos;
        context.submitNodeCollector().submitCustomGeometry(
                poseStack,
                RenderTypes.debugQuads(),
                (pose, vertices) -> emitMesh(mesh, cameraPosition, pose, vertices));
    }

    private static boolean hasRenderCapability() {
        if (!RenderSystem.isOnRenderThread()) {
            logCapabilityWarning("terrain preview was not submitted on the render thread");
            return false;
        }

        GpuDevice device = RenderSystem.tryGetDevice();
        if (device == null) {
            logCapabilityWarning("no GPU render device is available");
            return false;
        }

        if (RenderSystem.getCompiledPipelineNullable(RenderTypes.debugQuads().pipeline()) == null) {
            logCapabilityWarning(
                    "the active graphics backend does not provide Minecraft's debug-quad pipeline");
            return false;
        }
        return true;
    }

    private static void logCapabilityWarning(String reason) {
        if (CAPABILITY_WARNING_LOGGED.compareAndSet(false, true)) {
            LOGGER.warn("FarHorizon terrain preview is disabled because {}; "
                    + "normal Minecraft rendering will continue.", reason);
        }
    }

    private static void emitMesh(
            TerrainHeightMesh mesh,
            Vec3 cameraPosition,
            PoseStack.Pose pose,
            VertexConsumer vertices) {
        for (TerrainHeightMesh.Quad quad : mesh.quads()) {
            emitVertex(quad.northWest(), cameraPosition, pose, vertices);
            emitVertex(quad.southWest(), cameraPosition, pose, vertices);
            emitVertex(quad.southEast(), cameraPosition, pose, vertices);
            emitVertex(quad.northEast(), cameraPosition, pose, vertices);
        }
    }

    private static void emitVertex(
            TerrainHeightMesh.Vertex vertex,
            Vec3 cameraPosition,
            PoseStack.Pose pose,
            VertexConsumer vertices) {
        vertices.addVertex(
                        pose,
                        (float) (vertex.x() - cameraPosition.x),
                        (float) (vertex.y() + SURFACE_OFFSET - cameraPosition.y),
                        (float) (vertex.z() - cameraPosition.z))
                .setColor(
                        MESH_COLOR_RED,
                        MESH_COLOR_GREEN,
                        MESH_COLOR_BLUE,
                        MESH_COLOR_ALPHA);
    }
}
