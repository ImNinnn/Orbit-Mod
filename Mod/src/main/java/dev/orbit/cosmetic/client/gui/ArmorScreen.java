package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.armor.ArmorPart;
import dev.orbit.cosmetic.common.armor.ArmorSlot;
import dev.orbit.cosmetic.common.armor.ArmorTextures;
import dev.orbit.cosmetic.common.armor.ArmorWorn;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Armor tab of a cosmetic's settings: its armor parts, groups that only show while the wearer wears something
 * in a slot, drawn with the texture named for its material (see ArmorTextures). Each has its slot and whether it
 * hides Minecraft's own piece. The player next to them wears a test outfit set at the top, each slot on its own or all
 * at once, so the textures, the leather dye, trims and the glint can be checked without the armor.
 */
public final class ArmorScreen extends EditorScreen {
	/** The slots of the test outfit; an elytra goes in the chest slot. */
	private static final List<ArmorSlot> SLOTS = List.of(ArmorSlot.HEAD, ArmorSlot.CHEST, ArmorSlot.LEGS, ArmorSlot.FEET);
	private static final int CHEST = 1;
	/** Not a material: the slots have different ones (shown for all of them at once). */
	private static final String MIXED = "mixed";
	private static final String NOTHING = "none";
	private static final List<String> MATERIALS = List.of(NOTHING, "leather", "chainmail", "iron", "copper", "gold", "diamond", "netherite", "turtle");
	/** The colour of a test trim without a material in its texture's name: Minecraft's gold trim. */
	private static final int TEST_TRIM_COLOR = 0xDEB12D;
	/** Dyes for leather in the test outfit: undyed, then a few of the game's dye colours. */
	private static final List<Integer> DYES = List.of(ArmorWorn.UNDYED_LEATHER, 0xB02E26, 0x3C44AA, 0x5E7C16, 0xF9FFFE, 0x1D1D21, 0xC74EBD);

	/** What the test outfit has in one slot; trim is a trim texture's key (see ArmorTextures#trimKey), or null for none. */
	private static final class Piece {
		private String material = "diamond";
		private int dye = ArmorWorn.UNDYED_LEATHER;
		private @Nullable String trim;
		private boolean glint;
	}

	/** The test outfit, kept from one screen to the next while the game runs. */
	private static final List<Piece> OUTFIT = List.of(new Piece(), new Piece(), new Piece(), new Piece());
	/** Armor parts are drawn as modelled instead, as in other menus. */
	private static boolean asModelled;
	/** The slot whose piece is being chosen (index in SLOTS), or -1 for all of them. */
	private static int chosen = -1;

	private final LocalCosmetic cosmetic;

	public ArmorScreen(Screen parent, LocalCosmetic cosmetic) {
		super(Component.translatable("orbit_cosmetic.armor.title", cosmetic.displayName()),
			Component.translatable("orbit_cosmetic.armor.subtitle", ArmorPart.MAX_PER_COSMETIC), parent, EditorTarget.of(cosmetic), Tab.ARMOR);
		this.cosmetic = cosmetic;
	}

	/** The test materials: vanilla's, then those only this model has textures for (modded armor), then the elytra. */
	private List<String> materials() {
		List<String> all = new ArrayList<>(MATERIALS);
		if (cosmetic.model() != null) {
			for (String material : ArmorTextures.materials(cosmetic.model().textures())) {
				if (!all.contains(material)) {
					all.add(material);
				}
			}
		}
		if (chosen < 0 || chosen == CHEST) {
			all.add(ArmorTextures.ELYTRA);
		}
		return all;
	}

	/** The test trims: none, then each trim texture of the model. */
	private List<String> trims() {
		List<String> all = new ArrayList<>();
		all.add(null);
		if (cosmetic.model() != null) {
			all.addAll(ArmorTextures.trims(cosmetic.model().textures()));
		}
		return all;
	}

	/** The pieces being changed: the chosen slot's, or every one. */
	private static List<Piece> changing() {
		return chosen < 0 ? OUTFIT : List.of(OUTFIT.get(chosen));
	}

	private static boolean hasArmor(Piece piece) {
		return !piece.material.equals(NOTHING) && !piece.material.equals(ArmorTextures.ELYTRA);
	}

	/** What the chosen slot has on, or all of them: {@link #MIXED} when they differ, the elytra when only that is worn. */
	private static String material() {
		if (chosen >= 0) {
			return OUTFIT.get(chosen).material;
		}
		String first = OUTFIT.get(0).material;
		boolean elytra = OUTFIT.get(CHEST).material.equals(ArmorTextures.ELYTRA);
		for (int i = 0; i < OUTFIT.size(); i++) {
			if (!OUTFIT.get(i).material.equals(elytra ? i == CHEST ? ArmorTextures.ELYTRA : NOTHING : first)) {
				return MIXED;
			}
		}
		return elytra ? ArmorTextures.ELYTRA : first;
	}

