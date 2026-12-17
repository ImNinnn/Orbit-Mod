package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.anim.AnimationClip;
import dev.orbit.cosmetic.common.anim.AnimationSettings;
import dev.orbit.cosmetic.common.anim.AnimationTrigger;
import dev.orbit.cosmetic.common.anim.LoopMode;
import dev.orbit.cosmetic.common.anim.TextureAnimation;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The Animations tab of a cosmetic's settings: assigns each animation to a player state and sets how it plays.
 * Animations named after a state (IDLE, WALK, SPRINT, ...) start out assigned to it; others start unassigned. Under
 * them, each texture can be animated like Blockbench's animated textures: frames stacked in the image, with their
 * size and how long each shows. For an emote, which plays its own animations, only the textures (its Textures tab).
 */
public final class AnimationSettingsScreen extends EditorScreen {
	private final @Nullable LocalCosmetic cosmetic;

	public AnimationSettingsScreen(Screen parent, LocalCosmetic cosmetic) {
		this(parent, EditorTarget.of(cosmetic));
	}

	AnimationSettingsScreen(Screen parent, EditorTarget target) {
		super(Component.translatable(target.cosmetic() != null ? "orbit_cosmetic.animations.title" : "orbit_cosmetic.textures.tab_title", target.name()),
			Component.translatable(target.cosmetic() != null ? "orbit_cosmetic.animations.subtitle" : "orbit_cosmetic.textures.subtitle"), parent, target,
			target.cosmetic() != null ? Tab.ANIMATIONS : Tab.TEXTURES);
		this.cosmetic = target.cosmetic();
	}

	/** The model's textures that can be animated (not the wearer's skin). */
	private List<Integer> textures() {
		List<Integer> result = new java.util.ArrayList<>();
		if (target.model() != null) {
			for (int i = 0; i < target.model().textures().size(); i++) {
				if (!target.model().textures().get(i).isSkinSlot()) {
					result.add(i);
				}
			}
		}
		return result;
	}

	private static List<Integer> divisors(int value) {
		List<Integer> result = new java.util.ArrayList<>();
		for (int i = 1; i <= value; i++) {
			if (value % i == 0) {
				result.add(i);
			}
		}
		return result;
	}

	private TextureAnimation animation(int texture) {
		var image = target.model().textures().get(texture);
		return target.textureAnimations().stream().filter(animation -> animation.texture() == texture).findFirst()
			.orElse(new TextureAnimation(texture, image.width(), image.height(), Math.max(1, image.frameTime())));
	}

	/** A texture's rows: its name, then frame width, frame height (the whole image: not animated) and time per frame. */
	private void textureRow(int texture, int left, int columnWidth) {
		var image = target.model().textures().get(texture);
		TextureAnimation current = animation(texture);
		heading(Component.translatable("orbit_cosmetic.textures.title", image.name())
			.append(Component.literal("  " + image.width() + "x" + image.height()).withStyle(ChatFormatting.DARK_GRAY)));
		int row = nextRow();
		add(row, FlatCycle.of(left, 0, columnWidth, 20, Component.translatable("orbit_cosmetic.textures.frame_width.label"), divisors(image.width()), current.frameWidth(),
			w -> Component.translatable("orbit_cosmetic.textures.frame_width", w), w -> Component.translatable("orbit_cosmetic.textures.frame_width.tooltip"),
			w -> {
				target.setTextureAnimation(texture, w, current.frameHeight(), current.frameTicks());
				rebuildWidgets();
			})).active = target.editable();
		add(row, FlatCycle.of(left + columnWidth + 4, 0, columnWidth, 20, Component.translatable("orbit_cosmetic.textures.frame_height.label"), divisors(image.height()),
			current.frameHeight(),
			h -> h == image.height() ? Component.translatable("orbit_cosmetic.textures.not_animated")
				: Component.translatable("orbit_cosmetic.textures.frame_height", h, image.height() / h),
			h -> Component.translatable("orbit_cosmetic.textures.frame_height.tooltip"),
			h -> {
				target.setTextureAnimation(texture, current.frameWidth(), h, current.frameTicks());
				rebuildWidgets();
			})).active = target.editable();
		add(row, new ValueSlider(left + (columnWidth + 4) * 2, 0, columnWidth, 1, 40, 1, current.frameTicks(),
			value -> Component.translatable("orbit_cosmetic.textures.speed", (int) value, String.format(Locale.ROOT, "%.2f", value / 20)),
			value -> {
				TextureAnimation now = animation(texture);
				target.setTextureAnimation(texture, now.frameWidth(), now.frameHeight(), (int) value);
			})).active = target.editable();
	}

