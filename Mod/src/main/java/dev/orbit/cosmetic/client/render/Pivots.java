package dev.orbit.cosmetic.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.client.gfx.PlayerBody;
import dev.orbit.cosmetic.common.armor.ArmorDress;
import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.model.FiguraPivot;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where the Figura pivots of what a player wears are this frame (see FiguraPivot): each pivot group's full
 * transform (hidden part, animation, physics), from where the player model is drawn from. Worked out once the model is
 * posed (PlayerModelMixin) and read by the layers that draw held items, the spyglass, armor and the elytra.
 */
public final class Pivots {
	@SuppressWarnings("unchecked")
	private final List<Matrix4f>[] matrices = new List[FiguraPivot.count()];

	private Pivots() {
	}

	/** The pivots of these pieces on this body as it is posed now, or null when they have none. */
	public static @Nullable Pivots locate(List<RenderPiece> pieces, PlayerBody body) {
		Pivots result = null;
		for (RenderPiece piece : pieces) {
			BakedCosmetic baked = piece.baked();
			if (!baked.hasPivots || baked.isReleased()) {
				continue;
			}
			ArmorDress dress = piece.armor();
			for (Map.Entry<Anchor, int[]> entry : baked.bonesByAnchor.entrySet()) {
				Anchor anchor = entry.getKey();
				if (!piece.draws(anchor)) {
					continue;
				}
				Matrix4f[] bones = null;
				Matrix4f part = null;
				for (int bone : entry.getValue()) {
					FiguraPivot pivot = baked.pivots[bone];
					// A pivot inside an armor part that is not worn is not there either.
					if (pivot == null || pivot == FiguraPivot.CAPE || dress != null && dress.hidden[bone]) {
						continue;
					}
					if (bones == null) {
						bones = CosmeticRenderer.boneMatrices(baked.model().bones(), entry.getValue(), piece.pose());
						PoseStack stack = new PoseStack();
						body.moveTo(anchor, stack);
						piece.unshift(anchor, stack);
						part = new Matrix4f(stack.last().pose());
					}
					if (result == null) {
						result = new Pivots();
					}
					List<Matrix4f> list = result.matrices[pivot.ordinal()];
					if (list == null) {
						list = new ArrayList<>(1);
						result.matrices[pivot.ordinal()] = list;
					}
					list.add(new Matrix4f(part).mul(bones[bone]));
				}
			}
		}
		return result;
	}

	/** Every group of this pivot, in the order the cosmetics are worn, or null. */
	public @Nullable List<Matrix4f> all(FiguraPivot pivot) {
		return matrices[pivot.ordinal()];
	}

	/** The first group of this pivot, or null. */
	public @Nullable Matrix4f first(FiguraPivot pivot) {
		List<Matrix4f> list = matrices[pivot.ordinal()];
		return list == null ? null : list.get(0);
	}

	/** The pivots of a frame (null-safe). */
	public static @Nullable List<Matrix4f> of(@Nullable PlayerFrame frame, FiguraPivot pivot) {
		return frame == null || frame.pivots == null ? null : frame.pivots.all(pivot);
	}
}
