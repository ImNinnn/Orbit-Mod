package dev.orbit.cosmetic.client.map;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.OrbitKeys;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.PlayerMenu;
import dev.orbit.cosmetic.client.gui.ValueSlider;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.client.waypoint.PartyWaypoints;
import dev.orbit.cosmetic.client.waypoint.WaypointEditScreen;
import dev.orbit.cosmetic.client.waypoint.Waypoints;
import dev.orbit.cosmetic.client.waypoint.WaypointsScreen;
import dev.orbit.cosmetic.common.map.MapStyle;
import dev.orbit.cosmetic.common.waypoint.Waypoint;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The world map (N): dragged with the mouse, zoomed with the wheel towards the pointer. A right click opens a menu for
 * the place (a waypoint there...) or the waypoint under the pointer; the waypoints are also in a bar along the bottom.
 */
public final class WorldMapScreen extends OrbitScreen {
	private static final int BUTTON = 20;
	/** How large blocks were the last time. */
	private static double lastScale = 4;
	/** The map moves with the player. */
	private static boolean attached;
	/** How wide a waypoint in the bar can be. */
	private static final int CHIP = 96;
	private static final String[] CAVES = {"cave.auto", "cave.always", "cave.never"};
	/** What the entities menu goes through (blocks). */
	private static final int[] RANGES = {32, 64, 96, 128, ClientConfig.MAP_ENTITY_RANGE_MOST};

	static {
		FlatButton.drawnIcon("@you", (graphics, x, y, color) -> MapView.arrow(graphics, x + 4.5, y + 4.5, 180, color));
		FlatButton.drawnIcon("@minus", (graphics, x, y, color) -> graphics.fill(x + 1, y + 4, x + 8, y + 5, color));
		// A cave's mouth.
		FlatButton.drawnIcon("@cave", (graphics, x, y, color) -> {
			graphics.fill(x + 2, y, x + 7, y + 1, color);
			graphics.fill(x + 1, y + 1, x + 8, y + 3, color);
			graphics.fill(x, y + 3, x + 9, y + 4, color);
			graphics.fill(x, y + 4, x + 3, y + 9, color);
			graphics.fill(x + 6, y + 4, x + 9, y + 9, color);
		});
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
	/** Where the map is gliding to, or null. */
	private double @Nullable [] goal;
	/** A place marked for a moment after going there. */
	private int @Nullable [] marked;
	private long markedAt;
	/** The box asking where to go is open, with what is in it. */
	private boolean asking;
	private String asked = "";
	private @Nullable EditBox where;
	private boolean focusWhere;
	/** Where the entities button is: a right click on it chooses which ones. */
	private int entitiesAt;
	private int askX;
	/** How far the waypoints' bar is scrolled (pixels). */
	private double barScroll;
	/** The picture being exported: frames drawn without the buttons so far, -1 when none is. */
	private int exporting = -1;

	public WorldMapScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.map.title"), parent);
		view.scale = lastScale;
	}

	@Override
	protected boolean animatesOpening() {
		return true;
	}

	/** The buttons come from the top; no line runs over the map. */
	@Override
	protected int contentTop() {
		return 0;
	}

	@Override
	protected int[] contentSpan() {
		return new int[] {0, 0};
	}

	// ---------------------------------------------------------------- opening

	private static final float SPREAD_SECONDS = 0.8F;
	/** How wide the edge is where the map fades in (GUI pixels). */
	private static final float SPREAD_EDGE = 70;
	/** When the screen was first drawn, and when the map began to spread; -1 once it is all there. */
	private long firstDrawnAt;
	private long spreadAt;

	/** How much of the map shows at a place from the middle: the middle fades in, then a diamond spreads from it faster and faster. */
	private float shown(double x, double y) {
		if (spreadAt == -1) {
			return 1;
		}
		float t = spreadAt == 0 ? 0 : Math.min(1, (System.nanoTime() - spreadAt) / 1e9F / SPREAD_SECONDS);
		double spread = Math.max(0, (t - 0.15) / 0.85);
		double front = Math.min(1, t * 3.5) * SPREAD_EDGE + spread * spread * spread * (width + height) / 2.0;
		return (float) Clamp.clamp((front - Math.abs(x) - Math.abs(y)) / SPREAD_EDGE, 0, 1);
	}

