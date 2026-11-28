package dev.orbit.cosmetic.client.social;

import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.client.gui.VideoViewScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.video.PlayerControls;
import dev.orbit.cosmetic.client.video.VideoPlayer;
import dev.orbit.cosmetic.client.video.VideoTools;
import dev.orbit.cosmetic.common.video.VideoInfo;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The videos of a conversation: a still picture with the length and size, downloaded when clicked, then played there
 * with its controls (one at a time), or full size in the viewer.
 */
final class ChatVideos {
	private static int nextTexture;

	/** One video of the conversation. */
	private static final class Video {
		@Nullable Path file;
		@Nullable Identifier poster;
		int posterWidth;
		int posterHeight;
		boolean posterRead;
		boolean downloading;
		boolean failed;
		@Nullable VideoPlayer player;
		@Nullable PlayerControls controls;
		/** Where it was drawn last frame (nowhere: w 0), and what of it shows. */
		int x;
		int y;
		int w;
		int h;
		int top;
		int bottom;
	}

	private final Map<String, Video> videos = new HashMap<>();
	private final Screen screen;

	ChatVideos(Screen screen) {
		this.screen = screen;
	}

	/** Before the conversation is drawn: nothing can be clicked until it is drawn again. */
	void frame() {
		videos.values().forEach(video -> video.w = 0);
	}

	/** After it was drawn: what scrolled away stops. */
	void drawn() {
		for (Video video : videos.values()) {
			if (video.w == 0 && video.player != null) {
				video.player.pause();
			}
		}
	}

	void draw(OrbitGraphics graphics, Font font, JsonObject json, int x, int y, int w, int h, int top, int bottom, int mouseX, int mouseY) {
		String id = json.get("id").getAsString();
		Video video = videos.computeIfAbsent(id, key -> new Video());
		video.x = x;
		video.y = y;
		video.w = w;
		video.h = h;
		video.top = top;
		video.bottom = bottom;
		if (video.file == null && !video.downloading) {
			video.file = OrbitClient.get().social().videoFile(json);
		}
		readPoster(video, json);
		graphics.fill(x, y, x + w, y + h, 0xFF101012);
		Identifier frame = video.player == null ? null : video.player.frame();
		if (frame != null) {
			contain(graphics, frame, video.player.width(), video.player.height(), x, y, w, h);
		} else if (video.poster != null) {
			contain(graphics, video.poster, video.posterWidth, video.posterHeight, x, y, w, h);
		}
		boolean hot = Theme.inside(mouseX, mouseY, x, y, w, h) && mouseY >= top && mouseY < bottom;
		if (video.player != null && !video.player.failed()) {
			if (hot || !video.player.playing()) {
				video.controls.draw(graphics, font, x, y + h - PlayerControls.HEIGHT, w, mouseX, mouseY);
				graphics.fill(x + w - 17, y + 2, x + w - 2, y + 17, 0xC0141416);
				Theme.icon(graphics, "popout", x + w - 14, y + 5, Theme.inside(mouseX, mouseY, x + w - 17, y + 2, 15, 15) ? 0xFFFFFFFF : Theme.MUTED);
			}
			return;
		}
		if (video.downloading) {
			Theme.progressBar(graphics, x + 20, y + h / 2 - 4, w - 40, 8, -1);
			return;
		}
		graphics.fill(x + w / 2 - 13, y + h / 2 - 13, x + w / 2 + 13, y + h / 2 + 13, hot ? 0xE0E02626 : 0xC0141416);
		Theme.icon(graphics, video.file == null ? "download" : "play", x + w / 2 - 4, y + h / 2 - 4, Theme.TEXT);
		String text = VideoInfo.clock(json.get("millis").getAsLong()) + (video.file == null ? "  " + String.format(Locale.ROOT, "%.1f MB", json.get("bytes").getAsLong() / 1048576.0) : "");
		graphics.fill(x + 2, y + h - 14, x + 8 + font.width(text), y + h - 2, 0xC0141416);
		graphics.text(font, text, x + 5, y + h - 12, Theme.TEXT, false);
		if (video.failed || video.player != null) {
			Component problem = Component.translatable(video.failed ? "orbit_cosmetic.video.gone" : "orbit_cosmetic.video.unreadable").withStyle(ChatFormatting.GRAY);
			graphics.fill(x, y, x + w, y + 14, 0xC0141416);
			graphics.text(font, Theme.clip(font, problem, w - 8), x + 4, y + 3, Theme.TEXT, false);
		}
	}

