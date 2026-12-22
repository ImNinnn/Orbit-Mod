package dev.orbit.settings.api;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Locale;

/**
 * A picture or a silent, looping video in a settings page: on its own ({@link Page#media}) or shown when a setting is
 * pointed at ({@link Page#showcase}). What it is follows from the file's name:
 * <ul>
 * <li>{@code .png}, {@code .jpg}: a picture;</li>
 * <li>{@code .gif}: a moving picture, which plays for every player;</li>
 * <li>{@code .mp4}, {@code .webm}, {@code .mov}, {@code .mkv}: a video, played with the computer's ffmpeg (or the one
 * Orbit downloaded). Players without it see the {@link #poster}.</li>
 * </ul>
 */
public final class Media {
	private final @Nullable Identifier asset;
	private final @Nullable Path path;
	private int width = 16;
	private int height = 9;
	private int maxWidth;
	private @Nullable Component caption;
	private @Nullable Media poster;

	private Media(@Nullable Identifier asset, @Nullable Path path) {
		this.asset = asset;
		this.path = path;
	}

	/** A file in the mod's assets: {@code my_mod:settings/zoom.gif} is {@code assets/my_mod/settings/zoom.gif}. */
	public static Media of(Identifier asset) {
		return new Media(asset, null);
	}

	/** A file on the computer. */
	public static Media file(Path path) {
		return new Media(null, path);
	}

	/** Its shape (its size in pixels, or 4 and 3): the place kept for it until it has loaded. 16 by 9 unless set. */
	public Media size(int width, int height) {
		if (width <= 0 || height <= 0) {
			throw new IllegalArgumentException("A size is above 0, not " + width + " by " + height);
		}
		this.width = width;
		this.height = height;
		return this;
	}

	/** The widest it is drawn, in GUI pixels (otherwise the page's width, or 200 when shown for a setting). */
	public Media maxWidth(int maxWidth) {
		this.maxWidth = maxWidth;
		return this;
	}

	/** A line of text under it. */
	public Media caption(Component caption) {
		this.caption = caption;
		return this;
	}

	/** The picture shown in a video's place where it cannot play. */
	public Media poster(Identifier picture) {
		this.poster = of(picture);
		return this;
	}

	public @Nullable Identifier asset() {
		return asset;
	}

	public @Nullable Path path() {
		return path;
	}

	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	public int maxWidth() {
		return maxWidth;
	}

	public @Nullable Component caption() {
		return caption;
	}

	public @Nullable Media poster() {
		return poster;
	}

	/** The file's ending, in lower case and without its dot. */
	public String extension() {
		String name = asset != null ? asset.getPath() : String.valueOf(path);
		return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
	}

	public boolean isVideo() {
		return switch (extension()) {
			case "mp4", "webm", "mov", "mkv" -> true;
			default -> false;
		};
	}
}