	/** Whether the map shows at a place of the screen yet. */
	private boolean open(double x, double y) {
		return spreadAt == -1 || shown(x - width / 2.0, y - height / 2.0) > 0.5F;
	}

	private void drawMap(OrbitGraphics graphics, WorldMap.Dimension dimension) {
		List<MapLayer> layers = WorldMap.layers(dimension);
		MapStyle style = OrbitClient.get().config().mapStyle;
		view.shade = WorldMap.shade(dimension);
		long now = System.nanoTime();
		if (firstDrawnAt == 0) {
			firstDrawnAt = now;
			spreadAt = OrbitClient.get().config().menuAnimations ? 0 : -1;
		}
		if (spreadAt == 0 && (view.ready(layers, style) || now - firstDrawnAt > 500_000_000L)) {
			spreadAt = now;
		}
		if (spreadAt > 0 && (now - spreadAt) / 1e9F > SPREAD_SECONDS) {
			spreadAt = -1;
		}
		if (spreadAt == -1) {
			view.draw(graphics, layers, style);
		} else {
			view.opening(graphics, layers, style, this::shown);
		}
	}

	// ---------------------------------------------------------------- behind the waypoints' screens

	/** The map a screen was opened over (itself, or from the waypoints' list over it), or null. */
	public static @Nullable WorldMapScreen under(@Nullable Screen parent) {
		return parent instanceof WorldMapScreen map ? map : parent instanceof WaypointsScreen list ? under(list.over()) : null;
	}

	/** Draws the map without its buttons, a little darker, for a window over it. */
	public void drawUnder(OrbitGraphics graphics, int width, int height, float partialTick) {
		this.width = width;
		this.height = height;
		view.place(0, 0, width, height);
		drawBackground(graphics, -1000, -1000, partialTick);
		drawContents(graphics, -1000, -1000, partialTick);
		graphics.fill(0, 0, width, height, 0x70000000);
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
		String[] names = {"return", "attach", "go", "dimension", CAVES[WorldMap.caves().ordinal()]};
		int wide = 0;
		for (String name : names) {
			wide += font.width(Component.translatable("orbit_cosmetic.map." + name)) + 29;
		}
		boolean words = wide + 6 <= width - 76;
		int x = button(6, words, "@you", "return", false, b -> {
			back();
			toPlayer();
		});
		x = button(x, words, "lock", "attach", attached, b -> {
			attached = !attached;
			if (attached) {
				back();
			}
			rebuildWidgets();
		});
		askX = x;
		x = button(x, words, "search", "go", asking, b -> {
			asking = !asking;
			focusWhere = asking;
			rebuildWidgets();
		});
		x = button(x, words, "web", "dimension", false, this::pickDimension);
		int caveX = x;
		WorldMap.Caves caves = WorldMap.caves();
		button(x, words, "@cave", CAVES[caves.ordinal()], caves != WorldMap.Caves.NEVER, b -> {
			WorldMap.Caves following = WorldMap.Caves.values()[(caves.ordinal() + 1) % 3];
			// (A server that doesn't allow caves on maps: only on or off, for when one is back elsewhere.)
			WorldMap.caves(following == WorldMap.Caves.ALWAYS && !MapRules.caves() ? WorldMap.Caves.NEVER : following);
			rebuildWidgets();
		});
		Integer chosenY = WorldMap.chosenY();
		if (chosenY != null) {
			int[] heights = WorldMap.heights();
			addRenderableWidget(new ValueSlider(Math.min(caveX, width - 76 - 150), asking ? 50 : 29, 150, heights[0], heights[1], 1, chosenY,
				y -> Component.translatable("orbit_cosmetic.map.cave.y", (int) Math.round(y)), y -> WorldMap.chooseY((int) Math.round(y))));
		}
		where = null;
		if (asking) {
			where = new EditBox(font, askX + 5, 35, 130, 10, Component.translatable("orbit_cosmetic.map.go"));
			where.setBordered(false);
			where.setMaxLength(40);
			where.setTextColor(Theme.TEXT);
			where.setValue(asked);
			where.setHint(Component.literal("x y z").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			where.setResponder(text -> asked = text);
			addRenderableWidget(where);
		}
		// From the bottom up.
		int y = side(height - 6 - BUTTON, "@minus", "zoom_out", false, b -> zoom(-2, width / 2.0, height / 2.0));
		y = side(y, "plus", "zoom_in", false, b -> zoom(2, width / 2.0, height / 2.0));
		y = side(y, "image", "export", false, b -> exporting = 0);
		boolean entities = OrbitClient.get().config().mapEntities;
		entitiesAt = y;
		y = side(y, "eye", entities ? "entities.hide" : "entities.show", entities, b -> {
			ClientConfig config = OrbitClient.get().config();
			config.mapEntities = !config.mapEntities;
			config.save();
			rebuildWidgets();
		});
		y = side(y, "party", "players", false, b -> pickPlayer(b.getX(), b.getY()));
		boolean shown = OrbitClient.get().config().mapWaypoints;
		side(y, "pin", shown ? "waypoints.hide" : "waypoints.show", shown, b -> {
			ClientConfig config = OrbitClient.get().config();
			config.mapWaypoints = !config.mapWaypoints;
			config.save();
			rebuildWidgets();
		});
		if (shown) {
			addRenderableWidget(FlatButton.icon(6, height - 6 - BUTTON, BUTTON, "settings", Component.translatable("orbit_cosmetic.map.waypoints.list"), FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new WaypointsScreen(this))));
		}
	}

