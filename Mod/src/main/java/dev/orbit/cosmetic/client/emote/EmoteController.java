package dev.orbit.cosmetic.client.emote;

import dev.orbit.cosmetic.common.protocol.EmoteSignal;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.anim.Wearer;
import dev.orbit.cosmetic.client.library.EmoteLibrary;
import dev.orbit.cosmetic.common.emote.EmoteMode;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;

/**
 * The local player's emote. Starting one switches to the third-person camera (and back when it ends).
 *
 * <p>A Mobile emote stays on, whatever the player does, until it is selected again or another Mobile emote is
 * played: its state animations can replace the vanilla ones. A Standard emote stops when the player moves, jumps or
 * crouches; played while a Mobile emote is on, it plays on top of it, and the Mobile emote comes back when it ends.
 */
public final class EmoteController {
	private final OrbitClient orbit;
	/** The emote shown now. */
	private EmoteLibrary.LocalEmote playing;
	/** Played in the main menu, which shows it. */
	private boolean inMenu;
	private EmoteMode mode = EmoteMode.STANDARD;
	/** The Mobile emote that is on (shown now, or under a Standard one), or null. */
	private EmoteLibrary.LocalEmote mobile;
	private int seq;
	/** The camera before the emote switched it, or null if it did not. */
	private CameraType cameraBefore;
	/** Ticks after starting during which held keys do not cancel yet (the key that opened the wheel, for example). */
	private int grace;

	public EmoteController(OrbitClient orbit) {
		this.orbit = orbit;
	}

	public EmoteLibrary.LocalEmote playing() {
		return playing;
	}

	public boolean isPlaying() {
		return playing != null;
	}

	/**
	 * Plays an emote on the local player; selecting the Mobile emote that is on turns it off. Returns false when there
	 * is no player (menus) or the emote is not ready.
	 */
	public boolean play(EmoteLibrary.LocalEmote emote) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || orbit.localWearer() == null || emote.asset() == null) {
			return false;
		}
		if (orbit.emotes().mode(emote) == EmoteMode.MOBILE) {
			if (mobile != null && emote.asset().equals(mobile.asset())) {
				// Selected again: off (a Standard emote on top of it plays on).
				mobile = null;
				if (mode == EmoteMode.MOBILE) {
					end();
				}
				return true;
			}
			mobile = emote;
		}
		return start(emote);
	}

	private boolean start(EmoteLibrary.LocalEmote emote) {
		Minecraft minecraft = Minecraft.getInstance();
		Wearer wearer = orbit.localWearer();
		if (minecraft.player == null || wearer == null || emote.asset() == null) {
			return false;
		}
		playing = emote;
		inMenu = false;
		mode = orbit.emotes().mode(emote);
		seq = (seq + 1) & 0x7FFFFFFF;
		grace = 5;
		orbit.registry().prepare(emote.asset(), emote.file().model());
		wearer.setEmote(new Wearer.Emote(emote.asset(), mode == EmoteMode.MOBILE, seq, emote.file().particles(), orbit.clockTime(), 0).withTextures(emote.file().textureAnimations()));
		if (minecraft.options.getCameraType().isFirstPerson()) {
			cameraBefore = minecraft.options.getCameraType();
			minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		}
		orbit.backend().publishSoon();
		return true;
	}

	/** Plays an emote in the main menu: shown there by the menu itself, and to the party (which sees it in its own). */
	public void playInMenu(EmoteLibrary.LocalEmote emote) {
		playing = emote;
		inMenu = true;
		mobile = null;
		mode = EmoteMode.MOBILE;
		seq = (seq + 1) & 0x7FFFFFFF;
		orbit.backend().publishSoon();
	}

	/** Stops every emote, the Mobile one included (leaving the world, crouching in the lobby). */
	public void stop() {
		mobile = null;
		end();
	}

	/** Ends the emote shown now; a Mobile emote that is on comes back. */
	private void end() {
		if (playing == null) {
			return;
		}
		if (inMenu) {
			inMenu = false;
			playing = null;
			dev.orbit.cosmetic.client.gui.MenuPlayer.stopEmote();
			orbit.backend().publishSoon();
			return;
		}
		boolean wasMobile = mode == EmoteMode.MOBILE;
		playing = null;
		if (mobile != null && !wasMobile && start(mobile)) {
			return;
		}
		mobile = null;
		Wearer wearer = orbit.localWearer();
		if (wearer != null) {
			wearer.setEmote(null);
		}
		Minecraft minecraft = Minecraft.getInstance();
		// Only undo our own camera change: if the player picked another view meanwhile, keep it.
		if (cameraBefore != null && minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
			minecraft.options.setCameraType(cameraBefore);
		}
		cameraBefore = null;
		orbit.backend().publishSoon();
	}

	/**
	 * A new level (another dimension or server): a Standard emote ends. A Mobile one starts again there once the new
	 * timeline is going (see {@link #tick}).
	 */
	public void newLevel() {
		if (!inMenu && playing != null && mode == EmoteMode.STANDARD) {
			end();
		}
	}

	/** Ends the emote when it finished, or (Standard emotes) when the player crouches or moves. */
	public void tick(Minecraft minecraft) {
		if (playing == null) {
			return;
		}
		LocalPlayer player = minecraft.player;
		if (inMenu) {
			if (minecraft.level != null || dev.orbit.cosmetic.client.gui.MenuPlayer.emoteEnded()) {
				stop();
			}
			return;
		}
		Wearer wearer = orbit.localWearer();
		if (player == null || wearer == null) {
			stop();
			return;
		}
		if (wearer.emote() == null) {
			// It ended (a Mobile emote too, when it has nothing but PLAY), or its timeline went away.
			if (mode == EmoteMode.MOBILE && mobile != null && mobile.animation().loops()) {
				start(mobile);
			} else {
				if (mode == EmoteMode.MOBILE) {
					mobile = null;
				}
				end();
			}
			return;
		}
		if (mode == EmoteMode.MOBILE) {
			return;
		}
		if (grace > 0) {
			grace--;
			return;
		}
		Options options = minecraft.options;
		boolean crouching = options.keyShift.isDown() || player.isShiftKeyDown();
		boolean moving = options.keyUp.isDown() || options.keyDown.isDown() || options.keyLeft.isDown() || options.keyRight.isDown() || options.keyJump.isDown();
		if (!player.isAlive() || crouching || moving || player.isPassenger() || player.isFallFlying() || player.isVisuallySwimming()) {
			end();
		}
	}

	/** What other players should see, or null. */
	public EmoteSignal signal() {
		return playing == null || playing.asset() == null ? null : new EmoteSignal(playing.asset().hex(), mode == EmoteMode.MOBILE, seq, playing.file().particles(),
			playing.file().changedTextures());
	}

	/** The playing emote's file, for uploading it to Orbit Cloud. */
	public byte[] fileBytes() {
		return playing == null ? null : playing.file().bytes();
	}
}
