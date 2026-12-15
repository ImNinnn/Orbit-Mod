package dev.orbit.cosmetic.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.common.model.FiguraPivot;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Moves what Minecraft draws onto a Figura pivot (see Pivots): the pose maths the layer mixins share. Matrices are
 * from where the player model is drawn from ({@code start}, the pose stack at the start of the layer).
 */
public final class PivotPoses {
	/** How Minecraft turns a held item from the hand; a pivot replaces the hand and its offset, not this turn. */
	private static final Matrix4f HAND_TURN = new Matrix4f().rotationX((float) Math.toRadians(-90)).rotateY((float) Math.PI);
	/**
	 * How a spyglass held to the eye is turned and scaled from the head (Minecraft's head item transform: half a turn
	 * about Y and 0.625 with Y and Z flipped, which is half a turn about Z in model space).
	 */
	private static final Matrix4f EYE_TURN = new Matrix4f().rotationZ((float) Math.PI).scale(0.625F);

	/** The pose stack at the start of the hand being drawn now. */
	private static final Matrix4f start = new Matrix4f();
	private static final Matrix3f startNormal = new Matrix3f();

	private PivotPoses() {
	}

	/**
	 * Instead of Minecraft's move onto the hand ({@code translateToHand}): onto the pivot, and back by the offset
	 * Minecraft adds after its turn, so the item ends where the pivot is.
	 */
	public static void toHandPivot(PoseStack poseStack, Matrix4f pivot, boolean left) {
		remember(poseStack);
		Vector3f offset = new Vector3f((left ? -1 : 1) / 16F, 0.125F, -0.625F);
		Matrix4f undo = new Matrix4f(HAND_TURN).translate(offset.negate()).mul(new Matrix4f(HAND_TURN).invert());
		apply(poseStack, new Matrix4f(pivot).mul(undo));
	}

	/**
	 * Moves a pose made for one pivot ({@link #toHandPivot}) onto another: the same item, drawn again at the next
	 * pivot. Call inside a pushPose.
	 */
	public static void toOtherPivot(PoseStack poseStack, Matrix4f from, Matrix4f to) {
		Matrix4f change = new Matrix4f(start).mul(to).mul(new Matrix4f(from).invert()).mul(new Matrix4f(start).invert());
		PoseStack.Pose pose = poseStack.last();
		pose.pose().set(new Matrix4f(change).mul(pose.pose()));
		pose.normal().set(new Matrix3f(normalOf(change)).mul(pose.normal()));
	}

	/** Remembers the pose stack at the start of a spyglass held to the eye. */
	public static void rememberEye(PoseStack poseStack) {
		remember(poseStack);
	}

	/** The pose for a spyglass held to the eye at a pivot (from the remembered start). Call inside a pushPose. */
	public static void toEyePivot(PoseStack poseStack, Matrix4f pivot) {
		PoseStack.Pose pose = poseStack.last();
		pose.pose().set(start);
		pose.normal().set(startNormal);
		apply(poseStack, new Matrix4f(pivot).mul(EYE_TURN));
	}

	/**
	 * Moves an armor model's parts for one slot onto the wearer's armor pivots, once the game posed it like the
	 * player. As in Figura, each pivot is a point of the piece's part as the player stands: the bottom of the head
	 * (helmet), the top of the body (chestplate), the top middle of each arm (shoulders) and leg (leggings), the bottom
	 * of the body (leggings' waist) and of each leg (boots).
	 */
	public static void poseArmor(HumanoidModel<?> model, EquipmentSlot slot, @Nullable PlayerFrame frame) {
		Pivots pivots = frame == null ? null : frame.pivots;
		if (pivots == null) {
			return;
		}
		switch (slot) {
			case HEAD -> {
				if (place(model.head, pivots.first(FiguraPivot.HELMET), 0, 0)) {
					//? if <1.21.2 {
					/*// The hat layer is its own part here, posed like the head.
					model.hat.copyFrom(model.head);
					*///?}
				}
			}
			case CHEST -> {
				place(model.body, pivots.first(FiguraPivot.CHESTPLATE), 0, 0);
				place(model.rightArm, pivots.first(FiguraPivot.RIGHT_SHOULDER), 1, 2);
				place(model.leftArm, pivots.first(FiguraPivot.LEFT_SHOULDER), -1, 2);
			}
			case LEGS -> {
				place(model.body, pivots.first(FiguraPivot.LEGGINGS), 0, -12);
				place(model.rightLeg, pivots.first(FiguraPivot.RIGHT_LEGGING), 0.1F, 0);
				place(model.leftLeg, pivots.first(FiguraPivot.LEFT_LEGGING), -0.1F, 0);
			}
			case FEET -> {
				place(model.rightLeg, pivots.first(FiguraPivot.RIGHT_BOOT), 0.1F, -12);
				place(model.leftLeg, pivots.first(FiguraPivot.LEFT_BOOT), -0.1F, -12);
			}
			default -> {
			}
		}
	}

