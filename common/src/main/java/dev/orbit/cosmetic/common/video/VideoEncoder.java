package dev.orbit.cosmetic.common.video;

import java.util.List;

/** The H.264 encoders Orbit uses, best first: the graphics card's, then the processor's. */
public enum VideoEncoder {
	NVENC("h264_nvenc", true), QSV("h264_qsv", true), AMF("h264_amf", true), VIDEOTOOLBOX("h264_videotoolbox", true), VAAPI("h264_vaapi", true),
	MEDIA_FOUNDATION("h264_mf", true), X264("libx264", false), OPENH264("libopenh264", false);

	final String ffmpegName;
	public final boolean graphicsCard;

	VideoEncoder(String ffmpegName, boolean graphicsCard) {
		this.ffmpegName = ffmpegName;
		this.graphicsCard = graphicsCard;
	}

	/** Options that go before the inputs. */
	public List<String> before() {
		return this == VAAPI ? List.of("-vaapi_device", "/dev/dri/renderD128") : List.of();
	}

	/** {@code filter}, ending in the pixels this encoder takes. */
	public String filter(String filter) {
		return filter + switch (this) {
			case VAAPI -> ",format=nv12,hwupload";
			case QSV, MEDIA_FOUNDATION -> ",format=nv12";
			default -> ",format=yuv420p";
		};
	}

	/** Options for an even quality: 16 (as good as the original) to 34 (small files). */
	public List<String> quality(int level, int width, int height, int fps) {
		String q = Integer.toString(level);
		// For encoders without such a setting: the bit rate that comes to about the same.
		String rate = Math.max(300, (long) (0.16 * width * height * fps / 1000 * Math.pow(2, (24 - level) / 6.0))) + "k";
		return switch (this) {
			case NVENC -> List.of("-c:v", ffmpegName, "-preset", "p4", "-rc", "vbr", "-cq", q, "-b:v", "0");
			case QSV -> List.of("-c:v", ffmpegName, "-global_quality", q);
			case AMF -> List.of("-c:v", ffmpegName, "-rc", "cqp", "-qp_i", q, "-qp_p", q);
			case VAAPI -> List.of("-c:v", ffmpegName, "-qp", q);
			case X264 -> List.of("-c:v", ffmpegName, "-preset", "veryfast", "-crf", q);
			default -> List.of("-c:v", ffmpegName, "-b:v", rate);
		};
	}

	/** Options for a bit rate not to be exceeded (a file size to keep to). */
	public List<String> bitrate(int kbps) {
		String rate = kbps + "k";
		List<String> most = List.of("-b:v", rate, "-maxrate", rate, "-bufsize", rate);
		List<String> options = new java.util.ArrayList<>(this == X264 ? List.of("-c:v", ffmpegName, "-preset", "medium")
			: this == NVENC ? List.of("-c:v", ffmpegName, "-preset", "p6", "-rc", "vbr") : List.of("-c:v", ffmpegName));
		options.addAll(most);
		return options;
	}
}
