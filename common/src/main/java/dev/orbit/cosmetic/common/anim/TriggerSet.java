package dev.orbit.cosmetic.common.anim;

/** A set of {@link AnimationTrigger}s (there are more than fit in an int), mutable and allocation free. */
public final class TriggerSet {
	private long low;
	private long high;

	static {
		if (AnimationTrigger.count() > 128) {
			throw new IllegalStateException("TriggerSet holds 128 triggers");
		}
	}

	public TriggerSet() {
	}

	public static TriggerSet of(AnimationTrigger... triggers) {
		TriggerSet set = new TriggerSet();
		for (AnimationTrigger trigger : triggers) {
			set.add(trigger);
		}
		return set;
	}

	public TriggerSet add(AnimationTrigger trigger) {
		int bit = trigger.ordinal();
		if (bit < 64) {
			low |= 1L << bit;
		} else {
			high |= 1L << (bit - 64);
		}
		return this;
	}

	public TriggerSet remove(AnimationTrigger trigger) {
		int bit = trigger.ordinal();
		if (bit < 64) {
			low &= ~(1L << bit);
		} else {
			high &= ~(1L << (bit - 64));
		}
		return this;
	}

	public TriggerSet set(AnimationTrigger trigger, boolean value) {
		return value ? add(trigger) : remove(trigger);
	}

	public boolean contains(AnimationTrigger trigger) {
		int bit = trigger.ordinal();
		return bit < 64 ? (low & 1L << bit) != 0 : (high & 1L << (bit - 64)) != 0;
	}

	public boolean isEmpty() {
		return low == 0 && high == 0;
	}

	public void clear() {
		low = 0;
		high = 0;
	}

	public void copyFrom(TriggerSet other) {
		low = other.low;
		high = other.high;
	}

	/** Keeps only the triggers that are not in {@code other}. */
	public void removeAll(TriggerSet other) {
		low &= ~other.low;
		high &= ~other.high;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof TriggerSet && ((TriggerSet) o).low == low && ((TriggerSet) o).high == high;
	}

	@Override
	public int hashCode() {
		return Long.hashCode(low) * 31 + Long.hashCode(high);
	}

	@Override
	public String toString() {
		StringBuilder text = new StringBuilder("[");
		for (int i = 0; i < AnimationTrigger.count(); i++) {
			AnimationTrigger trigger = AnimationTrigger.byOrdinal(i);
			if (contains(trigger)) {
				text.append(text.length() > 1 ? ", " : "").append(trigger.id());
			}
		}
		return text.append(']').toString();
	}
}
