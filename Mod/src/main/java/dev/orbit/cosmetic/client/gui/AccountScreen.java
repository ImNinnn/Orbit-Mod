package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.account.Accounts;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.common.account.AuthException;
import dev.orbit.cosmetic.common.account.StoredAccount;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;

/**
 * The player's accounts: the one playing, the others to switch to (between worlds), adding one (Microsoft sign-in, an
 * offline name, other launchers' accounts when the player agrees), removing one; and the statistics page.
 */
public final class AccountScreen extends OrbitScreen {
	private static final int HEADER = 24;
	private static final int PAD = 8;
	private static final int ROW = 32;

	private final Accounts accounts = Accounts.get();
	private @Nullable UUID switching;
	private @Nullable UUID armedRemove;
	private @Nullable String status;
	private boolean failed;
	private boolean addingOffline;
	private @Nullable EditBox offlineName;
	private final List<Hit> hits = new ArrayList<>();
	private double scroll;

	/** The list glides as it scrolls. */
	private final dev.orbit.cosmetic.client.gui.ui.SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	private int contentHeight;

	private record Hit(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	public AccountScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.accounts.title"), parent);
	}

	/** After signing in or importing: what happened, shown at once. */
	AccountScreen withStatus(String text, boolean error) {
		status = text;
		failed = error;
		return this;
	}

	/** Shows what happened (a switch started elsewhere), now if this screen is open. */
	void showStatus(String text, boolean error) {
		status = text;
		failed = error;
		if (Compat.screen() == this) {
			rebuildWidgets();
		}
	}

	private int px() {
		return panel()[0];
	}

	private int py() {
		return panel()[1];
	}

	private int pw() {
		return panel()[2];
	}

	private int ph() {
		return panel()[3];
	}

	private int listTop() {
		return py() + HEADER + 6;
	}

	private int listBottom() {
		return py() + ph() - PAD - 28 - (addingOffline ? 26 : 0) - (status != null ? 18 : 0);
	}

	@Override
	public boolean isPrivate() {
		return true;
	}

	@Override
	protected void init() {
		backButton(px() - 22, py());
		int right = px() + pw() - PAD;
		Component stats = Component.translatable("orbit_cosmetic.menu.stats.page");
		int statsWidth = font.width(stats) + 28;
		addRenderableWidget(new FlatButton(right - statsWidth, py() + 3, statsWidth, 18, stats, "account", FlatButton.Style.SECONDARY,
			b -> Compat.setScreen(new StatsScreen(this))));
		// Adding accounts, along the bottom.
		int y = py() + ph() - PAD - 20;
		int x = px() + PAD;
		for (String[] add : new String[][] {{"microsoft", "plus"}, {"offline", "player"}, {"import", "download"}}) {
			Component label = Component.translatable("orbit_cosmetic.accounts.add." + add[0]);
			int width = font.width(label) + 28;
			addRenderableWidget(new FlatButton(x, y, width, 20, label, add[1], add[0].equals("microsoft") ? FlatButton.Style.PRIMARY : FlatButton.Style.SECONDARY,
				b -> add(add[0])));
			x += width + 6;
		}
		offlineName = null;
		if (addingOffline) {
			int oy = listBottom() + (status != null ? 18 : 0) + 4;
			offlineName = new EditBox(font, px() + PAD + 6, oy + 5, 140, 10, Component.translatable("orbit_cosmetic.accounts.offline.name"));
			offlineName.setBordered(false);
			offlineName.setMaxLength(16);
			offlineName.setTextColor(Theme.TEXT);
			offlineName.setHint(Component.translatable("orbit_cosmetic.accounts.offline.name").withStyle(ChatFormatting.DARK_GRAY));
			addRenderableWidget(offlineName);
			setInitialFocus(offlineName);
			Component addLabel = Component.translatable("orbit_cosmetic.accounts.offline.add");
			addRenderableWidget(new FlatButton(px() + PAD + 158, oy, font.width(addLabel) + 20, 20, addLabel, null, FlatButton.Style.PRIMARY, b -> addOffline()));
		}
	}

