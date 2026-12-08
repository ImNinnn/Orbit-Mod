package dev.orbit.cosmetic.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.FlatCycle;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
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
 * already have settings of the kind being chosen (physics, particles) are ticked.
 */
public final class PartTreeScreen extends OrbitScreen {
	private final CosmeticModel model;
	private final IntPredicate configured;
	private final IntConsumer onChoose;
	private PartList list;
	private FlatButton choose;

	public PartTreeScreen(Screen parent, CosmeticModel model, IntPredicate configured, IntConsumer onChoose) {
		super(Component.translatable("orbit_cosmetic.parts.title"), parent);
		this.model = model;
		this.configured = configured;
		this.onChoose = onChoose;
	}

	/** "HEAD > hat > feather" for display. */
	static String path(CosmeticModel model, int index) {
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
			onChoose.accept(selected.bone.index());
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
			addEntry(new Entry(bone, depth));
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

			Entry(Bone bone, int depth) {
				this.bone = bone;
				this.depth = depth;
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
				return clicked(dev.orbit.cosmetic.client.input.OrbitClick.isDoubleClick());
			}
			*///?}

			/** The row, its content starting at (left, top). */
			private void draw(OrbitGraphics graphics, int left, int top) {
				int x = left + 2 + depth * 12;
				Component label = Component.literal((depth > 0 ? "└ " : "") + bone.name());
				if (depth == 0) {
					boolean anchor = Anchor.fromGroupName(bone.name()) != null;
					label = label.copy().withStyle(anchor ? ChatFormatting.AQUA : ChatFormatting.WHITE);
					if (!anchor) {
						label = label.copy().append(Component.literal("  ")).append(Component.translatable("orbit_cosmetic.parts.root").withStyle(ChatFormatting.DARK_GRAY));
					}
				}
				if (configured.test(bone.index())) {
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
				return Component.translatable("narrator.select", bone.name());
			}
		}
	}
}
