package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.common.model.CosmeticModel;
import net.minecraft.network.chat.Component;

/** The "Copy to..." buttons of the per-group settings (movement, particles, armor): tells how the copy went. */
final class CopyTo {
	private CopyTo() {
	}

	static void report(boolean copied, CosmeticModel model, int bone) {
		Component group = Component.literal(PartTreeScreen.path(model, bone));
		if (copied) {
			Notifications.success(Component.translatable("orbit_cosmetic.copy_to.done"), group);
		} else {
			Notifications.warning(Component.translatable("orbit_cosmetic.copy_to.failed"), group);
		}
	}
}
