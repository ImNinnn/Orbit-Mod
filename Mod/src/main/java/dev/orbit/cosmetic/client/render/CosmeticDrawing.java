package dev.orbit.cosmetic.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.anim.BlockAvoidance;
import dev.orbit.cosmetic.client.anim.ParticleSystem;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gfx.OrbitCanvas;
import dev.orbit.cosmetic.client.gfx.PlayerBody;
import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.model.ParticleEmitters;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Draws Orbit's cosmetics on a player and starts their particles, from the player's render layer (each Minecraft
 * version has its own; see CosmeticLayer). It runs right after the player model was posed, so the body parts hold
 * this frame's (possibly mod-animated) pose, and the particle emitters are where the player is drawn. Particles of
 * players in menus are drawn here too.
 */
public final class CosmeticDrawing {
	private CosmeticDrawing() {
	}

	/**
	 * Whether cosmetics hang from a plain vanilla body posed like the player, rather than from the model the game
	 * draws (which model mods may change); the layer then poses that body and applies the emote to it.
	 */
	public static boolean onVanillaBody() {
		return OrbitClient.get().config().attachMode == ClientConfig.AttachMode.VANILLA;
	}

	/**
	 * @param body the body the cosmetics hang from, posed for this frame
	 * @param poseStack where the player model is drawn from
	 */
	public static void draw(PlayerState player, PlayerFrame frame, PlayerBody body, PoseStack poseStack, OrbitCanvas canvas, int light) {
		ParticleSystem particles = frame.particles;
		Matrix4f base = frame.base;
		body.turnedBy(player.bodyRot());
		if (!frame.pieces.isEmpty()) {
			// Out of the blocks first, so this frame is drawn clear of them.
			if (!frame.preview && base != null) {
				avoidBlocks(frame.pieces, body, poseStack, base, player);
			}
			CosmeticRenderer.submit(frame.pieces, body, poseStack, canvas, light, null);
			if (frame.pick != null) {
				CosmeticRenderer.record(frame.pieces, body, poseStack, frame.pick);
			}
			if (particles != null && base != null) {
				emit(particles, frame.pieces, body, poseStack, base, player, light);
			}
		} else if (frame.pick != null) {
			frame.pick.reset();
		}
		if (particles != null && frame.preview && base != null) {
			// In a menu: the particles live in the preview's own space, which the base pose draws where the player is.
			particles.update();
			Matrix4f back = new Matrix4f(base).invert();
			Vector3f right = back.transformDirection(new Vector3f(1, 0, 0)).normalize();
			Vector3f up = back.transformDirection(new Vector3f(0, -1, 0)).normalize();
			// Lit from the front in menus: facing the viewer.
			Vector3f normal = base.transformDirection(new Vector3f(right).cross(up)).normalize();
			ParticleRenderer.submit(particles, 0, 0, 0, base, right, up, normal, new PoseStack(), canvas);
		}
	}

	/** Parts bend away from blocks only on players this close to the viewer (blocks). */
	private static final double AVOID_DISTANCE = 32;

	/** Checks the parts that bend away from blocks against the world where they are drawn now. */
	private static void avoidBlocks(List<RenderPiece> pieces, PlayerBody model, PoseStack poseStack, Matrix4f base, PlayerState player) {
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		net.minecraft.client.multiplayer.ClientLevel level = minecraft.level;
		net.minecraft.world.entity.Entity viewer = minecraft.getCameraEntity();
		boolean near = level != null && viewer != null && viewer.distanceToSqr(player.x(), player.y(), player.z()) <= AVOID_DISTANCE * AVOID_DISTANCE;
		Matrix4f toPlayer = null;
		for (RenderPiece piece : pieces) {
			BlockAvoidance avoid = piece.avoid();
			BakedCosmetic baked = piece.baked();
			if (avoid == null || baked.isReleased() || piece.pose() == null) {
				continue;
			}
			if (!near) {
				avoid.relax();
				continue;
			}
			if (toPlayer == null) {
				toPlayer = new Matrix4f(base).invert();
			}
			Matrix4f toWearer = toPlayer;
			List<Bone> bones = baked.model().bones();
			java.util.Map<dev.orbit.cosmetic.common.model.Anchor, Matrix4f[]> matrices = new java.util.EnumMap<>(dev.orbit.cosmetic.common.model.Anchor.class);
			java.util.Map<dev.orbit.cosmetic.common.model.Anchor, Matrix4f> parts = new java.util.EnumMap<>(dev.orbit.cosmetic.common.model.Anchor.class);
			avoid.update(bones, piece.pose(), new BlockAvoidance.Placement() {
				@Override
				public Matrix4f parent(int index) {
					Bone bone = bones.get(index);
					dev.orbit.cosmetic.common.model.Anchor anchor = bone.anchor();
					int[] anchorBones = baked.bonesByAnchor.get(anchor);
					if (anchorBones == null || !piece.draws(anchor)) {
						return null;
					}
					Matrix4f part = parts.computeIfAbsent(anchor, a -> {
						poseStack.pushPose();
						CosmeticRenderer.place(model, piece, a, poseStack);
						Matrix4f m = new Matrix4f(toWearer).mul(poseStack.last().pose());
						poseStack.popPose();
						return m;
					});
					if (bone.parent() < 0) {
						return part;
					}
					Matrix4f[] own = matrices.computeIfAbsent(anchor, a -> CosmeticRenderer.boneMatrices(bones, anchorBones, piece.pose()));
					return own[bone.parent()] == null ? null : new Matrix4f(part).mul(own[bone.parent()]);
				}

				@Override
				public List<Vector3f> points(int index) {
					int[] anchorBones = baked.bonesByAnchor.get(bones.get(index).anchor());
					Matrix4f[] own = matrices.computeIfAbsent(bones.get(index).anchor(), a -> CosmeticRenderer.boneMatrices(bones, anchorBones, piece.pose()));
					return own[index] == null ? null : avoidPoints(bones, anchorBones, own, index, baked);
				}

				@Override
				public Vector3f[] hull(int index) {
					dev.orbit.cosmetic.common.armor.ArmorDress dress = piece.armor();
					return dress != null && index < dress.hidden.length && dress.hidden[index] ? new Vector3f[0] : baked.hull(index);
				}
			}, level, player.x(), player.y(), player.z());
		}
	}