	@Override
	public void removed() {
		PlayerMenu.close();
		super.removed();
	}

	/** To the dimension the player is in. */
	private void back() {
		if (elsewhere != null) {
			elsewhere = null;
			rebuildWidgets();
		}
	}

	/** A button of the column on the right; where the next one (over it) goes. Lit up while what it switches is on. */
	private int side(int y, String icon, String name, boolean on, java.util.function.Consumer<FlatButton> action) {
		addRenderableWidget(FlatButton.icon(width - BUTTON - 6, y, BUTTON, icon, Component.translatable("orbit_cosmetic.map." + name), FlatButton.Style.SECONDARY, action)
			.iconColor(on ? Theme.GREEN : -1));
		return y - BUTTON - 3;
	}

	/** A button of the top row (with its words where they fit); where the next one goes. */
	private int button(int x, boolean words, String icon, String name, boolean on, java.util.function.Consumer<FlatButton> action) {
		Component label = Component.translatable("orbit_cosmetic.map." + name);
		FlatButton button = words ? new FlatButton(x, 6, font.width(label) + 26, BUTTON, label, icon, FlatButton.Style.SECONDARY, action)
			: FlatButton.icon(x, 6, BUTTON, icon, label, FlatButton.Style.SECONDARY, action);
		addRenderableWidget(button.iconColor(on ? Theme.GREEN : -1));
		return x + button.getWidth() + 3;
	}

	private void toPlayer() {
		LocalPlayer player = minecraft.player;
		if (player != null) {
			go(player.getX(), player.getZ());
		}
	}

	/** Glides there; at once when it is far off. */
	private void go(double x, double z) {
		if (Math.abs(x - view.x) * view.unit() < width * 2 && Math.abs(z - view.z) * view.unit() < height * 2 && drawnAt != 0) {
			goal = new double[] {x, z};
		} else {
			goal = null;
			view.x = x;
			view.z = z;
		}
	}

	/** Goes to a place and marks it for a moment. */
	private void show(int x, int z) {
		attached = false;
		go(x + 0.5, z + 0.5);
		marked = new int[] {x, z};
		markedAt = System.nanoTime();
	}

	/** "120 64 -300", "120, -300": where to go; false when it is not a place. */
	private boolean goAsked() {
		String[] parts = asked.strip().split("[\\s,;]+");
		if (parts.length < 2 || parts.length > 3) {
			return false;
		}
		try {
			int x = (int) Math.floor(Double.parseDouble(parts[0]));
			int z = (int) Math.floor(Double.parseDouble(parts[parts.length - 1]));
			if (Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000) {
				return false;
			}
			asking = false;
			show(x, z);
			rebuildWidgets();
			return true;
		} catch (NumberFormatException e) {
			return false;
		}
	}

