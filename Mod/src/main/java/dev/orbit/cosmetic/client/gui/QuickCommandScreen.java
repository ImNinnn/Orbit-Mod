package dev.orbit.cosmetic.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitKey;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/** A quick command: the command a quick menu square sends, and the name the square shows (the command without one). */
public final class QuickCommandScreen extends OrbitScreen {
	private static final int W = 240;
	private static final int H = 128;

	private final QuickMenuLayout.Action before;
	private final Consumer<QuickMenuLayout.Action> done;
	private EditBox command;
	private EditBox name;
	private FlatButton save;

	QuickCommandScreen(@Nullable Screen parent, QuickMenuLayout.Action before, Consumer<QuickMenuLayout.Action> done) {
		super(Component.translatable("orbit_cosmetic.quick.command.title"), parent);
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

	private EditBox field(int y, String key, String value) {
		EditBox box = new EditBox(font, panel()[0] + 14, y, W - 28, 10, Component.translatable(key));
		box.setBordered(false);
		box.setMaxLength(256);
		box.setTextColor(Theme.TEXT);
		box.setValue(value);
		return addRenderableWidget(box);
	}

	@Override
	protected void init() {
		int[] panel = panel();
		String typed = command != null ? command.getValue() : before.command().isEmpty() ? "" : "/" + before.command();
		String named = name != null ? name.getValue() : before.commandName();
		command = field(panel[1] + 38, "orbit_cosmetic.quick.command.command", typed);
		command.setHint(Component.translatable("orbit_cosmetic.quick.command.hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
		name = field(panel[1] + 72, "orbit_cosmetic.quick.command.name", named);
		name.setMaxLength(32);
		int half = (W - 20) / 2;
		addRenderableWidget(new FlatButton(panel[0] + 8, panel[1] + H - 26, half, 18, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
		save = addRenderableWidget(new FlatButton(panel[0] + 12 + half, panel[1] + H - 26, half, 18, CommonComponents.GUI_DONE, null, FlatButton.Style.PRIMARY, b -> save()));
		setInitialFocus(command);
	}

	private QuickMenuLayout.Action action() {
		return QuickMenuLayout.Action.command(name.getValue(), command.getValue());
	}

	private void save() {
		QuickMenuLayout.Action action = action();
		if (!action.command().isEmpty()) {
			done.accept(action);
			onClose();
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
		graphics.text(font, title, panel[0] + 8, panel[1] + 8, Theme.TEXT, false);
		for (EditBox box : new EditBox[] {command, name}) {
			graphics.text(font, box.getMessage(), box.getX() - 4, box.getY() - 14, Theme.MUTED, false);
			graphics.fill(box.getX() - 4, box.getY() - 4, box.getX() + box.getWidth() + 4, box.getY() + 14, Theme.PANEL_2);
			graphics.outline(box.getX() - 4, box.getY() - 4, box.getWidth() + 8, 18, box.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		}
		graphics.text(font, Theme.clip(font, Component.translatable("orbit_cosmetic.quick.command.explain"), W - 16), panel[0] + 10, panel[1] + 90, Theme.FAINT, false);
		save.active = !action().command().isEmpty();
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
