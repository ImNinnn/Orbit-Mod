package dev.orbit.cosmetic.client.video;

import com.mojang.blaze3d.audio.SoundBuffer;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.mixin.SoundBufferAccessor;
import dev.orbit.cosmetic.common.video.SoundMixer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * The game's sounds as a recording hears them. Every sound channel of the game has a mirror here that is told what
 * happens to it (see ChannelMixin); while recording, the sounds' samples go through {@link SoundMixer}. Nothing is
 * recorded from the computer's sound output, so other programs are never heard. Any thread.
 */
public final class GameSound {
	/** One sound channel of the game. */
	public static final class Mirror {
		private SoundMixer.Voice voice = new SoundMixer.Voice(false);
		private boolean stream;
		private @Nullable SoundBuffer buffer;
		private boolean started;
		private boolean paused;
		/** When it started, moved on by the time it was paused. */
		private long startedAt;
		private long pausedAt;
		private float gain = 1;
		private float pitch = 1;
		private float maxDistance;
		private boolean looping;
		private boolean relative;
		private final float[] place = new float[3];

		public synchronized void attach(SoundBuffer sound) {
			buffer = sound;
			stream = false;
			renew();
		}

		public synchronized void attachStream() {
			buffer = null;
			stream = true;
			renew();
		}

		/** A channel used again: a new voice with the channel's settings. */
		private void renew() {
			MIXER.stop(voice);
			voice = new SoundMixer.Voice(stream);
			MIXER.gain(voice, gain);
			MIXER.pitch(voice, pitch);
			MIXER.attenuation(voice, maxDistance);
			MIXER.looping(voice, looping);
			MIXER.relative(voice, relative);
			MIXER.place(voice, place[0], place[1], place[2]);
		}

		/** The next part of a streamed sound (music), as the game hands it to OpenAL. */
		public synchronized void part(ByteBuffer data, javax.sound.sampled.AudioFormat format) {
			SoundMixer.Pcm pcm = pcm(data, format);
			if (pcm != null) {
				MIXER.append(voice, pcm);
				if (!active) {
					// OpenAL has four at a time: what a recording starting now would hear.
					MIXER.keepLast(voice, 4);
				}
			}
		}

		public synchronized void play() {
			started = true;
			paused = false;
			startedAt = System.nanoTime();
			if (active) {
				MIXER.play(voice);
				load(this, voice, buffer);
			} else if (stream) {
				MIXER.play(voice);
			}
		}

		public synchronized void pause() {
			if (started && !paused) {
				paused = true;
				pausedAt = System.nanoTime();
				MIXER.pause(voice);
			}
		}

		public synchronized void resume() {
			if (started && paused) {
				paused = false;
				startedAt += System.nanoTime() - pausedAt;
				MIXER.resume(voice);
			}
		}

		public synchronized void stop() {
			started = false;
			MIXER.stop(voice);
		}

		public synchronized void gain(float value) {
			gain = value;
			MIXER.gain(voice, value);
		}

		public synchronized void pitch(float value) {
			pitch = value;
			MIXER.pitch(voice, value);
		}

		public synchronized void attenuation(float value) {
			maxDistance = value;
			MIXER.attenuation(voice, value);
		}

		public synchronized void looping(boolean value) {
			looping = value;
			MIXER.looping(voice, value);
		}

		public synchronized void relative(boolean value) {
			relative = value;
			MIXER.relative(voice, value);
		}

		public synchronized void place(double x, double y, double z) {
			place[0] = (float) x;
			place[1] = (float) y;
			place[2] = (float) z;
			MIXER.place(voice, place[0], place[1], place[2]);
		}

		/** A recording starts while it plays. */
		private synchronized void join() {
			if (started && !stream && buffer != null) {
				MIXER.play(voice);
				if (paused) {
					MIXER.pause(voice);
				}
				load(this, voice, buffer);
			}
		}

		/** How much of it has been heard, in seconds of the sound. */
		private synchronized double heard() {
			return ((paused ? pausedAt : System.nanoTime()) - startedAt) / 1e9 * pitch;
		}
	}

