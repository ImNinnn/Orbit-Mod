package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.account.Accounts;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.common.account.AuthException;
import dev.orbit.cosmetic.common.account.MicrosoftAuth;
import dev.orbit.cosmetic.common.account.StoredAccount;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.net.URI;

/**
 * Signing in with a Microsoft account: a code to enter at microsoft.com/link, on this computer or a phone (Orbit never
 * sees the password), then Xbox Live and Minecraft; the account is added, and can be played with at once.
 */
public final class MicrosoftLoginScreen extends OrbitScreen {
	private static final int WIDTH = 320;

	private enum Stage {
		ASKING, WAITING, SIGNING_IN, DONE, FAILED
	}

	private final AccountScreen accountScreen;
	private volatile Stage stage = Stage.ASKING;
	private volatile MicrosoftAuth.DeviceCode code;
	private volatile StoredAccount added;
	private volatile String error = "";
	/** The screen was left: the waiting stops. */
	private volatile boolean closed;

	public MicrosoftLoginScreen(AccountScreen parent) {
		super(Component.translatable("orbit_cosmetic.accounts.microsoft.title"), parent);
		this.accountScreen = parent;
		Accounts.get().worker().execute(this::signIn);
	}

	/** Asks Microsoft for a code, waits for the player to enter it, then signs in to Minecraft. Off the game thread. */
	private void signIn() {
		MicrosoftAuth auth = Accounts.get().auth();
		try {
			code = auth.startDeviceCode();
			stage = Stage.WAITING;
			Minecraft.getInstance().execute(this::rebuildWidgets);
			MicrosoftAuth.MicrosoftTokens tokens = null;
			int interval = code.interval();
			while (tokens == null) {
				if (closed) {
					return;
				}
				if (System.currentTimeMillis() > code.expiresAt()) {
					throw new AuthException(AuthException.Reason.DECLINED, "the code ran out");
				}
				Thread.sleep(interval * 1000L);
				tokens = auth.pollDeviceCode(code);
			}
			stage = Stage.SIGNING_IN;
			MicrosoftAuth.Session session = auth.minecraft(tokens);
			Minecraft.getInstance().execute(() -> {
				added = Accounts.get().addSignedIn(session);
				stage = Stage.DONE;
				rebuildWidgets();
			});
		} catch (AuthException e) {
			OrbitClient.LOGGER.info("Accounts: Microsoft sign-in stopped: {} ({})", e.reason, e.getMessage());
			fail(AccountScreen.message(e));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private void fail(String message) {
		error = message;
		stage = Stage.FAILED;
		Minecraft.getInstance().execute(this::rebuildWidgets);
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private int left() {
		return (width - WIDTH) / 2;
	}

	private int top() {
		return height / 2 - 70;
	}

	@Override
	public boolean isPrivate() {
		return true;
	}

	@Override
	protected void init() {
		int left = left();
		int y = top() + 108;
		int half = (WIDTH - 4) / 2;
		if (stage == Stage.WAITING && code != null) {
			MicrosoftAuth.DeviceCode shown = code;
			addRenderableWidget(new FlatButton(left, y, half, 20, Component.translatable("orbit_cosmetic.accounts.microsoft.open"), "web", FlatButton.Style.PRIMARY,
				b -> {
					// The plain page: Microsoft refuses the one with the code filled in ("?otc=") for this application.
					// The code goes to the clipboard, to paste there.
					Minecraft.getInstance().keyboardHandler.setClipboard(shown.userCode());
					dev.orbit.cosmetic.client.browser.Links.openOutside(URI.create(shown.verificationUri()));
				}));
			addRenderableWidget(new FlatButton(left + half + 4, y, half, 20, Component.translatable("orbit_cosmetic.accounts.microsoft.copy"), "copy",
				FlatButton.Style.SECONDARY, b -> Minecraft.getInstance().keyboardHandler.setClipboard(shown.userCode())));
		} else if (stage == Stage.DONE && added != null) {
			StoredAccount account = added;
			boolean canPlay = Accounts.canSwitch() && !Accounts.get().isCurrent(account);
			addRenderableWidget(new FlatButton(left, y, half, 20, Component.translatable("orbit_cosmetic.accounts.microsoft.play", account.name), "play",
				FlatButton.Style.PRIMARY, b -> {
					Compat.setScreen(accountScreen);
					Accounts.get().switchTo(account).whenComplete((done, failure) -> Minecraft.getInstance().execute(() -> accountScreen.showStatus(failure == null
						? Component.translatable("orbit_cosmetic.accounts.switched", account.name).getString() : AccountScreen.message(failure), failure != null)));
				})).active = canPlay;
			addRenderableWidget(new FlatButton(left + half + 4, y, half, 20, CommonComponents.GUI_DONE, null, FlatButton.Style.SECONDARY, b -> onClose()));
			return;
		}
		addRenderableWidget(new FlatButton(left, y + 26, WIDTH, 20, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
	}

	@Override
	public void onClose() {
		closed = true;
		if (stage == Stage.DONE && added != null) {
			accountScreen.withStatus(Component.translatable("orbit_cosmetic.accounts.added", added.name).getString(), false);
		}
		Compat.setScreen(accountScreen);
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		int left = left();
		int top = top();
		Theme.panel(graphics, left - 10, top - 10, WIDTH + 20, 172, Theme.PANEL);
		graphics.text(font, title, left, top, Theme.TEXT, false);
		Component text = switch (stage) {
			case ASKING -> Component.translatable("orbit_cosmetic.accounts.microsoft.asking");
			case WAITING -> Component.translatable("orbit_cosmetic.accounts.microsoft.explain");
			case SIGNING_IN -> Component.translatable("orbit_cosmetic.accounts.microsoft.signing_in");
			case DONE -> Component.translatable("orbit_cosmetic.accounts.microsoft.done", added == null ? "" : added.name);
			case FAILED -> Component.literal(error);
		};
		int y = top + 16;
		for (FormattedCharSequence line : font.split(text, WIDTH)) {
			graphics.text(font, line, left, y, stage == Stage.FAILED ? 0xFFFF8A8A : Theme.MUTED, false);
			y += 10;
		}
		if (stage == Stage.WAITING && code != null) {
			// The code, large and spaced out.
			Theme.panel(graphics, left + WIDTH / 2 - 80, top + 52, 160, 40, Theme.BACKGROUND);
			String spaced = String.join(" ", code.userCode().split(""));
			graphics.push();
			graphics.translate(left + WIDTH / 2f, top + 64);
			graphics.scale(2, 2);
			graphics.centeredText(font, Component.literal(spaced), 0, 0, Theme.TEXT);
			graphics.pop();
		} else if (stage == Stage.ASKING || stage == Stage.SIGNING_IN) {
			Theme.progressBar(graphics, left + 40, top + 70, WIDTH - 80, 8, -1);
		}
	}
}
