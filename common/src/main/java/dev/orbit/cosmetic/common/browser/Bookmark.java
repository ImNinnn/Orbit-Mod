package dev.orbit.cosmetic.common.browser;

/** A page kept on the in-game browser's start page. */
public final class Bookmark {
	public String title;
	public String url;

	/** (For reading settings.) */
	public Bookmark() {
	}

	public Bookmark(String title, String url) {
		this.title = title;
		this.url = url;
	}
}