	/** Which entities show: a line for each kind. */
	private void pickEntities() {
		ClientConfig config = OrbitClient.get().config();
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		lines.add(kind("players", config.mapPlayers, () -> config.mapPlayers = !config.mapPlayers));
		lines.add(kind("mobs", config.mapMobs, () -> config.mapMobs = !config.mapMobs));
		lines.add(kind("items", config.mapItems, () -> config.mapItems = !config.mapItems));
		lines.add(kind("others", config.mapOthers, () -> config.mapOthers = !config.mapOthers));
		lines.add(Map.entry(Component.translatable("orbit_cosmetic.map.entities.range", range(config.mapEntityRange)), () -> {
			int next = 0;
			while (next < RANGES.length && RANGES[next] <= config.mapEntityRange) {
				next++;
			}
			config.mapEntityRange = RANGES[next % RANGES.length];
			config.save();
			pickEntities();
		}));
		PlayerMenu.open(this, Component.translatable("orbit_cosmetic.map.entities"), width - BUTTON - 6 - 156, entitiesAt, lines, List.of());
	}

	/** How far entities are shown, in words. */
	public static Component range(int blocks) {
		return blocks >= ClientConfig.MAP_ENTITY_RANGE_MOST ? Component.translatable("orbit_cosmetic.map.entities.any") : Component.translatable("orbit_cosmetic.map.entities.blocks", blocks);
	}

	private Map.Entry<Component, Runnable> kind(String name, boolean on, Runnable change) {
		return Map.entry(Component.translatable("orbit_cosmetic.settings.map_" + name + ".short").append(": ")
			.append(on ? net.minecraft.network.chat.CommonComponents.OPTION_ON : net.minecraft.network.chat.CommonComponents.OPTION_OFF), () -> {
				change.run();
				OrbitClient.get().config().save();
				// (Open again, to change another.)
				pickEntities();
			});
	}

	/** The players the game sees around, the nearest first. */
	private void pickPlayer(int x, int y) {
		LocalPlayer self = minecraft.player;
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		List<UUID> faces = new ArrayList<>();
		List<PartyMap.Member> party = PartyMap.members();
		for (PartyMap.Member member : party) {
			// The party first, wherever on the server they are.
			WorldMap.Dimension here = WorldMap.here();
			faces.add(member.uuid);
			lines.add(Map.entry(Component.literal(here != null && here.id.equals(member.dimension) ? member.name : member.name + " · " + Waypoints.dimensionName(member.dimension)), () -> {
				double[] at = member.place(1);
				show(member.dimension, (int) Math.floor(at[0]), (int) Math.floor(at[1]));
			}));
		}
		if (self != null && minecraft.level != null) {
			minecraft.level.players().stream().filter(player -> player != self && !player.isInvisible() && party.stream().noneMatch(member -> member.uuid.equals(player.getUUID()))).sorted(Comparator.comparingDouble(player -> player.distanceToSqr(self))).limit(14)
				.forEach(player -> {
					faces.add(player.getUUID());
					lines.add(Map.entry(Component.literal(player.getGameProfile().name()), () -> {
						back();
						show(player.getBlockX(), player.getBlockZ());
					}));
				});
		}
		if (lines.isEmpty()) {
			lines.add(Map.entry(Component.translatable("orbit_cosmetic.map.players.none"), () -> {
			}));
		}
		PlayerMenu.open(this, Component.translatable("orbit_cosmetic.map.players"), x - 156, y, lines, faces);
	}

	// ---------------------------------------------------------------- waypoints

	/** All of this world's, the shown dimension's first; none while they are hidden. */
	private List<Waypoint> waypoints() {
		if (!OrbitClient.get().config().mapWaypoints) {
			return List.of();
		}
		List<Waypoint> all = new ArrayList<>(Waypoints.here());
		all.addAll(PartyWaypoints.here());
		WorldMap.Dimension dimension = dimension();
		String id = dimension == null ? "" : dimension.id;
		all.sort(Comparator.comparing(waypoint -> !waypoint.dimension.equals(id)));
		return all;
	}

	/** Brings the view to a waypoint, in its dimension. */
	private void show(Waypoint waypoint) {
		show(waypoint.dimension, waypoint.x, waypoint.z);
	}

