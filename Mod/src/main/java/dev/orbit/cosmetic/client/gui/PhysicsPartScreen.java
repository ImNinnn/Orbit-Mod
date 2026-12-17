package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.anim.AxisDrive;
import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.anim.PhysicsSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Edits how one part reacts to movement: for each of position X/Y/Z and rotation X/Y/Z (Blockbench axes),
 * what drives it, how strongly, between which values, and how much it resists (smooths) changes; then how it meets
 * blocks, what the groups inside it do, and when it moves.
 */
public final class PhysicsPartScreen extends EditorScreen {
	private static final int COLUMNS = 5;
	private static final String[] HEADERS = {"orbit_cosmetic.physics.source", "orbit_cosmetic.physics.header.strength", "orbit_cosmetic.physics.header.min",
		"orbit_cosmetic.physics.header.max", "orbit_cosmetic.physics.header.resistance"};

	private final LocalCosmetic cosmetic;
	private final int bone;

	public PhysicsPartScreen(Screen parent, LocalCosmetic cosmetic, int bone) {
		super(Component.translatable("orbit_cosmetic.physics.part_title", PartTreeScreen.path(cosmetic.model(), bone)),
			Component.translatable("orbit_cosmetic.physics.part_subtitle"), parent, EditorTarget.of(cosmetic), Tab.VELOCITY);
		this.cosmetic = cosmetic;
		this.bone = bone;
	}

	private List<AxisDrive> axes() {
		// PhysicsLink fills missing axes with OFF and clamps values.
		return new PhysicsLink(bone, cosmetic.physicsFor(bone)).axes();
	}

	private int labelWidth() {
		return Math.min(66, rowWidth() / 6);
	}

	private int column() {
		return (rowWidth() - labelWidth() - 4 * (COLUMNS - 1)) / COLUMNS;
	}

	@Override
	protected void build() {
		List<AxisDrive> axes = axes();
		if (cosmetic.physicsFor(bone) == null) {
			// Opening a part creates its entry so it shows up in the list even before any axis is set.
			OrbitClient.get().library().setPhysics(cosmetic, bone, axes);
		}
		int column = column();
		int x = left() + labelWidth();
		int header = nextRow();
		for (int i = 0; i < HEADERS.length; i++) {
			centeredText(header, x + (column + 4) * i + column / 2, 11, column + 2, Component.translatable(HEADERS[i]).withStyle(ChatFormatting.GRAY));
		}
		for (int axis = 0; axis < PhysicsLink.AXES; axis++) {
			int a = axis;
			boolean rotation = axis >= 3;
			String unit = rotation ? "°" : "px";
			AxisDrive drive = axes.get(axis);
			int row = labelled("orbit_cosmetic.physics.axis." + PhysicsLink.AXIS_NAMES[axis]);
			int y = 0;
			add(row, FlatCycle.of(x, y, column, 20, Component.empty(), List.of(PhysicsSource.values()), drive.source(),
				source -> Component.translatable("orbit_cosmetic.physics.source." + source.name().toLowerCase(Locale.ROOT)),
				source -> Component.translatable("orbit_cosmetic.physics.source." + source.name().toLowerCase(Locale.ROOT) + ".tooltip"),
				value -> update(a, current(a).withSource(value))));
			float strengthLimit = rotation ? AxisDrive.MAX_ROTATION_STRENGTH : AxisDrive.MAX_POSITION_STRENGTH;
			add(row, new ValueSlider(x + column + 4, y, column, -strengthLimit, strengthLimit, rotation ? 0.5 : 0.1, drive.strength(),
				value -> Component.literal(format(value)),
				value -> update(a, current(a).withStrength((float) value))));
			float limit = rotation ? AxisDrive.MAX_ROTATION : AxisDrive.MAX_POSITION;
			double step = rotation ? 1 : 0.25;
			add(row, new ValueSlider(x + (column + 4) * 2, y, column, -limit, limit, step, drive.min(),
				value -> Component.literal(format(value) + unit),
				value -> update(a, current(a).withMin((float) value))));
			add(row, new ValueSlider(x + (column + 4) * 3, y, column, -limit, limit, step, drive.max(),
				value -> Component.literal(format(value) + unit),
				value -> update(a, current(a).withMax((float) value))));
			add(row, new ValueSlider(x + (column + 4) * 4, y, column, 0, AxisDrive.MAX_RESISTANCE, 0.01, drive.resistance(),
				value -> Component.literal(String.format(Locale.ROOT, "%.2f", value)),
				value -> update(a, current(a).withResistance((float) value))));
		}
		// Bending away from blocks: how far, 0 for not at all.
		ValueSlider avoid = add(labelled("orbit_cosmetic.physics.avoid_blocks"), new ValueSlider(x, 0, column * 2 + 4, 0, PhysicsLink.MAX_AVOID_BLOCKS, 5,
			cosmetic.avoidBlocksFor(bone),
			value -> value < 1 ? Component.translatable("orbit_cosmetic.physics.avoid_blocks.off")
				: Component.translatable("orbit_cosmetic.physics.avoid_blocks.max", Math.round(value)),
			value -> OrbitClient.get().library().setAvoidBlocks(cosmetic, bone, (int) Math.round(value))));
		avoid.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.physics.avoid_blocks.tooltip")));
		// The groups inside: whether they move too (shared out or each as much), and how much later each one follows.
		int insideRow = labelled("orbit_cosmetic.physics.inside");
		dev.orbit.cosmetic.common.library.CosmeticSettingsFile.InsideSetting inside = cosmetic.insideFor(bone);
		add(insideRow, FlatCycle.of(x, 0, column * 2 + 4, 20, Component.empty(), List.of(PhysicsLink.Inside.values()), inside.mode(),
			mode -> Component.translatable("orbit_cosmetic.physics.inside." + mode.name().toLowerCase(Locale.ROOT)),
			mode -> Component.translatable("orbit_cosmetic.physics.inside." + mode.name().toLowerCase(Locale.ROOT) + ".tooltip"),
			mode -> {
				OrbitClient.get().library().setInside(cosmetic, bone, cosmetic.insideFor(bone).withMode(mode));
				rebuildWidgets();
			}));
		if (inside.mode() == PhysicsLink.Inside.RAGDOLL) {
			// A ragdoll meets blocks itself: the bend limit does not apply.
			avoid.active = false;
			ragdollSliders(inside.ragdoll(), insideRow, column);
			whenRow(x, column);
			return;
		}
		ValueSlider delay = add(insideRow, new ValueSlider(x + (column + 4) * 2, 0, column * 2 + 4, 0, PhysicsLink.MAX_FOLLOW_DELAY, 1,
			inside.delay(),
			value -> value < 0.5 ? Component.translatable("orbit_cosmetic.physics.inside.delay.off")
				: Component.translatable("orbit_cosmetic.physics.inside.delay", String.format(Locale.ROOT, "%.2f", value / 20)),
			value -> OrbitClient.get().library().setInside(cosmetic, bone, cosmetic.insideFor(bone).withDelay((int) Math.round(value)))));
		delay.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.physics.inside.delay.tooltip")));
		delay.active = inside.mode() != PhysicsLink.Inside.OFF;
		whenRow(x, column);
	}