	private void add(String kind) {
		switch (kind) {
			case "microsoft" -> Compat.setScreen(new MicrosoftLoginScreen(this));
			case "offline" -> {
				addingOffline = !addingOffline;
				rebuildWidgets();
			}
			default -> Compat.setScreen(new ImportAccountsScreen(this, accounts.launchers()));
		}
	}

	private void addOffline() {
		String name = offlineName == null ? "" : offlineName.getValue().strip();
		if (!StoredAccount.validName(name)) {
			status(Component.translatable("orbit_cosmetic.accounts.offline.invalid").getString(), true);
			return;
		}
		accounts.addOffline(name);
		addingOffline = false;
		status(Component.translatable("orbit_cosmetic.accounts.added", name).getString(), false);
	}

	private void status(String text, boolean error) {
		status = text;
		failed = error;
		rebuildWidgets();
	}

	private void use(StoredAccount account) {
		switching = account.uuid;
		status = null;
		accounts.switchTo(account).whenComplete((done, error) -> Minecraft.getInstance().execute(() -> {
			switching = null;
			if (error != null) {
				status(message(error), true);
			} else {
				status(Component.translatable("orbit_cosmetic.accounts.switched", done.name).getString(), false);
			}
		}));
	}

	/** Why an account could not be used, as the player should read it. */
	static String message(Throwable error) {
		Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
		if (cause instanceof AuthException auth) {
			return Component.translatable("orbit_cosmetic.accounts.error." + auth.reason.name().toLowerCase(java.util.Locale.ROOT)).getString();
		}
		if (cause instanceof IllegalStateException) {
			return Component.translatable("orbit_cosmetic.accounts.leave_world").getString();
		}
		return Component.translatable("orbit_cosmetic.accounts.error.other").getString() + " (" + cause.getMessage() + ")";
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int px = px();
		int py = py();
		int pw = pw();
		int ph = ph();
		Theme.panel(graphics, px, py, pw, ph);
		graphics.fill(px + 1, py + 1, px + pw - 1, py + HEADER, Theme.PANEL_2);
		Theme.icon(graphics, "account", px + PAD, py + 8, Theme.RED);
		graphics.text(font, title, px + PAD + 13, py + 8, Theme.TEXT, false);
		if (!Accounts.canSwitch()) {
			Component note = Component.translatable("orbit_cosmetic.accounts.leave_world");
			graphics.text(font, note, px + PAD + 13 + font.width(title) + 12, py + 8, Theme.YELLOW, false);
		}
		if (addingOffline && offlineName != null) {
			Theme.panel(graphics, offlineName.getX() - 6, offlineName.getY() - 5, 152, 20, Theme.BACKGROUND);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		hits.clear();
		int top = listTop();
		int bottom = listBottom();
		int x = px + PAD;
		int width = pw - PAD * 2;
		boolean inList = mouseY >= top && mouseY < bottom;
		Component tooltip = null;
		graphics.enableScissor(x, top, x + width, bottom);
		int y = top - (int) scroll;
		List<StoredAccount> list = accounts.accounts();
		for (StoredAccount account : list) {
			if (y + ROW >= top && y <= bottom) {
				Component hovered = row(graphics, account, x, y, width, mouseX, mouseY, inList);
				tooltip = hovered != null ? hovered : tooltip;
			}
			y += ROW;
		}
		contentHeight = y + (int) scroll - top;
		graphics.disableScissor();
		if (list.isEmpty()) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.accounts.none").withStyle(ChatFormatting.GRAY), x + width / 2, top + 20, Theme.TEXT);
		}
		if (status != null) {
			ContentScreen.statusBar(graphics, font, status, failed, x, bottom + 3, width);
		}
		if (tooltip != null) {
			graphics.tooltip(font, tooltip, mouseX, mouseY);
		}
	}

