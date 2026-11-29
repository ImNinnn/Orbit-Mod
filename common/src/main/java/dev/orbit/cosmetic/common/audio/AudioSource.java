package dev.orbit.cosmetic.common.audio;

/** A sound the player records besides the game's: a microphone, or another program. Kept in the settings. */
public final class AudioSource {
	public enum Kind {
		MICROPHONE, APP
	}

	public Kind kind = Kind.MICROPHONE;
	/** The device's or the program's name as the system knows it; empty: the system's microphone. */
	public String id = "";
	public String name = "";
	/** How loud in the recording, 0 to 2. */
	public float volume = 1;
	public boolean on = true;

	public AudioSource() {
	}

	public AudioSource(Kind kind, String id, String name) {
		this.kind = kind;
		this.id = id;
		this.name = name;
	}

	public boolean same(AudioSource other) {
		return kind == other.kind && id.equals(other.id);
	}
}
