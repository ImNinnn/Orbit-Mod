package dev.orbit.cosmetic.client.gui.ui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.util.Clamp;
import org.jspecify.annotations.Nullable;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * Makes a list's scroll glide: the mouse wheel moves where it is going ({@link #by}), and each frame
 * ({@link #step}) brings the list's own scroll value a part of the way there. The list keeps drawing and testing
 * clicks with its own value, and may still set it itself (back to the top for a new tab, kept in range): that is
 * then where it is, and where it is going.
 */
public final class SmoothScroll {
	/** How fast it catches up: about 95% of the way in a fifth of a second. */
	private static final double SPEED = 15;

	private final DoubleSupplier get;
	private final DoubleConsumer set;
	private final @Nullable Runnable moved;
	private double target;
	/** The value this last gave the list: anything else was set by the list itself. */
	private double written = Double.NaN;
	private long last;

	public SmoothScroll(DoubleSupplier get, DoubleConsumer set, @Nullable Runnable moved) {
		this.get = get;
		this.set = set;
		this.moved = moved;
	}

	/** Where the scroll is going. */
	public double target() {
		double now = get.getAsDouble();
		return now != written ? now : target;
	}

	/** Moves where the scroll is going by {@code amount}, kept between 0 and {@code max}. */
	public void by(double amount, double max) {
		to(Clamp.clamp(target() + amount, 0, Math.max(0, max)));
	}

	/** Sets where the scroll is going. */
	public void to(double where) {
		written = get.getAsDouble();
		target = where;
		if (!OrbitClient.get().config().menuAnimations) {
			jump();
		}
	}

	private void jump() {
		set.accept(target);
		written = get.getAsDouble();
		if (moved != null) {
			moved.run();
		}
	}

	/** Brings the list's scroll a part of the way to where it is going (once a frame, before it is drawn). */
	public void step() {
		long time = System.nanoTime();
		double seconds = last == 0 ? 0 : Math.min(0.1, (time - last) / 1e9);
		last = time;
		double now = get.getAsDouble();
		if (now != written) {
			target = now;
			written = now;
			return;
		}
		if (now == target) {
			return;
		}
		double next = now + (target - now) * (1 - Math.exp(-seconds * SPEED));
		if (Math.abs(target - next) < 0.5) {
			next = target;
		} else if (Math.abs(next - now) < 1) {
			// At least a pixel a frame: lists that scroll by whole pixels would stop short.
			next = now + Math.signum(target - now);
		}
		set.accept(next);
		written = get.getAsDouble();
		if (moved != null) {
			moved.run();
		}
	}
}