	private @Nullable Component row(OrbitGraphics graphics, StoredAccount account, int x, int y, int width, int mouseX, int mouseY, boolean inList) {
		boolean current = accounts.isCurrent(account);
		boolean hot = inList && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ROW - 2;
		graphics.fill(x, y, x + width, y + ROW - 2, current ? 0x2042C26B : hot ? Theme.PANEL_HOVER : 0);
		SocialPopups.face(graphics, account.uuid, account.name, x + 5, y + 5, 20);
		graphics.text(font, Component.literal(account.name), x + 32, y + 5, Theme.TEXT, false);
		long now = System.currentTimeMillis();
		boolean needsSignIn = account.kind == StoredAccount.Kind.MICROSOFT && !account.tokenFresh(now) && !account.renewable();
		String detail = Component.translatable("orbit_cosmetic.accounts.kind." + account.kind.name().toLowerCase(java.util.Locale.ROOT)).getString()
			+ " · " + source(account.source);
		graphics.text(font, Component.literal(font.plainSubstrByWidth(detail, width - 200)), x + 32, y + 16, Theme.FAINT, false);
		int bx = x + width - 4;
		Component tooltip = null;
		// Remove (pressed twice), not the account playing.
		if (!current) {
			bx -= 14;
			boolean armed = account.uuid.equals(armedRemove);
			boolean removeHot = inList && mouseX >= bx - 2 && mouseX < bx + 11 && mouseY >= y + 9 && mouseY < y + 22;
			Theme.icon(graphics, "trash", bx, y + 11, removeHot || armed ? Theme.RED : Theme.FAINT);
			hits.add(new Hit(bx - 2, y + 9, 13, 13, () -> {
				if (account.uuid.equals(armedRemove)) {
					armedRemove = null;
					accounts.remove(account);
				} else {
					armedRemove = account.uuid;
				}
			}));
			if (removeHot) {
				tooltip = Component.translatable(armed ? "orbit_cosmetic.accounts.remove_confirm" : "orbit_cosmetic.accounts.remove");
			}
		}
		int bw = 86;
		bx -= bw + 8;
		if (current) {
			Theme.icon(graphics, "check", bx + 6, y + 10, Theme.GREEN);
			graphics.text(font, Component.translatable("orbit_cosmetic.accounts.playing"), bx + 18, y + 11, Theme.GREEN, false);
		} else if (account.uuid.equals(switching)) {
			Theme.progressBar(graphics, bx, y + 11, bw, 8, -1);
		} else if (needsSignIn) {
			boolean buttonHot = inList && mouseX >= bx && mouseX < bx + bw && mouseY >= y + 6 && mouseY < y + 22;
			Theme.panel(graphics, bx, y + 6, bw, 16, buttonHot ? Theme.PANEL_HOVER : Theme.PANEL_2);
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.accounts.sign_in_again"), bx + bw / 2, y + 10, Theme.YELLOW);
			hits.add(new Hit(bx, y + 6, bw, 16, () -> Compat.setScreen(new MicrosoftLoginScreen(this))));
			if (buttonHot) {
				tooltip = Component.translatable("orbit_cosmetic.accounts.sign_in_again.tooltip");
			}
		} else {
			boolean usable = Accounts.canSwitch() && switching == null;
			boolean buttonHot = usable && inList && mouseX >= bx && mouseX < bx + bw && mouseY >= y + 6 && mouseY < y + 22;
			Theme.panel(graphics, bx, y + 6, bw, 16, !usable ? Theme.PANEL_2 : buttonHot ? Theme.RED : Theme.RED_DARK);
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.accounts.use"), bx + bw / 2, y + 10, usable ? Theme.TEXT : Theme.FAINT);
			if (usable) {
				hits.add(new Hit(bx, y + 6, bw, 16, () -> use(account)));
			}
		}
		return tooltip;
	}

	/** Where an account came from, as shown. */
	private static String source(String source) {
		return switch (source) {
			case "launch" -> Component.translatable("orbit_cosmetic.accounts.source.launch").getString();
			case "microsoft" -> Component.translatable("orbit_cosmetic.accounts.source.microsoft").getString();
			case "offline" -> Component.translatable("orbit_cosmetic.accounts.source.offline").getString();
			default -> Component.translatable("orbit_cosmetic.accounts.source.launcher", source).getString();
		};
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (event.y() >= listTop() && event.y() < listBottom()) {
			for (Hit hit : List.copyOf(hits)) {
				if (hit.contains(event.x(), event.y())) {
					hit.action().run();
					return true;
				}
			}
		}
		armedRemove = null;
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		smooth.by(-scrollY * 30, contentHeight - (listBottom() - listTop()));
		return true;
	}
}
