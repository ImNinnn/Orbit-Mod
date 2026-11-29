package dev.orbit.cosmetic.common.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Microphones through Java's own sound, on every system; programs are not heard. */
public class JavaAudio implements AudioSystem {
	private static final AudioFormat STEREO = new AudioFormat(48_000, 16, 2, true, false);
	private static final AudioFormat MONO = new AudioFormat(48_000, 16, 1, true, false);

	@Override
	public List<AudioSource> find() throws IOException {
		List<AudioSource> found = new ArrayList<>();
		found.add(new AudioSource(AudioSource.Kind.MICROPHONE, "", ""));
		for (Mixer.Info info : javax.sound.sampled.AudioSystem.getMixerInfo()) {
			if (info.getName().startsWith("Port ")) {
				continue;
			}
			Mixer mixer = javax.sound.sampled.AudioSystem.getMixer(info);
			if (mixer.isLineSupported(new DataLine.Info(TargetDataLine.class, STEREO)) || mixer.isLineSupported(new DataLine.Info(TargetDataLine.class, MONO))) {
				found.add(new AudioSource(AudioSource.Kind.MICROPHONE, info.getName(), info.getName()));
			}
		}
		return found;
	}

	@Override
	public boolean hearsApps() {
		return false;
	}

	@Override
	public Closeable open(AudioSource source, AudioBuffer into) throws IOException {
		if (source.kind != AudioSource.Kind.MICROPHONE) {
			throw new IOException("Programs cannot be heard here");
		}
		Mixer.Info device = null;
		for (Mixer.Info info : javax.sound.sampled.AudioSystem.getMixerInfo()) {
			if (info.getName().equals(source.id)) {
				device = info;
			}
		}
		if (device == null && !source.id.isEmpty()) {
			throw new IOException("Not connected");
		}
		TargetDataLine line = null;
		int channels = 2;
		Exception failed = null;
		for (AudioFormat format : new AudioFormat[] {STEREO, MONO}) {
			try {
				line = device == null ? javax.sound.sampled.AudioSystem.getTargetDataLine(format) : javax.sound.sampled.AudioSystem.getTargetDataLine(format, device);
				line.open(format, 48_000 / 10 * format.getFrameSize());
				channels = format.getChannels();
				break;
			} catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
				line = null;
				failed = e;
			}
		}
		if (line == null) {
			throw new IOException(failed == null ? "No microphone" : failed.getMessage());
		}
		TargetDataLine opened = line;
		boolean mono = channels == 1;
		opened.start();
		Thread thread = new Thread(() -> {
			byte[] data = new byte[mono ? 960 : 1920];
			byte[] both = new byte[1920];
			while (opened.isOpen()) {
				int read = opened.read(data, 0, data.length);
				if (read <= 0) {
					return;
				}
				if (mono) {
					for (int i = 0; i + 1 < read; i += 2) {
						both[i * 2] = both[i * 2 + 2] = data[i];
						both[i * 2 + 1] = both[i * 2 + 3] = data[i + 1];
					}
					into.add(both, read * 2);
				} else {
					into.add(data, read);
				}
			}
		}, "Orbit microphone");
		thread.setDaemon(true);
		thread.start();
		return opened::close;
	}
}
