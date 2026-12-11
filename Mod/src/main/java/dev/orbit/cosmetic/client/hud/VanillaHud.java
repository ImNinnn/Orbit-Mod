package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The game's scoreboard and status effects in the look of Orbit's components, while the HUD has the scoreboard or
 * effects component: drawn where the game draws them (the scoreboard on the right, the effects in the top right
 * corner), in place of the game's own.
 */
public final class VanillaHud {
	/** The game's: at most 15 lines on the scoreboard. */
	private static final int MOST_LINES = 15;
	private static final int LINE = 10;
	/** An effect's box in each style: the bar style's is the game's icon (24, a pixel apart); the timer's has the time under it. */
	private static final int BAR_W = 24;
	private static final int BAR_H = 24;
	private static final int TIMER_W = 28;
	private static final int TIMER_H = 33;
	private static final int GAP = 1;

	/** The longest each effect has had since it began (ticks), for its bar: the game keeps only what is left. */
	private static final Map<String, Integer> LONGEST = new HashMap<>();
	/** Where each was last drawn ({left, top, width, height}) and when, for the HUD editor. */
	private static int @Nullable [] scoreboardAt;
	private static long scoreboardWhen;
	private static int @Nullable [] effectsAt;
	private static long effectsWhen;

	private VanillaHud() {
	}

	private static @Nullable HudComponent find(HudComponent.Type type) {
		if (HudLayout.allHidden() || Minecraft.getInstance().level == null) {
			return null;
		}
		for (HudComponent component : HudLayout.components()) {
			if (component.type == type) {
				return component.hidden ? null : component;
			}
		}
		return null;
	}

	/** The component that styles the scoreboard, or null. */
	public static @Nullable HudComponent scoreboard() {
		return find(HudComponent.Type.SCOREBOARD);
	}

	/** The component that styles the status effects, or null. */
	public static @Nullable HudComponent effects() {
		return find(HudComponent.Type.EFFECTS);
	}

	/** Whether the game's scoreboard or effects were drawn just now (in this look). */
	static boolean drawn(HudComponent.Type type) {
		long when = type == HudComponent.Type.SCOREBOARD ? scoreboardWhen : effectsWhen;
		int[] at = type == HudComponent.Type.SCOREBOARD ? scoreboardAt : effectsAt;
		return at != null && at[2] > 0 && System.currentTimeMillis() - when < 500;
	}

	/** Where the component stands on a screen of this size: as last drawn, else as a sample would. */
	static int[] bounds(HudComponent component, int screenWidth, int screenHeight) {
		if (component.type == HudComponent.Type.SCOREBOARD) {
			if (drawn(component.type)) {
				return scoreboardAt;
			}
			int[] size = sampleSize(component);
			return new int[] {screenWidth - size[0] - 1, screenHeight / 2 - size[1] / 2, size[0], size[1]};
		}
		if (drawn(component.type)) {
			return effectsAt;
		}
		int[] size = sampleSize(component);
		return new int[] {screenWidth - size[0], 1, size[0], size[1]};
	}

	/** Where the scoreboard was drawn just now (in the game's look or Orbit's), or null when there is none. */
	static int @Nullable [] scoreboardBox() {
		return scoreboardAt != null && scoreboardAt[2] > 0 && System.currentTimeMillis() - scoreboardWhen < 500 ? scoreboardAt : null;
	}

	/**
	 * Notes where the game draws its own scoreboard (for components docked against it): as wide as its title or its
	 * longest line (name, ": ", score), its lines' bottom a third of their height under the middle, 1 from the right.
	 */
	public static void gameScoreboard(Objective objective, int screenWidth, int screenHeight) {
		Font font = Minecraft.getInstance().font;
		List<Line> lines = lines(objective);
		int w = font.width(objective.getDisplayName());
		int spacer = font.width(": ");
		for (Line line : lines) {
			w = Math.max(w, font.width(line.name()) + spacer + font.width(line.score()));
		}
		int linesH = lines.size() * 9;
		int bottom = screenHeight / 2 + linesH / 3;
		int left = screenWidth - w - 5;
		int top = bottom - linesH - 10;
		scoreboardAt = new int[] {left, top, screenWidth - 1 - left, bottom - top};
		scoreboardWhen = System.currentTimeMillis();
	}

	/** Its size as a sample (the add menu's cards, the editor without a scoreboard or effects). */
	static int[] sampleSize(HudComponent component) {
		if (component.type == HudComponent.Type.SCOREBOARD) {
			return new int[] {96, 18 + 4 * LINE};
		}
		boolean timer = component.is("timer");
		return new int[] {3 * ((timer ? TIMER_W : BAR_W) + GAP) - GAP, timer ? TIMER_H : BAR_H};
	}

	// ---------------------------------------------------------------- the scoreboard

	/** A line: who and their score, as the server formats them. */
	private record Line(Component name, Component score) {
	}