	private void show(String id, int x, int z) {
		WorldMap.Dimension dimension = dimension();
		if (dimension == null || !dimension.id.equals(id)) {
			WorldMap.Dimension here = WorldMap.here();
			elsewhere = here != null && here.id.equals(id) ? null : WorldMap.folderOf(id);
			view.x = x + 0.5;
			view.z = z + 0.5;
			rebuildWidgets();
		}
		show(x, z);
	}

	/** The one drawn under the pointer, or null. */
	private @Nullable Waypoint waypointAt(double mouseX, double mouseY) {
		WorldMap.Dimension dimension = dimension();
		Waypoint found = null;
		for (Waypoint waypoint : waypoints()) {
			if (dimension != null && waypoint.shown && waypoint.dimension.equals(dimension.id) && Math.abs(view.screenX(waypoint.x + 0.5) - mouseX) <= 6
				&& Math.abs(view.screenY(waypoint.z + 0.5) - mouseY) <= 6) {
				found = waypoint;
			}
		}
		return found;
	}

	private int barLeft() {
		return 6 + BUTTON + 3;
	}

	private int barRight() {
		return width - 6 - BUTTON - 6;
	}

	private int chip(Waypoint waypoint) {
		return Math.min(CHIP, font.width(waypoint.name) + 23);
	}

	private int barWidth(List<Waypoint> waypoints) {
		return waypoints.stream().mapToInt(waypoint -> chip(waypoint) + 3).sum();
	}

	private boolean onBar(double mouseX, double mouseY) {
		return mouseY >= height - 6 - BUTTON && mouseY < height - 6 && mouseX >= barLeft() && mouseX < barRight();
	}

	/** The waypoint in the bar under the pointer, or null. */
	private @Nullable Waypoint chipAt(double mouseX, double mouseY) {
		if (onBar(mouseX, mouseY)) {
			double x = barLeft() - barScroll;
			for (Waypoint waypoint : waypoints()) {
				int w = chip(waypoint);
				if (mouseX >= x && mouseX < x + w) {
					return waypoint;
				}
				x += w + 3;
			}
		}
		return null;
	}

	private void drawBar(OrbitGraphics graphics, int mouseX, int mouseY) {
		List<Waypoint> waypoints = waypoints();
		barScroll = Clamp.clamp(barScroll, 0, Math.max(0, barWidth(waypoints) - (barRight() - barLeft())));
		if (waypoints.isEmpty()) {
			return;
		}
		WorldMap.Dimension dimension = dimension();
		Waypoint hot = PlayerMenu.isOpen(this) ? null : chipAt(mouseX, mouseY);
		int y = height - 6 - BUTTON;
		graphics.enableScissor(barLeft(), y, barRight(), y + BUTTON);
		int x = barLeft() - (int) Math.round(barScroll);
		for (Waypoint waypoint : waypoints) {
			int w = chip(waypoint);
			if (x + w > barLeft() && x < barRight()) {
				boolean near = waypoint.shown && dimension != null && waypoint.dimension.equals(dimension.id);
				Theme.raisedButton(graphics, x, y, w, BUTTON, true, waypoint == hot);
				Waypoints.drawIcon(graphics, x + 10, y + 9, 4, waypoint, near ? 0xFF : 0x70);
				if (waypoint.owner != null) {
					SocialPopups.face(graphics, waypoint.owner, waypoint.ownerName, x + 3, y + 3, 6);
				}
				graphics.text(font, Theme.clip(font, Component.literal(waypoint.name), w - 21), x + 18, y + 5, near ? Theme.TEXT : Theme.FAINT, false);
			}
			x += w + 3;
		}
		graphics.disableScissor();
		if (hot != null) {
			String text = hot.name + " (" + hot.place() + ")";
			if (dimension == null || !hot.dimension.equals(dimension.id)) {
				text += " · " + Waypoints.dimensionName(hot.dimension);
			}
			graphics.tooltip(font, Component.literal(text), mouseX, mouseY);
		}
	}

