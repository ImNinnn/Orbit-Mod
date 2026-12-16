package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.armor.ArmorPart;
import dev.orbit.cosmetic.common.armor.ArmorSlot;
import dev.orbit.cosmetic.common.armor.ArmorTextures;
import dev.orbit.cosmetic.common.armor.ArmorWorn;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import dev.orbit.settings.ui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The Armor tab of a cosmetic's settings: its armor parts, groups that only show while the wearer wears something
 * in a slot, drawn with the texture named for its material (see ArmorTextures). Each has its slot and whether it
 * hides Minecraft's own piece. A player next to them wears a test outfit picked at the top, so the textures, the
 * leather dye and the glint can be checked without the armor.
 */
public final class ArmorScreen extends OrbitScreen {
	private static final int ROW_HEIGHT = 24;
	private static final int TOP = SettingsTabs.HEIGHT + 64;
	/** The test outfits: "as modelled" (null), nothing, then each vanilla material (the model's own come after, see outfits()). */
	private static final List<String> OUTFITS = Arrays.asList(null, "none", "leather", "chainmail", "iron", "copper", "gold", "diamond", "netherite", "turtle", ArmorTextures.ELYTRA);
	/** The colour of a test trim without a material in its texture's name: Minecraft's gold trim. */
	private static final int TEST_TRIM_COLOR = 0xDEB12D;
	/** Dyes for leather in the test outfit: undyed, then a few of the game's dye colours. */
	private static final List<Integer> DYES = List.of(ArmorWorn.UNDYED_LEATHER, 0xB02E26, 0x3C44AA, 0x5E7C16, 0xF9FFFE, 0x1D1D21, 0xC74EBD);

	/** The test outfit, kept from one screen to the next while the game runs. */
	private static String outfit = "diamond";
	private static int dye = ArmorWorn.UNDYED_LEATHER;
	private static boolean glint;
	/** The test trim: a trim texture's key (see ArmorTextures#trimKey), or null for none. */
	private static String trim;

	private final LocalCosmetic cosmetic;
	private final MotionPreview preview;
	/** The list scrolls when there are more rows than fit. */
	private final ScrollRows rows = new ScrollRows(ROW_HEIGHT);
	private final dev.orbit.settings.ui.SmoothScroll smooth = smoothScroll(() -> rows.scroll, v -> rows.scroll = v, rows::place);

	public ArmorScreen(Screen parent, LocalCosmetic cosmetic) {
		super(Component.translatable("orbit_cosmetic.armor.title", cosmetic.displayName()), parent);
		this.cosmetic = cosmetic;
		this.preview = new MotionPreview(cosmetic);
		preview.setEquipment(testOutfit());
	}

	/** The test outfits: vanilla's, then the materials only this model has textures for (modded armor). */
	private List<String> outfits() {
		List<String> all = new java.util.ArrayList<>(OUTFITS);
		if (cosmetic.model() != null) {
			for (String material : ArmorTextures.materials(cosmetic.model().textures())) {
				if (!all.contains(material)) {
					all.add(material);
				}
			}
		}
		return all;
	}

	/** The test trims: none, then each trim texture of the model. */
	private List<String> trims() {
		List<String> all = new java.util.ArrayList<>();
		all.add(null);
		if (cosmetic.model() != null) {
			all.addAll(ArmorTextures.trims(cosmetic.model().textures()));
		}
		return all;
	}

	/** What the preview player wears. */
	private static ArmorWorn testOutfit() {
		if (outfit == null) {
			return null;
		}
		ArmorWorn worn = new ArmorWorn();
		if (outfit.equals(ArmorTextures.ELYTRA)) {
			return worn.set(ArmorSlot.ELYTRA, outfit, 0, glint);
		}
		if (!outfit.equals("none")) {
			for (ArmorSlot slot : List.of(ArmorSlot.HEAD, ArmorSlot.CHEST, ArmorSlot.LEGS, ArmorSlot.FEET)) {
				worn.set(slot, outfit, dye, glint);
				if (trim != null) {
					// trim_sentry_gold is the sentry pattern in gold, as painted; trim_sentry is tinted like gold.
					int split = trim.lastIndexOf('_');
					if (split > 0) {
						worn.trim(slot, trim.substring(0, split), trim.substring(split + 1), 0xFFFFFF);
					} else {
						worn.trim(slot, trim, "gold", TEST_TRIM_COLOR);
					}
				}
			}
		}
		return worn;
	}

