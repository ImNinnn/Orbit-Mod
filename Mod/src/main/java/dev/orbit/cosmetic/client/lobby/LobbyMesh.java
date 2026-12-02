package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The captured world as the faces the camera sees, with its light in their colours: made once (off the game thread),
 * then drawn every frame. The edges are see-through, so what is behind the scene shows there.
 */
final class LobbyMesh {
	static final int SOLID = 0;
	static final int CUTOUT = 1;
	static final int TRANSLUCENT = 2;
	private static final int FULL_BRIGHT = 0xF000F0;
	/** From where to where (blocks from the middle) it fades away. */
	private static final float FADE_FROM = 24;
	private static final float FADE_TO = 31;

	/** A face: 4 times x, y, z (from the feet), u and v; and 4 colours. */
	private record Face(float[] at, int[] colors, float depth) {
	}

	/** By layer: floats as in {@link Face}, then the colours. */
	private final float[][] vertices = new float[3][];
	private final int[][] colors = new int[3][];

	/** The textures here that move (water, lava, portals...). */
	private final java.util.Set<net.minecraft.client.renderer.texture.TextureAtlasSprite> animated = new java.util.HashSet<>();

	private LobbyMesh() {
	}

	/**
	 * Sodium moves only the textures it saw drawn in the world: it is told of the scene's, or its water and lava would
	 * stand still.
	 */
	void keepAnimated() {
		if (SODIUM == null || animated.isEmpty()) {
			return;
		}
		try {
			for (var sprite : animated) {
				SODIUM_MARK.invoke(SODIUM, sprite);
			}
		} catch (Throwable e) {
			SODIUM = null;
		}
	}

	private static @org.jspecify.annotations.Nullable Object SODIUM;
	private static java.lang.invoke.@org.jspecify.annotations.Nullable MethodHandle SODIUM_MARK;

