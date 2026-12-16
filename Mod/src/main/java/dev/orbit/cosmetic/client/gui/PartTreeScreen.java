package dev.orbit.cosmetic.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.model.CosmeticModel;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21.9
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * Shows the group hierarchy of a model, grouped by the body part it follows, and lets the user pick one. Groups that
 * already have settings of the kind being chosen (physics, particles) are ticked. With elements, each group's cubes
 * and meshes are listed under it too and can be picked: their number is the group count plus the element's index
 * (see {@link #unit}).
 */
public final class PartTreeScreen extends OrbitScreen {
	private final CosmeticModel model;
	private final IntPredicate configured;
	private final IntConsumer onChoose;
	private final boolean elements;
	private PartList list;
	private FlatButton choose;

	public PartTreeScreen(Screen parent, CosmeticModel model, IntPredicate configured, IntConsumer onChoose) {
		this(parent, model, configured, onChoose, false);
	}

	public PartTreeScreen(Screen parent, CosmeticModel model, IntPredicate configured, IntConsumer onChoose, boolean elements) {
		super(Component.translatable(elements ? "orbit_cosmetic.parts.title.elements" : "orbit_cosmetic.parts.title"), parent);
		this.model = model;
		this.configured = configured;
		this.onChoose = onChoose;
		this.elements = elements;
	}

	/** The number a pick stands for: a group's index, or for an element the group count plus its index. */
	static int unit(CosmeticModel model, int bone, int element) {
		return element < 0 ? bone : model.bones().size() + element;
	}

	/** "HEAD > hat > feather" for display (an element: its group's path, then its name). */
	static String path(CosmeticModel model, int index) {
		if (model != null && index >= model.bones().size() && index - model.bones().size() < model.elements().size()) {
			CosmeticModel.Element element = model.elements().get(index - model.bones().size());
			return path(model, element.bone()) + " > " + element.name();
		}
		if (model == null || index < 0 || index >= model.bones().size()) {
			return "?";
		}
		List<String> names = new ArrayList<>();
		Bone bone = model.bones().get(index);
		while (true) {
			names.add(0, bone.name());
			if (bone.parent() < 0) {
				break;
			}
			bone = model.bones().get(bone.parent());
		}
		if (bone.anchor() == Anchor.ROOT && Anchor.fromGroupName(bone.name()) == null) {
			names.add(0, Component.translatable("orbit_cosmetic.parts.root").getString());
		}
		return String.join(" > ", names);
	}

	@Override
	protected void init() {
		int listWidth = Math.min(320, width - 20);
		list = new PartList(minecraft, listWidth, height - 70, 32);
		//? if >=1.20.2 {
		list.setX((width - listWidth) / 2);
		//?} else {
		/*list.setLeftPos((width - listWidth) / 2);
		*///?}
		// Entries take their position when added, so fill the list only after it has been placed.
		list.populate();
		addRenderableWidget(list);
		choose = addRenderableWidget(new FlatButton(width / 2 - 154, height - 28, 150, 20, Component.translatable("orbit_cosmetic.parts.choose"), null, FlatButton.Style.SECONDARY, b -> choose()));
		addRenderableWidget(new FlatButton(width / 2 + 4, height - 28, 150, 20, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
		choose.active = list.getSelected() != null;
	}

	private void choose() {
		PartList.Entry selected = list.getSelected();
		if (selected != null) {
			onChoose.accept(unit(model, selected.bone.index(), selected.element));
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		graphics.centeredText(font, title, width / 2, 10, Theme.TEXT);
		graphics.centeredText(font, Component.translatable("orbit_cosmetic.parts.subtitle").withStyle(ChatFormatting.GRAY), width / 2, 20, Theme.TEXT);
	}

	private final class PartList extends ObjectSelectionList<PartList.Entry> {
		PartList(Minecraft minecraft, int width, int height, int y) {
			//? if >=1.20.2 {
			super(minecraft, width, height, y, 14);
			//?} else {
			/*super(minecraft, width, y + height, y, y + height, 14);
			*///?}
		}

		void populate() {
			if (model == null) {
				return;
			}
			// Top-level bones grouped by anchor in body-part order; children follow their parents (model order).
			for (Anchor anchor : Anchor.values()) {
				for (Bone bone : model.bones()) {
					if (bone.parent() < 0 && bone.anchor() == anchor) {
						addSubtree(model, bone, 0);
					}
				}
			}
		}

		private void addSubtree(CosmeticModel model, Bone bone, int depth) {
			addEntry(new Entry(bone, depth, -1));
			if (elements) {
				for (int e = 0; e < model.elements().size(); e++) {
					if (model.elements().get(e).bone() == bone.index()) {
						addEntry(new Entry(bone, depth + 1, e));
					}
				}
			}
			for (Bone child : model.bones()) {
				if (child.parent() == bone.index()) {
					addSubtree(model, child, depth + 1);
				}
			}
		}

		@Override
		public int getRowWidth() {
			return width - 12;
		}

		@Override
		public void setSelected(@Nullable Entry entry) {
			super.setSelected(entry);
			if (choose != null) {
				choose.active = entry != null;
			}
		}

		final class Entry extends ObjectSelectionList.Entry<Entry> {
			final Bone bone;
			final int depth;
			/** The element this row is (index in the model's elements), or -1 for the group. */
			final int element;

			Entry(Bone bone, int depth, int element) {
				this.bone = bone;
				this.depth = depth;
				this.element = element;
			}

			private String name() {
				return element < 0 ? bone.name() : model.elements().get(element).name();
			}

			//? if >=1.21.9 {
			@Override
			//? if >=26.4 {
			/*public void extractContent(GuiGraphicsExtractor extractor, boolean hovered) {
				int mouseX = extractor.mouseX();
				int mouseY = extractor.mouseY();
				float a = extractor.partialTicks();
			*///?} else {
			public void extractContent(GuiGraphicsExtractor extractor, int mouseX, int mouseY, boolean hovered, float a) {
			//?}
				draw(OrbitGraphics.of(extractor), getContentX(), getContentY());
			}

			@Override
			public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
				return clicked(doubleClick);
			}
			//?} else {
			/*@Override
			public void render(GuiGraphicsExtractor extractor, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean hovered, float a) {
				draw(OrbitGraphics.of(extractor), left, top);
			}

			@Override
			public boolean mouseClicked(double mouseX, double mouseY, int button) {
				return clicked(dev.orbit.settings.input.OrbitClick.isDoubleClick());
			}
			*///?}

			/** The row, its content starting at (left, top). */
			private void draw(OrbitGraphics graphics, int left, int top) {
				int x = left + 2 + depth * 12;
				Component label = Component.literal((element >= 0 ? "▪ " : depth > 0 ? "└ " : "") + name());
				if (element >= 0) {
					label = label.copy().withStyle(ChatFormatting.GRAY);
				} else if (depth == 0) {
					boolean anchor = Anchor.fromGroupName(bone.name()) != null;
					label = label.copy().withStyle(anchor ? ChatFormatting.AQUA : ChatFormatting.WHITE);
					if (!anchor) {
						label = label.copy().append(Component.literal("  ")).append(Component.translatable("orbit_cosmetic.parts.root").withStyle(ChatFormatting.DARK_GRAY));
					}
				}
				if (configured.test(unit(model, bone.index(), element))) {
					label = label.copy().append(Component.literal("  ✔").withStyle(ChatFormatting.GREEN));
				}
				graphics.text(font, label, x, top + 2, Theme.TEXT);
			}

			private boolean clicked(boolean doubleClick) {
				PartList.this.setSelected(this);
				if (doubleClick) {
					choose();
				}
				return true;
			}

			@Override
			public Component getNarration() {
				return Component.translatable("narrator.select", name());
			}
		}
	}
}
