package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.content.ContentManager;
import dev.orbit.cosmetic.client.content.HotwireBridge;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The mods changed in Content, brought into the running game by Hotwire ({@link HotwireBridge}) instead of a
 * restart. First Hotwire's own prompt, once (its rules ask every mod to show it before switching anything), then the
 * plan as Hotwire says it, which the player accepts or not, then how it went.
 */
public final class HotwireScreen extends OrbitScreen {
	private static final int WIDTH = 300;
	/** The most lines shown: Hotwire's plans are short; a long one is cut with "…". */
	private static final int MOST_LINES = 14;

	private enum Stage { PROMPT, PLANNING, PLAN, APPLYING, DONE }

	private final ContentManager content = ContentManager.get();
	private Stage stage;
	private HotwireBridge.@Nullable Prompt prompt;
	/** When the prompt showed: Hotwire keeps its accept button off for a few seconds, and so does Orbit. */
	private long promptAt;
	private HotwireBridge.@Nullable Plan plan;
	private HotwireBridge.@Nullable Result result;
	private List<FormattedCharSequence> lines = List.of();
	private @Nullable FlatButton accept;

	public HotwireScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.hotwire.title"), parent);
		prompt = HotwireBridge.prompt();
		if (prompt != null) {
			stage = Stage.PROMPT;
			promptAt = System.currentTimeMillis();
		} else {
			stage = Stage.PLANNING;
			plan();
		}
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private void plan() {
		stage = Stage.PLANNING;
		HotwireBridge.plan(content.liveChanges(), planned -> {
			content.applied(planned.settled());
			plan = planned.plan();
			if (plan == null) {
				// Nothing left to change: the game runs the mods as the folder has them.
				result = new HotwireBridge.Result(true, Component.translatable("orbit_cosmetic.hotwire.nothing").getString(), List.of(), List.of());
				stage = Stage.DONE;
			} else {
				stage = Stage.PLAN;
			}
			show();
		});
	}

	private void apply() {
		if (plan == null) {
			return;
		}
		stage = Stage.APPLYING;
		rebuildWidgets();
		plan.accept(done -> {
			result = done;
			content.applied(done.now());
			stage = Stage.DONE;
			show();
		});
	}

	/** Shows the new stage, coming back over whatever Hotwire opened meanwhile (a world reopened around a change). */
	private void show() {
		if (Compat.screen() != this) {
			Compat.setScreen(this);
		} else {
			rebuildWidgets();
		}
	}

	private Component text() {
		return switch (stage) {
			case PROMPT -> Component.literal(String.join("\n", prompt == null ? List.of() : prompt.lines()));
			case PLANNING -> Component.translatable("orbit_cosmetic.hotwire.planning");
			case PLAN -> Component.literal(String.join("\n", plan == null ? List.of() : plan.lines()));
			case APPLYING -> Component.translatable("orbit_cosmetic.hotwire.applying");
			case DONE -> result == null ? Component.empty() : Component.literal(result.message()
				+ (result.later().isEmpty() ? "" : "\n" + Component.translatable("orbit_cosmetic.hotwire.later").getString()));
		};
	}

	private int height() {
		return 64 + lines.size() * 10;
	}

	private int top() {
		return Math.max(6, (height - height()) / 2);
	}

	@Override
	protected void init() {
		List<FormattedCharSequence> all = new ArrayList<>();
		for (String line : text().getString().split("\n")) {
			all.addAll(line.isEmpty() ? List.of(FormattedCharSequence.EMPTY) : font.split(Component.literal(line), WIDTH - 16));
		}
		if (all.size() > MOST_LINES) {
			all = new ArrayList<>(all.subList(0, MOST_LINES - 1));
			all.add(Component.literal("…").getVisualOrderText());
		}
		lines = all;
		int x = width / 2 - WIDTH / 2 + 8;
		int y = top() + height() - 28;
		int half = (WIDTH - 16 - 4) / 2;
		accept = null;
		switch (stage) {
			case PROMPT -> {
				addRenderableWidget(new FlatButton(x, y, half, 20, Component.translatable("orbit_cosmetic.hotwire.not_now"), null, FlatButton.Style.SECONDARY, b -> onClose()));
				accept = addRenderableWidget(new FlatButton(x + half + 4, y, half, 20, Component.literal(prompt == null ? "" : prompt.accept()), "check", FlatButton.Style.PRIMARY,
					b -> {
						if (prompt != null) {
							prompt.accepted().run();
						}
						prompt = null;
						plan();
						rebuildWidgets();
					}));
			}
			case PLANNING, APPLYING -> {
			}
			case PLAN -> {
				addRenderableWidget(new FlatButton(x, y, half, 20, Component.translatable("gui.cancel"), null, FlatButton.Style.SECONDARY, b -> onClose()));
				if (plan != null && plan.canApply()) {
					FlatButton apply = addRenderableWidget(new FlatButton(x + half + 4, y, half, 20,
						Component.translatable(plan.needsReopen() ? "orbit_cosmetic.hotwire.apply_reopen" : "orbit_cosmetic.hotwire.apply"), "check", FlatButton.Style.PRIMARY,
						b -> apply()));
					setInitialFocus(apply);
				}
			}
			case DONE -> addRenderableWidget(new FlatButton(x, y, WIDTH - 16, 20, Component.translatable("gui.back"), null, FlatButton.Style.SECONDARY, b -> onClose()));
		}
	}

	@Override
	public void onClose() {
		if (stage == Stage.PLAN && plan != null) {
			plan.cancel();
		}
		super.onClose();
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (accept != null && prompt != null) {
			// Hotwire's wait before its prompt can be accepted, counted down on the button.
			long left = prompt.waitSeconds() * 1000L - (System.currentTimeMillis() - promptAt);
			accept.active = left <= 0;
			accept.setMessage(left <= 0 ? Component.literal(prompt.accept()) : Component.literal(prompt.accept() + " (" + (left / 1000 + 1) + ")"));
		}
		int x = width / 2 - WIDTH / 2;
		int y = top();
		Theme.panel(graphics, x, y, WIDTH, height());
		Theme.icon(graphics, "update", x + 8, y + 9, Theme.RED);
		// Hotwire's prompt under its own title.
		graphics.text(font, stage == Stage.PROMPT && prompt != null ? Component.literal(prompt.title()) : title, x + 20, y + 9, Theme.TEXT, false);
		int ly = y + 28;
		for (FormattedCharSequence line : lines) {
			graphics.text(font, line, x + 8, ly, Theme.MUTED, false);
			ly += 10;
		}
		if (stage == Stage.PLANNING || stage == Stage.APPLYING) {
			// Working: a bar sweeping across.
			int barWidth = WIDTH - 16;
			float t = (System.currentTimeMillis() % 1200) / 1200f;
			int start = (int) (t * (barWidth + 60)) - 60;
			graphics.fill(x + 8, ly + 6, x + 8 + barWidth, ly + 10, Theme.PANEL_2);
			graphics.fill(x + 8 + Math.max(0, start), ly + 6, x + 8 + Math.min(barWidth, start + 60), ly + 10, Theme.RED);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