	/**
	 * Moves an elytra wing onto its pivot: the wing keeps its own spread, the pivot stands for the body it hangs
	 * from (Minecraft draws the wings 2 pixels behind it).
	 */
	public static void poseWing(ModelPart wing, @Nullable Matrix4f pivot) {
		if (pivot == null) {
			return;
		}
		Matrix4f own = new Matrix4f().translate(wing.x / 16F, wing.y / 16F, wing.z / 16F)
			.rotateZYX(wing.zRot, wing.yRot, wing.xRot).scale(wing.xScale, wing.yScale, wing.zScale);
		set(wing, new Matrix4f().translation(0, 0, -0.125F).mul(pivot).translate(0, 0, 0.125F).mul(own));
	}

	/** Which slot each armor model is drawing (from 1.21.9 they are posed later, when drawn). */
	private static final Map<HumanoidModel<?>, EquipmentSlot> ARMOR_MODELS = new WeakHashMap<>();

	public static void markArmorModel(HumanoidModel<?> model, EquipmentSlot slot) {
		ARMOR_MODELS.put(model, slot);
	}

	public static @Nullable EquipmentSlot armorSlotOf(HumanoidModel<?> model) {
		return ARMOR_MODELS.get(model);
	}

	/** Puts a part where a pivot is, its origin that far (pixels) from the pivot; false without a pivot. */
	private static boolean place(ModelPart part, @Nullable Matrix4f pivot, float x, float y) {
		if (pivot == null) {
			return false;
		}
		set(part, new Matrix4f(pivot).translate(x / 16F, y / 16F, 0));
		return true;
	}

	/** Sets a part's pose to a transform (from where the model is drawn from): position, turn and size. */
	private static void set(ModelPart part, Matrix4f transform) {
		Vector3f scale = transform.getScale(new Vector3f());
		if (transform.determinant3x3() < 0) {
			scale.x = -scale.x;
		}
		Matrix3f rotation = new Matrix3f();
		transform.get3x3(rotation);
		rotation.scale(1 / scale.x, 1 / scale.y, 1 / scale.z);
		Vector3f angles = rotation.getEulerAnglesZYX(new Vector3f());
		part.x = transform.m30() * 16;
		part.y = transform.m31() * 16;
		part.z = transform.m32() * 16;
		part.xRot = angles.x;
		part.yRot = angles.y;
		part.zRot = angles.z;
		part.xScale = scale.x;
		part.yScale = scale.y;
		part.zScale = scale.z;
	}

	private static void remember(PoseStack poseStack) {
		start.set(poseStack.last().pose());
		startNormal.set(poseStack.last().normal());
	}

	/** Multiplies the pose stack by a transform, positions and normals. */
	static void apply(PoseStack poseStack, Matrix4f transform) {
		PoseStack.Pose pose = poseStack.last();
		pose.pose().mul(transform);
		pose.normal().mul(normalOf(transform));
	}

	/** How a transform turns normals: its rotation, without scale (as Minecraft keeps them for uniform scales). */
	static Matrix3f normalOf(Matrix4f transform) {
		Matrix3f normal = new Matrix3f();
		transform.normal(normal);
		Vector3f column = new Vector3f();
		for (int i = 0; i < 3; i++) {
			normal.getColumn(i, column);
			float length = column.length();
			if (length > 1.0e-6F) {
				normal.setColumn(i, column.div(length));
			}
		}
		return normal;
	}
}
