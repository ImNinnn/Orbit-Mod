package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.Hotspot;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.client.video.SoundSources;
import dev.orbit.cosmetic.common.audio.AudioSource;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * What recordings hear: the game, and the microphones and programs the player added, each with its volume and how
 * loud it is right now. The sources are only listened to while this screen is open (and while recording).
 */
public final class SoundSourcesScreen extends OrbitScreen {
	private static final int ROW = 30;
	private static final int PICK_ROW = 16;

	private @Nullable SoundSources hearing;
	private final List<Hotspot> picks = new ArrayList<>();
	private final List<AudioSource> offered = new ArrayList<>();
	private boolean adding;
	private boolean looking;
	private boolean hearsApps = true;
	private @Nullable String problem;
	private int scroll;
	/** The slider held: a source's, or the game's (null) when {@code sliding}. */
	private @Nullable AudioSource slid;
	private boolean sliding;
	private final List<Float> levels = new ArrayList<>();

	public SoundSourcesScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.sources.title"), parent);
	}

	private static ClientConfig config() {
		return OrbitClient.get().config();
	}

	private static List<AudioSource> sources() {
		return config().recordSources;
	}

	@Override
	protected int[] panel() {
		int w = Math.min(width - 20, 360);
		int h = Math.min(height - 16, 270);
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	private int visible() {
		return Math.max(1, (panel()[3] - 24 - 46) / (adding ? PICK_ROW : ROW));
	}

	private static Component name(AudioSource source) {
		return source.name.isEmpty() ? Component.translatable("orbit_cosmetic.sources.default") : Component.literal(source.name);
	}

	/** Hears the sources there are now. */
	private void hear() {
		if (hearing != null) {
			hearing.close();
		}
		hearing = SoundSources.open(sources());
		levels.clear();
	}

	@Override
	protected void init() {
		if (hearing == null) {
			hear();
		}
		picks.clear();
		int[] panel = panel();
		int x = panel[0] + 8;
		int w = panel[2] - 16;
		int by = panel[1] + panel[3] - 26;
		if (adding) {
			int count = lines().size();
			scroll = Clamp.clamp(scroll, 0, Math.max(0, count - visible()));
			List<Object> lines = lines();
			for (int i = 0; i < visible() && scroll + i < count; i++) {
				if (!(lines.get(scroll + i) instanceof AudioSource source)) {
					picks.add(null);
					continue;
				}
				Hotspot spot = addRenderableWidget(new Hotspot(name(source), h -> {
					sources().add(new AudioSource(source.kind, source.id, source.name));
					config().save();
					adding = false;
					scroll = 0;
					hear();
					rebuildWidgets();
				}));
				spot.place(x, panel[1] + 26 + i * PICK_ROW, w, PICK_ROW - 1);
				picks.add(spot);
			}
			FlatButton again = addRenderableWidget(new FlatButton(x, by, (w - 4) / 2, 18, Component.translatable("orbit_cosmetic.sources.again"), "search",
				FlatButton.Style.SECONDARY, b -> look()));
			again.active = !looking;
			addRenderableWidget(new FlatButton(x + (w - 4) / 2 + 4, by, (w - 4) / 2, 18, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> {
				adding = false;
				scroll = 0;
				rebuildWidgets();
			}));
			return;
		}
		scroll = Clamp.clamp(scroll, 0, Math.max(0, sources().size() + 1 - visible()));
		for (int i = 0; i < visible() && scroll + i < sources().size() + 1; i++) {
			int index = scroll + i - 1;
			if (index < 0) {
				continue;
			}
			AudioSource source = sources().get(index);
			int y = panel[1] + 26 + i * ROW;
			Hotspot toggle = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.sources.on"), h -> {
				source.on = !source.on;
				config().save();
				hear();
			}));
			toggle.place(x + w - 46, y + 8, 22, 12);
			addRenderableWidget(FlatButton.icon(x + w - 20, y + 5, 16, "trash", Component.translatable("orbit_cosmetic.sources.remove"), FlatButton.Style.DANGER, b -> {
				sources().remove(source);
				config().save();
				hear();
				rebuildWidgets();
			}));
		}
		addRenderableWidget(new FlatButton(x, by, (w - 4) / 2, 18, Component.translatable("orbit_cosmetic.sources.add"), "plus", FlatButton.Style.PRIMARY, b -> {
			adding = true;
			scroll = 0;
			look();
		}));
		addRenderableWidget(new FlatButton(x + (w - 4) / 2 + 4, by, (w - 4) / 2, 18, CommonComponents.GUI_DONE, null, FlatButton.Style.SECONDARY, b -> onClose()));
	}

	private void look() {
		looking = true;
		problem = null;
		rebuildWidgets();
		Util.ioPool().execute(() -> {
			List<AudioSource> found = new ArrayList<>();
			String failed = null;
			boolean apps = true;
			try {
				apps = SoundSources.system().hearsApps();
				found.addAll(SoundSources.system().find());
			} catch (IOException | RuntimeException e) {
				failed = String.valueOf(e.getMessage());
			}
			String why = failed;
			boolean hears = apps;
			minecraft.execute(() -> {
				looking = false;
				problem = why;
				hearsApps = hears;
				offered.clear();
				found.stream().filter(source -> sources().stream().noneMatch(source::same)).forEach(offered::add);
				if (dev.orbit.cosmetic.client.compat.Compat.screen() == this) {
					rebuildWidgets();
				}
			});
		});
	}

	/** The list to add from: headings (text) and sources. */
	private List<Object> lines() {
		List<Object> lines = new ArrayList<>();
		lines.add(Component.translatable("orbit_cosmetic.sources.microphones"));
		offered.stream().filter(source -> source.kind == AudioSource.Kind.MICROPHONE).forEach(lines::add);
		lines.add(Component.translatable("orbit_cosmetic.sources.apps"));
		offered.stream().filter(source -> source.kind == AudioSource.Kind.APP).forEach(lines::add);
		return lines;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll -= (int) Math.signum(scrollY);
		rebuildWidgets();
		return true;
	}

	// ---------------------------------------------------------------- the volume sliders

	private int sliderX() {
		return panel()[0] + panel()[2] - 8 - 46 - 96;
	}

	private void slide(double mouseX) {
		float volume = Math.round(Clamp.clamp((float) (mouseX - sliderX()) / 86F, 0F, 1F) * 40) / 20F;
		if (slid == null) {
			config().recordGameVolume = volume;
		} else {
			slid.volume = volume;
		}
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		int[] panel = panel();
		int row = (int) Math.floor((event.y() - panel[1] - 26) / ROW);
		if (!adding && row >= 0 && row < visible() && scroll + row < sources().size() + 1 && event.x() >= sliderX() - 4 && event.x() < sliderX() + 92) {
			slid = scroll + row == 0 ? null : sources().get(scroll + row - 1);
			sliding = true;
			slide(event.x());
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		if (sliding) {
			slide(event.x());
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		if (sliding) {
			sliding = false;
			config().save();
			return true;
		}
		return super.mouseReleased(event);
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] panel = panel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		graphics.text(font, title, panel[0] + 8, panel[1] + 9, Theme.TEXT, false);
		int x = panel[0] + 8;
		int w = panel[2] - 16;
		int top = panel[1] + 26;
		if (adding) {
			drawOffered(graphics, x, top, w);
		} else {
			for (int i = 0; i < visible() && scroll + i < sources().size() + 1; i++) {
				int index = scroll + i - 1;
				AudioSource source = index < 0 ? null : sources().get(index);
				drawSource(graphics, source, index, x, top + i * ROW, w);
			}
			int under = top + Math.min(visible(), sources().size() + 1 - scroll) * ROW + 4;
			for (FormattedCharSequence line : font.split(Component.translatable(sources().isEmpty() ? "orbit_cosmetic.sources.empty" : "orbit_cosmetic.sources.note")
				.withStyle(ChatFormatting.DARK_GRAY), w - 8)) {
				if (under < panel[1] + panel[3] - 36) {
					graphics.text(font, line, x + 4, under, Theme.TEXT, false);
				}
				under += 10;
			}
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}

	private void drawOffered(OrbitGraphics graphics, int x, int top, int w) {
		if (looking || problem != null) {
			graphics.centeredText(font, looking ? Component.translatable("orbit_cosmetic.sources.looking") : Component.translatable("orbit_cosmetic.sources.failed", problem),
				x + w / 2, top + 20, Theme.MUTED);
			return;
		}
		List<Object> lines = lines();
		int y = top;
		for (int i = 0; i < picks.size(); i++, y += PICK_ROW) {
			Object line = lines.get(scroll + i);
			Hotspot spot = picks.get(i);
			if (line instanceof AudioSource source && spot != null) {
				if ((spot.isHovered() || spot.isFocused())) {
					graphics.fill(x, y, x + w, y + PICK_ROW - 1, Theme.PANEL_HOVER);
				}
				Theme.icon(graphics, source.kind == AudioSource.Kind.APP ? "speaker" : "mic", x + 5, y + 3, Theme.MUTED);
				graphics.text(font, Theme.clip(font, name(source), w - 26), x + 20, y + 4, Theme.TEXT, false);
				spot.drawFocus(graphics);
			} else if (line instanceof Component heading) {
				graphics.text(font, heading, x + 2, y + 5, Theme.RED, false);
			}
		}
		if (offered.stream().noneMatch(source -> source.kind == AudioSource.Kind.APP) && scroll + picks.size() >= lines.size()) {
			Component none = Component.translatable(hearsApps ? "orbit_cosmetic.sources.no_apps" : "orbit_cosmetic.sources.apps_unsupported");
			for (FormattedCharSequence line : font.split(none.copy().withStyle(ChatFormatting.DARK_GRAY), w - 8)) {
				graphics.text(font, line, x + 4, y + 3, Theme.TEXT, false);
				y += 10;
			}
		}
	}

	/** A source (null: the game), with its level and volume. */
	private void drawSource(OrbitGraphics graphics, @Nullable AudioSource source, int index, int x, int y, int w) {
		Theme.panel(graphics, x, y, w, ROW - 3, Theme.PANEL_2);
		boolean on = source == null ? config().recordSound : source.on;
		Theme.icon(graphics, source == null ? "block" : source.kind == AudioSource.Kind.APP ? "speaker" : "mic", x + 6, y + 9, on ? Theme.TEXT : Theme.FAINT);
		Component label = source == null ? Component.translatable("orbit_cosmetic.sources.game") : name(source);
		int textW = sliderX() - x - 28;
		graphics.text(font, Theme.clip(font, label, textW), x + 20, y + 5, on ? Theme.TEXT : Theme.FAINT, false);
		SoundSources.Heard heard = source == null || hearing == null ? null : hearing.heard().stream().filter(one -> one.source == source).findFirst().orElse(null);
		if (source == null && !on) {
			graphics.text(font, Theme.clip(font, Component.translatable("orbit_cosmetic.sources.game.off"), textW), x + 20, y + 15, Theme.FAINT, false);
		} else if (heard != null && heard.problem != null) {
			graphics.text(font, Theme.clip(font, Component.literal(heard.problem), textW), x + 20, y + 15, 0xFFFFB0B0, false);
		} else if (heard != null) {
			// How loud it is: up at once, down slowly.
			while (levels.size() <= index) {
				levels.add(0F);
			}
			float level = Math.max(Math.min(1, heard.peak() * source.volume), levels.get(index) * 0.92F);
			levels.set(index, level);
			graphics.fill(x + 20, y + 18, x + 20 + textW, y + 20, Theme.PANEL);
			graphics.fill(x + 20, y + 18, x + 20 + Math.round(textW * (float) Math.sqrt(level)), y + 20, level > 0.95F ? Theme.RED : Theme.GREEN);
		}
		float volume = source == null ? config().recordGameVolume : source.volume;
		int sx = sliderX();
		int sy = y + 15;
		graphics.fill(sx, sy, sx + 86, sy + 2, Theme.PANEL);
		int knob = sx + Math.round(86 * volume / 2);
		graphics.fill(sx, sy, knob, sy + 2, Theme.BLUE);
		graphics.fill(knob - 2, sy - 3, knob + 3, sy + 5, Theme.TEXT);
		String percent = Math.round(volume * 100) + "%";
		graphics.text(font, percent, sx + 86 - font.width(percent), y + 3, Theme.MUTED, false);
		if (source != null) {
			Theme.toggleSwitch(graphics, x + w - 46, y + 8, source.on);
		}
	}

	@Override
	public void removed() {
		if (hearing != null) {
			hearing.close();
			hearing = null;
		}
		super.removed();
	}
}