	private void setMaterial(@Nullable String material) {
		asModelled = material == null;
		if (material != null && !material.equals(MIXED)) {
			for (Piece piece : changing()) {
				// Only the chest slot takes an elytra.
				piece.material = material.equals(ArmorTextures.ELYTRA) && piece != OUTFIT.get(CHEST) ? NOTHING : material;
			}
		}
		rebuildWidgets();
	}

	/** What the preview player wears. */
	private static ArmorWorn testOutfit() {
		if (asModelled) {
			return null;
		}
		ArmorWorn worn = new ArmorWorn();
		for (int i = 0; i < SLOTS.size(); i++) {
			Piece piece = OUTFIT.get(i);
			if (piece.material.equals(ArmorTextures.ELYTRA)) {
				worn.set(ArmorSlot.ELYTRA, piece.material, 0, piece.glint);
			} else if (!piece.material.equals(NOTHING)) {
				ArmorSlot slot = SLOTS.get(i);
				worn.set(slot, piece.material, piece.dye, piece.glint);
				if (piece.trim != null) {
					// trim_sentry_gold is the sentry pattern in gold, as painted; trim_sentry is tinted like gold.
					int split = piece.trim.lastIndexOf('_');
					if (split > 0) {
						worn.trim(slot, piece.trim.substring(0, split), piece.trim.substring(split + 1), 0xFFFFFF);
					} else {
						worn.trim(slot, piece.trim, "gold", TEST_TRIM_COLOR);
					}
				}
			}
		}
		return worn;
	}

