package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gui.preview.PreviewBatch;
import dev.orbit.cosmetic.client.gui.preview.PreviewModel;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * The player beside every tab of the editor: it wears the cosmetic (or plays the emote) and moves at the speed set
 * with the sliders under it, so movement physics and animations react; the grid behind it scrolls the other way, a
 * block per square, to show how fast it goes. Drag it to turn it, use the mouse wheel over it to zoom in on a place
 * (and drag up and down to move there). The speeds and the view are kept while the game runs, from one screen to the
 * next.
 */
final class MotionPreview {
	private static final int SLIDER_HEIGHT = 22;
	private static final int SLIDERS = 3;
	private static final int LINE = 0x24FFFFFF;

	/** Blocks per second: forward (negative is backward), to the right, up. */
	private static final double[] speeds = new double[SLIDERS];
	private static final String[] KEYS = {"forward", "sideways", "up"};
	private static final double[] RANGES = {12, 8, 12};

	private final EditorTarget target;
	private final PreviewModel model = new PreviewModel();
	/** The view: how far the player is turned, how many times bigger it is, and how far down it is moved. */
	private static float yaw = 60;
	private static double zoom = 1;
	private static double panY;
	private static final double MOST_ZOOM = 8;
	private boolean dragging;
	/** How far the grid has scrolled (GUI pixels), and when it last did (menu time, ticks). */
	private double scrollX;
	private double scrollY;
	private double lastTime = Double.NaN;
	private int x;
	private int y;
	private int width;
	private int height;

	MotionPreview(EditorTarget target) {
		this.target = target;
	}

	/** What the player wears for armor parts (the Armor tab's test outfit); null draws them as modelled. */
	void setEquipment(dev.orbit.cosmetic.common.armor.ArmorWorn value) {
		model.setEquipment(value);
	}

	/** The skin it has (null: the player's own). */
	void setSkin(dev.orbit.cosmetic.client.gfx.OrbitSkin skin) {
		model.setSkin(skin);
	}

	/** Width of the column for a screen this wide. */
	static int widthFor(int screenWidth) {
		return Clamp.clamp(screenWidth / 4, 90, 150);
	}

	/** Places the column (the player, then the sliders under it) and returns the sliders. */
	List<ValueSlider> layout(int x, int y, int width, int height) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height - SLIDERS * SLIDER_HEIGHT;
		ValueSlider[] sliders = new ValueSlider[SLIDERS];
		for (int i = 0; i < SLIDERS; i++) {
			int axis = i;
			sliders[i] = new ValueSlider(x, y + this.height + 2 + i * SLIDER_HEIGHT, width, -RANGES[i], RANGES[i], 0.1, speeds[i],
				value -> Component.translatable("orbit_cosmetic.physics.preview." + KEYS[axis], String.format(Locale.ROOT, "%.1f", value)),
				value -> speeds[axis] = value);
			sliders[i].setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.physics.preview.tooltip")));
		}
		return List.of(sliders);
	}

	void extract(OrbitGraphics graphics, float partialTick) {
		Theme.panel(graphics, x, y, width, height);
		target.preview(model);
		model.setMoving(speeds[0], speeds[1], speeds[2]);
		// Zoomed in, the player is fitted in a bigger box around the same middle; what reaches out is cut off.
		float boxW = width - 12;
		float boxH = height - 12;
		panY = Clamp.clamp(panY, -boxH * (zoom - 1) / 2 - boxH * 0.3, boxH * (zoom - 1) / 2 + boxH * 0.3);
		PreviewBatch.Entry entry = model.entryIn(6 - (float) (boxW * (zoom - 1) / 2), 6 - (float) (boxH * (zoom - 1) / 2) + (zoom > 1 ? (float) panY : 0),
			(float) (boxW * zoom), (float) (boxH * zoom), yaw, 0, partialTick, true);

		// The ground goes by the other way: the player's movement as seen on screen, in blocks of entry.size() pixels.
		double time = OrbitClient.get().menuTime();
		double seconds = Double.isNaN(lastTime) ? 0 : Clamp.clamp((time - lastTime) / 20, 0, 0.1);
		lastTime = time;
		double turn = Math.toRadians(yaw);
		double screenX = -speeds[0] * Math.sin(turn) - speeds[1] * Math.cos(turn);
		scrollX = (scrollX - screenX * entry.size() * seconds) % entry.size();
		scrollY = (scrollY + speeds[2] * entry.size() * seconds) % entry.size();
		grid(graphics, entry.size());

		PreviewBatch.panel(graphics, x + 1, y + 1, x + width - 1, y + height - 1, List.of(entry));
	}

	/** Lines a block apart, shifted by the scroll, inside the box. */
	private void grid(OrbitGraphics graphics, float block) {
		if (block < 4) {
			return;
		}
		int x0 = x + 1;
		int y0 = y + 1;
		int x1 = x + width - 1;
		int y1 = y + height - 1;
		for (double lineX = x0 + Math.floorMod((long) Math.floor(scrollX), (long) Math.max(1, Math.round(block))); lineX < x1; lineX += block) {
			graphics.fill((int) lineX, y0, (int) lineX + 1, y1, LINE);
		}
		for (double lineY = y0 + Math.floorMod((long) Math.floor(scrollY), (long) Math.max(1, Math.round(block))); lineY < y1; lineY += block) {
			graphics.fill(x0, (int) lineY, x1, (int) lineY + 1, LINE);
		}
	}

	boolean mouseClicked(double mouseX, double mouseY) {
		dragging = Theme.inside(mouseX, mouseY, x, y, width, height);
		return dragging;
	}

	/** Zooms in or out with the mouse wheel, keeping what is under the mouse there; false when it is not over the player. */
	boolean wheel(double mouseX, double mouseY, double amount) {
		if (!Theme.inside(mouseX, mouseY, x, y, width, height)) {
			return false;
		}
		double next = Clamp.clamp(zoom * Math.pow(1.2, amount), 1, MOST_ZOOM);
		double from = mouseY - (y + height / 2.0);
		panY = next == 1 ? 0 : from - (from - panY) * next / zoom;
		zoom = next;
		return true;
	}

	boolean mouseDragged(double dx, double dy) {
		if (dragging) {
			yaw = (yaw - (float) dx * 2.5F) % 360;
			if (zoom > 1) {
				panY += dy;
			}
		}
		return dragging;
	}

	void mouseReleased() {
		dragging = false;
	}
}
