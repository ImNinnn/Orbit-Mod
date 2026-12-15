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

	/** A face: 4 times x, y, z (from the feet), u and v; 4 colours; and the middle of its block (from the feet). */
	private record Face(float[] at, int[] colors, float depth, float[] block) {
	}

	/** By layer: floats as in {@link Face}, then the colours, then the middles of the faces' blocks. */
	private final float[][] vertices = new float[3][];
	private final int[][] colors = new int[3][];
	private final float[][] blocks = new float[3][];

	/**
	 * When the menus switch, the blocks come (or go) in a wave from the players out: how many blocks wide its front is,
	 * where each block grows from nothing (a little over its size, then back).
	 */
	private static final float WAVE_FRONT = 7;

	/**
	 * How big a block is at a point of the wave ({@code wave} 0 to 1, 1 when it is over), {@code distance} blocks from
	 * the feet: 0 not there yet, 1 in place.
	 */
	static float grown(float wave, float distance) {
		if (wave >= 1) {
			return 1;
		}
		float t = Math.max(0, Math.min(1, (wave * (FADE_TO + WAVE_FRONT) - distance) / WAVE_FRONT));
		// Eased out with a small overshoot: blocks pop into place.
		float c = 1.70158F;
		float u = t - 1;
		return 1 + (c + 1) * u * u * u + c * u * u;
	}

	/** Rain (0) and snow (1) columns: floats as {@link Builder#weather} writes them, and their colour at the bottom. */
	static final int RAIN = 0;
	static final int SNOW = 1;
	private static final int COLUMN = 10;
	/**
	 * How far from the feet it rains, how high the columns are and how see-through: seen from above, many columns lie
	 * behind each other, where in the game one sees through only a few.
	 */
	private static final int WEATHER_RADIUS = 20;
	private static final float WEATHER_HEIGHT = 10;
	private static final float WEATHER_ALPHA = 0.85F;
	/**
	 * How much of the texture's width a column shows and of its height a block: a quarter of the game's (an eighth for
	 * snow), so drops and flakes show twice as big as they would at the game's (the scene is small, seen from afar). Each
	 * column holds {@link #SHEETS} of them, moved apart on the texture, so the bigger drops are not fewer.
	 */
	private static final float WEATHER_WIDTH = 0.25F;
	private static final float RAIN_HEIGHT = 0.125F;
	private static final float SNOW_HEIGHT = 0.0625F;
	private static final int SHEETS = 2;
	private final float[][] columns = new float[2][];
	private final int[][] columnColors = new int[2][];
	/** Half a column's width, across the screen. */
	private float halfX;
	private float halfZ;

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

	/** Blocks that could not be drawn, told of once. */
	private static final java.util.Set<net.minecraft.world.level.block.Block> FAILED = java.util.concurrent.ConcurrentHashMap.newKeySet();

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
				builder.block(x + 0.5F, y + 0.5F, z + 0.5F);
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
						//? if >=26.4 {
						/*// Since 26.4 the fluid renderer hands over quads, with their tint, shade and light.
						fluids.tesselate(world, pos, (layer, fx, fy, fz, quad, tint, brightness, light) -> {
							for (int i = 0; i < 4; i++) {
								Vector3fc p = quad.position(i);
								long uv = quad.packedUV(i);
								builder.vertex(fx + p.x(), fy + p.y(), fz + p.z(), shade(tint, brightness), UVPair.unpackU(uv), UVPair.unpackV(uv), light, layer);
							}
						}, state, fluid);
						*///?} else {
						fluids.tesselate(world, pos, builder::layer, state, fluid);
						//?}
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
								//? if >=26.4 {
								/*// (Since 26.4 a quad has one colour, and each corner its own shade.)
								builder.vertex(qx + p.x(), qy + p.y(), qz + p.z(), shade(instance.getColor(), instance.getBrightness(i)), UVPair.unpackU(uv), UVPair.unpackV(uv),
								*///?} else {
								builder.vertex(qx + p.x(), qy + p.y(), qz + p.z(), instance.getColor(i), UVPair.unpackU(uv), UVPair.unpackV(uv),
								//?}
									instance.getLightCoordsWithEmission(i, quad.materialInfo().lightEmission()), quad.materialInfo().layer());
							}
						}, x, y, z, world, pos, state, models.get(state), state.getSeed(pos));
					}
				} catch (RuntimeException e) {
					// A mod's block that cannot be drawn outside a world.
					builder.drop();
					if (FAILED.add(state.getBlock())) {
						LobbyStage.log(state + " cannot be drawn", e);
					}
				}
			}
		} finally {
			BlockModelLighter.clearCache();
		}
		LobbyMesh mesh = builder.finish();
		builder.weather(mesh);
		return mesh;
	}

	private static final class Builder {
		private final LobbyWorld world;
		private final Vector3fc toCamera;
		final java.util.Set<net.minecraft.client.renderer.texture.TextureAtlasSprite> animated = new java.util.HashSet<>();
		private final List<List<Face>> faces = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
		private final float[] at = new float[20];
		private final int[] colors = new int[4];
		/** The middle of the block being written, and the planes its faces lie in so far (normal x, y, z, distance). */
		private final float[] block = new float[3];
		private final List<float[]> planes = new ArrayList<>();
		private int filled;
		private float ox;
		private float oy;
		private float oz;

		/** The light's colour for each block and sky light level (16 * block + sky; red, green, blue), or null. */
		private final float @org.jspecify.annotations.Nullable [] lightmap;

		Builder(LobbyWorld world, Vector3fc toCamera) {
			this.world = world;
			this.toCamera = toCamera;
			lightmap = world.skyFactor < 0 ? null : lightmap(world, Minecraft.getInstance().options.gamma().get().floatValue());
		}

		/**
		 * The game's lightmap (its lightmap shader, without the flicker of block light or effects such as night vision),
		 * from the light the world had: the lobby is as light as the world was, in rain and at night too, at the
		 * Brightness option.
		 */
		private static float[] lightmap(LobbyWorld world, float brightness) {
			float[] sky = rgb(world.skyLight);
			float[] ambient = rgb(world.ambientLight);
			float[] tint = rgb(world.blockLightTint);
			float[] map = new float[16 * 16 * 3];
			for (int block = 0; block < 16; block++) {
				float blockLevel = block / 15F;
				float blockBrightness = brightness(blockLevel) * 1.4F;
				// Weak block light takes the tint (orange), strong light and none are white.
				float white = 0.9F * (2 * blockLevel - 1) * (2 * blockLevel - 1);
				for (int skyLevel = 0; skyLevel < 16; skyLevel++) {
					float skyBrightness = brightness(skyLevel / 15F) * world.skyFactor;
					float[] color = new float[3];
					for (int c = 0; c < 3; c++) {
						float blockColor = tint[c] + (1 - tint[c]) * white;
						color[c] = Math.max(0, Math.min(1, ambient[c] + sky[c] * skyBrightness + blockColor * blockBrightness));
					}
					// The Brightness option lifts the dark colours.
					float most = Math.max(color[0], Math.max(color[1], color[2]));
					float inverted = 1 - most;
					float lifted = most > 0 ? (1 - inverted * inverted * inverted * inverted) / most : 0;
					for (int c = 0; c < 3; c++) {
						map[(block * 16 + skyLevel) * 3 + c] = color[c] + (color[c] * lifted - color[c]) * brightness;
					}
				}
			}
			return map;
		}

		private static float brightness(float level) {
			return level / (4 - 3 * level);
		}

		private static float[] rgb(int color) {
			return new float[] {(color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F};
		}

		void offset(float x, float y, float z) {
			ox = x;
			oy = y;
			oz = z;
		}

		void block(float x, float y, float z) {
			block[0] = x;
			block[1] = y;
			block[2] = z;
			planes.clear();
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
			int alpha = Math.round((color >>> 24) * Math.max(0, fade(x, z)));
			if (lightmap != null) {
				int at = ((light >> 4 & 15) * 16 + (light >> 20 & 15)) * 3;
				return alpha << 24 | Math.round((color >> 16 & 255) * lightmap[at]) << 16 | Math.round((color >> 8 & 255) * lightmap[at + 1]) << 8
					| Math.round((color & 255) * lightmap[at + 2]);
			}
			// A lobby saved before its light was kept: near enough.
			float sky = curve(light >> 20 & 15) * (1 - world.skyDarken / 11F * 0.78F);
			float block = curve(light >> 4 & 15);
			float night = world.skyDarken / 11F;
			// Torches glow warm, the night is blue.
			float least = world.least();
			float red = least + (1 - least) * Math.min(1, Math.max(sky * (1 - night * 0.35F), block));
			float green = least * 0.97F + (1 - least) * Math.min(1, Math.max(sky * (1 - night * 0.2F), block * 0.9F));
			float blue = least + (1 - least) * Math.min(1, Math.max(sky, block * 0.74F));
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
			if (normal.lengthSquared() > 0 && normal.normalize().dot(toCamera) < -0.45F) {
				return; // seen from behind (anywhere in the picture: the camera sees a little around)
			}
			if (normal.lengthSquared() > 0) {
				// Faces of one block in the same plane (Sodium's chorus flower is three boxes through each other) would
				// take turns being seen as the camera moves a little: each later one is put a hair in front.
				float distance = normal.x * at[0] + normal.y * at[1] + normal.z * at[2];
				int same = 0;
				for (float[] plane : planes) {
					if (Math.abs(plane[0] - normal.x) < 1e-3F && Math.abs(plane[1] - normal.y) < 1e-3F && Math.abs(plane[2] - normal.z) < 1e-3F
						&& Math.abs(plane[3] - distance) < 1e-3F) {
						same++;
					}
				}
				planes.add(new float[] {normal.x, normal.y, normal.z, distance});
				for (int i = 0; same > 0 && i < 20; i += 5) {
					at[i] += toCamera.x() * 0.002F * same;
					at[i + 1] += toCamera.y() * 0.002F * same;
					at[i + 2] += toCamera.z() * 0.002F * same;
				}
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
			if (target == CUTOUT) {
				// A little towards the camera: a grass block's green sides lie on its dirt, and would lose to it.
				for (int i = 0; i < 20; i += 5) {
					at[i] += toCamera.x() * 0.004F;
					at[i + 1] += toCamera.y() * 0.004F;
					at[i + 2] += toCamera.z() * 0.004F;
				}
			}
			faces.get(target).add(new Face(at.clone(), colors.clone(), depth, block.clone()));
		}

		/** The columns rain and snow fall in, as the captured world had them, around the feet. */
		void weather(LobbyMesh mesh) {
			float horizontal = (float) Math.hypot(toCamera.x(), toCamera.z());
			mesh.halfX = horizontal > 1e-4F ? -toCamera.z() / horizontal / 2 : 0.5F;
			mesh.halfZ = horizontal > 1e-4F ? toCamera.x() / horizontal / 2 : 0;
			List<List<float[]>> found = List.of(new ArrayList<>(), new ArrayList<>());
			List<List<Integer>> tints = List.of(new ArrayList<>(), new ArrayList<>());
			if (world.rain > 0) {
				int fx = (int) Math.floor(world.feetX);
				int fz = (int) Math.floor(world.feetZ);
				java.util.Random random = new java.util.Random();
				BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
				for (int z = fz - WEATHER_RADIUS; z <= fz + WEATHER_RADIUS; z++) {
					for (int x = fx - WEATHER_RADIUS; x <= fx + WEATHER_RADIUS; x++) {
						int kind = world.falls(x, z) - 1;
						float rx = (float) (x + 0.5 - world.feetX);
						float rz = (float) (z + 0.5 - world.feetZ);
						float distance = rx * rx + rz * rz;
						int landing = kind < 0 || distance > WEATHER_RADIUS * WEATHER_RADIUS ? Integer.MIN_VALUE : world.landing(x, z);
						if (landing == Integer.MIN_VALUE) {
							continue;
						}
						float bottom = landing + 1;
						float top = bottom + WEATHER_HEIGHT;
						random.setSeed(x * x * 3121L + x * 45238971L ^ z * z * 418711L + z * 13761L);
						pos.set(x, landing + 1, z);
						int sky = world.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos);
						int block = world.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos);
						if (kind == SNOW) {
							// As the game does: snow is a little lighter than where it falls.
							sky = (sky * 3 + 15) / 4;
							block = (block * 3 + 15) / 4;
						}
						float alpha = WEATHER_ALPHA * ((kind == RAIN ? 1 : 0.8F) + (0.5F - (kind == RAIN ? 1 : 0.8F)) * distance / (WEATHER_RADIUS * WEATHER_RADIUS));
						int color = lit(Math.round(255 * alpha * world.rain) << 24 | 0xFFFFFF, sky << 20 | block << 4, rx, rz);
						// x, z, the bottom and top (from the feet), the bottom and top in the world (for the texture), then
						// what the column's texture moves by.
						float[] column = new float[COLUMN];
						column[0] = rx;
						column[1] = rz;
						column[2] = (float) (bottom - world.feetY);
						column[3] = (float) (top - world.feetY);
						column[4] = bottom;
						column[5] = top;
						if (kind == RAIN) {
							column[6] = 3 + random.nextFloat();
							column[7] = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 & 0xFF;
							// Unlike the game, each column's streaks are moved sideways, or the columns behind each other line up.
							column[8] = random.nextFloat();
						} else {
							column[6] = random.nextFloat();
							column[7] = (float) random.nextGaussian();
							column[8] = random.nextFloat();
							column[9] = (float) random.nextGaussian();
						}
						found.get(kind).add(column);
						tints.get(kind).add(color);
					}
				}
			}
			for (int kind = 0; kind < 2; kind++) {
				float[] all = new float[found.get(kind).size() * COLUMN];
				int[] colors = new int[all.length / COLUMN];
				for (int i = 0; i < colors.length; i++) {
					System.arraycopy(found.get(kind).get(i), 0, all, i * COLUMN, COLUMN);
					colors[i] = tints.get(kind).get(i);
				}
				mesh.columns[kind] = all;
				mesh.columnColors[kind] = colors;
			}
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
				float[] blocks = new float[list.size() * 3];
				for (int i = 0; i < list.size(); i++) {
					System.arraycopy(list.get(i).at(), 0, vertices, i * 20, 20);
					System.arraycopy(list.get(i).colors(), 0, colors, i * 4, 4);
					System.arraycopy(list.get(i).block(), 0, blocks, i * 3, 3);
				}
				mesh.vertices[layer] = vertices;
				mesh.colors[layer] = colors;
				mesh.blocks[layer] = blocks;
			}
			return mesh;
		}
	}

	/** Writes a layer's faces, each block as big as the wave ({@code wave} 0 to 1, see {@link #grown}) has made it. */
	void write(int layer, PoseStack.Pose pose, VertexConsumer out, float wave) {
		float[] v = vertices[layer];
		int[] c = colors[layer];
		float[] b = blocks[layer];
		var matrix = pose.pose();
		Vector3f p = new Vector3f();
		for (int face = 0; face < c.length / 4; face++) {
			float grown = 1;
			float bx = 0;
			float by = 0;
			float bz = 0;
			if (wave < 1) {
				bx = b[face * 3];
				by = b[face * 3 + 1];
				bz = b[face * 3 + 2];
				grown = grown(wave, (float) Math.sqrt(bx * bx + bz * bz));
				if (grown <= 0.001F) {
					continue;
				}
			}
			for (int corner = 0; corner < 4; corner++) {
				int i = face * 4 + corner;
				int at = i * 5;
				if (grown == 1) {
					matrix.transformPosition(v[at], v[at + 1], v[at + 2], p);
				} else {
					matrix.transformPosition(bx + (v[at] - bx) * grown, by + (v[at + 1] - by) * grown, bz + (v[at + 2] - bz) * grown, p);
				}
				out.addVertex(p.x, p.y, p.z, c[i], v[at + 3], v[at + 4], OverlayTexture.NO_OVERLAY, FULL_BRIGHT, 0, 1, 0);
			}
		}
	}

	int columns(int kind) {
		return columnColors[kind] == null ? 0 : columnColors[kind].length;
	}

	/**
	 * Writes the rain or snow, at a time in ticks: the same columns as the game's, which fade out towards their tops and
	 * always face the camera.
	 */
	void writeWeather(int kind, double time, PoseStack.Pose pose, VertexConsumer out) {
		float[] c = columns[kind];
		int[] tint = columnColors[kind];
		var matrix = pose.pose();
		Vector3f p = new Vector3f();
		for (int i = 0, at = 0; i < tint.length; i++, at += COLUMN) {
			float u;
			float v;
			// (The texture moves slower than the game's by as much as it is taller here: things fall as fast.)
			if (kind == RAIN) {
				u = c[at + 8];
				v = (float) (-(time + c[at + 7]) / 32 * c[at + 6] % 32 * (RAIN_HEIGHT / 0.25F));
			} else {
				// Drifts a little sideways while it falls.
				u = (float) ((c[at + 6] + time * 0.0025 * c[at + 7]) % 1);
				v = (float) ((c[at + 8] + (time * 0.001 * c[at + 9] - time % 2048 / 512) * 0.25) % 1);
			}
			float height = kind == RAIN ? RAIN_HEIGHT : SNOW_HEIGHT;
			int bottom = tint[i];
			int top = bottom & 0xFFFFFF;
			for (int sheet = 0; sheet < SHEETS; sheet++) {
				float su = u + sheet * 0.37F;
				float v0 = c[at + 4] * height + v + sheet * 0.5F;
				float v1 = c[at + 5] * height + v + sheet * 0.5F;
				vertex(matrix, p, out, c[at] - halfX, c[at + 3], c[at + 1] - halfZ, top, su, v0);
				vertex(matrix, p, out, c[at] + halfX, c[at + 3], c[at + 1] + halfZ, top, su + WEATHER_WIDTH, v0);
				vertex(matrix, p, out, c[at] + halfX, c[at + 2], c[at + 1] + halfZ, bottom, su + WEATHER_WIDTH, v1);
				vertex(matrix, p, out, c[at] - halfX, c[at + 2], c[at + 1] - halfZ, bottom, su, v1);
			}
		}
	}

	/** A colour (ARGB) darkened by a shade, 0 to 255 (255 keeps it). */
	private static int shade(int argb, int shade) {
		int s = shade & 255;
		return argb & 0xFF000000 | ((argb >> 16 & 255) * s / 255) << 16 | ((argb >> 8 & 255) * s / 255) << 8 | (argb & 255) * s / 255;
	}

	private static void vertex(org.joml.Matrix4f matrix, Vector3f p, VertexConsumer out, float x, float y, float z, int color, float u, float v) {
		matrix.transformPosition(x, y, z, p);
		out.addVertex(p.x, p.y, p.z, color, u, v, OverlayTexture.NO_OVERLAY, FULL_BRIGHT, 0, 1, 0);
	}

	@Override
	public String toString() {
		return Arrays.toString(new int[] {faces(0), faces(1), faces(2)});
	}
}
//?}
