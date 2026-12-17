package dev.orbit.cosmetic.client.render;

import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.common.model.FiguraPivot;
import dev.orbit.cosmetic.client.gfx.OrbitCanvas;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.model.CosmeticModel;
import dev.orbit.cosmetic.common.model.Quad;
import dev.orbit.cosmetic.common.model.TextureStyles;
import dev.orbit.cosmetic.common.protocol.AssetId;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A cosmetic ready to draw: textures uploaded to the GPU and geometry flattened into arrays.
 * Created and released on the render thread only.
 */
public final class BakedCosmetic {
	/** Floats per vertex in {@link #meshes}: x, y, z (blocks), u, v, nx, ny, nz. */
	static final int STRIDE = 8;
	private static final int FULL_BRIGHT = 0xF000F0;

	private final AssetId id;
	private final CosmeticModel model;
	private final Identifier[] textureIds;
	/** Whether each texture has half-transparent pixels (drawn blended). */
	private final boolean[] translucent;
	private final TextureStyles styles;
	/** The average colour of each style's sample texture (opaque ARGB), for the style buttons. */
	private final int[] styleColors;
	/** [bone][texture] -> packed vertices, or null when the bone has no faces with that texture. */
	final float[][][] meshes;
	/** The element of each quad in {@link #meshes} (per group and texture), or -1. */
	final int[][][] quadElements;
	/** Bones per anchor, parents before children. */
	final Map<Anchor, int[]> bonesByAnchor = new EnumMap<>(Anchor.class);
	private Vector3f @Nullable [] reach;
	private Vector3f[] @Nullable [] hulls;
	/** Anchors that have at least one face to draw (directly or through descendants). */
	final List<Anchor> drawnAnchors = new ArrayList<>();
	/** The Figura pivot each group is (see FiguraPivot), or null, by group index. */
	final FiguraPivot[] pivots;
	/** Whether any group is a Figura pivot. */
	final boolean hasPivots;
	/** The groups that swing like Minecraft's cape (named Cape, see FiguraPivot). */
	private final int[] capeBones;
	/** Where it hides a part: how far each anchor group is from the vanilla joint (see BodyParts#shift). */
	private final float[][] anchorShifts;
	/** Textures drawn with the wearer's skin instead (see TextureData#isSkinSlot), by texture index. */
	private boolean[] skinSlots = new boolean[0];
	/** Which pixels of each texture are drawn, by texture index: menus outline and click only those. */
	private AlphaMask[] masks = new AlphaMask[0];
	/** The player's parts it can hide (see BodyParts#valid); computed when first needed. */
	private int hideableParts = -1;
	private boolean released;

	/** At most this many points of a group's own geometry are checked against blocks. */
	private static final int MAX_HULL = 16;

	/**
	 * The corners of a group's own geometry, in its own space (blocks): every corner when there are few, else the
	 * corners of the box around them and the farthest ones. Avoid blocks keeps these out of blocks; a flat wing's
	 * corners are enough to keep the whole wing out of a wall.
	 */
	public Vector3f[] hull(int bone) {
		if (hulls == null) {
			List<Bone> bones = model.bones();
			Vector3f[][] result = new Vector3f[bones.size()][];
			for (Bone b : bones) {
				List<Vector3f> corners = new ArrayList<>();
				java.util.Set<Long> seen = new java.util.HashSet<>();
				for (Quad quad : b.quads()) {
					for (int v = 0; v < 4; v++) {
						float x = quad.positions()[v * 3];
						float y = quad.positions()[v * 3 + 1];
						float z = quad.positions()[v * 3 + 2];
						long key = (Math.round(x * 8) & 0x1FFFFFL) << 42 | (Math.round(y * 8) & 0x1FFFFFL) << 21 | (Math.round(z * 8) & 0x1FFFFFL);
						if (seen.add(key)) {
							corners.add(new Vector3f(x, y, z).div(16));
						}
					}
				}
				if (corners.size() > MAX_HULL) {
					Vector3f min = new Vector3f(Float.MAX_VALUE);
					Vector3f max = new Vector3f(-Float.MAX_VALUE);
					for (Vector3f corner : corners) {
						min.min(corner);
						max.max(corner);
					}
					corners.sort((p, q) -> Float.compare(q.lengthSquared(), p.lengthSquared()));
					List<Vector3f> kept = new ArrayList<>(corners.subList(0, MAX_HULL - 8));
					for (int i = 0; i < 8; i++) {
						kept.add(new Vector3f((i & 1) == 0 ? min.x : max.x, (i & 2) == 0 ? min.y : max.y, (i & 4) == 0 ? min.z : max.z));
					}
					corners = kept;
				}
				result[b.index()] = corners.toArray(new Vector3f[0]);
			}
			hulls = result;
		}
		return bone >= 0 && bone < hulls.length ? hulls[bone] : new Vector3f[0];
	}