	private void drawWaypoints(OrbitGraphics graphics, int mouseX, int mouseY) {
		WorldMap.Dimension dimension = dimension();
		if (dimension == null) {
			return;
		}
		Waypoint hot = PlayerMenu.isOpen(this) ? null : waypointAt(mouseX, mouseY);
		for (Waypoint waypoint : waypoints()) {
			int x = (int) Math.round(view.screenX(waypoint.x + 0.5));
			int y = (int) Math.round(view.screenY(waypoint.z + 0.5));
			if (!waypoint.shown || !waypoint.dimension.equals(dimension.id) || x < -60 || y < -20 || x > width + 60 || y > height + 20 || !open(x, y)) {
				continue;
			}
			if (!waypoint.death) {
				// A dark edge, so it stands out from any ground.
				Waypoints.drawDiamond(graphics, x, y, 6, 0x141416, 0xFF);
			}
			Waypoints.drawIcon(graphics, x, y, 5, waypoint, 0xFF);
			if (waypoint.owner != null) {
				graphics.fill(x - 10, y - 9, x - 2, y - 1, 0xFF141416);
				SocialPopups.face(graphics, waypoint.owner, waypoint.ownerName, x - 9, y - 8, 6);
			}
			if (view.scale >= 1 || waypoint == hot) {
				String name = font.plainSubstrByWidth(waypoint.name, 120);
				int w = font.width(name);
				graphics.fill(x - w / 2 - 2, y + 7, x - w / 2 + w + 2, y + 17, waypoint == hot ? 0xE0141416 : 0x90141416);
				graphics.text(font, name, x - w / 2, y + 8, 0xFFFFFFFF, false);
			}
		}
	}

	private void drawParty(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		WorldMap.Dimension dimension = dimension();
		if (dimension == null) {
			return;
		}
		for (PartyMap.Member member : PartyMap.in(dimension)) {
			double[] at = member.place(partialTick);
			int x = (int) Math.round(view.screenX(at[0]));
			int y = (int) Math.round(view.screenY(at[1]));
			if (x < -20 || y < -20 || x > width + 20 || y > height + 20 || !open(x, y)) {
				continue;
			}
			PartyMap.draw(graphics, member, x, y, 12);
			if (exporting < 0 && Math.abs(mouseX - x) <= 7 && Math.abs(mouseY - y) <= 8 && !PlayerMenu.isOpen(this)) {
				graphics.tooltip(font, Component.literal(PartyMap.describe(member)), mouseX, mouseY);
			}
		}
	}

	private void menu(Waypoint waypoint, double mouseX, double mouseY) {
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		lines.add(Map.entry(Component.translatable("orbit_cosmetic.map.waypoint.go"), () -> show(waypoint)));
		lines.add(Map.entry(Component.translatable(waypoint.shown ? "orbit_cosmetic.map.waypoint.hide" : "orbit_cosmetic.map.waypoint.show"), () -> {
			if (waypoint.owner != null) {
				PartyWaypoints.show(waypoint, !waypoint.shown);
			} else {
				waypoint.shown = !waypoint.shown;
				Waypoints.save();
			}
		}));
		if (waypoint.owner == null) {
			lines.add(Map.entry(Component.translatable("orbit_cosmetic.waypoints.edit"), () -> Compat.setScreen(new WaypointEditScreen(this, waypoint, false))));
		}
		lines.add(copy(waypoint.place()));
		if (waypoint.owner == null) {
			lines.add(Map.entry(Component.translatable("orbit_cosmetic.waypoints.remove"), () -> Waypoints.remove(waypoint)));
		}
		PlayerMenu.open(this, Component.literal(waypoint.name), (int) mouseX, (int) mouseY, lines, List.of());
	}

	private Map.Entry<Component, Runnable> copy(String place) {
		return Map.entry(Component.translatable("orbit_cosmetic.map.copy"), () -> minecraft.keyboardHandler.setClipboard(place.replace(",", "")));
	}

