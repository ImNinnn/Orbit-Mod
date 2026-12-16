package dev.orbit.cosmetic.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.client.anim.BlockAvoidance;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.anim.PoseBuffer;
import dev.orbit.cosmetic.common.armor.ArmorDress;
import dev.orbit.cosmetic.common.model.Anchor;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One cosmetic to draw on one player this frame. {@code pose} may be null for the rest pose; {@code style} is the
 * alternate texture; {@code particles} are its particle emitters; {@code overlay} (see {@link OverlayTexture}) and
 * {@code color} (multiplied with its textures) tint it, which menus use to highlight it.
 *
 * @param anchors the body parts whose geometry is drawn (bits of {@link Anchor#ordinal()})
 * @param hides the player's own parts it hides (bits of {@link Anchor#ordinal()}), drawing its own in their place
 * @param skin the wearer's skin, drawn on the model's player/skin textures (null: unknown, they keep their own pixels)
 * @param armor how its armor parts look on the wearer (null: it has none)
 * @param avoid its parts that bend away from blocks (null: none does)
 */
public record RenderPiece(BakedCosmetic baked, PoseBuffer pose, int style, List<ParticleSettings> particles, int overlay, int color, int anchors,
	int hides, @Nullable Identifier skin, float @Nullable [][] frames, @Nullable ArmorDress armor, @Nullable BlockAvoidance avoid,
	List<dev.orbit.cosmetic.common.anim.TextureAnimation> animations, boolean emote) {
	private static final int WHITE = 0xFFFFFFFF;
	private static final int ALL_ANCHORS = (1 << Anchor.values().length) - 1;

	public RenderPiece(BakedCosmetic baked, PoseBuffer pose, int style, List<ParticleSettings> particles) {
		this(baked, pose, style, particles, OverlayTexture.NO_OVERLAY, WHITE, ALL_ANCHORS, 0, null, null, null, null, List.of(), false);
	}

	public RenderPiece(BakedCosmetic baked, PoseBuffer pose, int style) {
		this(baked, pose, style, List.of());
	}

	/** Whether this piece draws the geometry of a body part. */
	public boolean draws(Anchor anchor) {
		return (anchors & 1 << anchor.ordinal()) != 0;
	}

	/** The player's own parts this piece hides (bits of {@link Anchor#ordinal()}). */
	public int hiddenParts() {
		return hides;
	}

	/** Hovered in a menu: slightly whitened. */
	public RenderPiece hovered() {
		return new RenderPiece(baked, pose, style, particles, OverlayTexture.pack(OverlayTexture.u(0.3F), OverlayTexture.v(false)), WHITE, anchors, hides, skin, frames, armor, avoid, animations, emote);
	}

	/** Selected in a menu: slightly reddened. */
	public RenderPiece selected() {
		return new RenderPiece(baked, pose, style, particles, OverlayTexture.NO_OVERLAY, 0xFFFFC4C4, anchors, hides, skin, frames, armor, avoid, animations, emote);
	}

	/**
	 * How far cosmetics move the player's hidden parts from their joints (see BakedCosmetic#anchorShift): three model
	 * pixels per Anchor ordinal, or null when none does.
	 */
	public static float @Nullable [] partShifts(List<RenderPiece> pieces) {
		float[] result = null;
		for (RenderPiece piece : pieces) {
			int parts = piece.hiddenParts();
			if (parts == 0) {
				continue;
			}
			for (Anchor anchor : Anchor.values()) {
				float[] shift = (parts & 1 << anchor.ordinal()) != 0 ? piece.baked().anchorShift(anchor) : null;
				if (shift != null) {
					if (result == null) {
						result = new float[Anchor.values().length * 3];
					}
					System.arraycopy(shift, 0, result, anchor.ordinal() * 3, 3);
				}
			}
		}
		return result;
	}

	/**
	 * Undoes a cosmetic's move of a hidden part of the player (see {@link #partShifts}) right after moving onto it: the
	 * part's geometry stays where it was made, and turns around its own origin.
	 */
	public void unshift(Anchor anchor, PoseStack poseStack) {
		float[] shift = (hiddenParts() & 1 << anchor.ordinal()) != 0 ? baked.anchorShift(anchor) : null;
		if (shift != null) {
			poseStack.translate(-shift[0] / 16, -shift[1] / 16, -shift[2] / 16);
		}
	}

	/** Hiding these parts of the player (bits of {@link Anchor#ordinal()}), its own drawn in their place. */
	public RenderPiece hiding(int parts) {
		return new RenderPiece(baked, pose, style, particles, overlay, color, anchors, parts, skin, frames, armor, avoid, animations, emote);
	}

	/**
	 * The frame each animated texture shows (see TextureAnimation#transforms): {u scale, v scale, v offset} per
	 * texture of the model, or null.
	 */
	public RenderPiece withFrames(float @Nullable [][] value) {
		return new RenderPiece(baked, pose, style, particles, overlay, color, anchors, hides, skin, value, armor, avoid, animations, emote);
	}

	/** The animated textures, which particles showing one of them play from their own start (see #frames for faces). */
	public RenderPiece withAnimations(List<dev.orbit.cosmetic.common.anim.TextureAnimation> value) {
		return new RenderPiece(baked, pose, style, particles, overlay, color, anchors, hides, skin, frames, armor, avoid, value, emote);
	}

	/**
	 * The frames a particle showing {@code texture} plays from its first, as it ages (see TextureAnimation#sheet), or
	 * null when the texture is not animated.
	 */
	public float @Nullable [] sheet(int texture) {
		dev.orbit.cosmetic.common.anim.TextureAnimation animation = dev.orbit.cosmetic.common.anim.TextureAnimation.of(animations, texture);
		return animation == null || texture < 0 || texture >= baked.model().textures().size() ? null : animation.sheet(baked.model().textures().get(texture));
	}

	/**
	 * An emote's props: their groups outside the body parts turn with the player (in a cosmetic, those keep their
	 * direction in the world unless they are in a ROTATION group).
	 */
	public RenderPiece asEmote() {
		return new RenderPiece(baked, pose, style, particles, overlay, color, anchors, hides, skin, frames, armor, avoid, animations, true);
	}

	public RenderPiece withSkin(@Nullable Identifier value) {
		return new RenderPiece(baked, pose, style, particles, overlay, color, anchors, hides, value, frames, armor, avoid, animations, emote);
	}

	public RenderPiece withAvoid(@Nullable BlockAvoidance value) {
		return new RenderPiece(baked, pose, style, particles, overlay, color, anchors, hides, skin, frames, armor, value, animations, emote);
	}

	public RenderPiece withArmor(@Nullable ArmorDress value) {
		return new RenderPiece(baked, pose, style, particles, overlay, color, anchors, hides, skin, frames, value, avoid, animations, emote);
	}

	/** Minecraft's own armor pieces this cosmetic hides on its wearer (bits of ArmorSlot#bit). */
	public int hiddenEquipment() {
		return armor == null ? 0 : armor.hidesVanilla;
	}
}