	private BakedCosmetic(AssetId id, CosmeticModel model, Identifier[] textureIds, boolean[] translucent, TextureStyles styles, int[] styleColors) {
		this.id = id;
		this.model = model;
		this.textureIds = textureIds;
		this.translucent = translucent;
		this.styles = styles;
		this.styleColors = styleColors;
		this.pivots = new FiguraPivot[model.bones().size()];
		List<Bone> bones = model.bones();
		this.meshes = new float[bones.size()][][];
		this.quadElements = new int[bones.size()][][];
		int textures = model.textures().size();
		Map<Anchor, List<Integer>> grouped = new EnumMap<>(Anchor.class);
		for (Bone bone : bones) {
			grouped.computeIfAbsent(bone.anchor(), a -> new ArrayList<>()).add(bone.index());
			int[] counts = new int[textures];
			for (Quad quad : bone.quads()) {
				counts[quad.texture()]++;
			}
			float[][] perTexture = new float[textures][];
			int[][] elementsPerTexture = new int[textures][];
			int[] fill = new int[textures];
			for (int t = 0; t < textures; t++) {
				if (counts[t] > 0) {
					perTexture[t] = new float[counts[t] * 4 * STRIDE];
					elementsPerTexture[t] = new int[counts[t]];
				}
			}
			for (Quad quad : bone.quads()) {
				float[] target = perTexture[quad.texture()];
				int offset = fill[quad.texture()];
				elementsPerTexture[quad.texture()][offset / (4 * STRIDE)] = quad.element();
				for (int v = 0; v < 4; v++) {
					target[offset++] = quad.positions()[v * 3] / 16f;
					target[offset++] = quad.positions()[v * 3 + 1] / 16f;
					target[offset++] = quad.positions()[v * 3 + 2] / 16f;
					target[offset++] = quad.uvs()[v * 2];
					target[offset++] = quad.uvs()[v * 2 + 1];
					target[offset++] = quad.normal()[0];
					target[offset++] = quad.normal()[1];
					target[offset++] = quad.normal()[2];
				}
				fill[quad.texture()] = offset;
			}
			meshes[bone.index()] = perTexture;
			quadElements[bone.index()] = elementsPerTexture;
		}
		for (Map.Entry<Anchor, List<Integer>> entry : grouped.entrySet()) {
			int[] indices = entry.getValue().stream().mapToInt(Integer::intValue).toArray();
			bonesByAnchor.put(entry.getKey(), indices);
			boolean drawn = false;
			for (int index : indices) {
				if (!bones.get(index).quads().isEmpty()) {
					drawn = true;
					break;
				}
			}
			if (drawn) {
				drawnAnchors.add(entry.getKey());
			}
		}
		boolean any = false;
		List<Integer> capes = new ArrayList<>();
		for (Bone bone : model.bones()) {
			pivots[bone.index()] = FiguraPivot.of(bone.name());
			any |= pivots[bone.index()] != null;
			if (pivots[bone.index()] == FiguraPivot.CAPE) {
				capes.add(bone.index());
			}
		}
		hasPivots = any;
		anchorShifts = dev.orbit.cosmetic.common.model.BodyParts.shift(model);
		capeBones = capes.stream().mapToInt(Integer::intValue).toArray();
	}