	private static void contain(OrbitGraphics graphics, Identifier picture, int pw, int ph, int x, int y, int w, int h) {
		float scale = Math.min(w / (float) pw, h / (float) ph);
		int tw = Math.round(pw * scale);
		int th = Math.round(ph * scale);
		graphics.image(picture, x + (w - tw) / 2, y + (h - th) / 2, x + (w - tw) / 2 + tw, y + (h - th) / 2 + th, 0, 1, 0, 1);
	}

	/** The small picture sent with the video. */
	private void readPoster(Video video, JsonObject json) {
		if (video.posterRead || !json.has("poster")) {
			return;
		}
		video.posterRead = true;
		String base64 = json.get("poster").getAsString();
		Util.ioPool().execute(() -> {
			try {
				OrbitImage image = OrbitImage.read(Social.smallPicture(Base64.getDecoder().decode(base64)));
				net.minecraft.client.Minecraft.getInstance().execute(() -> {
					if (Compat.screen() != screen) {
						image.close();
						return;
					}
					Identifier id = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "video_poster/" + nextTexture++);
					video.posterWidth = image.width();
					video.posterHeight = image.height();
					OrbitTextures.register(id, "Orbit video poster", image);
					video.poster = id;
				});
			} catch (java.io.IOException | RuntimeException e) {
				OrbitClient.LOGGER.debug("Video: no poster: {}", e.toString());
			}
		});
	}

	boolean click(Map<String, JsonObject> shown, double mouseX, double mouseY) {
		for (Map.Entry<String, Video> entry : videos.entrySet()) {
			Video video = entry.getValue();
			if (video.w == 0 || !Theme.inside(mouseX, mouseY, video.x, video.y, video.w, video.h) || mouseY < video.top || mouseY >= video.bottom) {
				continue;
			}
			JsonObject json = shown.get(entry.getKey());
			if (video.player != null && !video.player.failed()) {
				if (Theme.inside(mouseX, mouseY, video.x + video.w - 17, video.y + 2, 15, 15) && video.file != null) {
					video.player.pause();
					Compat.setScreen(new VideoViewScreen(screen, OrbitClient.get().screenshots().shot(video.file), true));
				} else if (!video.controls.click(mouseX, mouseY)) {
					if (!video.player.playing()) {
						pauseOthers(video);
					}
					video.player.toggle();
				}
			} else if (video.file != null) {
				play(video);
			} else if (json != null && !video.downloading) {
				video.downloading = true;
				video.failed = false;
				OrbitClient.get().social().downloadVideo(json, file -> {
					video.downloading = false;
					video.file = file;
					if (Compat.screen() == screen) {
						play(video);
					}
				}, () -> {
					video.downloading = false;
					video.failed = true;
				});
			}
			return true;
		}
		return false;
	}

	private void play(Video video) {
		VideoTools.need(() -> {
			if (Compat.screen() != screen || video.file == null) {
				return;
			}
			pauseOthers(video);
			if (video.player != null) {
				video.player.close();
			}
			video.player = new VideoPlayer(video.file, 480, false);
			video.controls = new PlayerControls(video.player);
			video.player.play();
		});
	}

	private void pauseOthers(Video playing) {
		for (Video video : videos.values()) {
			if (video != playing && video.player != null) {
				video.player.pause();
			}
		}
	}

	boolean drag(double mouseX) {
		return videos.values().stream().anyMatch(video -> video.controls != null && video.controls.drag(mouseX));
	}

	void release() {
		videos.values().forEach(video -> {
			if (video.controls != null) {
				video.controls.release();
			}
		});
	}

	/** Another conversation, or the screen closes. */
	void close() {
		for (Video video : videos.values()) {
			if (video.player != null) {
				video.player.close();
			}
			if (video.poster != null) {
				OrbitTextures.release(video.poster);
			}
		}
		videos.clear();
	}
}
