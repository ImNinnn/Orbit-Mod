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
import net.minecraft.world.level.CardinalLighting;
import dev.orbit.cosmetic.client.anim.ParticleSystem;
import dev.orbit.cosmetic.client.gfx.OrbitCanvas;
import dev.orbit.cosmetic.client.render.ParticleRenderer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws a {@link LobbyBatch}: the blocks, what stands on them and the players, from above with a little perspective. */
public final class LobbyRenderer extends PictureInPictureRenderer<LobbyBatch> {
	private static final net.minecraft.resources.Identifier RAIN = net.minecraft.resources.Identifier.withDefaultNamespace("textures/environment/rain.png");
	private static final net.minecraft.resources.Identifier SNOW = net.minecraft.resources.Identifier.withDefaultNamespace("textures/environment/snow.png");
	/** The kinds of block entity whose renderer threw in the lobby: left out until the game restarts. */
	private static final java.util.Set<Class<?>> FAILED = new java.util.HashSet<>();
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

	@Override
	public void prepare(LobbyBatch batch, net.minecraft.client.renderer.state.gui.GuiRenderState gui, net.minecraft.client.renderer.feature.FeatureRenderDispatcher features, int guiScale) {
		// (The faces are put in order after renderToTexture, when the game draws them.)
		sorting = sortingFor(batch);
		try {
			super.prepare(batch, gui, features, guiScale);
		} finally {
			sorting = null;
		}
	}
	//?} else {
	/*@Override
	protected void renderToTexture(LobbyBatch batch, PoseStack poseStack) {
		var features = Minecraft.getInstance().gameRenderer.getFeatureRenderDispatcher();
		// (Before 26.2 the game does not keep the model-view matrix apart for a picture.)
		RenderSystem.getModelViewStack().pushMatrix();
		draw(batch, poseStack, features.getSubmitNodeStorage());
		sorting = sortingFor(batch);
		try {
			features.renderAllFeatures();
			bufferSource.endBatch();
		} finally {
			sorting = null;
		}
		RenderSystem.getModelViewStack().popMatrix();
	}
	*///?}

	private static com.mojang.blaze3d.vertex.@org.jspecify.annotations.Nullable VertexSorting sorting;

	/** How see-through faces are put in order while the lobby is drawn; null at other times (see LobbySortingMixin). */
	public static com.mojang.blaze3d.vertex.@org.jspecify.annotations.Nullable VertexSorting sorting() {
		return sorting;
	}

	/** The farthest from the camera first: the faces are in the scene's own axes, the camera turned in the model-view matrix. */
	private static com.mojang.blaze3d.vertex.VertexSorting sortingFor(LobbyBatch batch) {
		// The camera in the scene's axes: in the middle of the picture, its distance towards the viewer.
		Vector3f camera = batch.rotation().conjugate(new Quaternionf()).transform(new Vector3f(0, -batch.down(), -batch.distance()).div(batch.size()));
		return com.mojang.blaze3d.vertex.VertexSorting.byDistance(v -> v.distanceSquared(camera));
	}