	private static final SoundMixer MIXER = new SoundMixer();
	private static final Set<Mirror> MIRRORS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
	/** Where each sound the game has loaded came from: its samples are read again when a recording needs them. */
	private static final Map<SoundBuffer, Identifier> SOURCES = Collections.synchronizedMap(new WeakHashMap<>());
	/** The samples read for this recording. */
	private static final Map<SoundBuffer, CompletableFuture<SoundMixer.Pcm>> SAMPLES = Collections.synchronizedMap(new WeakHashMap<>());
	private static volatile boolean active;

	private GameSound() {
	}

	public static Mirror mirror() {
		Mirror mirror = new Mirror();
		MIRRORS.add(mirror);
		return mirror;
	}

	/** The game loaded a sound. */
	public static void loaded(SoundBuffer buffer, Identifier source) {
		SOURCES.put(buffer, source);
	}

	/** A recording starts: what plays already is heard from where it is. */
	static void start() {
		active = true;
		List<Mirror> playing;
		synchronized (MIRRORS) {
			playing = new ArrayList<>(MIRRORS);
		}
		playing.forEach(Mirror::join);
	}

	/** Samples kept for sounds that play again; more (instant replay runs for hours) are read again instead. */
	private static final int MOST_SAMPLES = 400;

	static void stop() {
		active = false;
		SAMPLES.clear();
	}

	/** The next frames (48 kHz, left and right in turns). */
	static short[] mix(int frames) {
		listen();
		return MIXER.mix(frames);
	}

	/** Where the player's ears are, and the master volume, as OpenAL has them now. */
	private static void listen() {
		try {
			if (ALC10.alcGetCurrentContext() == 0) {
				return;
			}
			float[] position = new float[3];
			float[] orientation = new float[6];
			AL10.alGetListenerfv(AL10.AL_POSITION, position);
			AL10.alGetListenerfv(AL10.AL_ORIENTATION, orientation);
			MIXER.listener(AL10.alGetListenerf(AL10.AL_GAIN), position, orientation);
		} catch (IllegalStateException e) {
			// the game's sound is off
		}
	}

	private static void load(Mirror mirror, SoundMixer.Voice voice, @Nullable SoundBuffer buffer) {
		if (buffer == null) {
			return;
		}
		samples(buffer).thenAccept(pcm -> {
			if (pcm != null) {
				MIXER.samples(voice, pcm, mirror.heard());
			}
		});
	}

	private static CompletableFuture<SoundMixer.Pcm> samples(SoundBuffer buffer) {
		if (SAMPLES.size() > MOST_SAMPLES) {
			SAMPLES.clear();
		}
		return SAMPLES.computeIfAbsent(buffer, key -> {
			SoundBufferAccessor access = (SoundBufferAccessor) key;
			ByteBuffer data = access.orbit$data();
			if (data != null) {
				return CompletableFuture.completedFuture(pcm(data, access.orbit$format()));
			}
			Identifier source = SOURCES.get(key);
			if (source == null) {
				// Another mod's own sound: not recorded.
				return CompletableFuture.completedFuture(null);
			}
			// A library of our own: the game's has already given these samples to OpenAL.
			return CompletableFuture.supplyAsync(() -> new SoundBufferLibrary(Minecraft.getInstance().getResourceManager()).getCompleteBuffer(source).join(), Util.ioPool())
				.thenApply(read -> pcm(((SoundBufferAccessor) read).orbit$data(), ((SoundBufferAccessor) read).orbit$format()))
				.exceptionally(error -> {
					OrbitClient.LOGGER.debug("Recording: no samples of {}: {}", source, error.toString());
					return null;
				});
		});
	}

	private static SoundMixer.@Nullable Pcm pcm(@Nullable ByteBuffer data, javax.sound.sampled.AudioFormat format) {
		if (data == null) {
			return null;
		}
		ByteBuffer copy = data.duplicate();
		byte[] bytes = new byte[copy.remaining()];
		copy.get(bytes);
		return SoundMixer.pcm(bytes, format.getSampleSizeInBits(), format.getChannels(), format.getSampleRate());
	}
}