	@Override
	protected void build() {
		testRows();
		preview.setEquipment(testOutfit());

		int right = left() + rowWidth();
		List<ArmorPart> parts = cosmetic.armorParts();
		heading(Component.translatable("orbit_cosmetic.armor.parts"));
		if (parts.isEmpty()) {
			paragraph(Component.translatable("orbit_cosmetic.armor.empty"));
		}
		for (ArmorPart part : parts) {
			int unit = part.unit(bones());
			int row = nextRow();
			name(row, PartTreeScreen.path(cosmetic.model(), unit), null, rowWidth() - 296);
			add(row, FlatCycle.of(right - 290, 0, 84, 20, Component.empty(), List.of(ArmorSlot.values()), part.slot(),
				slot -> Component.translatable("orbit_cosmetic.armor.slot." + slot.id()), slot -> Component.translatable("orbit_cosmetic.armor.slot.tooltip"),
				slot -> OrbitClient.get().library().setArmor(cosmetic, unit, slot, current(unit).hideVanilla())));
			add(row, FlatCycle.onOff(right - 202, 0, 88, 20, Component.translatable("orbit_cosmetic.armor.hide"), part.hideVanilla(),
				Component.translatable("orbit_cosmetic.armor.hide.tooltip"), v -> OrbitClient.get().library().setArmor(cosmetic, unit, current(unit).slot(), v)));
			// The same slot and choice on another group.
			FlatButton copy = add(row, new FlatButton(right - 110, 0, 46, 20, Component.translatable("orbit_cosmetic.copy"), null, FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new PartTreeScreen(this, cosmetic.model(), other -> slotOf(other) != null, other -> {
					ArmorPart now = current(unit);
					boolean copied = now != null && other != unit && (slotOf(other) != null || cosmetic.armorParts().size() < ArmorPart.MAX_PER_COSMETIC);
					if (copied) {
						OrbitClient.get().library().setArmor(cosmetic, other, now.slot(), now.hideVanilla());
					}
					CopyTo.report(copied, cosmetic.model(), other);
					Compat.setScreen(this);
				}, true))));
			copy.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.copy_to.armor")));
			add(row, new FlatButton(right - 60, 0, 60, 20, Component.translatable("orbit_cosmetic.physics.remove"), null, FlatButton.Style.SECONDARY, b -> {
				OrbitClient.get().library().setArmor(cosmetic, unit, null, false);
				rebuildWidgets();
			}));
		}
	}

	/** The test outfit: which slot (or all), then its material, leather dye, trim and glint. */
	private void testRows() {
		List<String> materials = materials();
		List<String> trims = trims();
		for (Piece piece : OUTFIT) {
			// (Another cosmetic's materials and trims.)
			if (!materials.contains(piece.material) && !piece.material.equals(ArmorTextures.ELYTRA)) {
				piece.material = "diamond";
			}
			if (!trims.contains(piece.trim)) {
				piece.trim = null;
			}
		}
		heading(Component.translatable("orbit_cosmetic.armor.test"));
		int left = left();
		int slotRow = nextRow();
		int slotWidth = (rowWidth() - 4 * SLOTS.size()) / (SLOTS.size() + 1);
		for (int i = -1; i < SLOTS.size(); i++) {
			int slot = i;
			FlatButton button = add(slotRow, new FlatButton(left + (i + 1) * (slotWidth + 4), 0, slotWidth, 20,
				i < 0 ? Component.translatable("orbit_cosmetic.armor.test.all") : Component.translatable("orbit_cosmetic.armor.slot." + SLOTS.get(i).id()), null,
				FlatButton.Style.GHOST, b -> {
					chosen = slot;
					rebuildWidgets();
				}));
			button.setSelected(i == chosen);
			button.setTooltip(Tooltip.create(i < 0 || asModelled ? Component.translatable("orbit_cosmetic.armor.test.slot.tooltip") : materialName(OUTFIT.get(i).material)));
		}

		String material = asModelled ? null : material();
		if (chosen < 0 || asModelled) {
			materials.add(0, null);
		}
		if (MIXED.equals(material)) {
			materials.add(0, MIXED);
		}
		Piece first = changing().get(0);
		int row = nextRow();
		int column = (rowWidth() - 12) / 4;
		add(row, FlatCycle.of(left, 0, column, 20, Component.empty(), materials, material, ArmorScreen::materialName,
			v -> Component.translatable("orbit_cosmetic.armor.test.tooltip"), this::setMaterial));
		FlatButton dye = add(row, FlatCycle.of(left + column + 4, 0, column, 20, Component.translatable("orbit_cosmetic.armor.dye"), DYES, first.dye,
			v -> Component.literal("■").withStyle(style -> style.withColor(v)).append(Component.literal(String.format(Locale.ROOT, " #%06X", v)).withStyle(ChatFormatting.WHITE)),
			v -> Component.translatable("orbit_cosmetic.armor.dye.tooltip"), v -> {
				changing().forEach(piece -> piece.dye = v);
				preview.setEquipment(testOutfit());
			}));
		dye.active = !asModelled && changing().stream().anyMatch(piece -> piece.material.equals(ArmorTextures.LEATHER));
		FlatButton trim = add(row, FlatCycle.of(left + 2 * (column + 4), 0, column, 20, Component.translatable("orbit_cosmetic.armor.trim"), trims, first.trim,
			v -> v == null ? Component.translatable("orbit_cosmetic.armor.trim.none") : Component.literal(v),
			v -> Component.translatable("orbit_cosmetic.armor.trim.tooltip"), v -> {
				changing().forEach(piece -> piece.trim = v);
				preview.setEquipment(testOutfit());
			}));
		trim.active = trims.size() > 1 && !asModelled && changing().stream().anyMatch(ArmorScreen::hasArmor);
		add(row, FlatCycle.onOff(left + 3 * (column + 4), 0, column, 20, Component.translatable("orbit_cosmetic.armor.glint"), first.glint,
			Component.translatable("orbit_cosmetic.armor.glint.tooltip"), v -> {
				changing().forEach(piece -> piece.glint = v);
				preview.setEquipment(testOutfit());
			})).active = !asModelled;
	}

	@Override
	protected List<FlatButton> footer() {
		FlatButton add = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.armor.add"), "plus", FlatButton.Style.PRIMARY, b ->
			Compat.setScreen(new PartTreeScreen(this, cosmetic.model(), unit -> slotOf(unit) != null, unit -> {
				OrbitClient.get().library().setArmor(cosmetic, unit, guessSlot(lastName(PartTreeScreen.path(cosmetic.model(), unit))), false);
				Compat.setScreen(this);
			}, true)));
		add.active = cosmetic.model() != null && cosmetic.armorParts().size() < ArmorPart.MAX_PER_COSMETIC;
		return List.of(add);
	}

	/** The slot a group or element (see ArmorPart#unit) is armor for, or null. */
	private ArmorSlot slotOf(int unit) {
		ArmorPart part = current(unit);
		return part == null ? null : part.slot();
	}

	/** A group's or element's armor part as saved now, or null. */
	private ArmorPart current(int unit) {
		for (ArmorPart part : cosmetic.armorParts()) {
			if (part.unit(bones()) == unit) {
				return part;
			}
		}
		return null;
	}

	private int bones() {
		return cosmetic.model() == null ? 0 : cosmetic.model().bones().size();
	}

	/** The last name of a path ("BODY > chest > plate" gives "plate"). */
	private static String lastName(String path) {
		int at = path.lastIndexOf(" > ");
		return at < 0 ? path : path.substring(at + 3);
	}

	/** A first slot for a group from its name (Figura models name them HelmetPivot, LeftBootPivot...); chest otherwise. */
	static ArmorSlot guessSlot(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		if (lower.contains("elytra") || lower.contains("wing")) {
			return ArmorSlot.ELYTRA;
		}
		if (lower.contains("helmet") || lower.contains("head") || lower.contains("hat")) {
			return ArmorSlot.HEAD;
		}
		if (lower.contains("boot") || lower.contains("feet") || lower.contains("foot")) {
			return ArmorSlot.FEET;
		}
		if (lower.contains("legging") || lower.contains("pants")) {
			return ArmorSlot.LEGS;
		}
		return ArmorSlot.CHEST;
	}

	private static Component materialName(@Nullable String value) {
		// A modded material shows its name as it is.
		return value == null ? Component.translatable("orbit_cosmetic.armor.test.model")
			: Component.translatableWithFallback("orbit_cosmetic.armor.test." + value, value.replace('_', ' '));
	}
}