	private static List<Line> lines(Objective objective) {
		Scoreboard scoreboard = objective.getScoreboard();
		List<Line> lines = new ArrayList<>();
		//? if >=1.20.3 {
		var format = objective.numberFormatOrDefault(net.minecraft.network.chat.numbers.StyledFormat.SIDEBAR_DEFAULT);
		boolean plain = objective.numberFormat() == null;
		var entries = scoreboard.listPlayerScores(objective).stream().filter(entry -> !entry.isHidden())
			.sorted(java.util.Comparator.comparing(net.minecraft.world.scores.PlayerScoreEntry::value).reversed()
				.thenComparing(net.minecraft.world.scores.PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER))
			.limit(MOST_LINES).toList();
		for (var entry : entries) {
			PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
			// The game's default format is red numbers: the component's own colour instead.
			Component score = plain ? Component.literal(Integer.toString(entry.value())) : entry.formatValue(format);
			lines.add(new Line(PlayerTeam.formatNameForTeam(team, entry.ownerName()), score));
		}
		//?} else {
		/*List<net.minecraft.world.scores.Score> scores = new ArrayList<>(scoreboard.getPlayerScores(objective));
		scores.removeIf(score -> score.getOwner() == null || score.getOwner().startsWith("#"));
		// Sorted from the lowest: the highest are shown, at the top.
		java.util.Collections.reverse(scores);
		for (var score : scores.subList(0, Math.min(MOST_LINES, scores.size()))) {
			PlayerTeam team = scoreboard.getPlayersTeam(score.getOwner());
			lines.add(new Line(PlayerTeam.formatNameForTeam(team, Component.literal(score.getOwner())), Component.literal(Integer.toString(score.getScore()))));
		}
		*///?}
		return lines;
	}

	/** Draws the scoreboard as the game would place it: on the right, around the middle. */
	public static void drawScoreboard(OrbitGraphics graphics, Objective objective, HudComponent component, int screenWidth, int screenHeight) {
		Font font = Minecraft.getInstance().font;
		Component title = objective.getDisplayName();
		List<Line> lines = lines(objective);
		int w = font.width(title) + 16;
		for (Line line : lines) {
			w = Math.max(w, 6 + font.width(line.name()) + 10 + font.width(line.score()) + 6);
		}
		int h = 18 + lines.size() * LINE;
		// As the game: the lines' bottom a third of their height under the middle.
		int bottom = screenHeight / 2 + lines.size() * LINE / 3;
		int x = screenWidth - w - 1;
		int y = Math.max(0, bottom - h);
		draw(graphics, component, x, y, w, title, lines, font);
		scoreboardAt = new int[] {x, y, w, h};
		scoreboardWhen = System.currentTimeMillis();
	}

	private static void draw(OrbitGraphics graphics, HudComponent component, int x, int y, int w, Component title, List<Line> lines, Font font) {
		int h = 18 + lines.size() * LINE;
		int text = 0xFF000000 | component.color;
		int accent = 0xFF000000 | component.accent;
		if (component.background) {
			graphics.fill(x, y, x + w, y + h, 0xB01C1C20);
			graphics.outline(x, y, w, h, 0xC02E2E35);
			graphics.fill(x, y, x + 2, y + h, accent);
			graphics.fill(x + 6, y + 14, x + w - 6, y + 15, 0x40FFFFFF);
		}
		graphics.centeredText(font, title, x + 1 + w / 2, y + 4, text);
		int ly = y + 18;
		for (Line line : lines) {
			graphics.text(font, line.name(), x + 6, ly, text, false);
			graphics.text(font, line.score(), x + w - 6 - font.width(line.score()), ly, accent, false);
			ly += LINE;
		}
	}

	/** An example of the scoreboard (the add menu's card, the editor without one), with its top left corner here. */
	static void drawScoreboardSample(OrbitGraphics graphics, HudComponent component, int x, int y) {
		Font font = Minecraft.getInstance().font;
		List<Line> lines = List.of(new Line(Component.literal("Alex"), Component.literal("12")), new Line(Component.literal("Steve"), Component.literal("9")),
			new Line(Component.literal("Sunny"), Component.literal("7")), new Line(Component.literal("Kai"), Component.literal("3")));
		draw(graphics, component, x, y, sampleSize(component)[0], Component.translatable("orbit_cosmetic.hud.sample.kills"), lines, font);
	}

	// ---------------------------------------------------------------- the effects

	/** One shown effect: its texture, level, ticks left (-1 for ever), the longest it had, whether a beacon's, and its colour. */
	private record Shown(Identifier texture, int amplifier, int left, int total, boolean ambient, int color) {
	}