	private int rowWidth() {
		return Math.min(560, width - 10 - MotionPreview.widthFor(width) - 8 - 16);
	}

	private int left() {
		int free = width - 10 - MotionPreview.widthFor(width) - 8 - 10;
		return 10 + MotionPreview.widthFor(width) + 8 + Math.max(0, (free - rowWidth()) / 2);
	}

	@Override
	protected void init() {
		SettingsTabs.buttons(width, SettingsTabs.ARMOR, parent, cosmetic).forEach(this::addRenderableWidget);
		preview.layout(10, SettingsTabs.HEIGHT + 4, MotionPreview.widthFor(width), height - 34 - SettingsTabs.HEIGHT - 4).forEach(this::addRenderableWidget);
		int rowWidth = rowWidth();
		int left = left();

		// The test outfit: material, leather dye, trim, glint.
		int third = (rowWidth - 12) / 4;
		int testY = SettingsTabs.HEIGHT + 36;
		List<String> outfits = outfits();
		if (!outfits.contains(outfit)) {
			outfit = "diamond";
		}
		List<String> trims = trims();
		if (!trims.contains(trim)) {
			trim = null;
		}
		addRenderableWidget(FlatCycle.of(left, testY, third, 20, Component.translatable("orbit_cosmetic.armor.test"), outfits, outfit, ArmorScreen::outfitName,
			v -> Component.translatable("orbit_cosmetic.armor.test.tooltip"), v -> {
				outfit = v;
				rebuildWidgets();
			}));
		FlatButton dyeButton = addRenderableWidget(FlatCycle.of(left + third + 4, testY, third, 20, Component.translatable("orbit_cosmetic.armor.dye"), DYES, dye,
			v -> Component.literal("■").withStyle(style -> style.withColor(v)).append(Component.literal(String.format(Locale.ROOT, " #%06X", v)).withStyle(ChatFormatting.WHITE)),
			v -> Component.translatable("orbit_cosmetic.armor.dye.tooltip"), v -> {
				dye = v;
				preview.setEquipment(testOutfit());
			}));
		dyeButton.active = "leather".equals(outfit);
		FlatButton trimButton = addRenderableWidget(FlatCycle.of(left + 2 * (third + 4), testY, third, 20, Component.translatable("orbit_cosmetic.armor.trim"), trims, trim,
			v -> v == null ? Component.translatable("orbit_cosmetic.armor.trim.none") : Component.literal(v),
			v -> Component.translatable("orbit_cosmetic.armor.trim.tooltip"), v -> {
				trim = v;
				preview.setEquipment(testOutfit());
			}));
		trimButton.active = trims.size() > 1 && outfit != null && !outfit.equals("none") && !outfit.equals(ArmorTextures.ELYTRA);
		addRenderableWidget(FlatCycle.onOff(left + 3 * (third + 4), testY, third, 20, Component.translatable("orbit_cosmetic.armor.glint"), glint,
			Component.translatable("orbit_cosmetic.armor.glint.tooltip"), v -> {
				glint = v;
				preview.setEquipment(testOutfit());
			}));
		preview.setEquipment(testOutfit());

		List<ArmorPart> parts = cosmetic.armorParts();
		rows.start(TOP, height - 36, parts.size());
		for (int row = 0; row < parts.size(); row++) {
			ArmorPart part = parts.get(row);
			int unit = part.unit(bones());
			int r = row;
			int y = rows.y(row);
			addRenderableWidget(rows.add(r, FlatCycle.of(left + rowWidth - 304, y, 76, 20, Component.empty(), List.of(ArmorSlot.values()), part.slot(),
				slot -> Component.translatable("orbit_cosmetic.armor.slot." + slot.id()), slot -> Component.translatable("orbit_cosmetic.armor.slot.tooltip"),
				slot -> OrbitClient.get().library().setArmor(cosmetic, unit, slot, current(unit).hideVanilla()))));
			addRenderableWidget(rows.add(r, FlatCycle.onOff(left + rowWidth - 224, y, 110, 20, Component.translatable("orbit_cosmetic.armor.hide"), part.hideVanilla(),
				Component.translatable("orbit_cosmetic.armor.hide.tooltip"), v -> OrbitClient.get().library().setArmor(cosmetic, unit, current(unit).slot(), v))));
			// The same slot and choice on another group.
			FlatButton copy = addRenderableWidget(rows.add(r, new FlatButton(left + rowWidth - 110, y, 46, 20, Component.translatable("orbit_cosmetic.copy"), null, FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new PartTreeScreen(this, cosmetic.model(), other -> slotOf(other) != null, other -> {
					ArmorPart now = current(unit);
					boolean copied = now != null && other != unit && (slotOf(other) != null || cosmetic.armorParts().size() < ArmorPart.MAX_PER_COSMETIC);
					if (copied) {
						OrbitClient.get().library().setArmor(cosmetic, other, now.slot(), now.hideVanilla());
					}
					CopyTo.report(copied, cosmetic.model(), other);
					Compat.setScreen(this);
				}, true)))));
			copy.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.copy_to.armor")));
			addRenderableWidget(rows.add(r, new FlatButton(left + rowWidth - 60, y, 60, 20, Component.translatable("orbit_cosmetic.physics.remove"), null, FlatButton.Style.SECONDARY, b -> {
				OrbitClient.get().library().setArmor(cosmetic, unit, null, false);
				rebuildWidgets();
			})));
		}

