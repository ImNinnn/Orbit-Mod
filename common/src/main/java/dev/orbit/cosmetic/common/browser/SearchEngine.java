package dev.orbit.cosmetic.common.browser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Where the in-game browser's address bar searches. */
public enum SearchEngine {
	DUCKDUCKGO("https://duckduckgo.com/?q="),
	GOOGLE("https://www.google.com/search?q="),
	BING("https://www.bing.com/search?q="),
	BRAVE("https://search.brave.com/search?q="),
	ECOSIA("https://www.ecosia.org/search?q=");

	private final String address;

	SearchEngine(String address) {
		this.address = address;
	}

	public String search(String words) {
		return address + URLEncoder.encode(words, StandardCharsets.UTF_8);
	}
}