	/** When it moves: always, or only / except while the wearer does some actions; then the help. */
	private void whenRow(int x, int column) {
		add(labelled("orbit_cosmetic.when"), WhenScreen.button(this, x, 0, column * 5 + 16,
			() -> cosmetic.whenFor(bone), condition -> OrbitClient.get().library().setWhen(cosmetic, bone, condition)));
		paragraph(Component.translatable("orbit_cosmetic.physics.help"));
	}

	/** A new row with its name at the left. */
	private int labelled(String key) {
		int row = nextRow();
		text(row, left(), 6, labelWidth() - 3, Component.translatable(key));
		return row;
	}

	/** A ragdoll's Spring, Gravity and Damping, one column each after the Chain choice. */
	private void ragdollSliders(PhysicsLink.Ragdoll ragdoll, int row, int column) {
		int x = left() + labelWidth() + (column + 4) * 2;
		String[] names = {"spring", "gravity", "damping"};
		double[] values = {ragdoll.stiffness(), ragdoll.gravity(), ragdoll.damping()};
		for (int i = 0; i < names.length; i++) {
			int which = i;
			String key = "orbit_cosmetic.physics.ragdoll." + names[i];
			ValueSlider slider = add(row, new ValueSlider(x + (column + 4) * i, 0, column, 0, i == 1 ? PhysicsLink.Ragdoll.MAX_GRAVITY : i == 2 ? PhysicsLink.Ragdoll.MAX_DAMPING : 1, 0.05,
				values[i], value -> Component.translatable(key, String.format(Locale.ROOT, "%.2f", value)), value -> {
					PhysicsLink.Ragdoll now = cosmetic.insideFor(bone).ragdoll();
					float v = (float) value;
					PhysicsLink.Ragdoll changed = which == 0 ? new PhysicsLink.Ragdoll(v, now.gravity(), now.damping())
						: which == 1 ? new PhysicsLink.Ragdoll(now.stiffness(), v, now.damping()) : new PhysicsLink.Ragdoll(now.stiffness(), now.gravity(), v);
					OrbitClient.get().library().setInside(cosmetic, bone, cosmetic.insideFor(bone).withRagdoll(changed));
				}));
			slider.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(key + ".tooltip")));
		}
	}

	@Override
	protected List<FlatButton> footer() {
		FlatButton remove = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.physics.remove_part"), null, FlatButton.Style.SECONDARY, b -> {
			OrbitClient.get().library().removePhysics(cosmetic, bone);
			onClose();
		});
		// The same settings on other groups (a row of tendrils): pick one, come back here to pick the next.
		FlatButton copy = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.copy_to"), null, FlatButton.Style.SECONDARY,
			b -> Compat.setScreen(new PartTreeScreen(this, cosmetic.model(), other -> cosmetic.physicsFor(other) != null, other -> {
				boolean copied = OrbitClient.get().library().copyPhysics(cosmetic, bone, other);
				CopyTo.report(copied, cosmetic.model(), other);
				Compat.setScreen(this);
			})));
		copy.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.copy_to.physics")));
		return List.of(remove, copy);
	}

	private AxisDrive current(int axis) {
		List<AxisDrive> saved = cosmetic.physicsFor(bone);
		return saved != null && axis < saved.size() ? saved.get(axis) : AxisDrive.OFF;
	}

	private void update(int axis, AxisDrive drive) {
		List<AxisDrive> axes = new ArrayList<>(PhysicsLink.AXES);
		for (int i = 0; i < PhysicsLink.AXES; i++) {
			axes.add(i == axis ? drive.clamped(i >= 3) : current(i));
		}
		OrbitClient.get().library().setPhysics(cosmetic, bone, axes);
	}

	private static String format(double value) {
		return String.format(Locale.ROOT, Math.abs(value % 1) < 0.001 ? "%.0f" : "%.2f", value);
	}
}