	/** The menu of a place on the map. */
	private void menu(double mouseX, double mouseY) {
		WorldMap.Dimension dimension = dimension();
		if (dimension == null) {
			return;
		}
		int x = (int) Math.floor(view.blockX(mouseX));
		int z = (int) Math.floor(view.blockZ(mouseY));
		Integer ground = height(x, z);
		String place = x + ", " + (ground == null ? "~" : ground + 1) + ", " + z;
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		lines.add(Map.entry(Component.translatable("orbit_cosmetic.map.place"), () -> Compat.setScreen(new WaypointEditScreen(this, waypoint(dimension, x, ground, z), true))));
		lines.add(Map.entry(Component.translatable("orbit_cosmetic.map.place_temporary"), () -> {
			Waypoint waypoint = waypoint(dimension, x, ground, z);
			waypoint.temporary = true;
			waypoint.name = Component.translatable("orbit_cosmetic.waypoints.temporary").getString();
			Waypoints.add(waypoint);
		}));
		lines.add(copy(place));
		ClientConfig config = OrbitClient.get().config();
		boolean accurate = config.mapStyle == MapStyle.ACCURATE;
		lines.add(Map.entry(Component.translatable("orbit_cosmetic.map.style", Component.translatable("orbit_cosmetic.settings.map_style." + (accurate ? "vanilla" : "accurate"))), () -> {
			config.mapStyle = accurate ? MapStyle.VANILLA : MapStyle.ACCURATE;
			config.save();
		}));
		PlayerMenu.open(this, Component.literal(place), (int) mouseX, (int) mouseY, lines, List.of());
	}

	private static Waypoint waypoint(WorldMap.Dimension dimension, int x, @Nullable Integer ground, int z) {
		Waypoint waypoint = Waypoints.create();
		waypoint.dimension = dimension.id;
		waypoint.x = x;
		waypoint.z = z;
		waypoint.floating = ground == null;
		if (ground != null) {
			waypoint.y = ground + 1;
		}
		return waypoint;
	}

	// ---------------------------------------------------------------- dimensions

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

	private void step(float partialTick) {
		long now = System.nanoTime();
		double seconds = Math.min(0.1, (now - drawnAt) / 1e9);
		drawnAt = now;
		LocalPlayer player = minecraft.player;
		boolean follows = attached && elsewhere == null && player != null;
		if (follows) {
			goal = null;
			view.x = player.xo + (player.getX() - player.xo) * partialTick;
			view.z = player.zo + (player.getZ() - player.zo) * partialTick;
			anchorX = width / 2.0;
			anchorY = height / 2.0;
		} else if (goal != null) {
			double part = 1 - Math.exp(-seconds * 12);
			view.x += (goal[0] - view.x) * part;
			view.z += (goal[1] - view.z) * part;
			if (Math.abs(goal[0] - view.x) * view.scale < 0.5 && Math.abs(goal[1] - view.z) * view.scale < 0.5) {
				view.x = goal[0];
				view.z = goal[1];
				goal = null;
			}
			anchorX = width / 2.0;
			anchorY = height / 2.0;
		}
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
		if (onBar(mouseX, mouseY) && barWidth(waypoints()) > barRight() - barLeft()) {
			barScroll -= (scrollY + scrollX) * 40;
		} else if (scrollY != 0) {
			zoom(scrollY > 0 ? 1 : -1, mouseX, mouseY);
		}
		return true;
	}

