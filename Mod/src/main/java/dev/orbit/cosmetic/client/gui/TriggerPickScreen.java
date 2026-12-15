package dev.orbit.cosmetic.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.common.anim.AnimationTrigger;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21.9
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Picks when an animation plays: every {@link AnimationTrigger} under its EZAnims name, in groups (moving, jumping,
 * crouching…), with what it means beside it.
 */
public final class TriggerPickScreen extends OrbitScreen {
	private final AnimationTrigger current;
	private final Consumer<AnimationTrigger> onChoose;
	private TriggerList list;
	private FlatButton choose;

	public TriggerPickScreen(Screen parent, AnimationTrigger current, Consumer<AnimationTrigger> onChoose) {
		super(Component.translatable("orbit_cosmetic.trigger.pick"), parent);
		this.current = current;
		this.onChoose = onChoose;
	}

	/** What a trigger means, for menus and tooltips. */
	static Component describe(AnimationTrigger trigger) {
		return Component.translatable("orbit_cosmetic.trigger." + trigger.id().toLowerCase(Locale.ROOT));
	}

	@Override
	protected void init() {
		int listWidth = Math.min(420, width - 20);
		list = new TriggerList(minecraft, listWidth, height - 70, 32);
		//? if >=1.20.2 {
		list.setX((width - listWidth) / 2);
		//?} else {
		/*list.setLeftPos((width - listWidth) / 2);
		*///?}
		// Entries take their position when added, so fill the list only after it has been placed.
		list.populate();
		addRenderableWidget(list);
		choose = addRenderableWidget(new FlatButton(width / 2 - 154, height - 28, 150, 20, Component.translatable("orbit_cosmetic.parts.choose"), null,
			FlatButton.Style.SECONDARY, b -> choose()));
		addRenderableWidget(new FlatButton(width / 2 + 4, height - 28, 150, 20, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
		choose.active = list.getSelected() != null && list.getSelected().trigger != null;
	}

	private void choose() {
		TriggerList.Entry selected = list.getSelected();
		if (selected != null && selected.trigger != null) {
			onChoose.accept(selected.trigger);
			onClose();
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		graphics.centeredText(font, title, width / 2, 10, Theme.TEXT);
		graphics.centeredText(font, Component.translatable("orbit_cosmetic.trigger.pick.subtitle").withStyle(ChatFormatting.GRAY), width / 2, 20, Theme.TEXT);
	}

	private final class TriggerList extends ObjectSelectionList<TriggerList.Entry> {
		TriggerList(Minecraft minecraft, int width, int height, int y) {
			//? if >=1.20.2 {
			super(minecraft, width, height, y, 14);
			//?} else {
			/*super(minecraft, width, y + height, y, y + height, 14);
			*///?}
		}

		void populate() {
			AnimationTrigger.Group group = null;
			Entry selected = null;
			for (AnimationTrigger trigger : AnimationTrigger.menuOrder()) {
				if (trigger != AnimationTrigger.NONE && trigger.group() != group) {
					group = trigger.group();
					addEntry(new Entry(null, group));
				}
				Entry entry = new Entry(trigger, trigger.group());
				addEntry(entry);
				if (trigger == current) {
					selected = entry;
				}
			}
			if (selected != null) {
				setSelected(selected);
				centerScrollOn(selected);
			}
		}

		@Override
		public int getRowWidth() {
			return width - 12;
		}

		@Override
		public void setSelected(@Nullable Entry entry) {
			// Group headings are not choices.
			if (entry != null && entry.trigger == null) {
				return;
			}
			super.setSelected(entry);
			if (choose != null) {
				choose.active = entry != null;
			}
		}

		/** A trigger, or a group heading when {@link #trigger} is null. */
		final class Entry extends ObjectSelectionList.Entry<Entry> {
			final @Nullable AnimationTrigger trigger;
			final AnimationTrigger.Group group;

			Entry(@Nullable AnimationTrigger trigger, AnimationTrigger.Group group) {
				this.trigger = trigger;
				this.group = group;
			}

			//? if >=1.21.9 {
			@Override
			//? if >=26.4 {
			/*public void extractContent(GuiGraphicsExtractor extractor, boolean hovered) {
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
				if (trigger == null) {
					Component heading = Component.translatable("orbit_cosmetic.trigger_group." + group.name().toLowerCase(Locale.ROOT));
					graphics.text(font, heading.copy().withStyle(ChatFormatting.AQUA), left + 2, top + 2, Theme.TEXT);
					return;
				}
				int x = left + 12;
				Component name = Component.literal(trigger.id()).withStyle(ChatFormatting.WHITE);
				graphics.text(font, name, x, top + 2, Theme.TEXT);
				int descriptionX = x + 112;
				graphics.text(font, Theme.clip(font, describe(trigger).copy().withStyle(ChatFormatting.GRAY), getRowWidth() - (descriptionX - left) - 4),
					descriptionX, top + 2, Theme.TEXT);
			}

			private boolean clicked(boolean doubleClick) {
				if (trigger == null) {
					return false;
				}
				TriggerList.this.setSelected(this);
				if (doubleClick) {
					choose();
				}
				return true;
			}

			@Override
			public Component getNarration() {
				return trigger == null ? Component.translatable("orbit_cosmetic.trigger_group." + group.name().toLowerCase(Locale.ROOT))
					: Component.translatable("narrator.select", trigger.id());
			}
		}
	}
}