	/**
	 * Points to check on a part that avoids blocks, in its own space: a few along its own geometry, and the joint and
	 * far end of every group inside it, posed as they are drawn.
	 */
	private static List<Vector3f> avoidPoints(List<Bone> bones, int[] anchorBones, Matrix4f[] matrices, int part, BakedCosmetic baked) {
		List<Vector3f> points = new java.util.ArrayList<>();
		Vector3f reach = baked.reach(part);
		if (reach != null) {
			points.add(new Vector3f(reach).mul(0.34F));
			points.add(new Vector3f(reach).mul(0.67F));
			points.add(new Vector3f(reach));
		}
		Matrix4f back = null;
		for (int index : anchorBones) {
			if (index == part || matrices[index] == null || !inside(bones, index, part)) {
				continue;
			}
			if (back == null) {
				back = new Matrix4f(matrices[part]).invert();
			}
			// From the group's space to the part's.
			Matrix4f toPart = new Matrix4f(back).mul(matrices[index]);
			points.add(toPart.transformPosition(new Vector3f()));
			Vector3f end = baked.reach(index);
			if (end != null) {
				points.add(toPart.transformPosition(new Vector3f(end)));
			}
			if (points.size() >= MAX_AVOID_POINTS) {
				break;
			}
		}
		return points;
	}

	/** At most this many points are checked on a part (each costs a few block lookups per frame). */
	private static final int MAX_AVOID_POINTS = 32;

	/** Whether a group is somewhere inside another. */
	private static boolean inside(List<Bone> bones, int index, int ancestor) {
		for (int at = bones.get(index).parent(); at >= 0; at = bones.get(at).parent()) {
			if (at == ancestor) {
				return true;
			}
		}
		return false;
	}

	/** Gives every enabled emitter of the worn cosmetics (and the emote) the chance to spawn a particle where it is. */
	private static void emit(ParticleSystem system, List<RenderPiece> pieces, PlayerBody model, PoseStack poseStack, Matrix4f base, PlayerState player, int light) {
		Matrix4f toPlayer = null;
		Quaternionf unturn = new Quaternionf().rotationY((float) Math.toRadians(180 - player.bodyRot())).conjugate();
		for (RenderPiece piece : pieces) {
			BakedCosmetic baked = piece.baked();
			if (baked.isReleased() || piece.particles().isEmpty()) {
				continue;
			}
			List<Bone> bones = baked.model().bones();
			for (ParticleSettings settings : piece.particles()) {
				if (!settings.enabled() || settings.texture() < 0 || settings.bone() >= bones.size()) {
					continue;
				}
				Bone bone = bones.get(settings.bone());
				int[] anchorBones = baked.bonesByAnchor.get(bone.anchor());
				Matrix4f[] matrices = anchorBones == null ? null : CosmeticRenderer.boneMatrices(bones, anchorBones, piece.pose());
				if (matrices == null || matrices[bone.index()] == null) {
					continue;
				}
				poseStack.pushPose();
				CosmeticRenderer.place(model, piece, bone.anchor(), poseStack);
				Vector3f at = poseStack.last().pose().transformPosition(matrices[bone.index()].transformPosition(new Vector3f()));
				poseStack.popPose();
				if (toPlayer == null) {
					toPlayer = new Matrix4f(base).invert();
				}
				// Relative to where the player stands (blocks, world axes), then in the world (or the preview's space).
				toPlayer.transformPosition(at);
				Identifier texture = baked.texture(settings.texture(), piece.style());
				// The group's size (animated scale) sets how often it emits.
				Vector3f size = matrices[bone.index()].getScale(new Vector3f());
				system.emit(baked.id().hex() + ":" + bone.index(), settings, player.x() + at.x, player.y() + at.y, player.z() + at.z, player.bodyRot(), baked, texture, piece.sheet(settings.texture()),
					light, ParticleEmitters.rate(size.x, size.y, size.z), unturn.transform(new Vector3f(at)));
			}
		}
	}
}
