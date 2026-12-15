package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gui.preview.PreviewBatch;
import dev.orbit.cosmetic.client.gui.preview.PreviewModel;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.model.BodyParts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.Locale;

/**
 * The Player tab of a cosmetic's settings: which of the player's own parts it hides (drawing its own in their place)
 * and how big the player looks, next to a player wearing it. A part the cosmetic draws nothing for (BodyParts#check)
 * cannot be hidden: the player's own part shows there.
 */
public final class PlayerPartsScreen extends OrbitScreen {
	private static final int ROW_HEIGHT = 24;
	private static final int TOP = SettingsTabs.HEIGHT + 44;

	private final LocalCosmetic cosmetic;
	private final PreviewModel preview = new PreviewModel();
	private float previewYaw = 25;
	private boolean dragging;

	public PlayerPartsScreen(Screen parent, LocalCosmetic cosmetic) {
		super(Component.translatable("orbit_cosmetic.player_parts.title", cosmetic.displayName()), parent);
		this.cosmetic = cosmetic;
	}

	private int previewWidth() {
		return MotionPreview.widthFor(width);
	}

	private int rowWidth() {
		return Math.min(320, width - 10 - previewWidth() - 8 - 10);
	}

	private int left() {
		int free = width - 10 - previewWidth() - 8 - 10;
		return 10 + previewWidth() + 8 + Math.max(0, (free - rowWidth()) / 2);
	}

	@Override
	protected void init() {
		SettingsTabs.buttons(width, SettingsTabs.PLAYER, parent, cosmetic).forEach(this::addRenderableWidget);
		BodyParts.Check[] checks = cosmetic.model() == null ? null : BodyParts.check(cosmetic.model());
		int rowWidth = rowWidth();
		int left = left();
		int y = TOP;
		for (Anchor part : BodyParts.PARTS) {
			boolean on = (cosmetic.hiddenSetting() & BodyParts.bit(part)) != 0;
			boolean valid = (cosmetic.hideableParts() & BodyParts.bit(part)) != 0;
			FlatButton toggle = addRenderableWidget(FlatCycle.onOff(left + rowWidth - 110, y, 110, 20, Component.translatable("orbit_cosmetic.player_parts.hide"), on,
				Component.translatable("orbit_cosmetic.player_parts.hide.tooltip"), value -> {
					OrbitClient.get().library().setHidden(cosmetic, part, value);
					rebuildWidgets();
				}));
			// Turning it off stays possible even when it cannot be hidden (the setting is then useless).
			toggle.active = !cosmetic.isFeatured() && (valid || on);
			if (!valid && checks != null) {
				toggle.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.player_parts.check." + checks[part.ordinal()].name().toLowerCase(Locale.ROOT))));
			} else if (cosmetic.isFeatured()) {
				toggle.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.particles.featured")));
			}
			y += ROW_HEIGHT;
		}
		// How big the player looks with it (only the look: not the hitbox or the camera).
		ValueSlider size = addRenderableWidget(new ValueSlider(left, y + 2, rowWidth, BodyParts.MIN_SCALE, BodyParts.MAX_SCALE, 0.05, cosmetic.bodyScale(),
			value -> Component.translatable("orbit_cosmetic.player_parts.scale", String.format(Locale.ROOT, "%.2f", value)),
			value -> OrbitClient.get().library().setBodyScale(cosmetic, (float) value)));
		size.active = !cosmetic.isFeatured();
		size.setTooltip(Tooltip.create(Component.translatable(cosmetic.isFeatured() ? "orbit_cosmetic.particles.featured" : "orbit_cosmetic.player_parts.scale.tooltip")));
		addRenderableWidget(new FlatButton(width / 2 - 75, height - 28, 150, 20, CommonComponents.GUI_DONE, null, FlatButton.Style.SECONDARY, b -> onClose()));
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		dragging = Theme.inside(event.x(), event.y(), 10, SettingsTabs.HEIGHT + 4, previewWidth(), height - 34 - SettingsTabs.HEIGHT - 4);
		return dragging;
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		if (dragging) {
			previewYaw = (previewYaw - (float) dx * 2.5F) % 360;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		int previewX = 10;
		int previewY = SettingsTabs.HEIGHT + 4;
		int previewW = previewWidth();
		int previewH = height - 34 - previewY;
		Theme.panel(graphics, previewX, previewY, previewW, previewH);
		preview.setWorn(cosmetic.isUsable() ? List.of(cosmetic.toEquipped()) : List.of());
		PreviewBatch.panel(graphics, previewX + 1, previewY + 1, previewX + previewW - 1, previewY + previewH - 1,
			List.of(preview.entryIn(4, 4, previewW - 10, previewH - 10, previewYaw, 0, partialTick)));

		int rowWidth = rowWidth();
		int left = left();
		int center = left + rowWidth / 2;
		graphics.centeredText(font, Theme.clip(font, title, rowWidth), center, SettingsTabs.HEIGHT + 8, Theme.TEXT);
		graphics.centeredText(font, Theme.clip(font, Component.translatable("orbit_cosmetic.player_parts.subtitle").withStyle(ChatFormatting.GRAY), rowWidth),
			center, SettingsTabs.HEIGHT + 22, Theme.TEXT);
		BodyParts.Check[] checks = cosmetic.model() == null ? null : BodyParts.check(cosmetic.model());
		int y = TOP;
		for (Anchor part : BodyParts.PARTS) {
			graphics.text(font, Component.translatable("orbit_cosmetic.body_part.part." + part.name().toLowerCase(Locale.ROOT)), left, y + 1, Theme.TEXT, false);
			boolean on = (cosmetic.hiddenSetting() & BodyParts.bit(part)) != 0;
			boolean valid = (cosmetic.hideableParts() & BodyParts.bit(part)) != 0;
			String state = on && valid ? "hidden" : valid ? "shown" : checks == null ? "missing" : checks[part.ordinal()].name().toLowerCase(Locale.ROOT);
			// Yellow: hidden in the settings, but it cannot be (the player's own part shows).
			graphics.text(font, Theme.clip(font, Component.translatable("orbit_cosmetic.player_parts.state." + state), rowWidth - 120), left, y + 11,
				on && !valid ? Theme.YELLOW : Theme.MUTED, false);
			y += ROW_HEIGHT;
		}
		y += 28;
		for (FormattedCharSequence line : font.split(Component.translatable("orbit_cosmetic.player_parts.help").withStyle(ChatFormatting.GRAY), rowWidth)) {
			if (y + 9 > height - 32) {
				break;
			}
			graphics.text(font, line, left, y, Theme.TEXT, false);
			y += 10;
		}
	}
}
