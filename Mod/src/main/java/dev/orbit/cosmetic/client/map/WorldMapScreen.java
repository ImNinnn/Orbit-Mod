package dev.orbit.cosmetic.client.map;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.OrbitKeys;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.waypoint.Waypoints;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** The world map (N): dragged with the mouse, zoomed with the wheel towards the pointer. */
public final class WorldMapScreen extends OrbitScreen {
	private static final int BUTTON = 20;
	/** How large blocks were the last time. */
	private static double lastScale = 4;

	static {
		FlatButton.drawnIcon("@you", (graphics, x, y, color) -> MapView.arrow(graphics, x + 4.5, y + 4.5, 180, color));
		FlatButton.drawnIcon("@minus", (graphics, x, y, color) -> graphics.fill(x + 1, y + 4, x + 8, y + 5, color));
	}

	private final MapView view = new MapView();
	/** Where the zoom is going, and the place on the screen that stays where it is meanwhile. */
	private double wantedScale = lastScale;
	private double anchorX;
	private double anchorY;
	private long drawnAt;
	private boolean dragging;
	private boolean placed;
	/** Another dimension being looked at (its folder's name), or null for the one the player is in. */
	private @Nullable String elsewhere;

	public WorldMapScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.map.title"), parent);
		view.scale = lastScale;
	}

	@Override
	protected boolean animatesOpening() {
		return false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private WorldMap.@Nullable Dimension dimension() {
		return elsewhere == null ? WorldMap.here() : WorldMap.open(elsewhere);
	}

	/** The player's place, or null while another dimension is looked at. */
	private double @Nullable [] self() {
		LocalPlayer player = minecraft.player;
		return player == null || elsewhere != null ? null : new double[] {player.getX(), player.getZ()};
	}

	@Override
	protected void init() {
		view.place(0, 0, width, height);
		if (!placed) {
			placed = true;
			toPlayer();
		}
		int x = 6;
		boolean words = width >= 560;
		x = button(x, words, "@you", "return", FlatButton.Style.SECONDARY, b -> {
			if (elsewhere != null) {
				elsewhere = null;
				rebuildWidgets();
			}
			toPlayer();
		});
		button(x, words, "web", "dimension", FlatButton.Style.SECONDARY, this::pickDimension);
		int right = width - BUTTON - 6;
		addRenderableWidget(FlatButton.icon(right, height - 6 - BUTTON, BUTTON, "@minus", Component.translatable("orbit_cosmetic.map.zoom_out"), FlatButton.Style.SECONDARY, b -> zoom(-2, width / 2.0, height / 2.0)));
		addRenderableWidget(FlatButton.icon(right, height - 6 - 2 * BUTTON - 3, BUTTON, "plus", Component.translatable("orbit_cosmetic.map.zoom_in"), FlatButton.Style.SECONDARY, b -> zoom(2, width / 2.0, height / 2.0)));
	}

	/** A button of the top row (with its words where they fit); where the next one goes. */
	private int button(int x, boolean words, String icon, String name, FlatButton.Style style, java.util.function.Consumer<FlatButton> action) {
		Component label = Component.translatable("orbit_cosmetic.map." + name);
		FlatButton button = words ? new FlatButton(x, 6, font.width(label) + 26, BUTTON, label, icon, style, action) : FlatButton.icon(x, 6, BUTTON, icon, label, style, action);
		addRenderableWidget(button);
		return x + button.getWidth() + 3;
	}

	private void toPlayer() {
		LocalPlayer player = minecraft.player;
		if (player != null) {
			view.x = player.getX();
			view.z = player.getZ();
		}
	}

	private void pickDimension(FlatButton from) {
		List<String> all = WorldMap.dimensions();
		if (all.isEmpty()) {
			return;
		}
		List<Component> names = all.stream().map(folder -> {
			int copy = folder.lastIndexOf('~');
			String name = Waypoints.dimensionName(WorldMap.id(folder));
			return (Component) Component.literal(copy < 0 ? name : name + " " + folder.substring(copy + 1));
		}).toList();
		WorldMap.Dimension here = WorldMap.here();
		String hereName = here == null || here.folder == null ? null : here.folder.getFileName().toString();
		int current = elsewhere == null ? hereName == null ? -1 : all.indexOf(hereName) : all.indexOf(elsewhere);
		openDropdown(from.getX(), from.getY(), Math.max(120, from.getWidth()), from.getHeight(), names, current, null, picked -> {
			String was = elsewhere == null ? hereName : elsewhere;
			String chosen = all.get(picked);
			// The same place in the other one: the Nether is eight times smaller.
			double factor = size(was) / size(chosen);
			view.x *= factor;
			view.z *= factor;
			elsewhere = chosen.equals(hereName) ? null : chosen;
			rebuildWidgets();
		});
	}

	private static double size(@Nullable String folder) {
		return folder != null && WorldMap.id(folder).equals("minecraft:the_nether") ? 8 : 1;
	}

	// ---------------------------------------------------------------- moving around

	/** In half doublings; towards a place on the screen. */
	private void zoom(int steps, double towardsX, double towardsY) {
		double at = Math.round(Math.log(wantedScale) / Math.log(2) * 2) + steps;
		wantedScale = Clamp.clamp(Math.pow(2, at / 2), MapView.SMALLEST, MapView.LARGEST);
		lastScale = wantedScale;
		anchorX = towardsX;
		anchorY = towardsY;
	}

	private void step() {
		long now = System.nanoTime();
		double seconds = Math.min(0.1, (now - drawnAt) / 1e9);
		drawnAt = now;
		if (view.scale != wantedScale) {
			double blockX = view.blockX(anchorX);
			double blockZ = view.blockZ(anchorY);
			double part = 1 - Math.exp(-seconds * 16);
			double next = view.scale * Math.pow(wantedScale / view.scale, part);
			view.scale = Math.abs(next / wantedScale - 1) < 0.003 ? wantedScale : next;
			view.x += blockX - view.blockX(anchorX);
			view.z += blockZ - view.blockZ(anchorY);
		}
		view.x = Clamp.clamp(view.x, -30_000_000, 30_000_000);
		view.z = Clamp.clamp(view.z, -30_000_000, 30_000_000);
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY != 0) {
			zoom(scrollY > 0 ? 1 : -1, mouseX, mouseY);
		}
		return true;
	}

	@Override
	public boolean mouseClicked(OrbitClick click, boolean doubleClick) {
		if (super.mouseClicked(click, doubleClick)) {
			return true;
		}
		if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			dragging = true;
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(OrbitClick click, double dragX, double dragY) {
		if (dragging) {
			view.x -= dragX / view.unit();
			view.z -= dragY / view.unit();
			return true;
		}
		return super.mouseDragged(click, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(OrbitClick click) {
		dragging = false;
		return super.mouseReleased(click);
	}

	@Override
	public boolean keyPressed(OrbitKey key) {
		if (key.matches(OrbitKeys.waypointsKey())) {
			onClose();
			return true;
		}
		return super.keyPressed(key);
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		step();
		WorldMap.Dimension dimension = dimension();
		MapView.sky(graphics, dimension == null ? "" : dimension.id, 0, 0, width, height);
		if (dimension != null) {
			view.draw(graphics, WorldMap.layers(dimension), OrbitClient.get().config().mapStyle);
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		LocalPlayer player = minecraft.player;
		if (self() != null && player != null) {
			double x = player.xo + (player.getX() - player.xo) * partialTick;
			double z = player.zo + (player.getZ() - player.zo) * partialTick;
			MapView.arrow(graphics, view.screenX(x), view.screenY(z), player.getYRot(), 0xFFFFFFFF);
		}
		int roseX = width - 34;
		MapView.rose(graphics, font, roseX, 32, 0);
		int bx = (int) Math.floor(view.blockX(mouseX));
		int bz = (int) Math.floor(view.blockZ(mouseY));
		Integer by = height(bx, bz);
		line(graphics, bx + ", " + (by == null ? "~" : by) + ", " + bz, 64);
		line(graphics, "x" + multiplier(wantedScale), 76);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}

	/** Under the compass rose, as far right as it fits. */
	private void line(OrbitGraphics graphics, String text, int y) {
		int w = font.width(text);
		int x = Math.min(width - 34 - w / 2, width - 8 - w);
		graphics.fill(x - 3, y - 2, x + w + 3, y + 10, 0x90141416);
		graphics.text(font, text, x, y, Theme.TEXT, true);
	}

	static String multiplier(double scale) {
		return scale >= 10 ? String.valueOf(Math.round(scale)) : new java.math.BigDecimal(scale).round(new java.math.MathContext(2)).stripTrailingZeros().toPlainString();
	}

	private @Nullable Integer height(int x, int z) {
		WorldMap.Dimension dimension = dimension();
		return dimension == null ? null : WorldMap.height(dimension, x, z);
	}
}
