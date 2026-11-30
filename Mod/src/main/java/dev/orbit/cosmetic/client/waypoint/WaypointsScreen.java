package dev.orbit.cosmetic.client.waypoint;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.Hotspot;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.common.waypoint.Waypoint;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** This world's or server's waypoints, the nearest first: show or hide, change, remove, and add one here. */
public final class WaypointsScreen extends OrbitScreen {
	private static final int ROW = 26;
	private int scroll;
	private @Nullable Waypoint armed;

	public WaypointsScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.waypoints.title"), parent);
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	@Override
	protected int[] panel() {
		int w = Math.min(width - 20, 360);
		int h = Math.min(height - 16, 270);
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	private int visible() {
		return Math.max(1, (panel()[3] - 24 - 34) / ROW);
	}

	/** This dimension's first, each by how far it is; then the others'. */
	private List<Waypoint> sorted() {
		LocalPlayer player = minecraft.player;
		String dimension = Waypoints.dimension();
		List<Waypoint> list = new ArrayList<>(Waypoints.here());
		list.sort(Comparator.comparing((Waypoint waypoint) -> !waypoint.dimension.equals(dimension))
			.thenComparing(waypoint -> waypoint.dimension)
			.thenComparingDouble(waypoint -> player == null ? 0 : waypoint.distance(player.getX(), player.getY(), player.getZ())));
		return list;
	}

	@Override
	protected void init() {
		int[] panel = panel();
		int x = panel[0] + 8;
		int w = panel[2] - 16;
		List<Waypoint> list = sorted();
		scroll = Clamp.clamp(scroll, 0, Math.max(0, list.size() - visible()));
		for (int i = 0; i < visible() && scroll + i < list.size(); i++) {
			Waypoint waypoint = list.get(scroll + i);
			int y = panel[1] + 26 + i * ROW;
			Hotspot toggle = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.waypoints.shown"), h -> {
				waypoint.shown = !waypoint.shown;
				Waypoints.save();
			}));
			toggle.place(x + w - 70, y + 6, 22, 12);
			addRenderableWidget(FlatButton.icon(x + w - 42, y + 3, 16, "edit", Component.translatable("orbit_cosmetic.waypoints.edit"), FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new WaypointEditScreen(this, waypoint, false))));
			addRenderableWidget(FlatButton.icon(x + w - 22, y + 3, 16, "trash",
				Component.translatable(armed == waypoint ? "orbit_cosmetic.waypoints.remove_confirm" : "orbit_cosmetic.waypoints.remove"), FlatButton.Style.DANGER, b -> {
					if (armed == waypoint) {
						Waypoints.remove(waypoint);
						armed = null;
					} else {
						armed = waypoint;
					}
					rebuildWidgets();
				}));
		}
		int by = panel[1] + panel[3] - 26;
		int third = (w - 8) / 3;
		FlatButton add = addRenderableWidget(new FlatButton(x, by, third, 18, Component.translatable("orbit_cosmetic.waypoints.add"), "plus", FlatButton.Style.PRIMARY,
			b -> Compat.setScreen(new WaypointEditScreen(this, Waypoints.create(), true))));
		add.active = minecraft.player != null;
		boolean inWorld = OrbitClient.get().config().waypointsInWorld;
		addRenderableWidget(new FlatButton(x + third + 4, by, third, 18, Component.translatable("orbit_cosmetic.waypoints.in_world").append(": ")
			.append(inWorld ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF), "eye", FlatButton.Style.SECONDARY, b -> {
				OrbitClient.get().config().waypointsInWorld = !inWorld;
				OrbitClient.get().config().save();
				rebuildWidgets();
			}));
		addRenderableWidget(new FlatButton(x + 2 * (third + 4), by, w - 2 * (third + 4), 18, CommonComponents.GUI_DONE, null, FlatButton.Style.SECONDARY, b -> onClose()));
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll -= (int) Math.signum(scrollY);
		rebuildWidgets();
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] panel = panel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		graphics.text(font, title, panel[0] + 8, panel[1] + 9, Theme.TEXT, false);
		int x = panel[0] + 8;
		int w = panel[2] - 16;
		List<Waypoint> list = sorted();
		LocalPlayer player = minecraft.player;
		String dimension = Waypoints.dimension();
		if (list.isEmpty()) {
			graphics.centeredText(font, Component.translatable(player == null ? "orbit_cosmetic.waypoints.no_world" : "orbit_cosmetic.waypoints.empty").withStyle(ChatFormatting.GRAY),
				x + w / 2, panel[1] + 60, Theme.TEXT);
		}
		for (int i = 0; i < visible() && scroll + i < list.size(); i++) {
			Waypoint waypoint = list.get(scroll + i);
			int y = panel[1] + 26 + i * ROW;
			Theme.panel(graphics, x, y, w, ROW - 3, Theme.PANEL_2);
			Waypoints.drawDiamond(graphics, x + 11, y + 11, 4, waypoint.color, waypoint.shown ? 0xFF : 0x60);
			graphics.text(font, Theme.clip(font, Component.literal(waypoint.name), w - 110), x + 22, y + 3, waypoint.shown ? Theme.TEXT : Theme.FAINT, false);
			String where = waypoint.x + ", " + waypoint.y + ", " + waypoint.z;
			if (!waypoint.dimension.equals(dimension)) {
				where += " · " + Waypoints.dimensionName(waypoint.dimension);
			} else if (player != null) {
				where += " · " + Waypoint.distanceText(waypoint.distance(player.getX(), player.getY(), player.getZ()));
			}
			graphics.text(font, Theme.clip(font, Component.literal(where), w - 110), x + 22, y + 13, Theme.MUTED, false);
			Theme.toggleSwitch(graphics, x + w - 70, y + 6, waypoint.shown);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
