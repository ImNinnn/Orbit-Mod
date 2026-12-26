package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.waypoint.Waypoints;
import dev.orbit.cosmetic.common.map.MapStyle;
import dev.orbit.cosmetic.common.waypoint.Waypoint;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;

/** The minimap component: the map around the player, square or round, north up or turning with them. */
public final class Minimap {
	/** What can be chosen for it, and its size before the component's scale. */
	public static final class Look {
		public int width = 100;
		public int height = 100;
		public boolean round;
		public boolean turns;
		public boolean compass = true;
		public boolean waypoints = true;
		public boolean entities = true;
		public boolean party = true;
		public MapStyle style = MapStyle.ACCURATE;
		/** Real pixels a block. */
		public double zoom = 2;
	}

	public static final double[] ZOOMS = {0.5, 1, 2, 4, 8, 16};

	private Minimap() {
	}

	/** Whether there is a map to show (in a world, the map on, and the server allows it). */
	public static boolean available() {
		return WorldMap.here() != null && MapRules.minimap();
	}

	/** Draws it in this place of the screen (GUI pixels); {@code sample}: a made-up piece of land. */
	public static void draw(OrbitGraphics graphics, Look look, int x, int y, int w, int h, float scale, boolean frame, int accent, boolean sample) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		WorldMap.Dimension dimension = WorldMap.here();
		double cx = x + w / 2.0;
		double cy = y + h / 2.0;
		float yaw = 160;
		if (sample || player == null || dimension == null) {
			sample(graphics, look, x, y, w, h);
			frame(graphics, look, x, y, w, h, frame);
			if (look.compass) {
				compass(graphics, minecraft.font, look, cx, cy, w, h, 0, scale, accent);
			}
			MapView.arrow(graphics, cx, cy, yaw, 0xFFFFFFFF);
			return;
		}
		float partialTick = partialTick(minecraft);
		yaw = player.getViewYRot(partialTick);
		MapView view = new MapView();
		view.place(x, y, w, h);
		view.scale = look.zoom * scale * caveZoom();
		view.x = player.xo + (player.getX() - player.xo) * partialTick;
		view.z = player.zo + (player.getZ() - player.zo) * partialTick;
		float turned = look.turns ? 180 - yaw : 0;
		List<MapLayer> layers = WorldMap.layers(dimension);
		view.shade = WorldMap.shade(dimension);
		if (look.round) {
			int gui = gui(minecraft);
			graphics.push();
			graphics.translate(x + w / 2F, y + h / 2F);
			graphics.scale(1F / gui, 1F / gui);
			MapArt.sky(graphics, dimension.id, WorldMap.showsCave(), w * gui, gui);
			graphics.pop();
			for (MapLayer layer : layers) {
				view.disc(graphics, layer, look.style, turned);
			}
		} else {
			graphics.enableScissor(x, y, x + w, y + h);
			MapView.sky(graphics, dimension.id, WorldMap.showsCave(), x, y, x + w, y + h);
			double reachX = w / 2.0 / view.unit();
			double reachZ = h / 2.0 / view.unit();
			if (turned != 0) {
				reachX = reachZ = Math.hypot(reachX, reachZ);
			}
			for (MapLayer layer : layers) {
				view.tiles(graphics, layer, look.style, reachX, reachZ, turned);
			}
			graphics.disableScissor();
		}
		double sin = Math.sin(Math.toRadians(turned));
		double cos = Math.cos(Math.toRadians(turned));
		if (look.entities) {
			MapEntities.draw(graphics, (bx, bz) -> {
				double[] at = at(view, bx, bz, sin, cos);
				return outside(look, at, w, h, 3) > 1 ? null : new double[] {cx + at[0], cy + at[1]};
			}, partialTick, -100, -100);
		}
		frame(graphics, look, x, y, w, h, frame);
		if (look.compass) {
			compass(graphics, minecraft.font, look, cx, cy, w, h, turned, scale, accent);
		}
		if (look.waypoints) {
			for (Waypoint waypoint : Waypoints.shown()) {
				double[] at = at(view, waypoint.x + 0.5, waypoint.z + 0.5, sin, cos);
				// Farther ones wait at the edge, on their side.
				double out = Math.max(1, outside(look, at, w, h, 4));
				int px = (int) Math.round(cx + at[0] / out);
				int py = (int) Math.round(cy + at[1] / out);
				if (!waypoint.death) {
					Waypoints.drawDiamond(graphics, px, py, 4, 0x141416, 0xFF);
				}
				Waypoints.drawIcon(graphics, px, py, 3, waypoint, 0xFF);
			}
		}
		if (look.party) {
			for (PartyMap.Member member : PartyMap.in(dimension)) {
				double[] place = member.place(partialTick);
				double[] at = at(view, place[0], place[1], sin, cos);
				double out = Math.max(1, outside(look, at, w, h, 7));
				PartyMap.draw(graphics, member, (int) Math.round(cx + at[0] / out), (int) Math.round(cy + at[1] / out), 8);
			}
		}
		MapView.arrow(graphics, cx, cy, look.turns ? 180 : yaw, 0xFFFFFFFF);
	}

	private static double caveZoom = 1;
	private static long caveZoomAt;

	/** In a cave everything is twice as large (gliding there). Not all of the Nether, which has a roof everywhere. */
	private static double caveZoom() {
		var level = Minecraft.getInstance().level;
		double wanted = WorldMap.showsCave() && level != null && (!level.dimensionType().hasCeiling() || WorldMap.chosenY() != null) ? 2 : 1;
		long now = System.nanoTime();
		double seconds = (now - caveZoomAt) / 1e9;
		caveZoomAt = now;
		caveZoom = seconds > 0.5 || Math.abs(caveZoom - wanted) < 0.005 ? wanted : wanted + (caveZoom - wanted) * Math.exp(-seconds * 6);
		return caveZoom;
	}

	private static float partialTick(Minecraft minecraft) {
		//? if >=1.21.3 {
		return minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		//?} else if >=1.21 {
		/*return minecraft.getTimer().getGameTimeDeltaPartialTick(true);
		*///?} else
		/*return minecraft.getFrameTime();*/
	}

	/** Where a block is from the middle (GUI pixels), turned with the map. */
	private static double[] at(MapView view, double blockX, double blockZ, double sin, double cos) {
		double dx = (blockX - view.x) * view.unit();
		double dy = (blockZ - view.z) * view.unit();
		return new double[] {dx * cos - dy * sin, dx * sin + dy * cos};
	}

	/** How many times farther from the middle than the edge (less a margin) a place is: over 1 is outside. */
	private static double outside(Look look, double[] at, int w, int h, int margin) {
		double halfW = Math.max(1, w / 2.0 - margin);
		double halfH = Math.max(1, h / 2.0 - margin);
		return look.round ? Math.hypot(at[0], at[1]) / halfW : Math.max(Math.abs(at[0]) / halfW, Math.abs(at[1]) / halfH);
	}

	/** N, E, S and W on the edge. */
	private static void compass(OrbitGraphics graphics, Font font, Look look, double cx, double cy, int w, int h, float turned, float scale, int accent) {
		String[] letters = {"N", "E", "S", "W"};
		for (int side = 0; side < 4; side++) {
			double angle = Math.toRadians(turned + side * 90);
			double[] way = {Math.sin(angle) * w, -Math.cos(angle) * w};
			double out = outside(look, way, w, h, Math.round(6 * scale));
			graphics.push();
			graphics.translate((float) (cx + way[0] / out), (float) (cy + way[1] / out));
			graphics.scale(scale, scale);
			graphics.text(font, letters[side], -font.width(letters[side]) / 2, -4, side == 0 ? 0xFF000000 | accent : 0xFFFFFFFF, true);
			graphics.pop();
		}
	}

	private static void frame(OrbitGraphics graphics, Look look, int x, int y, int w, int h, boolean frame) {
		if (!look.round) {
			if (frame) {
				graphics.outline(x - 1, y - 1, w + 2, h + 2, 0xFF45454F);
				graphics.outline(x, y, w, h, 0xFF141416);
			}
			return;
		}
		int gui = gui(Minecraft.getInstance());
		graphics.push();
		graphics.translate(x + w / 2F, y + h / 2F);
		graphics.scale(1F / gui, 1F / gui);
		MapArt.ring(graphics, w * gui, gui, frame);
		graphics.pop();
	}

	private static int gui(Minecraft minecraft) {
		return Math.max(1, (int) Math.round((double) minecraft.getWindow().getGuiScale()));
	}

	/** An island, where there is no map to show (the add menu, the editor on the title screen). */
	private static void sample(OrbitGraphics graphics, Look look, int x, int y, int w, int h) {
		int cell = Math.max(2, Math.min(w, h) / 25);
		boolean vanilla = look.style == MapStyle.VANILLA;
		for (int cy = 0; cy < h; cy += cell) {
			for (int cx = 0; cx < w; cx += cell) {
				double nx = (cx + cell / 2.0) / w * 2 - 1;
				double ny = (cy + cell / 2.0) / h * 2 - 1;
				if (look.round && nx * nx + ny * ny > 1) {
					continue;
				}
				double land = 0.62 - Math.hypot(nx * 0.9 + 0.12, ny) + 0.13 * Math.sin(nx * 7 + ny * 3) + 0.1 * Math.cos(ny * 9 - nx * 4);
				int color = land < 0 ? vanilla ? 0xFF3737DC : 0xFF30549A : land < 0.1 ? vanilla ? 0xFFF7E9A3 : 0xFFDBCF9F
					: Math.sin(nx * 23) * Math.cos(ny * 19) > 0.35 ? vanilla ? 0xFF006A00 : 0xFF24580F : vanilla ? 0xFF6D9930 : 0xFF4B7B33;
				graphics.fill(x + cx, y + cy, Math.min(x + w, x + cx + cell), Math.min(y + h, y + cy + cell), color);
			}
		}
	}
}
