package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
//? if <26.2
/*import net.minecraft.client.renderer.MultiBufferSource;*/
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Quaternionf;

/** Draws a {@link LobbyBatch}: the blocks, what stands on them and the players, from above and without perspective. */
public final class LobbyRenderer extends PictureInPictureRenderer<LobbyBatch> {
	private final Projection projection = new Projection();
	private final ProjectionMatrixBuffer projectionBuffer = new ProjectionMatrixBuffer("Orbit lobby");

	//? if >=26.2 {
	public LobbyRenderer() {
	}
	//?} else {
	/*public LobbyRenderer(MultiBufferSource.BufferSource bufferSource) {
		super(bufferSource);
	}
	*///?}

	@Override
	public Class<LobbyBatch> getRenderStateClass() {
		return LobbyBatch.class;
	}

	//? if >=26.2 {
	@Override
	protected void renderToTexture(LobbyBatch batch, PoseStack poseStack, SubmitNodeCollector collector) {
		draw(batch, poseStack, collector);
	}
	//?} else {
	/*@Override
	protected void renderToTexture(LobbyBatch batch, PoseStack poseStack) {
		var features = Minecraft.getInstance().gameRenderer.getFeatureRenderDispatcher();
		draw(batch, poseStack, features.getSubmitNodeStorage());
		features.renderAllFeatures();
	}
	*///?}

	private void draw(LobbyBatch batch, PoseStack poseStack, SubmitNodeCollector collector) {
		Minecraft minecraft = Minecraft.getInstance();
		int scale = (int) Math.round(minecraft.getWindow().getGuiScale());
		// Deeper than the game's own pictures, which would cut the scene off in front and behind.
		projection.setupOrtho(-20000, 20000, (batch.x1() - batch.x0()) * scale, (batch.y1() - batch.y0()) * scale, true);
		RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection), ProjectionType.ORTHOGRAPHIC);
		//? if >=26.2 {
		minecraft.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
		//?} else
		/*minecraft.gameRenderer.getLighting().setupFor(Lighting.Entry.ENTITY_IN_UI);*/
		poseStack.pushPose();
		poseStack.translate(0, batch.down(), 0);
		poseStack.scale(batch.size(), batch.size(), batch.size());
		//? if >=26.3 {
		poseStack.rotate(batch.rotation());
		//?} else
		/*poseStack.mulPose(batch.rotation());*/
		LobbyMesh mesh = batch.mesh();
		if (mesh != null) {
			layer(mesh, LobbyMesh.SOLID, RenderTypes.solidMovingBlock(), poseStack, collector);
			layer(mesh, LobbyMesh.CUTOUT, RenderTypes.cutoutMovingBlock(), poseStack, collector);
		}
		CameraRenderState camera = new CameraRenderState();
		camera.orientation = batch.rotation().conjugate(new Quaternionf());
		for (LobbyBatch.Placed placed : batch.blockEntities()) {
			poseStack.pushPose();
			poseStack.translate(placed.x(), placed.y(), placed.z());
			minecraft.getBlockEntityRenderDispatcher().submit(placed.state(), poseStack, collector, camera);
			poseStack.popPose();
		}
		for (LobbyBatch.Standing player : batch.players()) {
			minecraft.getEntityRenderDispatcher().submit(player.state(), camera, player.x(), player.y(), player.z(), poseStack, collector);
		}
		if (mesh != null) {
			layer(mesh, LobbyMesh.TRANSLUCENT, RenderTypes.translucentMovingBlock(), poseStack, collector);
		}
		poseStack.popPose();
	}

	private static void layer(LobbyMesh mesh, int layer, RenderType type, PoseStack poseStack, SubmitNodeCollector collector) {
		if (mesh.faces(layer) > 0) {
			collector.submitCustomGeometry(poseStack, type, (pose, out) -> mesh.write(layer, pose, out));
		}
	}

	@Override
	protected float getTranslateY(int height, int guiScale) {
		return height / 2.0F;
	}

	@Override
	public void close() {
		super.close();
		projectionBuffer.close();
	}

	@Override
	protected String getTextureLabel() {
		return "orbit_lobby";
	}
}
//?}
