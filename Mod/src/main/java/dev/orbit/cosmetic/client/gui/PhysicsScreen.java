package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.ui.FlatButton;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.anim.AxisDrive;
import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.protocol.EquipCodec;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Velocity tab of a cosmetic's settings: the parts that react to the wearer's movement.
 */
public final class PhysicsScreen extends EditorScreen {
	private final LocalCosmetic cosmetic;

	public PhysicsScreen(Screen parent, LocalCosmetic cosmetic) {
		super(Component.translatable("orbit_cosmetic.physics.title", cosmetic.displayName()),
			Component.translatable("orbit_cosmetic.physics.subtitle", EquipCodec.MAX_PHYSICS_LINKS), parent, EditorTarget.of(cosmetic), Tab.VELOCITY);
		this.cosmetic = cosmetic;
	}

	@Override
	protected void build() {
		List<PhysicsLink> links = cosmetic.physicsLinks();
		if (links.isEmpty()) {
			paragraph(Component.translatable("orbit_cosmetic.physics.empty"));
		}
		int right = left() + rowWidth();
		for (PhysicsLink link : links) {
			int bone = link.bone();
			int row = nextRow();
			name(row, PartTreeScreen.path(cosmetic.model(), bone), summary(link), rowWidth() - 128);
			add(row, new FlatButton(right - 124, 0, 60, 20, Component.translatable("orbit_cosmetic.physics.edit"), null, FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new PhysicsPartScreen(this, cosmetic, bone))));
			add(row, new FlatButton(right - 60, 0, 60, 20, Component.translatable("orbit_cosmetic.physics.remove"), null, FlatButton.Style.SECONDARY, b -> {
				OrbitClient.get().library().removePhysics(cosmetic, bone);
				rebuildWidgets();
			}));
		}
	}

	@Override
	protected List<FlatButton> footer() {
		FlatButton add = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.physics.add"), "plus", FlatButton.Style.PRIMARY, b ->
			Compat.setScreen(new PartTreeScreen(this, cosmetic.model(), bone -> cosmetic.physicsFor(bone) != null, bone -> Compat.setScreen(new PhysicsPartScreen(this, cosmetic, bone)))));
		add.active = cosmetic.model() != null && cosmetic.physicsLinks().size() < EquipCodec.MAX_PHYSICS_LINKS;
		return List.of(add);
	}

	/** "Rotation X: Forward, Position Y: Vertical" or "No axes set". */
	static MutableComponent summary(PhysicsLink link) {
		List<Component> parts = new ArrayList<>();
		for (int axis = 0; axis < PhysicsLink.AXES; axis++) {
			AxisDrive drive = link.axes().get(axis);
			if (drive.active()) {
				parts.add(Component.translatable("orbit_cosmetic.physics.axis." + PhysicsLink.AXIS_NAMES[axis])
					.append(": ")
					.append(Component.translatable("orbit_cosmetic.physics.source." + drive.source().name().toLowerCase(Locale.ROOT))));
			}
		}
		if (parts.isEmpty()) {
			return Component.translatable("orbit_cosmetic.physics.no_axes");
		}
		MutableComponent result = Component.empty();
		for (int i = 0; i < parts.size(); i++) {
			result.append(i == 0 ? Component.empty() : Component.literal(", ")).append(parts.get(i));
		}
		return result;
	}
}
