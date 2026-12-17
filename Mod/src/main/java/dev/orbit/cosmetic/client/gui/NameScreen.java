package dev.orbit.cosmetic.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitKey;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** A small window to type a group's or a texture's name (see NamesScreen). */
final class NameScreen extends OrbitScreen {
	private static final int W = 240;
	private static final int H = 84;

	private final String before;
	private final Consumer<String> done;
	private EditBox name;

	NameScreen(Screen parent, String before, Consumer<String> done) {
		super(Component.translatable("orbit_cosmetic.names.rename.title", before), parent);
		this.before = before;
		this.done = done;
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	@Override
	protected int[] panel() {
		return new int[] {(width - W) / 2, (height - H) / 2, W, H};
	}

	@Override
	protected void init() {
		int[] panel = panel();
		String typed = name != null ? name.getValue() : before;
		name = new EditBox(font, panel[0] + 14, panel[1] + 32, W - 28, 10, title);
		name.setBordered(false);
		name.setMaxLength(64);
		name.setTextColor(Theme.TEXT);
		name.setValue(typed);
		addRenderableWidget(name);
		int half = (W - 20) / 2;
		addRenderableWidget(new FlatButton(panel[0] + 8, panel[1] + H - 26, half, 18, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
		addRenderableWidget(new FlatButton(panel[0] + 12 + half, panel[1] + H - 26, half, 18, CommonComponents.GUI_DONE, null, FlatButton.Style.PRIMARY, b -> save()));
		setInitialFocus(name);
	}

	private void save() {
		String typed = name.getValue().trim();
		if (!typed.isEmpty()) {
			onClose();
			done.accept(typed);
		}
	}

	@Override
	public boolean keyPressed(OrbitKey event) {
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			save();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] panel = panel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		graphics.text(font, Theme.clip(font, title, W - 16), panel[0] + 8, panel[1] + 10, Theme.TEXT, false);
		graphics.fill(name.getX() - 4, name.getY() - 4, name.getX() + name.getWidth() + 4, name.getY() + 14, Theme.PANEL_2);
		graphics.outline(name.getX() - 4, name.getY() - 4, name.getWidth() + 8, 18, name.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
