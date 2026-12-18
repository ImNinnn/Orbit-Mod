package dev.orbit.settings.ui;

/**
 * A widget the mouse wheel changes while the pointer is over it, such as a slider moving one step per notch (finer
 * than dragging). Orbit's screens give it the wheel before their lists scroll, unless a list was just scrolled (the
 * pointer only passing over it).
 */
public interface WheelAdjustable {
	/** One wheel movement (up is positive); false when it did nothing, so the list scrolls instead. */
	boolean wheel(double amount);
}
