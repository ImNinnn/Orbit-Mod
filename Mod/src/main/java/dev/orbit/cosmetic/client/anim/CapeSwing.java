package dev.orbit.cosmetic.client.anim;

import dev.orbit.cosmetic.common.anim.PoseBuffer;
import dev.orbit.cosmetic.common.model.Bone;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Swings groups named Cape like Minecraft's cape (Figura's Cape parent type, see FiguraPivot): back as the player
 * moves, falls or crouches, and to the side as they turn, on top of the group's own animation and physics.
 */
final class CapeSwing {
	private CapeSwing() {
	}

	static void apply(List<Bone> bones, int[] capeBones, PlayerMotion motion, PoseBuffer pose) {
		float tilt = motion.capeTilt() * (float) (Math.PI / 180);
		float sway = motion.capeSway() * (float) (Math.PI / 180);
		// The cape's own turn: about X (back), then Z (to the side) and back about Y, as Minecraft's cape model.
		Matrix3f swing = new Matrix3f().rotationX(tilt).rotateZ(sway).rotateY(-sway);
		Matrix3f turn = new Matrix3f();
		Vector3f angles = new Vector3f();
		for (int index : capeBones) {
			Bone bone = bones.get(index);
			int o = index * 3;
			float x = bone.rotX() + pose.rotation[o];
			float y = bone.rotY() + pose.rotation[o + 1];
			float z = bone.rotZ() + pose.rotation[o + 2];
			// Groups turn by Z, then Y, then X (see CosmeticRenderer#boneMatrices); the swing goes before that.
			turn.rotationZYX(z, y, x);
			new Matrix3f(swing).mul(turn).getEulerAnglesZYX(angles);
			pose.add(index, PoseBuffer.ROTATION, angles.x - x, angles.y - y, angles.z - z);
		}
	}
}
