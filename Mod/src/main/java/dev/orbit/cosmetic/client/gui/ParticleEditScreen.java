package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Edits one particle emitter. Look: which texture it draws (any texture of the model; a {@code _t1} texture follows
 * the cosmetic's alternate textures), whether it glows, and how its particles look, live and spawn. Motion: where they
 * appear and how they move: speed and turning on X, Y and Z, and how those change every second.
 */
final class ParticleEditScreen extends EditorScreen {
	private static final int LABEL_WIDTH = 74;

	/** Indexes into {@link ParticleSettings#values()}. */
	private static final int SPIN_MIN = 0;
	private static final int SPIN_MAX = 1;
	private static final int SPEED = 2;
	private static final int TURN = 5;
	private static final int SPEED_CHANGE = 8;
	private static final int TURN_CHANGE = 11;
	private static final int SPAWN_MIN = 14;
	private static final int SPAWN_MAX = 15;
	private static final int SIZE_START = 16;
	private static final int SIZE_END = 17;
	private static final int LIFETIME = 18;
	private static final int FADE_OUT = 19;
	private static final int OPACITY = 20;
	private static final int OFFSET = 21;
	private static final int ROTATION = 24;

	/** The Motion rows: first value, the slider's range, its step, and its name. */
	private record AxisRow(int value, double range, double step, String key) {
	}

	private static final AxisRow[] MOTION_ROWS = {
		new AxisRow(OFFSET, 32, 0.25, "offset"),
		new AxisRow(SPEED, 10, 0.05, "speed"),
		new AxisRow(SPEED_CHANGE, 10, 0.05, "speed_change"),
		new AxisRow(TURN, 720, 5, "turn"),
		new AxisRow(TURN_CHANGE, 720, 5, "turn_change"),
	};

	private final int bone;

	ParticleEditScreen(Screen parent, EditorTarget target, int bone) {
		super(Component.translatable("orbit_cosmetic.particles.part_title", target.model().bones().get(bone).name()),
			Component.translatable("orbit_cosmetic.particles.part_subtitle"), parent, target, Tab.PARTICLES);
		this.bone = bone;
	}

	private ParticleSettings current() {
		ParticleSettings current = target.get(bone);
		return current != null ? current : ParticleSettings.defaults(bone, -1);
	}

	private void set(int value, double to) {
		target.set(current().with(value, (float) to));
	}

	@Override
	protected void build() {
		heading(Component.translatable("orbit_cosmetic.particles.tab.look"));
		look(left(), rowWidth());
		heading(Component.translatable("orbit_cosmetic.particles.tab.motion"));
		motion(left(), rowWidth());
		paragraph(Component.translatable("orbit_cosmetic.particles.look_help"));
		paragraph(Component.translatable("orbit_cosmetic.particles.help"));
	}

	@Override
	protected List<FlatButton> footer() {
		FlatButton reset = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.animations.reset"), null, FlatButton.Style.SECONDARY, b -> {
			target.set(ParticleSettings.defaults(bone, Math.max(-1, current().texture())).withEnabled(current().enabled()));
			rebuildWidgets();
		});
		// The same particles from other groups: pick one, come back here to pick the next.
		FlatButton copy = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.copy_to"), null, FlatButton.Style.SECONDARY,
			b -> Compat.setScreen(new PartTreeScreen(this, target.model(), other -> target.get(other) != null, other -> {
				ParticleSettings settings = current();
				if (other != bone && target.get(other) == null) {
					target.add(other);
				}
				boolean copied = other != bone && target.get(other) != null;
				if (copied) {
					target.set(settings.withBone(other));
				}
				CopyTo.report(copied, target.model(), other);
				Compat.setScreen(this);
			})));
		copy.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.copy_to.particles")));
		copy.active = target.editable() && target.model() != null;
		return List.of(reset, copy);
	}

	/** Texture, on, glow; opacity and life; sizes and rotation; spin; how often they appear. */
	private void look(int left, int rowWidth) {
		ParticleSettings settings = current();
		float[] values = settings.values();
		int column = (rowWidth - 8) / 3;
		int row = nextRow();
		List<Integer> textures = new ArrayList<>();
		for (int i = 0; i < target.model().textures().size(); i++) {
			textures.add(i);
		}
		if (!textures.isEmpty()) {
			add(row, FlatCycle.of(left, 0, column, 20, Component.translatable("orbit_cosmetic.particles.texture"), textures,
				Math.max(0, settings.texture()), i -> Component.literal(ParticlesScreen.textureName(target, i)),
				i -> Component.translatable("orbit_cosmetic.particles.texture.tooltip"), i -> target.set(current().withTexture(i))));
		}
		add(row, FlatCycle.onOff(left + (column + 4), 0, column, 20, Component.translatable("orbit_cosmetic.particles.enabled"), settings.enabled(),
			Component.translatable("orbit_cosmetic.particles.enabled.tooltip"), value -> target.set(current().withEnabled(value))));
		add(row, FlatCycle.onOff(left + (column + 4) * 2, 0, column, 20, Component.translatable("orbit_cosmetic.particles.glow"), settings.glow(),
			Component.translatable("orbit_cosmetic.particles.glow.tooltip"), value -> target.set(current().withGlow(value))));

		row = nextRow();
		add(row, new ValueSlider(left, 0, column, 0, 1, 0.05, values[OPACITY],
			value -> Component.translatable("orbit_cosmetic.particles.opacity", Math.round(value * 100)), value -> set(OPACITY, value)));
		add(row, slider(left + (column + 4), 0, column, LIFETIME, 0.1, 10, 0.1, values, "lifetime"));
		add(row, slider(left + (column + 4) * 2, 0, column, FADE_OUT, 0, 10, 0.1, values, "fade_out"));

		row = nextRow();
		add(row, slider(left, 0, column, SIZE_START, 0, 16, 0.25, values, "size_start"));
		add(row, slider(left + (column + 4), 0, column, SIZE_END, 0, 16, 0.25, values, "size_end"));
		add(row, slider(left + (column + 4) * 2, 0, column, ROTATION, 0, ParticleSettings.MAX_ROTATION, 5, values, "rotation"));

		row = nextRow();
		add(row, slider(left, 0, column, SPIN_MIN, -720, 720, 5, values, "spin_min"));
		add(row, slider(left + (column + 4), 0, column, SPIN_MAX, -720, 720, 5, values, "spin_max"));

		row = nextRow();
		add(row, slider(left, 0, column, SPAWN_MIN, 1, 200, 1, values, "spawn_min"));
		add(row, slider(left + (column + 4), 0, column, SPAWN_MAX, 1, 200, 1, values, "spawn_max"));
		// An animated texture: a life as long as the animation, so each particle plays it once, start to end.
		float animation = animationSeconds();
		FlatButton sync = add(row, new FlatButton(left + (column + 4) * 2, 0, column, 20, Component.translatable("orbit_cosmetic.particles.sync_life"), null,
			FlatButton.Style.SECONDARY, b -> {
				set(LIFETIME, animationSeconds());
				rebuildWidgets();
			}));
		sync.setTooltip(Tooltip.create(animation > 0
			? Component.translatable("orbit_cosmetic.particles.sync_life.tooltip", number(animation))
			: Component.translatable("orbit_cosmetic.particles.sync_life.none")));
		sync.active = target.editable() && animation > 0;

		// When it spawns: always, or only / except while the wearer does some actions (contrails while gliding).
		row = nextRow();
		FlatButton when = add(row, WhenScreen.button(this, left, 0, rowWidth, () -> current().when(), condition -> target.set(current().withWhen(condition))));
		when.active = target.editable();
	}

	/** One row per kind, X, Y and Z side by side after the row's name. */
	private void motion(int left, int rowWidth) {
		float[] values = current().values();
		int axisColumn = (rowWidth - LABEL_WIDTH - 8) / 3;
		for (AxisRow kind : MOTION_ROWS) {
			int row = nextRow();
			text(row, left, 6, LABEL_WIDTH - 4, Component.translatable("orbit_cosmetic.particles.row." + kind.key));
			boolean offset = kind.value == OFFSET;
			for (int axis = 0; axis < 3; axis++) {
				int value = kind.value + axis;
				String axisName = "XYZ".substring(axis, axis + 1);
				ValueSlider slider = new ValueSlider(left + LABEL_WIDTH + axis * (axisColumn + 4), 0, axisColumn, offset ? 0 : -kind.range, kind.range, kind.step,
					values[value], v -> Component.literal(axisName + ": " + (offset ? "±" + number(v) + "px" : number(v))), v -> set(value, v));
				if (offset) {
					slider.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.particles.offset.tooltip")));
				}
				add(row, slider);
			}
		}
	}

	/** How long the particles' texture animation takes to play once, in seconds (0: not animated). */
	private float animationSeconds() {
		int texture = current().texture();
		dev.orbit.cosmetic.common.anim.TextureAnimation animation = dev.orbit.cosmetic.common.anim.TextureAnimation.of(target.textureAnimations(), texture);
		if (animation == null || texture < 0 || texture >= target.model().textures().size()) {
			return 0;
		}
		return Math.min(ParticleSettings.MAX_LIFETIME, animation.seconds(target.model().textures().get(texture)));
	}

	private ValueSlider slider(int x, int y, int width, int value, double min, double max, double step, float[] values, String key) {
		ValueSlider slider = new ValueSlider(x, y, width, min, max, step, values[value],
			v -> Component.translatable("orbit_cosmetic.particles." + key, number(v)), v -> set(value, v));
		if (key.equals("rotation")) {
			slider.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.particles.rotation.tooltip")));
		} else if (key.startsWith("spin")) {
			slider.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.particles.spin.tooltip")));
		} else if (key.startsWith("size")) {
			slider.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.particles.size.tooltip")));
		}
		return slider;
	}

	/** A slider value without trailing zeros: 2, 0.5, 0.25. */
	private static String number(double value) {
		String text = String.format(Locale.ROOT, "%.2f", value);
		text = text.contains(".") ? text.replaceAll("0+$", "").replaceAll("\\.$", "") : text;
		return text.equals("-0") ? "0" : text;
	}
}