	@Override
	public boolean mouseClicked(OrbitClick click, boolean doubleClick) {
		if (PlayerMenu.click(this, click.x(), click.y())) {
			return true;
		}
		if (click.button() == InputConstants.MOUSE_BUTTON_RIGHT && Theme.inside(click.x(), click.y(), width - BUTTON - 6, entitiesAt, BUTTON, BUTTON)) {
			pickEntities();
			return true;
		}
		if (super.mouseClicked(click, doubleClick)) {
			return true;
		}
		Waypoint chip = chipAt(click.x(), click.y());
		if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (chip != null) {
				show(chip);
			} else {
				dragging = true;
			}
			return true;
		}
		if (click.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			Waypoint waypoint = chip != null ? chip : waypointAt(click.x(), click.y());
			if (waypoint != null) {
				menu(waypoint, click.x(), click.y());
			} else {
				menu(click.x(), click.y());
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(OrbitClick click, double dragX, double dragY) {
		if (dragging && (dragX != 0 || dragY != 0)) {
			goal = null;
			if (attached) {
				// Pulled away from the player.
				attached = false;
				rebuildWidgets();
			}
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
		if (where != null && where.isFocused()) {
			if (key.key() == InputConstants.KEY_RETURN || key.key() == InputConstants.KEY_NUMPADENTER) {
				where.setTextColor(goAsked() ? Theme.TEXT : Theme.RED);
				return true;
			}
			if (key.key() == InputConstants.KEY_ESCAPE) {
				asking = false;
				rebuildWidgets();
				return true;
			}
			return super.keyPressed(key);
		}
		if (PlayerMenu.isOpen(this) && key.key() == InputConstants.KEY_ESCAPE) {
			PlayerMenu.close();
			return true;
		}
		if (key.matches(OrbitKeys.waypointsKey())) {
			onClose();
			return true;
		}
		return super.keyPressed(key);
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		step(partialTick);
		WorldMap.Dimension dimension = dimension();
		float shown = backgroundShown();
		if (shown < 1) {
			drawMinecraftBackground(graphics, mouseX, mouseY, partialTick);
		}
		float was = OrbitGraphics.fade(shown);
		MapView.sky(graphics, dimension == null ? "" : dimension.id, elsewhere == null && WorldMap.showsCave(), 0, 0, width, height);
		OrbitGraphics.endFade(was);
		if (dimension != null) {
			drawMap(graphics, dimension);
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawContents(graphics, mouseX, mouseY, partialTick);
		if (exporting >= 0) {
			// Without the buttons, for the picture (taken in tick).
			exporting++;
			return;
		}
		int roseX = width - 34;
		MapView.rose(graphics, font, roseX, 32, 0);
		int bx = (int) Math.floor(view.blockX(mouseX));
		int bz = (int) Math.floor(view.blockZ(mouseY));
		Integer by = height(bx, bz);
		line(graphics, bx + ", " + (by == null ? "~" : by) + ", " + bz, 64);
		line(graphics, "x" + multiplier(wantedScale), 76);
		if (where != null) {
			graphics.fill(askX, 29, askX + 140, 47, Theme.PANEL_2);
			graphics.outline(askX, 29, 140, 18, Theme.BORDER_LIGHT);
		}
		drawBar(graphics, mouseX, mouseY);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		PlayerMenu.draw(this, graphics, mouseX, mouseY);
	}

	/** What is on the map: entities, the player, waypoints, the party. */
	private void drawContents(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		LocalPlayer player = minecraft.player;
		if (self() != null && OrbitClient.get().config().mapEntities) {
			Entity under = MapEntities.draw(graphics, (x, z) -> {
				double sx = view.screenX(x);
				double sy = view.screenY(z);
				return sx < -4 || sy < -4 || sx > width + 4 || sy > height + 4 || !open(sx, sy) ? null : new double[] {sx, sy};
			}, partialTick, mouseX, mouseY);
			if (under != null && exporting < 0 && !PlayerMenu.isOpen(this)) {
				graphics.tooltip(font, under.getDisplayName(), mouseX, mouseY);
			}
		}
		if (self() != null && player != null) {
			double x = player.xo + (player.getX() - player.xo) * partialTick;
			double z = player.zo + (player.getZ() - player.zo) * partialTick;
			MapView.arrow(graphics, view.screenX(x), view.screenY(z), player.getYRot(), 0xFFFFFFFF);
		}
		drawWaypoints(graphics, mouseX, mouseY);
		drawParty(graphics, mouseX, mouseY, partialTick);
		drawMarked(graphics);
	}

	/** A ring closing in on the place just gone to. */
	private void drawMarked(OrbitGraphics graphics) {
		float seconds = (System.nanoTime() - markedAt) / 1e9F;
		if (marked == null || seconds > 1.6F) {
			marked = null;
			return;
		}
		int x = (int) Math.round(view.screenX(marked[0] + 0.5));
		int y = (int) Math.round(view.screenY(marked[1] + 0.5));
		int reach = 9 + Math.round(20 * Math.max(0, 1 - seconds * 2.5F));
		int color = Theme.faded(0xFFFFFFFF, Math.min(1, (1.6F - seconds) * 2));
		graphics.outline(x - reach, y - reach, reach * 2 + 1, reach * 2 + 1, color);
	}

	@Override
	public void tick() {
		super.tick();
		if (focusWhere && where != null) {
			// (Not as it opens: the button clicked for it takes the keyboard after that.)
			focusWhere = false;
			setFocused(where);
		}
		if (exporting >= 2) {
			exporting = -1;
			dev.orbit.cosmetic.client.video.RecordKey.screenshotNow();
		}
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