	static {
		try {
			Class<?> util = Class.forName("net.caffeinemc.mods.sodium.api.texture.SpriteUtil");
			SODIUM = util.getField("INSTANCE").get(null);
			SODIUM_MARK = java.lang.invoke.MethodHandles.publicLookup().findVirtual(util, "markSpriteActive",
				java.lang.invoke.MethodType.methodType(void.class, net.minecraft.client.renderer.texture.TextureAtlasSprite.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			SODIUM = null;
		}
	}

	int faces(int layer) {
		return colors[layer].length / 4;
	}

	static LobbyMesh build(LobbyWorld world, Vector3fc toCamera) {
		Builder builder = new Builder(world, toCamera);
		Minecraft minecraft = Minecraft.getInstance();
		var models = minecraft.getModelManager().getBlockStateModelSet();
		ModelBlockRenderer blocks = new ModelBlockRenderer(true, true, minecraft.getBlockColors());
		FluidRenderer fluids = new FluidRenderer(minecraft.getModelManager().getFluidStateModelSet());
		BlockModelLighter.enableCaching();
		try {
			for (BlockPos pos : BlockPos.betweenClosed(world.x0, world.y0, world.z0, world.x0 + LobbyWorld.SIZE - 1, world.y0 + LobbyWorld.HEIGHT - 1, world.z0 + LobbyWorld.SIZE - 1)) {
				BlockState state = world.getBlockState(pos);
				if (state.isAir() || builder.fade(pos.getX() + 0.5 - world.feetX, pos.getZ() + 0.5 - world.feetZ) <= 0) {
					continue;
				}
				// From the feet: far from the world's middle, floats are too coarse for its coordinates.
				builder.offset(0, 0, 0);
				float x = (float) (pos.getX() - world.feetX);
				float y = (float) (pos.getY() - world.feetY);
				float z = (float) (pos.getZ() - world.feetZ);
				try {
					FluidState fluid = state.getFluidState();
					if (!fluid.isEmpty()) {
						var model = fluids.fluidModels.get(fluid);
						for (var material : new net.minecraft.client.resources.model.sprite.Material.Baked[] {model.stillMaterial(), model.flowingMaterial(), model.overlayMaterial()}) {
							if (material != null && material.sprite().contents().isAnimated()) {
								builder.animated.add(material.sprite());
							}
						}
						// The fluid renderer writes the place within the chunk section.
						builder.offset(x - (pos.getX() & 15), y - (pos.getY() & 15), z - (pos.getZ() & 15));
						fluids.tesselate(world, pos, builder::layer, state, fluid);
						builder.offset(0, 0, 0);
					}
					if (state.getRenderShape() == RenderShape.MODEL) {
						blocks.tesselateBlock((qx, qy, qz, quad, instance) -> {
							for (int i = 0; i < 4; i++) {
								Vector3fc p = quad.position(i);
								long uv = quad.packedUV(i);
								if (i == 0 && quad.materialInfo().sprite().contents().isAnimated()) {
									builder.animated.add(quad.materialInfo().sprite());
								}
								builder.vertex(qx + p.x(), qy + p.y(), qz + p.z(), instance.getColor(i), UVPair.unpackU(uv), UVPair.unpackV(uv),
									instance.getLightCoordsWithEmission(i, quad.materialInfo().lightEmission()), quad.materialInfo().layer());
							}
						}, x, y, z, world, pos, state, models.get(state), state.getSeed(pos));
					}
				} catch (RuntimeException e) {
					// A mod's block that cannot be drawn outside a world.
					builder.drop();
				}
			}
		} finally {
			BlockModelLighter.clearCache();
		}
		return builder.finish();
	}

	private static final class Builder {
		private final LobbyWorld world;
		private final Vector3fc toCamera;
		final java.util.Set<net.minecraft.client.renderer.texture.TextureAtlasSprite> animated = new java.util.HashSet<>();
		private final List<List<Face>> faces = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
		private final float[] at = new float[20];
		private final int[] colors = new int[4];
		private int filled;
		private float ox;
		private float oy;
		private float oz;

		Builder(LobbyWorld world, Vector3fc toCamera) {
			this.world = world;
			this.toCamera = toCamera;
		}

		void offset(float x, float y, float z) {
			ox = x;
			oy = y;
			oz = z;
		}

		void drop() {
			filled = 0;
			offset(0, 0, 0);
		}

		float fade(double x, double z) {
			return (float) Math.min(1, (FADE_TO - Math.sqrt(x * x + z * z)) / (FADE_TO - FADE_FROM));
		}

		/** Where a fluid writes its faces. */
		VertexConsumer layer(ChunkSectionLayer layer) {
			return new VertexConsumer() {
				private float x;
				private float y;
				private float z;
				private int color;
				private float u;
				private float v;

				@Override
				public VertexConsumer addVertex(float px, float py, float pz) {
					x = px;
					y = py;
					z = pz;
					return this;
				}

				@Override
				public VertexConsumer setColor(int r, int g, int b, int a) {
					color = a << 24 | r << 16 | g << 8 | b;
					return this;
				}

				@Override
				public VertexConsumer setColor(int argb) {
					color = argb;
					return this;
				}

				@Override
				public VertexConsumer setUv(float tu, float tv) {
					u = tu;
					v = tv;
					return this;
				}

				@Override
				public VertexConsumer setUv1(int a, int b) {
					return this;
				}

				@Override
				public VertexConsumer setUv2(int block, int sky) {
					// The last thing written of a vertex here.
					vertex(x, y, z, color, u, v, sky << 16 | block, layer);
					return this;
				}

				//? if >=26.3 {
				@Override
				public VertexConsumer setUv3(float tu, float tv) {
					return this;
				}
				//?}

				@Override
				public VertexConsumer setNormal(float nx, float ny, float nz) {
					return this;
				}

				@Override
				public VertexConsumer setLineWidth(float width) {
					return this;
				}
			};
		}

		void vertex(float x, float y, float z, int color, float u, float v, int light, ChunkSectionLayer layer) {
			int i = filled * 5;
			at[i] = x + ox;
			at[i + 1] = y + oy;
			at[i + 2] = z + oz;
			at[i + 3] = u;
			at[i + 4] = v;
			colors[filled] = lit(color, light, at[i], at[i + 2]);
			if (++filled == 4) {
				filled = 0;
				face(layer);
			}
		}

		/** A colour in the world's light, fading towards the edges. */
		private int lit(int color, int light, float x, float z) {
			float sky = curve(light >> 20 & 15) * (1 - world.skyDarken / 11F * 0.78F);
			float block = curve(light >> 4 & 15);
			float night = world.skyDarken / 11F;
			// Torches glow warm, the night is blue.
			float least = world.least();
			float red = least + (1 - least) * Math.min(1, Math.max(sky * (1 - night * 0.35F), block));
			float green = least * 0.97F + (1 - least) * Math.min(1, Math.max(sky * (1 - night * 0.2F), block * 0.9F));
			float blue = least + (1 - least) * Math.min(1, Math.max(sky, block * 0.74F));
			int alpha = Math.round((color >>> 24) * Math.max(0, fade(x, z)));
			return alpha << 24 | Math.round((color >> 16 & 255) * red) << 16 | Math.round((color >> 8 & 255) * green) << 8 | Math.round((color & 255) * blue);
		}

		private static float curve(int level) {
			float l = level / 15F;
			return l / (4 - 3 * l) * 0.75F + l * 0.25F;
		}

		private void face(ChunkSectionLayer layer) {
			Vector3f a = new Vector3f(at[5] - at[0], at[6] - at[1], at[7] - at[2]);
			Vector3f b = new Vector3f(at[10] - at[0], at[11] - at[1], at[12] - at[2]);
			Vector3f normal = a.cross(b);
			if (normal.lengthSquared() > 0 && normal.normalize().dot(toCamera) < -0.06F) {
				return; // seen from behind
			}
			boolean fading = false;
			boolean gone = true;
			for (int color : colors) {
				fading |= color >>> 24 < 250;
				gone &= color >>> 24 < 4;
			}
			if (gone) {
				return;
			}
			float depth = 0;
			for (int i = 0; i < 20; i += 5) {
				depth += at[i] * toCamera.x() + at[i + 1] * toCamera.y() + at[i + 2] * toCamera.z();
			}
			int target = layer.translucent() || fading ? TRANSLUCENT : layer == ChunkSectionLayer.SOLID ? SOLID : CUTOUT;
			faces.get(target).add(new Face(at.clone(), colors.clone(), depth));
		}

		LobbyMesh finish() {
			LobbyMesh mesh = new LobbyMesh();
			mesh.animated.addAll(animated);
			// See-through faces from the farthest on: the camera never moves enough to change that.
			faces.get(TRANSLUCENT).sort(Comparator.comparingDouble(Face::depth));
			for (int layer = 0; layer < 3; layer++) {
				List<Face> list = faces.get(layer);
				float[] vertices = new float[list.size() * 20];
				int[] colors = new int[list.size() * 4];
				for (int i = 0; i < list.size(); i++) {
					System.arraycopy(list.get(i).at(), 0, vertices, i * 20, 20);
					System.arraycopy(list.get(i).colors(), 0, colors, i * 4, 4);
				}
				mesh.vertices[layer] = vertices;
				mesh.colors[layer] = colors;
			}
			return mesh;
		}
	}

	/** Writes a layer's faces. */
	void write(int layer, PoseStack.Pose pose, VertexConsumer out) {
		float[] v = vertices[layer];
		int[] c = colors[layer];
		var matrix = pose.pose();
		Vector3f p = new Vector3f();
		for (int i = 0, at = 0; i < c.length; i++, at += 5) {
			matrix.transformPosition(v[at], v[at + 1], v[at + 2], p);
			out.addVertex(p.x, p.y, p.z, c[i], v[at + 3], v[at + 4], OverlayTexture.NO_OVERLAY, FULL_BRIGHT, 0, 1, 0);
		}
	}

	@Override
	public String toString() {
		return Arrays.toString(new int[] {faces(0), faces(1), faces(2)});
	}
}
//?}
