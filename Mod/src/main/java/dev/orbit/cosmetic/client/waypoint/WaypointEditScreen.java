package dev.orbit.cosmetic.client.waypoint;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.map.WorldMapScreen;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.ColorRow;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Hotspot;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.ui.Theme;
import dev.orbit.settings.input.OrbitKey;
import dev.orbit.cosmetic.common.waypoint.Waypoint;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** A waypoint's name, place and colour, whether the party sees it, and whether it is a temporary one. */
public final class WaypointEditScreen extends OrbitScreen {
	private static final int W = 250;
	private static final int H = 188;

	private final Waypoint waypoint;
	private final boolean added;
	private final EditBox[] boxes = new EditBox[4];
	private ColorRow color;
	private FlatButton save;
	private boolean shared;
	private boolean temporary;
	private Hotspot sharedSwitch;
	private Hotspot temporarySwitch;

	public WaypointEditScreen(@Nullable Screen parent, Waypoint waypoint, boolean added) {
		super(Component.translatable(added ? "orbit_cosmetic.waypoints.new" : "orbit_cosmetic.waypoints.edit"), parent);
		this.waypoint = waypoint;
		this.added = added;
		this.shared = waypoint.shared;
		this.temporary = waypoint.temporary;
	}

	@Override
	protected boolean animatesOpening() {
		return true;
	}

	/** Opened from the map: in front of it, not instead of it. */
	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		WorldMapScreen map = WorldMapScreen.under(parent);
		if (map == null) {
			super.drawBackground(graphics, mouseX, mouseY, partialTick);
		} else {
			map.drawUnder(graphics, width, height, partialTick);
		}
	}

	@Override
	public void onClose() {
		if (parent instanceof WorldMapScreen) {
			// The map is there already: nothing slides in.
			nextInPlace();
		}
		super.onClose();
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected int[] panel() {
		return new int[] {(width - W) / 2, (height - H) / 2, W, H};
	}

	private EditBox field(int index, int x, int y, int w, String key, String value, int length) {
		EditBox box = new EditBox(font, x + 4, y, w - 8, 10, Component.translatable(key));
		box.setBordered(false);
		box.setMaxLength(length);
		box.setTextColor(Theme.TEXT);
		box.setValue(boxes[index] != null ? boxes[index].getValue() : value);
		boxes[index] = addRenderableWidget(box);
		return box;
	}

	@Override
	protected void init() {
		int[] panel = panel();
		int x = panel[0] + 10;
		int w = W - 20;
		field(0, x, panel[1] + 38, w, "orbit_cosmetic.waypoints.name", waypoint.name, 48);
		int third = (w - 12) / 3;
		field(1, x, panel[1] + 72, third, "orbit_cosmetic.waypoints.x", String.valueOf(waypoint.x), 9);
		field(2, x + third + 6, panel[1] + 72, third, "orbit_cosmetic.waypoints.y", waypoint.floating ? "~" : String.valueOf(waypoint.y), 9);
		field(3, x + 2 * (third + 6), panel[1] + 72, third, "orbit_cosmetic.waypoints.z", String.valueOf(waypoint.z), 9);
		int chosen = color == null ? waypoint.color : color.color();
		color = new ColorRow(font, x, panel[1] + 94, chosen, Waypoints.COLORS, picked -> {
		}, this::addRenderableWidget);
		sharedSwitch = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.waypoints.shared"), h -> shared = !shared));
		sharedSwitch.place(x, panel[1] + 120, w, 16);
		temporarySwitch = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.waypoints.temporary"), h -> temporary = !temporary));
		temporarySwitch.place(x, panel[1] + 138, w, 16);
		int half = (w - 4) / 2;
		addRenderableWidget(new FlatButton(x, panel[1] + H - 26, half, 18, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
		save = addRenderableWidget(new FlatButton(x + half + 4, panel[1] + H - 26, half, 18, CommonComponents.GUI_DONE, null, FlatButton.Style.PRIMARY, b -> save()));
		setInitialFocus(boxes[0]);
	}

	private static @Nullable Integer number(String text) {
		try {
			int value = Integer.parseInt(text.strip());
			return Math.abs(value) <= 30_000_000 ? value : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** "~": wherever the ground is, once it is seen. */
	private boolean floating() {
		return boxes[2].getValue().strip().equals("~");
	}

	private boolean valid() {
		return !boxes[0].getValue().isBlank() && number(boxes[1].getValue()) != null && (floating() || number(boxes[2].getValue()) != null) && number(boxes[3].getValue()) != null;
	}

	private void save() {
		if (!valid()) {
			return;
		}
		waypoint.name = boxes[0].getValue().strip();
		waypoint.x = number(boxes[1].getValue());
		waypoint.floating = floating();
		if (!waypoint.floating) {
			waypoint.y = number(boxes[2].getValue());
		}
		waypoint.z = number(boxes[3].getValue());
		waypoint.color = color.color();
		waypoint.shared = shared;
		waypoint.temporary = temporary;
		if (added) {
			Waypoints.add(waypoint);
		} else {
			Waypoints.save();
		}
		onClose();
	}

	@Override
	public boolean keyPressed(OrbitKey event) {
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			save();
			return true;
		}
		return super.keyPressed(event);
	}

	private void drawSwitch(OrbitGraphics graphics, Hotspot line, boolean on) {
		graphics.text(font, Theme.clip(font, line.getMessage(), line.getWidth() - 30), line.getX(), line.getY() + 4, line.isHovered() ? Theme.TEXT : Theme.MUTED, false);
		Theme.toggleSwitch(graphics, line.getRight() - 22, line.getY() + 2, on);
		line.drawFocus(graphics);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] panel = panel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		graphics.text(font, title, panel[0] + 8, panel[1] + 8, Theme.TEXT, false);
		String where = Waypoints.dimensionName(waypoint.dimension);
		graphics.text(font, where, panel[0] + W - 8 - font.width(where), panel[1] + 8, Theme.FAINT, false);
		for (EditBox box : boxes) {
			graphics.text(font, box.getMessage(), box.getX() - 4, box.getY() - 14, Theme.MUTED, false);
			graphics.fill(box.getX() - 4, box.getY() - 4, box.getX() + box.getWidth() + 4, box.getY() + 14, Theme.PANEL_2);
			graphics.outline(box.getX() - 4, box.getY() - 4, box.getWidth() + 8, 18, box.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		}
		color.draw(graphics);
		drawSwitch(graphics, sharedSwitch, shared);
		drawSwitch(graphics, temporarySwitch, temporary);
		save.active = valid();
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
