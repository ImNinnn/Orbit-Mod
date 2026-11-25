package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.account.Accounts;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.common.account.LauncherAccounts;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Asks before anything is read from another launcher: which launchers were found, what Orbit would take from them
 * (account names, and sign-in tokens kept encrypted in Orbit's folder, never sent anywhere), and which to import. None
 * is chosen until the player ticks it.
 */
public final class ImportAccountsScreen extends OrbitScreen {
	private static final int WIDTH = 340;

	private final AccountScreen accountScreen;
	private final List<LauncherAccounts.Launcher> launchers;
	private final Set<LauncherAccounts.Launcher> chosen = new HashSet<>();
	private boolean importing;

	public ImportAccountsScreen(AccountScreen parent, List<LauncherAccounts.Launcher> launchers) {
		super(Component.translatable("orbit_cosmetic.accounts.import.title"), parent);
		this.accountScreen = parent;
		this.launchers = List.copyOf(launchers);
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private int left() {
		return (width - WIDTH) / 2;
	}

	private int top() {
		return height / 2 - 60 - launchers.size() * 7;
	}

	private int listY() {
		return top() + 58;
	}

	@Override
	protected void init() {
		int y = listY() + Math.max(1, launchers.size()) * 16 + 10;
		int half = (WIDTH - 4) / 2;
		FlatButton importButton = addRenderableWidget(new FlatButton(left(), y, half, 20, Component.translatable("orbit_cosmetic.accounts.import.go"), "download",
			FlatButton.Style.PRIMARY, b -> importChosen()));
		importButton.active = !chosen.isEmpty() && !importing;
		addRenderableWidget(new FlatButton(left() + half + 4, y, half, 20, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY,
			b -> Compat.setScreen(accountScreen)));
	}

	private void importChosen() {
		importing = true;
		rebuildWidgets();
		List<LauncherAccounts.Launcher> list = new ArrayList<>();
		for (LauncherAccounts.Launcher launcher : launchers) {
			if (chosen.contains(launcher)) {
				list.add(launcher);
			}
		}
		Accounts.get().importFrom(list).whenComplete((count, error) -> Minecraft.getInstance().execute(() -> Compat.setScreen(accountScreen.withStatus(error != null
			? AccountScreen.message(error) : Component.translatable("orbit_cosmetic.accounts.import.done", count).getString(), error != null))));
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		int left = left();
		int top = top();
		int height = listY() - top + Math.max(1, launchers.size()) * 16 + 46;
		Theme.panel(graphics, left - 10, top - 10, WIDTH + 20, height, Theme.PANEL);
		graphics.text(font, title, left, top, Theme.TEXT, false);
		int y = top + 16;
		for (FormattedCharSequence line : font.split(Component.translatable("orbit_cosmetic.accounts.import.explain"), WIDTH)) {
			graphics.text(font, line, left, y, Theme.MUTED, false);
			y += 10;
		}
		y = listY();
		if (launchers.isEmpty()) {
			graphics.text(font, Component.translatable("orbit_cosmetic.accounts.import.none"), left, y + 2, Theme.FAINT, false);
		}
		for (LauncherAccounts.Launcher launcher : launchers) {
			boolean hot = mouseX >= left && mouseX < left + WIDTH && mouseY >= y && mouseY < y + 14;
			Theme.checkbox(graphics, left, y + 1, chosen.contains(launcher), hot);
			graphics.text(font, Component.literal(launcher.name()), left + 16, y + 2, Theme.TEXT, false);
			String path = launcher.file().toString();
			graphics.text(font, Component.literal(font.plainSubstrByWidth(path, WIDTH - 30 - font.width(launcher.name()))), left + 24 + font.width(launcher.name()), y + 2,
				Theme.FAINT, false);
			y += 16;
		}
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		int y = listY();
		for (LauncherAccounts.Launcher launcher : launchers) {
			if (event.x() >= left() && event.x() < left() + WIDTH && event.y() >= y && event.y() < y + 14 && !importing) {
				if (!chosen.remove(launcher)) {
					chosen.add(launcher);
				}
				rebuildWidgets();
				return true;
			}
			y += 16;
		}
		return false;
	}

	@Override
	public void onClose() {
		Compat.setScreen(accountScreen);
	}
}
