package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.chat.EmojiInput;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Writing on a note component. What is written is kept when the screen closes. */
public final class NoteScreen extends OrbitScreen {
	private final HudComponent note;
	private MultiLineEditBox box;

	public NoteScreen(@Nullable Screen parent, HudComponent note) {
		super(Component.translatable("orbit_cosmetic.hud.type.notes"), parent);
		this.note = note;
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected int[] panel() {
		int w = Math.min(width - 20, 300);
		int h = Math.min(height - 20, 190);
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	@Override
	protected void init() {
		int[] panel = panel();
		String text = box == null ? note.noteText : box.getValue();
		Component hint = Component.translatable("orbit_cosmetic.hud.notes.hint").withStyle(ChatFormatting.DARK_GRAY);
		//? if >=1.21.6 {
		box = MultiLineEditBox.builder().setX(panel[0] + 8).setY(panel[1] + 24).setTextColor(Theme.TEXT).setShowBackground(false).setShowDecorations(false).setPlaceholder(hint)
			.build(font, panel[2] - 16, panel[3] - 24 - 32, title);
		//?} else
		/*box = new MultiLineEditBox(font, panel[0] + 8, panel[1] + 24, panel[2] - 16, panel[3] - 24 - 32, hint, title);*/
		box.setCharacterLimit(2000);
		box.setValue(text);
		addRenderableWidget(box);
		setInitialFocus(box);
		addRenderableWidget(new FlatButton(panel[0] + panel[2] - 88, panel[1] + panel[3] - 26, 80, 18, CommonComponents.GUI_DONE, null, FlatButton.Style.PRIMARY, b -> onClose()));
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] panel = panel();
		EmojiInput.replace(box);
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		graphics.text(font, title, panel[0] + 8, panel[1] + 8, Theme.TEXT, false);
		graphics.fill(panel[0] + 6, panel[1] + 22, panel[0] + panel[2] - 6, panel[1] + panel[3] - 30, Theme.PANEL_2);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public void removed() {
		note.noteText = box.getValue().stripTrailing();
		HudLayout.save();
		super.removed();
	}
}
