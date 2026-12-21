package dev.orbit.cosmetic.client.lobby;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.library.EmoteLibrary;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.common.protocol.AssetId;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * The lobby: an alternate main menu for parties. Behind its buttons is the world the player last left, with them and
 * their party standing in it. Off until it is turned on, and only on versions it was made for (26.1 and later).
 */
public final class Lobby {
	private Lobby() {
	}

	/** Whether this version has the lobby. */
	public static boolean available() {
		//? if >=26.1 {
		return true;
		//?} else
		/*return false;*/
	}

	/** Whether the main menu (and the screens over it) is the lobby now. */
	public static boolean on() {
		OrbitClient orbit = OrbitClient.get();
		if (!available() || orbit == null || orbit.config() == null || Minecraft.getInstance().level != null
			// Essential's menu shows Minecraft's own title screen (the lobby comes back with Orbit's buttons).
			|| dev.orbit.cosmetic.client.gui.EssentialMenu.showing()) {
			return false;
		}
		ClientConfig.LobbyMode mode = orbit.config().lobby;
		return mode == ClientConfig.LobbyMode.ALWAYS || mode == ClientConfig.LobbyMode.PARTY && orbit.social().party() != null;
	}

	/** Whether the lobby's main menu itself is open (not a screen over it). */
	public static boolean showsMenu() {
		return Compat.screen() instanceof TitleScreen && on();
	}

	/** Whether Orbit's title stands over the main menu (either one). */
	public static boolean orbitTitle() {
		OrbitClient orbit = OrbitClient.get();
		return orbit != null && orbit.config() != null && orbit.config().title == ClientConfig.TitleStyle.ORBIT && Compat.screen() instanceof TitleScreen;
	}

	/** Switches between Minecraft's main menu and the lobby (the lobby in parties, or always when not in one). */
	public static void switchMenu() {
		OrbitClient orbit = OrbitClient.get();
		switchedAt = System.currentTimeMillis();
		toLobby = !on();
		orbit.config().lobby = on() ? ClientConfig.LobbyMode.NEVER : orbit.social().party() != null ? ClientConfig.LobbyMode.PARTY : ClientConfig.LobbyMode.ALWAYS;
		orbit.config().save();
	}

	/** How long the backgrounds take to change places when the menus switch (the blocks' wave, the fades). */
	private static final long SWITCH_MS = 1300;
	private static long switchedAt;
	private static boolean toLobby;

	/**
	 * While the menus switch, how far the lobby has come in (0 to 1): its blocks come in a wave from the players out (or
	 * go back in one), while Minecraft's panorama fades out (or in). -1 when they are not switching.
	 */
	public static float switching() {
		float t = (System.currentTimeMillis() - switchedAt) / (float) SWITCH_MS;
		if (t >= 1 || t < 0 || !(Compat.screen() instanceof TitleScreen)) {
			return -1;
		}
		float eased = t < 0.5F ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
		return toLobby ? eased : 1 - eased;
	}

	/** Whether a player is one of those standing in the lobby. */
	public static boolean isActor(Entity entity) {
		//? if >=26.1 {
		return entity instanceof LobbyStage.Actor;
		//?} else
		/*return false;*/
	}

	/** Set when the game crashed: it saves the world on its way out, but no panorama can be taken any more. */
	private static boolean crashing;

	public static void crashing() {
		crashing = true;
	}

	/**
	 * The player is about to leave a world: the panorama is taken there, and what is around them is kept for the lobby
	 * once the panorama's pictures are written (the two always show the same place). With Orbit's panorama turned off,
	 * the lobby is kept at once; when the game crashed, neither is.
	 */
	public static void leaving() {
		if (crashing) {
			return;
		}
		Runnable keep = null;
		//? if >=26.1
		keep = LobbyScene.leaving();
		boolean taking = dev.orbit.cosmetic.client.gui.MenuPanorama.capture(keep);
		if (!taking && keep != null && !OrbitClient.get().config().customPanorama) {
			keep.run();
		}
	}

