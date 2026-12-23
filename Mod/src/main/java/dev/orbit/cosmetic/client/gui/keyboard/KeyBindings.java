package dev.orbit.cosmetic.client.gui.keyboard;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Which of Minecraft's key bindings (every mod's included) are on which key, and moving them. */
public final class KeyBindings {
	private KeyBindings() {
	}

	static InputConstants.Key key(KeyMapping mapping) {
		return ((KeyMappingAccessor) mapping).orbit$key();
	}

	static Map<InputConstants.Key, List<KeyMapping>> byKey() {
		Map<InputConstants.Key, List<KeyMapping>> all = new HashMap<>();
		for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
			if (!mapping.isUnbound()) {
				all.computeIfAbsent(key(mapping), k -> new ArrayList<>()).add(mapping);
			}
		}
		return all;
	}

	/** Whether any two of these, all on one key, get in each other's way. */
	static boolean conflict(List<KeyMapping> mappings) {
		for (int i = 0; i < mappings.size(); i++) {
			for (int j = i + 1; j < mappings.size(); j++) {
				if (conflict(mappings.get(i), mappings.get(j))) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * (Forge's and NeoForge's {@code same} knows modifiers and keys that only work in some screens.) Some of
	 * Minecraft's keys share theirs with ordinary ones on purpose: as in Minecraft's list, that is only a conflict once
	 * one of the two was changed. Any other two on one key are one even when both start there, as two mods' may.
	 */
	private static boolean conflict(KeyMapping a, KeyMapping b) {
		return a.same(b) && !((sharesKeys(a) || sharesKeys(b)) && a.isDefault() && b.isDefault());
	}

	/** Minecraft's debug keys (with F3 held) and its saved hotbars (in the creative inventory only). */
	private static boolean sharesKeys(KeyMapping mapping) {
		String name = mapping.getName();
		return name.startsWith("key.debug.") || name.equals("key.saveToolbarActivator") || name.equals("key.loadToolbarActivator");
	}

	static Component name(KeyMapping mapping) {
		return Component.translatable(mapping.getName());
	}

	static Component category(KeyMapping mapping) {
		//? if >=1.21.9 {
		return mapping.getCategory().label();
		//?} else
		/*return Component.translatable(mapping.getCategory());*/
	}

	/** Puts a binding on a key ({@link InputConstants#UNKNOWN}: on none), and saves Minecraft's options. */
	public static void bind(KeyMapping mapping, InputConstants.Key key) {
		// (With these loaders a binding can also want Ctrl, Shift or Alt held: the key alone was asked for.)
		//? if forge {
		/*mapping.setKeyModifierAndCode(net.minecraftforge.client.settings.KeyModifier.NONE, key);
		*///?}
		//? if neoforge {
		/*mapping.setKeyModifierAndCode(net.neoforged.neoforge.client.settings.KeyModifier.NONE, key);
		*///?}
		mapping.setKey(key);
		KeyMapping.resetMapping();
		Minecraft.getInstance().options.save();
	}

	/** The click of Minecraft's buttons, for what is not a widget. */
	public static void clickSound() {
		//? if >=26.4 {
		/*Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK));
		*///?} else {
		Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1));
		//?}
	}
}
