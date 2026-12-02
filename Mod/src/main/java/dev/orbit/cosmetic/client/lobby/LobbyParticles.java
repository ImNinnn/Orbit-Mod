package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 <26.3 {
/*
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/^* Particles as shapes of the scene, by the picture they are on. ^/
final class LobbyParticles extends QuadParticleRenderState {
	private record Quad(float x, float y, float z, Quaternionf turn, float size, float u0, float u1, float v0, float v1, int color) {
	}

	private final Map<Identifier, List<Quad>> quads = new LinkedHashMap<>();

	@Override
	public void add(SingleQuadParticle.Layer layer, float x, float y, float z, float qx, float qy, float qz, float qw, float size, float u0, float u1, float v0, float v1, int color, int light) {
		quads.computeIfAbsent(layer.textureAtlasLocation(), atlas -> new ArrayList<>()).add(new Quad(x, y, z, new Quaternionf(qx, qy, qz, qw), size, u0, u1, v0, v1, color));
	}

	@Override
	public void clear() {
		quads.clear();
	}

	@Override
	public void submit(SubmitNodeCollector collector, CameraRenderState camera) {
		quads.forEach((atlas, list) -> collector.submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucent(atlas), (pose, out) -> {
			for (Quad quad : list) {
				corner(out, quad, 1, -1, quad.u1(), quad.v1());
				corner(out, quad, 1, 1, quad.u1(), quad.v0());
				corner(out, quad, -1, 1, quad.u0(), quad.v0());
				corner(out, quad, -1, -1, quad.u0(), quad.v1());
			}
		}));
	}

	private static void corner(VertexConsumer out, Quad quad, float dx, float dy, float u, float v) {
		Vector3f at = new Vector3f(dx, dy, 0).rotate(quad.turn()).mul(quad.size()).add(quad.x(), quad.y(), quad.z());
		out.addVertex(at.x, at.y, at.z, quad.color(), u, v, OverlayTexture.NO_OVERLAY, 0xF000F0, 0, 1, 0);
	}
}
*///?}