	private void draw(LobbyBatch batch, PoseStack poseStack, SubmitNodeCollector collector) {
		Minecraft minecraft = Minecraft.getInstance();
		int scale = (int) Math.round(minecraft.getWindow().getGuiScale());
		// Deeper than the game's own pictures, which would cut the scene off in front and behind.
		float width = (batch.x1() - batch.x0()) * scale;
		float height = (batch.y1() - batch.y0()) * scale;
		projection.setupOrtho(-20000, 20000, width, height, true);
		// Seen from a camera that far towards the viewer from the middle of the picture: what is nearer it is bigger,
		// what is at the feet' distance is as big as without perspective. A narrow view, so the corners keep their shape.
		float distance = batch.distance() * scale;
		Matrix4f perspective = new Matrix4f().m20(-width / 2 / distance).m21(-height / 2 / distance).m23(-1 / distance);
		RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection.getMatrix(new Matrix4f()).mul(perspective)), ProjectionType.PERSPECTIVE);
		// Lit as in a world (the game sets these lights when it draws one).
		//? if >=26.2 {
		minecraft.gameRenderer.lighting().updateLevel(CardinalLighting.Type.DEFAULT);
		minecraft.gameRenderer.lighting().setupFor(Lighting.Entry.LEVEL);
		//?} else {
		/*minecraft.gameRenderer.getLighting().updateLevel(CardinalLighting.Type.DEFAULT);
		minecraft.gameRenderer.getLighting().setupFor(Lighting.Entry.LEVEL);
		*///?}
		poseStack.pushPose();
		poseStack.translate(0, batch.down(), 0);
		poseStack.scale(batch.size(), batch.size(), batch.size());
		//? if >=26.3 {
		poseStack.rotate(batch.rotation());
		//?} else
		/*poseStack.mulPose(batch.rotation());*/
		// As in a world, the camera is in the model-view matrix and everything else in the world's own axes: particles
		// are drawn with nothing but that matrix, and the light stays where it is.
		RenderSystem.getModelViewStack().mul(poseStack.last().pose());
		poseStack.popPose();
		draw(batch, collector, new PoseStack());
	}

	private static void draw(LobbyBatch batch, SubmitNodeCollector collector, PoseStack poseStack) {
		Minecraft minecraft = Minecraft.getInstance();
		LobbyMesh mesh = batch.mesh();
		float wave = batch.wave();
		if (mesh != null) {
			layer(mesh, LobbyMesh.SOLID, RenderTypes.solidMovingBlock(), poseStack, collector, wave);
			layer(mesh, LobbyMesh.CUTOUT, RenderTypes.cutoutMovingBlock(), poseStack, collector, wave);
		}
		CameraRenderState camera = new CameraRenderState();
		camera.orientation = LobbyScene.facing(batch.rotation());
		for (LobbyBatch.Placed placed : batch.blockEntities()) {
			// (A block entity's place is its block's corner.)
			float grown = LobbyMesh.grown(wave, (float) Math.hypot(placed.x() + 0.5, placed.z() + 0.5));
			if (grown <= 0.001F) {
				continue;
			}
			poseStack.pushPose();
			poseStack.translate(placed.x() + 0.5F, placed.y() + 0.5F, placed.z() + 0.5F);
			poseStack.scale(grown, grown, grown);
			poseStack.translate(-0.5F, -0.5F, -0.5F);
			if (!FAILED.contains(placed.state().getClass())) {
				try {
					minecraft.getBlockEntityRenderDispatcher().submit(placed.state(), poseStack, collector, camera);
				} catch (RuntimeException e) {
					// A renderer that can't draw in the menus (it needs something only a world brings) loses its kind
					// of block entity from the lobby, rather than the frame and the game.
					FAILED.add(placed.state().getClass());
					dev.orbit.cosmetic.client.OrbitClient.LOGGER.warn("Lobby: {} left out, its renderer failed", placed.state().getClass().getSimpleName(), e);
				}
			}
			poseStack.popPose();
		}
		for (LobbyCritters.Shown entity : batch.entities()) {
			// The entities come with the blocks under them.
			float grown = LobbyMesh.grown(wave, (float) Math.hypot(entity.x(), entity.z()));
			if (grown <= 0.001F) {
				continue;
			}
			poseStack.pushPose();
			poseStack.translate(entity.x(), entity.y(), entity.z());
			poseStack.scale(grown, grown, grown);
			minecraft.getEntityRenderDispatcher().submit(entity.state(), camera, 0, 0, 0, poseStack, collector);
			poseStack.popPose();
		}
		for (LobbyBatch.Standing player : batch.players()) {
			// The players come with the blocks they stand on, from their feet up.
			float grown = LobbyMesh.grown(wave, (float) Math.hypot(player.x(), player.z()));
			if (grown <= 0.001F) {
				continue;
			}
			poseStack.pushPose();
			poseStack.translate(player.x(), player.y(), player.z());
			poseStack.scale(grown, grown, grown);
			minecraft.getEntityRenderDispatcher().submit(player.state(), camera, 0, 0, 0, poseStack, collector);
			poseStack.popPose();
		}
		if (mesh != null) {
			layer(mesh, LobbyMesh.TRANSLUCENT, RenderTypes.translucentMovingBlock(), poseStack, collector, wave);
			double time = dev.orbit.cosmetic.client.OrbitClient.get().menuTime();
			// (A weather mod's own, as particles, replaces it.)
			if (wave < 1) {
				// (The weather and the particles wait for the blocks.)
				return;
			}
			if (mesh.columns(LobbyMesh.RAIN) > 0 && !LobbyStage.modWeather()) {
				collector.submitCustomGeometry(poseStack, weather(RAIN), (pose, out) -> mesh.writeWeather(LobbyMesh.RAIN, time, pose, out));
			}
			if (mesh.columns(LobbyMesh.SNOW) > 0 && !LobbyStage.modWeather()) {
				collector.submitCustomGeometry(poseStack, weather(SNOW), (pose, out) -> mesh.writeWeather(LobbyMesh.SNOW, time, pose, out));
			}
		}
		if (wave < 1) {
			return;
		}
		LobbyBatch.Struck bolt = batch.bolt();
		if (bolt != null) {
			poseStack.pushPose();
			poseStack.translate(bolt.x(), bolt.y(), bolt.z());
			minecraft.getEntityRenderDispatcher().submit(bolt.state(), camera, 0, 0, 0, poseStack, collector);
			poseStack.popPose();
		}
		if (batch.particles() != null) {
			//? if >=26.2 {
			batch.particles().submit(collector, camera);
			//?} else
			/*batch.particles().submit((net.minecraft.client.renderer.SubmitNodeStorage) collector, camera);*/
		}
		Quaternionf back = batch.rotation().conjugate(new Quaternionf());
		Vector3f right = back.transform(new Vector3f(1, 0, 0));
		Vector3f up = back.transform(new Vector3f(0, -1, 0));
		for (ParticleSystem system : batch.emitted()) {
			system.update();
			ParticleRenderer.submit(system, batch.originX(), batch.originY(), batch.originZ(), new Matrix4f(), right, up, new Vector3f(0, 1, 0), poseStack, OrbitCanvas.of(collector));
		}
	}

	/**
	 * Rain or snow: see-through without hiding what is drawn after it (an entity's see-through type would hide the
	 * water and the players' see-through layers behind every flake). The game's own weather type draws nothing in a
	 * picture before 26.3.
	 */
	private static RenderType weather(net.minecraft.resources.Identifier texture) {
		return RenderTypes.entityTranslucentEmissive(texture);
	}

	private static void layer(LobbyMesh mesh, int layer, RenderType type, PoseStack poseStack, SubmitNodeCollector collector, float wave) {
		if (mesh.faces(layer) > 0) {
			collector.submitCustomGeometry(poseStack, type, (pose, out) -> mesh.write(layer, pose, out, wave));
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
