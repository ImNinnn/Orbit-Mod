package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.common.anim.ActionCondition;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import dev.orbit.settings.ui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * When a movement part moves or an emitter spawns particles: always, only while, or except while the wearer does
 * some actions (gliding, flying...). Changes apply at once.
 */
public final class WhenScreen extends OrbitScreen {
	private static final int TOP = 40;
	private static final int ROW_HEIGHT = 24;

	private final Consumer<ActionCondition> set;
	/**
	 * What the screen shows. Kept here rather than read back, because "only while" with nothing ticked yet plays
	 * always and is saved as always: read back, the mode would jump back to Always before an action can be ticked.
	 */
	private ActionCondition draft;

	public WhenScreen(Screen parent, Supplier<ActionCondition> current, Consumer<ActionCondition> set) {
		super(Component.translatable("orbit_cosmetic.when.title"), parent);
		this.draft = current.get();
		this.set = set;
	}

	/** A button showing a condition ("When: only while Gliding") that opens this screen. */
	public static FlatButton button(Screen parent, int x, int y, int width, Supplier<ActionCondition> current, Consumer<ActionCondition> set) {
		FlatButton button = new FlatButton(x, y, width, 20, summary(current.get()), null, FlatButton.Style.SECONDARY,
			b -> Compat.setScreen(new WhenScreen(parent, current, set)));
		button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.when.tooltip")));
		return button;
	}

	/** "When: always", "When: only while Gliding, Flying"... */
	static Component summary(ActionCondition condition) {
		if (condition.isAlways()) {
			return Component.translatable("orbit_cosmetic.when.always");
		}
		List<String> names = condition.actionSet().stream().map(a -> Component.translatable(key(a)).getString()).toList();
		return Component.translatable("orbit_cosmetic.when." + condition.mode().name().toLowerCase(Locale.ROOT) + ".summary", String.join(", ", names));
	}

	private static String key(ActionCondition.Action action) {
		return "orbit_cosmetic.when.action." + action.id();
	}

	private int panelWidth() {
		return Math.min(360, width - 20);
	}

	@Override
	protected void init() {
		int left = (width - panelWidth()) / 2;
		int column = (panelWidth() - 4) / 2;
		ActionCondition condition = draft;
		addRenderableWidget(FlatCycle.of(left, TOP, panelWidth(), 20, Component.translatable("orbit_cosmetic.when.mode"), List.of(ActionCondition.Mode.values()),
			condition.mode(), mode -> Component.translatable("orbit_cosmetic.when.mode." + mode.name().toLowerCase(Locale.ROOT)),
			mode -> Component.translatable("orbit_cosmetic.when.mode.tooltip"), mode -> {
				change(draft.withMode(mode));
				rebuildWidgets();
			}));
		ActionCondition.Action[] actions = ActionCondition.Action.values();
		for (int i = 0; i < actions.length; i++) {
			ActionCondition.Action action = actions[i];
			int x = left + (i % 2) * (column + 4);
			int y = TOP + ROW_HEIGHT + 6 + (i / 2) * ROW_HEIGHT;
			FlatButton toggle = addRenderableWidget(FlatCycle.onOff(x, y, column, 20, Component.translatable(key(action)), condition.actionSet().contains(action),
				Component.translatable(key(action) + ".tooltip"), on -> change(draft.with(action, on))));
			toggle.active = condition.mode() != ActionCondition.Mode.ALWAYS;
		}
		addRenderableWidget(new FlatButton(width / 2 - 75, height - 28, 150, 20, CommonComponents.GUI_DONE, null, FlatButton.Style.SECONDARY, b -> onClose()));
	}

	private void change(ActionCondition condition) {
		draft = condition;
		set.accept(condition);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		graphics.centeredText(font, title, width / 2, 10, Theme.TEXT);
		int left = (width - panelWidth()) / 2;
		int y = TOP + ROW_HEIGHT + 6 + (ActionCondition.Action.values().length + 1) / 2 * ROW_HEIGHT + 4;
		for (FormattedCharSequence line : font.split(Component.translatable("orbit_cosmetic.when.help").withStyle(ChatFormatting.GRAY), panelWidth())) {
			if (y + 9 > height - 32) {
				break;
			}
			graphics.text(font, line, left, y, Theme.TEXT);
			y += 10;
		}
	}
}
