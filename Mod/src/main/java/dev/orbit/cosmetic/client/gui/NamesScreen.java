package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.model.CosmeticModel;
import dev.orbit.cosmetic.common.model.ModelNames;
import dev.orbit.cosmetic.common.model.TextureData;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The Names tab of a cosmetic's settings: every group and texture that Orbit treats in a special way because of its
 * name ("Turns with the player: ROTATION", "Shows the wearer's skin: SKIN"), under what the name does. Giving one
 * another role, or typing another name, renames it in the model file.
 */
public final class NamesScreen extends EditorScreen {
	private final LocalCosmetic cosmetic;

	public NamesScreen(Screen parent, LocalCosmetic cosmetic) {
		super(Component.translatable("orbit_cosmetic.names.title", cosmetic.displayName()), Component.translatable("orbit_cosmetic.names.subtitle"), parent,
			EditorTarget.of(cosmetic), Tab.NAMES);
		this.cosmetic = cosmetic;
	}

	private static Component role(String role) {
		// Armor of a material of its own (a mod's): its name as it is.
		return Component.translatableWithFallback("orbit_cosmetic.names.role." + role, role.replace('_', ' '));
	}

	@Override
	protected void build() {
		CosmeticModel model = cosmetic.model();
		if (model == null) {
			return;
		}
		List<Bone> bones = model.bones();
		boolean any = false;
		for (String role : ModelNames.groupRoles()) {
			if (role.equals(ModelNames.NONE)) {
				continue;
			}
			boolean titled = false;
			for (Bone bone : bones) {
				if (!ModelNames.groupRole(bone.name()).equals(role)) {
					continue;
				}
				if (!titled) {
					heading(role(role));
					titled = true;
					any = true;
				}
				row(PartTreeScreen.path(model, bone.index()), ModelNames.groupRoles(), role, value -> rename(bone, ModelNames.groupName(value, bone.name())),
					() -> typeName(bone));
			}
		}
		if (!any) {
			paragraph(Component.translatable("orbit_cosmetic.names.none"));
		}
		// Textures with a role, role by role, then the others.
		List<TextureData> textures = model.textures();
		List<String> roles = new ArrayList<>();
		for (TextureData texture : textures) {
			String role = ModelNames.textureRole(texture);
			if (!role.equals(ModelNames.NONE) && !roles.contains(role)) {
				roles.add(role);
			}
		}
		roles.add(ModelNames.NONE);
		for (String role : roles) {
			boolean titled = false;
			for (int i = 0; i < textures.size(); i++) {
				TextureData texture = textures.get(i);
				if (!ModelNames.textureRole(texture).equals(role)) {
					continue;
				}
				if (!titled) {
					heading(role.equals(ModelNames.NONE) ? Component.translatable("orbit_cosmetic.names.other_textures") : role(role));
					titled = true;
				}
				int index = i;
				List<String> choices = new ArrayList<>(ModelNames.textureRoles());
				if (!choices.contains(role)) {
					choices.add(role);
				}
				row(texture.name(), choices, role, value -> rename(index, ModelNames.textureName(value, texture)),
					() -> Compat.setScreen(new NameScreen(this, texture.name(), name -> rename(index, name))));
			}
		}
		paragraph(Component.translatable("orbit_cosmetic.names.help"));
	}

	/** One name: what it is, a list of what it can do instead, and a button to type another. */
	private void row(String name, List<String> roles, String role, Consumer<String> change, Runnable type) {
		int right = left() + rowWidth();
		int list = Math.min(190, rowWidth() / 2 - 40);
		int row = nextRow();
		name(row, name, null, rowWidth() - list - 76);
		add(row, FlatCycle.of(right - list - 68, 0, list, 20, Component.empty(), roles, role, NamesScreen::role, value -> Component.translatable("orbit_cosmetic.names.role.tooltip"), change))
			.active = target.editable();
		add(row, new FlatButton(right - 64, 0, 64, 20, Component.translatable("orbit_cosmetic.names.rename"), null, FlatButton.Style.SECONDARY, b -> type.run())).active = target.editable();
	}

	@Override
	protected List<FlatButton> footer() {
		CosmeticModel model = cosmetic.model();
		FlatButton group = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.names.group"), "edit", FlatButton.Style.PRIMARY, b ->
			Compat.setScreen(new PartTreeScreen(this, cosmetic.model(), bone -> !ModelNames.groupRole(cosmetic.model().bones().get(bone).name()).equals(ModelNames.NONE),
				bone -> typeName(cosmetic.model().bones().get(bone)))));
		group.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.names.group.tooltip")));
		group.active = target.editable() && model != null && !model.bones().isEmpty();
		return List.of(group);
	}

	/** The small window to type a group's name. */
	private void typeName(Bone bone) {
		Compat.setScreen(new NameScreen(this, bone.name(), name -> rename(bone, name)));
	}

	private void rename(Bone bone, String name) {
		if (!name.equals(bone.name())) {
			report(OrbitClient.get().library().renameGroup(cosmetic, bone.index(), name));
		}
	}

	private void rename(int texture, String name) {
		if (!name.equals(cosmetic.model().textures().get(texture).name())) {
			report(OrbitClient.get().library().renameTexture(cosmetic, texture, name));
		}
	}

	/** The list shows the new name once the file was read again (see EditorScreen#tick). */
	private static void report(boolean renamed) {
		if (!renamed) {
			Notifications.warning(Component.translatable("orbit_cosmetic.names.failed"), Component.translatable("orbit_cosmetic.names.failed.text"));
		}
	}
}
