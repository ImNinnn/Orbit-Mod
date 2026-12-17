package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitSkin;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.model.ArmsPart;
import dev.orbit.cosmetic.common.model.BodyParts;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The Player tab of a cosmetic's settings, what it changes about the player wearing it: which of their own parts it
 * hides (drawing its own in their place), how big they look, how much their cape swings, and which parts of the
 * cosmetic only show with slim or with classic arms. A part the cosmetic draws nothing for (BodyParts#check) cannot be
 * hidden: the player's own part shows there.
 */
public final class PlayerPartsScreen extends EditorScreen {
	/** The arms of the player on the left: the player's own (null), slim or classic. Kept while the game runs. */
	private static Boolean shownArms;

	private final LocalCosmetic cosmetic;

	public PlayerPartsScreen(Screen parent, LocalCosmetic cosmetic) {
		super(Component.translatable("orbit_cosmetic.player_parts.title", cosmetic.displayName()),
			Component.translatable("orbit_cosmetic.player_parts.subtitle"), parent, EditorTarget.of(cosmetic), Tab.PLAYER);
		this.cosmetic = cosmetic;
	}

	@Override
	protected void build() {
		int left = left();
		int right = left + rowWidth();
		boolean editable = !cosmetic.isFeatured();

		heading(Component.translatable("orbit_cosmetic.player_parts.hide.title"));
		BodyParts.Check[] checks = cosmetic.model() == null ? null : BodyParts.check(cosmetic.model());
		for (Anchor part : BodyParts.PARTS) {
			boolean on = (cosmetic.hiddenSetting() & BodyParts.bit(part)) != 0;
			boolean valid = (cosmetic.hideableParts() & BodyParts.bit(part)) != 0;
			String check = checks == null ? "missing" : checks[part.ordinal()].name().toLowerCase(Locale.ROOT);
			Component state = Component.translatable("orbit_cosmetic.player_parts.state." + (on && valid ? "hidden" : valid ? "shown" : check));
			int row = nextRow();
			// Yellow: hidden in the settings, but it cannot be (the player's own part shows).
			text(row, left, 1, rowWidth() - 114, Component.translatable("orbit_cosmetic.body_part.part." + part.name().toLowerCase(Locale.ROOT)));
			text(row, left, 11, rowWidth() - 114, state.copy().withStyle(on && !valid ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
			FlatButton toggle = add(row, FlatCycle.onOff(right - 110, 0, 110, 20, Component.translatable("orbit_cosmetic.player_parts.hide"), on,
				Component.translatable("orbit_cosmetic.player_parts.hide.tooltip"), value -> {
					OrbitClient.get().library().setHidden(cosmetic, part, value);
					rebuildWidgets();
				}));
			// Turning it off stays possible even when it cannot be hidden (the setting is then useless).
			toggle.active = editable && (valid || on);
			if (!valid && checks != null) {
				toggle.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.player_parts.check." + check)));
			}
		}

		heading(Component.translatable("orbit_cosmetic.player_parts.look"));
		int row = nextRow();
		int half = (rowWidth() - 4) / 2;
		// How big the player looks with it (only the look: not the hitbox or the camera).
		ValueSlider size = add(row, new ValueSlider(left, 0, half, BodyParts.MIN_SCALE, BodyParts.MAX_SCALE, 0.05, cosmetic.bodyScale(),
			value -> Component.translatable("orbit_cosmetic.player_parts.scale", String.format(Locale.ROOT, "%.2f", value)),
			value -> OrbitClient.get().library().setBodyScale(cosmetic, (float) value)));
		size.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.player_parts.scale.tooltip")));
		size.active = editable;
		ValueSlider cape = add(row, new ValueSlider(left + half + 4, 0, half, 0, 1, 0.05, cosmetic.capeMovement(),
			value -> value < 0.01 ? Component.translatable("orbit_cosmetic.player_parts.cape.off")
				: Component.translatable("orbit_cosmetic.player_parts.cape", Math.round(value * 100)),
			value -> OrbitClient.get().library().setCapeMovement(cosmetic, (float) value)));
		cape.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.player_parts.cape.tooltip")));
		cape.active = editable;

		armsRows(left, right, editable);
		paragraph(Component.translatable("orbit_cosmetic.player_parts.help"));
	}

	/** The parts for slim or for classic arms only, and the arms of the player on the left. */
	private void armsRows(int left, int right, boolean editable) {
		heading(Component.translatable("orbit_cosmetic.player_parts.arms"));
		List<ArmsPart> parts = cosmetic.armsParts();
		int row = nextRow();
		int half = (rowWidth() - 4) / 2;
		FlatButton add = add(row, new FlatButton(left, 0, half, 20, Component.translatable("orbit_cosmetic.player_parts.arms.add"), "plus", FlatButton.Style.SECONDARY,
			b -> Compat.setScreen(new PartTreeScreen(this, cosmetic.model(), unit -> armsOf(unit) != null, unit -> {
				OrbitClient.get().library().setArms(cosmetic, unit, armsOf(unit) == null ? Boolean.TRUE : armsOf(unit));
				Compat.setScreen(this);
			}, true))));
		add.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.player_parts.arms.tooltip")));
		add.active = editable && cosmetic.model() != null && parts.size() < ArmsPart.MAX_PER_COSMETIC;
		add(row, FlatCycle.of(left + half + 4, 0, half, 20, Component.translatable("orbit_cosmetic.player_parts.arms.preview"), Arrays.asList(null, true, false), shownArms,
			slim -> Component.translatable(slim == null ? "orbit_cosmetic.player_parts.arms.own" : armsKey(slim)),
			slim -> Component.translatable("orbit_cosmetic.player_parts.arms.preview.tooltip"), slim -> {
				shownArms = slim;
				showArms();
			}));
		showArms();
		int bones = cosmetic.model() == null ? 0 : cosmetic.model().bones().size();
		if (parts.isEmpty()) {
			paragraph(Component.translatable("orbit_cosmetic.player_parts.arms.empty"));
		}
		for (ArmsPart part : parts) {
			int unit = part.unit();
			int partRow = nextRow();
			boolean named = unit < bones && ArmsPart.byName(cosmetic.model().bones().get(unit).name()) != null;
			name(partRow, PartTreeScreen.path(cosmetic.model(), unit), named ? Component.translatable("orbit_cosmetic.player_parts.arms.named") : null, rowWidth() - 172);
			add(partRow, FlatCycle.of(right - 168, 0, 104, 20, Component.empty(), List.of(true, false), part.slim(), slim -> Component.translatable(armsKey(slim)),
				slim -> Component.translatable("orbit_cosmetic.player_parts.arms.tooltip"), slim -> OrbitClient.get().library().setArms(cosmetic, unit, slim))).active = editable;
			add(partRow, new FlatButton(right - 60, 0, 60, 20, Component.translatable("orbit_cosmetic.physics.remove"), null, FlatButton.Style.SECONDARY, b -> {
				OrbitClient.get().library().setArms(cosmetic, unit, null);
				rebuildWidgets();
			})).active = editable;
		}
	}

	private static String armsKey(boolean slim) {
		return slim ? "orbit_cosmetic.player_parts.arms.slim" : "orbit_cosmetic.player_parts.arms.classic";
	}

	/** Gives the player on the left the arms chosen. */
	private void showArms() {
		OrbitSkin own = OrbitClient.get().menuSkin();
		preview.setSkin(shownArms == null || own.slim() == shownArms ? null : own.withBody(own.texture(), shownArms));
	}

	/** Which arms a group or element (see ArmorPart#unit) shows with, or null for both. */
	private Boolean armsOf(int unit) {
		for (ArmsPart part : cosmetic.armsParts()) {
			if (part.unit() == unit) {
				return part.slim();
			}
		}
		return null;
	}
}