	@Override
	protected void build() {
		List<AnimationClip> clips = cosmetic == null || target.model() == null ? List.of() : target.model().animations();
		List<AnimationSettings> settings = cosmetic == null ? List.of() : cosmetic.animationSettings();
		List<Integer> textures = textures();
		int left = left();
		int columnWidth = (rowWidth() - 8) / 3;
		if (clips.isEmpty()) {
			paragraph(Component.translatable(cosmetic != null ? "orbit_cosmetic.animations.none" : textures.isEmpty() ? "orbit_cosmetic.textures.none" : "orbit_cosmetic.textures.help"));
		}
		for (int index = 0; index < clips.size(); index++) {
			AnimationClip clip = clips.get(index);
			heading(Component.literal(clip.name()).append(Component.literal(String.format(Locale.ROOT, "  %.2fs", clip.length())).withStyle(ChatFormatting.DARK_GRAY)));
			int first = nextRow();
			int second = nextRow();
			int y = 0;
			int y2 = 0;
			AnimationSettings current = settings.get(index);
			int i = index;

			boolean random = current.trigger() == AnimationTrigger.RANDOM;
			// There are many triggers (Figura's EZAnims states): they are picked from a list.
			FlatButton trigger = add(first, new FlatButton(left, y, random ? columnWidth : columnWidth * 2 + 4, 20,
				Component.translatable("orbit_cosmetic.animations.trigger").append(": ").append(current.trigger().id()), null, FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new TriggerPickScreen(this, cosmetic.animationSettings().get(i).trigger(), value -> {
					update(i, cosmetic.animationSettings().get(i).withTrigger(value));
					rebuildWidgets();
				}))));
			trigger.setTooltip(Tooltip.create(TriggerPickScreen.describe(current.trigger())));
			if (random) {
				// Random animations always play once per occurrence; the wait range replaces the mode.
				add(first, new ValueSlider(left + columnWidth + 4, y, columnWidth, 0, 120, 0.5, current.minWait(),
					value -> Component.translatable("orbit_cosmetic.animations.min_wait", formatSeconds(value)),
					value -> update(i, cosmetic.animationSettings().get(i).withMinWait((float) value))));
				add(first, new ValueSlider(left + (columnWidth + 4) * 2, y, columnWidth, 0, 120, 0.5, current.maxWait(),
					value -> Component.translatable("orbit_cosmetic.animations.max_wait", formatSeconds(value)),
					value -> update(i, cosmetic.animationSettings().get(i).withMaxWait((float) value))));
			} else {
				add(first, FlatCycle.of(left + (columnWidth + 4) * 2, y, columnWidth, 20, Component.translatable("orbit_cosmetic.animations.loop"),
					List.of(LoopMode.values()), current.loop(),
					m -> Component.translatable("orbit_cosmetic.loop." + m.name().toLowerCase(Locale.ROOT)),
					m -> Component.translatable("orbit_cosmetic.loop." + m.name().toLowerCase(Locale.ROOT) + ".tooltip"),
					value -> update(i, cosmetic.animationSettings().get(i).withLoop(value))));
			}

			add(second, new ValueSlider(left, y2, columnWidth, AnimationSettings.MIN_SPEED, AnimationSettings.MAX_SPEED, 0.05, current.speed(),
				value -> Component.translatable("orbit_cosmetic.animations.speed", String.format(Locale.ROOT, "%.2f", value)),
				value -> update(i, cosmetic.animationSettings().get(i).withSpeed((float) value))));
			add(second, new ValueSlider(left + columnWidth + 4, y2, columnWidth, 0, AnimationSettings.MAX_PRIORITY, 1, current.priority(),
				value -> Component.translatable("orbit_cosmetic.animations.priority", (int) value),
				value -> update(i, cosmetic.animationSettings().get(i).withPriority((int) value))));
			add(second, FlatCycle.onOff(left + (columnWidth + 4) * 2, y2, columnWidth, 20, Component.translatable("orbit_cosmetic.animations.interrupt"), current.interrupt(),
				Component.translatable("orbit_cosmetic.animations.interrupt.tooltip"),
				value -> update(i, cosmetic.animationSettings().get(i).withInterrupt(value))));
		}

		for (int texture : textures) {
			textureRow(texture, left, columnWidth);
		}
	}

	@Override
	protected List<FlatButton> footer() {
		FlatButton reset = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.animations.reset"), null, FlatButton.Style.SECONDARY, b -> {
			if (cosmetic != null) {
				OrbitClient.get().library().resetAnimationSettings(cosmetic);
			}
			target.resetTextureAnimations();
			rebuildWidgets();
		});
		reset.active = target.editable() || cosmetic != null;
		return List.of(reset);
	}

	private static String formatSeconds(double seconds) {
		return String.format(Locale.ROOT, seconds % 1 == 0 ? "%.0f" : "%.1f", seconds);
	}

	private void update(int index, AnimationSettings settings) {
		OrbitClient.get().library().setAnimationSettings(cosmetic, index, settings);
	}
}