	private static java.util.@org.jspecify.annotations.Nullable UUID viewing;

	public static void tick() {
		dev.orbit.cosmetic.client.gui.MenuPanorama.tick();
		//? if >=26.1 {
		LobbyScene.tick();
		// The party's messages show in the lobby: they are seen there, and need no popups.
		Social social = OrbitClient.get().social();
		java.util.UUID chat = LobbyMenu.here() && social.party() != null ? social.party().chat() : null;
		if (!java.util.Objects.equals(chat, viewing)) {
			java.util.UUID before = viewing;
			viewing = chat;
			if (chat != null) {
				social.view(chat);
			} else if (social.isViewing(before) && !(Compat.screen() instanceof dev.orbit.cosmetic.client.social.SocialScreen)) {
				social.view(null);
			}
		}
		//?}
	}

	/** Plays one of the player's emotes in the lobby, for the party too. */
	public static void play(EmoteLibrary.LocalEmote emote) {
		//? if >=26.1 {
		LobbyParty.played(emote);
		//?}
	}

	/** The emote the player plays in the lobby, or null. */
	public static dev.orbit.cosmetic.client.anim.Wearer.@org.jspecify.annotations.Nullable Emote ownEmote() {
		//? if >=26.1 {
		return LobbyScene.emoteOf(Minecraft.getInstance().getUser().getProfileId());
		//?} else
		/*return null;*/
	}

	public static void stopEmote() {
		//? if >=26.1
		LobbyScene.emote(Minecraft.getInstance().getUser().getProfileId(), null);
	}

	/** What a party member wears and the emote they play ({@code age} seconds into it), from Orbit Cloud. */
	public static void dress(java.util.UUID player, java.util.List<dev.orbit.cosmetic.common.protocol.EquippedCosmetic> cosmetics,
		dev.orbit.cosmetic.common.protocol.@org.jspecify.annotations.Nullable EmoteSignal emote, double age) {
		//? if >=26.1
		LobbyParty.dress(player, cosmetics, emote, age);
	}

	/** A party member sneaks (or stops) or jumps in their lobby. */
	public static void moved(java.util.UUID player, String move, boolean on) {
		//? if >=26.1
		LobbyScene.moved(player, move, on);
	}

	/** Keeps the files of what the players in the lobby wear loaded. */
	public static void assetsInUse(java.util.Set<AssetId> inUse) {
		//? if >=26.1
		LobbyScene.assetsInUse(inUse);
	}

	/** The scene, filling the screen. */
	public static void drawBackground(OrbitGraphics graphics, int width, int height, float partialTick) {
		drawBackground(graphics, width, height, partialTick, 1);
	}

	/** The scene as far as it has come in while the menus switch ({@code shown} 0 to 1, see {@link #switching()}). */
	public static void drawBackground(OrbitGraphics graphics, int width, int height, float partialTick, float shown) {
		//? if >=26.1 {
		LobbyScene.draw(graphics, width, height, partialTick, shown);
		graphics.layer();
		LobbyScene.flashLight(graphics, width, height, partialTick, shown);
		if (Compat.screen() instanceof TitleScreen) {
			// A little darker towards the top and bottom, so the buttons and the title stand out (fading with the switch).
			graphics.fillGradient(0, 0, width, height / 4, dev.orbit.settings.ui.Theme.faded(0x70000000, shown), 0x00000000);
			graphics.fillGradient(0, height * 7 / 10, width, height, 0x00000000, dev.orbit.settings.ui.Theme.faded(0x80000000, shown));
		}
		//?}
	}

	/** Who the game's camera follows while a weather mod runs in the lobby (see LobbyStage), or null. */
	public static net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity cameraStandIn() {
		//? if >=26.1 {
		return LobbyStage.cameraStandIn();
		//?} else
		/*return null;*/
	}
}
