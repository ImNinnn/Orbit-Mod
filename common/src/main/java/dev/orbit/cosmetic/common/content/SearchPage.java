package dev.orbit.cosmetic.common.content;

import java.util.List;

/** One page of search results and how many there are in all. */
public record SearchPage(List<ContentProject> hits, int total) {
}