		int footerY = height - 28;
		FlatButton add = addRenderableWidget(new FlatButton(width / 2 - 154, footerY, 150, 20, Component.translatable("orbit_cosmetic.armor.add"), "plus", FlatButton.Style.PRIMARY, b ->
			Compat.setScreen(new PartTreeScreen(this, cosmetic.model(), unit -> slotOf(unit) != null, unit -> {
				OrbitClient.get().library().setArmor(cosmetic, unit, guessSlot(lastName(PartTreeScreen.path(cosmetic.model(), unit))), false);
				Compat.setScreen(this);
			}, true))));
		add.active = cosmetic.model() != null && parts.size() < ArmorPart.MAX_PER_COSMETIC;
		addRenderableWidget(new FlatButton(width / 2 + 4, footerY, 150, 20, CommonComponents.GUI_DONE, null, FlatButton.Style.SECONDARY, b -> onClose()));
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

	private static Component outfitName(String value) {
		// A modded material shows its name as it is.
		return value == null ? Component.translatable("orbit_cosmetic.armor.test.model")
			: Component.translatableWithFallback("orbit_cosmetic.armor.test." + value, value.replace('_', ' '));
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (rows.contains(mouseX, mouseY, left(), left() + rowWidth() + 8)) {
			smooth.by(-scrollY * ROW_HEIGHT, rows.max());
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		return super.mouseClicked(event, doubleClick) || preview.mouseClicked(event.x(), event.y());
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		preview.mouseReleased();
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		return preview.mouseDragged(dx) || super.mouseDragged(event, dx, dy);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		preview.extract(graphics, partialTick);
		int rowWidth = rowWidth();
		int left = left();
		int center = left + rowWidth / 2;
		graphics.centeredText(font, Theme.clip(font, title, rowWidth), center, SettingsTabs.HEIGHT + 8, Theme.TEXT);
		graphics.centeredText(font, Theme.clip(font, Component.translatable("orbit_cosmetic.armor.subtitle", ArmorPart.MAX_PER_COSMETIC).withStyle(ChatFormatting.GRAY), rowWidth),
			center, SettingsTabs.HEIGHT + 22, Theme.TEXT);
		List<ArmorPart> parts = cosmetic.armorParts();
		if (parts.isEmpty()) {
			int y = TOP + 16;
			for (FormattedCharSequence line : font.split(Component.translatable("orbit_cosmetic.armor.empty").withStyle(ChatFormatting.GRAY), rowWidth)) {
				graphics.centeredText(font, line, center, y, Theme.TEXT);
				y += 10;
			}
			return;
		}
		for (int row = 0; row < parts.size(); row++) {
			if (rows.shown(row)) {
				graphics.text(font, ScrollRows.tail(font, PartTreeScreen.path(cosmetic.model(), parts.get(row).unit(bones())), rowWidth - 310), left, rows.y(row) + 6, Theme.TEXT);
			}
		}
		rows.drawBar(graphics, left + rowWidth + 4);
	}
}