	/**
	 * Draws the effects where the game does: the good ones in a row along the top right, the bad ones in a row under
	 * them, each in a box with a bar or the time left.
	 */
	public static void drawEffects(OrbitGraphics graphics, HudComponent component, int screenWidth) {
		var player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		List<Shown> good = new ArrayList<>();
		List<Shown> bad = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (MobEffectInstance effect : player.getActiveEffects()) {
			if (!effect.showIcon()) {
				continue;
			}
			var key = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value());
			if (key == null) {
				continue;
			}
			String which = key + "#" + effect.getAmplifier();
			seen.add(which);
			int left = effect.isInfiniteDuration() ? -1 : effect.getDuration();
			int total = left < 0 ? -1 : Math.max(left, LONGEST.getOrDefault(which, 0));
			LONGEST.put(which, total);
			Identifier texture = Identifier.fromNamespaceAndPath(key.getNamespace(), "textures/mob_effect/" + key.getPath() + ".png");
			Shown shown = new Shown(texture, effect.getAmplifier(), left, total, effect.isAmbient(), 0xFF000000 | effect.getEffect().value().getColor());
			(effect.getEffect().value().isBeneficial() ? good : bad).add(shown);
		}
		LONGEST.keySet().retainAll(seen);
		effectsAt = drawRows(graphics, component, screenWidth, good, bad);
		effectsWhen = System.currentTimeMillis();
	}

	/** Draws the two rows; returns where they are. */
	private static int[] drawRows(OrbitGraphics graphics, HudComponent component, int screenWidth, List<Shown> good, List<Shown> bad) {
		boolean timer = component.is("timer");
		int w = timer ? TIMER_W : BAR_W;
		int h = timer ? TIMER_H : BAR_H;
		int widest = Math.max(good.size(), bad.size()) * (w + GAP) - GAP;
		int rows = (good.isEmpty() ? 0 : 1) + (bad.isEmpty() ? 0 : 1);
		int y = 1;
		for (List<Shown> row : List.of(good, bad)) {
			if (row.isEmpty()) {
				continue;
			}
			for (int i = 0; i < row.size(); i++) {
				drawEffect(graphics, component, row.get(i), screenWidth - (i + 1) * (w + GAP), y, w, h, timer);
			}
			y += h + 2;
		}
		return new int[] {screenWidth - Math.max(0, widest) - GAP, 1, Math.max(0, widest), Math.max(0, rows * (h + 2) - 2)};
	}

	private static void drawEffect(OrbitGraphics graphics, HudComponent component, Shown effect, int x, int y, int w, int h, boolean timer) {
		Font font = Minecraft.getInstance().font;
		if (component.background) {
			graphics.fill(x, y, x + w, y + h, 0xB01C1C20);
			graphics.outline(x, y, w, h, effect.ambient() ? 0xFFD1A45C : 0xC02E2E35);
		}
		// Blinking in its last ten seconds, as the game's do.
		boolean shown = effect.left() < 0 || effect.left() > 200 || (System.currentTimeMillis() / 250) % 2 == 0;
		int ix = x + (w - 18) / 2;
		int iy = y + 3;
		if (shown) {
			graphics.image(effect.texture(), ix, iy, ix + 18, iy + 18, 0, 1, 0, 1);
		}
		if (effect.amplifier() > 0) {
			String level = roman(effect.amplifier() + 1);
			graphics.text(font, level, x + w - font.width(level) - 1, iy + 11, 0xFFFFFFFF, true);
		}
		if (timer) {
			String time = time(effect.left());
			graphics.centeredText(font, time, x + w / 2, y + h - 10, effect.left() >= 0 && effect.left() <= 200 ? 0xFFFF5555 : 0xFF000000 | component.color);
		} else {
			float progress = effect.left() < 0 || effect.total() <= 0 ? 1 : Math.min(1F, effect.left() / (float) effect.total());
			int bx0 = x + 3;
			int bx1 = x + w - 3;
			int by = y + h - 3;
			graphics.fill(bx0, by, bx1, by + 1, 0x80000000);
			graphics.fill(bx0, by, bx0 + Math.round((bx1 - bx0) * progress), by + 1, effect.color());
		}
	}

	/** An example of the effects (the add menu's card, the editor without any), with its top left corner here. */
	static void drawEffectsSample(OrbitGraphics graphics, HudComponent component, int x, int y) {
		int width = sampleSize(component)[0];
		List<Shown> good = List.of(
			new Shown(Identifier.withDefaultNamespace("textures/mob_effect/speed.png"), 1, 2400, 3600, false, 0xFF33EBFF),
			new Shown(Identifier.withDefaultNamespace("textures/mob_effect/night_vision.png"), 0, 5400, 9600, false, 0xFFC2FF66),
			new Shown(Identifier.withDefaultNamespace("textures/mob_effect/regeneration.png"), 0, 300, 900, true, 0xFFCD5CAB));
		graphics.push();
		graphics.translate(x + width, y - 1);
		drawRows(graphics, component, 0, good, List.of());
		graphics.pop();
	}

	/** Ticks as minutes and seconds (hours past an hour), or "∞". */
	private static String time(int ticks) {
		if (ticks < 0) {
			return "∞";
		}
		int seconds = ticks / 20;
		if (seconds >= 3600) {
			return seconds / 3600 + "h";
		}
		return seconds / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", seconds % 60);
	}

	private static String roman(int number) {
		String[] numerals = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return number >= 0 && number < numerals.length ? numerals[number] : Integer.toString(number);
	}
}