	/**
	 * Uploads the decoded images and builds the cosmetic. Takes ownership of the images.
	 * Must run on the render thread.
	 */
	static BakedCosmetic create(AssetId id, CosmeticModel model, OrbitImage[] images, boolean[] translucent, TextureStyles styles, int[] styleColors, AlphaMask[] masks) {
		Identifier[] ids = new Identifier[images.length];
		boolean[] skinSlots = skinSlots(model, images);
		for (int i = 0; i < images.length; i++) {
			ids[i] = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "cosmetic/" + id.hex() + "/" + i);
			String label = "Orbit cosmetic " + id.shortHex() + " #" + i;
			OrbitTextures.register(ids[i], label, images[i]);
		}
		BakedCosmetic baked = new BakedCosmetic(id, model, ids, translucent.clone(), styles, styleColors);
		baked.skinSlots = skinSlots;
		baked.masks = masks;
		return baked;
	}

	/** Which textures the wearer's skin replaces: those named for it (TextureData#isSkinSlot). */
	static boolean[] skinSlots(CosmeticModel model, OrbitImage[] images) {
		boolean[] slots = new boolean[images.length];
		for (int i = 0; i < images.length && i < model.textures().size(); i++) {
			slots[i] = images[i] != null && model.textures().get(i).isSkinSlot();
		}
		return slots;
	}

	/** Whether faces of this texture are drawn with the wearer's skin. */
	boolean isSkinSlot(int texture) {
		return texture >= 0 && texture < skinSlots.length && skinSlots[texture];
	}

	/** The player's own parts this model can hide: it draws something where they are (bits of {@link Anchor#ordinal()}). */
	public int hideableParts() {
		if (hideableParts < 0) {
			hideableParts = dev.orbit.cosmetic.common.model.BodyParts.valid(model);
		}
		return hideableParts;
	}

	private final Map<List<java.util.BitSet>, Integer> hideableWith = new java.util.HashMap<>();

	/**
	 * The same for one wearer now: what is not drawn on them (parts for the other kind of arms, armor they do not wear)
	 * cannot stand in for a part of the player.
	 */
	public int hideableParts(java.util.@Nullable BitSet gone, dev.orbit.cosmetic.common.armor.@Nullable ArmorDress dress) {
		if (gone == null && dress == null) {
			return hideableParts();
		}
		java.util.BitSet unworn = new java.util.BitSet();
		if (dress != null) {
			for (int i = 0; i < dress.hidden.length; i++) {
				unworn.set(i, dress.hidden[i]);
			}
		}
		return hideableWith.computeIfAbsent(List.of(gone == null ? new java.util.BitSet() : gone, unworn), key -> dev.orbit.cosmetic.common.model.BodyParts.valid(model,
			(bone, element) -> !dev.orbit.cosmetic.common.model.ArmsPart.hides(gone, model.bones().size(), bone, element)
				&& (dress == null || !dress.hidden[dress.unit(bone, element)])));
	}

	public AssetId id() {
		return id;
	}

	public CosmeticModel model() {
		return model;
	}

	/**
	 * Where it hides that part, how far this anchor group's origin is from the vanilla joint (model pixels), or null: the
	 * replaced part of the player is moved there (see PlayerFrame#partShifts).
	 */
	public float @org.jspecify.annotations.Nullable [] anchorShift(Anchor anchor) {
		return anchorShifts[anchor.ordinal()];
	}

	/** The groups that swing like Minecraft's cape (named Cape, see FiguraPivot); empty without any. */
	public int[] capeBones() {
		return capeBones;
	}

	/** How faces of a texture show it, drawn in a style (alternate texture). */
	OrbitCanvas.Look look(int texture, int style) {
		return translucent[styles.texture(style, texture)] ? OrbitCanvas.Look.TRANSLUCENT : OrbitCanvas.Look.CUTOUT;
	}

	/** The texture drawn for a texture of the model in a style (alternate texture), or null for none. */
	public Identifier texture(int texture, int style) {
		return texture < 0 || texture >= textureIds.length ? null : textureIds[styles.texture(style, texture)];
	}

	/** How lit a texture of the model is drawn in a style: fully when the texture shown is emissive, else as the wearer is. */
	int light(int texture, int style, int light) {
		return texture >= 0 && texture < textureIds.length && emissive(styles.texture(style, texture)) ? FULL_BRIGHT : light;
	}

	/** Whether one of its uploaded textures is emissive (its particles glow too). */
	public boolean emissive(Identifier image) {
		for (int i = 0; i < textureIds.length; i++) {
			if (textureIds[i].equals(image)) {
				return emissive(i);
			}
		}
		return false;
	}

	private boolean emissive(int texture) {
		return texture < model.textures().size() && model.textures().get(texture).emissive();
	}

	/** Which pixels are drawn of the texture a style shows for a texture of the model; null when unknown. */
	@Nullable AlphaMask mask(int texture, int style) {
		int shown = texture < 0 || texture >= textureIds.length ? -1 : styles.texture(style, texture);
		return shown < 0 || shown >= masks.length ? null : masks[shown];
	}

	/** How many alternate textures the cosmetic has (1 when it has none). */
	public int styleCount() {
		return styles.count();
	}

	/** The colour shown for a style: the average colour of its texture. */
	public int styleColor(int style) {
		return styleColors[Clamp.clamp(style, 0, styleColors.length - 1)];
	}

	int textureCount() {
		return textureIds.length;
	}

	/**
	 * How far a group's own geometry reaches from its pivot: its farthest corner, in its own space (blocks), or the
	 * farthest of its groups' pivots when it draws nothing itself; null when it has neither. Bending away from blocks
	 * checks points out to there.
	 */
	public @Nullable Vector3f reach(int bone) {
		if (reach == null) {
			List<Bone> bones = model.bones();
			Vector3f[] result = new Vector3f[bones.size()];
			for (Bone b : bones) {
				Vector3f best = null;
				for (Quad quad : b.quads()) {
					for (int v = 0; v < 4; v++) {
						Vector3f corner = new Vector3f(quad.positions()[v * 3], quad.positions()[v * 3 + 1], quad.positions()[v * 3 + 2]).div(16);
						if (best == null || corner.lengthSquared() > best.lengthSquared()) {
							best = corner;
						}
					}
				}
				if (best == null) {
					for (Bone child : bones) {
						if (child.parent() == b.index()) {
							Vector3f at = new Vector3f(child.pivotX(), child.pivotY(), child.pivotZ()).div(16);
							if (best == null || at.lengthSquared() > best.lengthSquared()) {
								best = at;
							}
						}
					}
				}
				result[b.index()] = best;
			}
			reach = result;
		}
		return bone >= 0 && bone < reach.length ? reach[bone] : null;
	}

	public boolean isReleased() {
		return released;
	}

	/** Frees the GPU textures. Must run on the render thread. */
	void release() {
		if (released) {
			return;
		}
		released = true;
		for (Identifier textureId : textureIds) {
			OrbitTextures.release(textureId);
		}
	}
}
