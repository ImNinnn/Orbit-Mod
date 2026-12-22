package dev.orbit.settings.ui;

import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.function.Consumer;

/**
 * A button in Orbit's colours, shaded like vanilla's: a dark edge, a lit top and a darker bottom, a light edge when
 * hovered, and text with a shadow. An optional 9x9 icon and a label; square when it has only an icon. Ghost buttons
 * (lists such as the sidebar) stay flat until hovered.
 */
public class FlatButton extends OrbitWidget {
	public enum Style {
		/** In the accent (Orbit red in Orbit's screens): the main action of a screen. */
		PRIMARY(0xFFC21E1E, 0xFFE02626, Theme.TEXT),
		/** A raised panel. */
		SECONDARY(0xFF34343C, 0xFF42424B, Theme.TEXT),
		/** Text only, until hovered. */
		GHOST(0, Theme.PANEL_2, Theme.MUTED),
		/** Destructive actions. */
		DANGER(0xFF5A2328, 0xFF73292F, 0xFFFFB0B0);

		final int fill;
		final int hover;
		final int text;

		Style(int fill, int hover, int text) {
			this.fill = fill;
			this.hover = hover;
			this.text = text;
		}
	}

	private final Consumer<FlatButton> onPress;
	private Style style;
	private @Nullable String icon;
	private int iconColor = -1;
	private boolean selected;
	private boolean alignLeft;
	private boolean opensList;

	public FlatButton(int x, int y, int width, int height, Component label, @Nullable String icon, Style style, Consumer<FlatButton> onPress) {
		super(x, y, width, height, label);
		this.icon = icon;
		this.style = style;
		this.onPress = onPress;
	}

	/** A square button showing only an icon; the label is its tooltip and narration. */
	public static FlatButton icon(int x, int y, int size, String icon, Component label, Style style, Consumer<FlatButton> onPress) {
		FlatButton button = new FlatButton(x, y, size, size, label, icon, style, onPress);
		button.setTooltip(Tooltip.create(label));
		return button;
	}

	public FlatButton style(Style style) {
		this.style = style;
		return this;
	}

	public Style getStyle() {
		return style;
	}

	public FlatButton setIcon(@Nullable String icon) {
		this.icon = icon;
		return this;
	}

	public FlatButton iconColor(int color) {
		this.iconColor = color;
		return this;
	}

	/** The icon that is the player's own face (their skin's, as on Orbit's Account button), when a mod draws it. */
	public static final String OWN_FACE = "@face";

	/** Draws an icon in code instead of from a picture (see {@link #drawnIcon}). */
	public interface IconDrawer {
		void draw(OrbitGraphics graphics, int x, int y, int color);
	}

	/** Icons drawn in code, by name: names starting with '@' (Orbit draws {@link #OWN_FACE}). */
	private static final java.util.Map<String, IconDrawer> DRAWN = new java.util.concurrent.ConcurrentHashMap<>();

	/** Lets buttons whose icon is {@code name} draw it with {@code drawer} (9 pixels square). */
	public static void drawnIcon(String name, IconDrawer drawer) {
		DRAWN.put(name, drawer);
	}

	private dev.orbit.settings.api.@Nullable Icon picture;

	/** Shows this icon (a mod's own picture, an item) in place of a named one. */
	public FlatButton picture(dev.orbit.settings.api.Icon picture) {
		this.picture = picture;
		this.icon = "@picture";
		return this;
	}

	private void drawIcon(OrbitGraphics graphics, int x, int y, int color) {
		if (picture != null) {
			picture.draw(graphics, x, y, 9, color);
			return;
		}
		IconDrawer drawn = icon == null ? null : DRAWN.get(icon);
		if (drawn != null) {
			drawn.draw(graphics, x, y, color);
		} else if (icon != null && !icon.startsWith("@")) {
			Theme.icon(graphics, icon, x, y, color);
		}
	}

	/** Puts the icon and label at the left edge instead of the middle (for lists such as the sidebar). */
	public FlatButton alignLeft() {
		this.alignLeft = true;
		return this;
	}

	/** Shows an arrow at the right edge: clicking opens a list to pick from (see FlatCycle). */
	public FlatButton opensList() {
		this.opensList = true;
		return this;
	}

	/** Shows the button as chosen (for tabs and toggles). */
	public FlatButton setSelected(boolean selected) {
		this.selected = selected;
		return this;
	}

	public boolean isSelected() {
		return selected;
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		boolean hot = active && ((isHovered() || isFocused()) || selected);
		boolean raised = style != Style.GHOST;
		// Raised buttons sink their content by one pixel above the bottom shadow, like vanilla's.
		int sink = raised ? 1 : 0;
		if (raised) {
			dev.orbit.settings.api.Style look = Theme.style();
			// The main action in another mod's accent (Orbit's own reds were picked by hand).
			boolean accented = style == Style.PRIMARY && look != dev.orbit.settings.api.Style.ORBIT;
			int fill = !active ? Theme.PANEL_2 : accented ? hot ? look.buttonHover() : look.buttonFill() : hot ? style.hover : style.fill;
			// With Minecraft's texture, the main action is tinted in the accent and dangerous ones pink.
			int tint = style == Style.PRIMARY ? accented ? Theme.mix(look.accent(), 0xFFFFFFFF, 0.3F) : 0xFFFF6A6A : style == Style.DANGER ? 0xFFFFA0A0 : -1;
			boolean vanilla = Theme.buttonFace(graphics, getX(), getY(), getWidth(), getHeight(), active, (isHovered() || isFocused()), fill, tint);
			if (active && !vanilla) {
				graphics.fill(getX() + 1, getY() + 1, getRight() - 1, getY() + 2, Theme.shade(fill, 1.35F));
				graphics.fill(getX() + 1, getY() + 2, getX() + 2, getBottom() - 3, Theme.shade(fill, 1.15F));
				graphics.fill(getX() + 1, getBottom() - 3, getRight() - 1, getBottom() - 1, Theme.shade(fill, 0.62F));
			}
		} else if (hot) {
			graphics.fill(getX(), getY(), getRight(), getBottom(), style.hover);
			Theme.bevel(graphics, getX(), getY(), getWidth(), getHeight(), 1);
		}
		if (selected && !raised) {
			graphics.fill(getX(), getY(), getX() + 2, getBottom(), Theme.accent());
		}
		int textColor = !active ? Theme.FAINT : hot && !raised ? Theme.TEXT : style == Style.PRIMARY ? Theme.style().textOnAccent() : style.text;
		Font font = Minecraft.getInstance().font;
		Component label = getMessage();
		boolean iconOnly = icon != null && getWidth() <= getHeight() + 2;
		if (iconOnly) {
			drawIcon(graphics, getX() + (getWidth() - 9) / 2, getY() + (getHeight() - 9) / 2 - sink, iconColor != -1 && active ? iconColor : textColor);
			return;
		}
		int labelWidth = font.width(label);
		int contentWidth = labelWidth + (icon != null ? 12 : 0);
		// (An arrow takes its place from the label's.)
		int right = opensList && getWidth() >= 30 ? getRight() - 12 : getRight();
		if (right != getRight()) {
			Theme.icon(graphics, "chevron_down", getRight() - 13, getY() + (getHeight() - 9) / 2 - sink, active ? Theme.MUTED : Theme.FAINT);
		}
		int x = alignLeft ? getX() + 6 : getX() + Math.max(4, (right - getX() - contentWidth) / 2);
		int y = getY() + (getHeight() - 8) / 2 - sink;
		if (icon != null) {
			drawIcon(graphics, x, getY() + (getHeight() - 9) / 2 - sink, iconColor != -1 && active ? iconColor : textColor);
			x += 12;
		}
		// Dark text (on a light accent) without the shadow, which would only smudge it.
		graphics.text(font, Theme.clip(font, label, right - x - (right == getRight() ? 4 : 1)), x, y, textColor, raised && active && Theme.isLight(textColor));
	}

	/** Does what the button does, as if clicked. */
	public void press() {
		onPress.accept(this);
	}

	@Override
	public void onClick(OrbitClick event, boolean doubleClick) {
		onPress.accept(this);
	}

	@Override
	public boolean keyPressed(OrbitKey event) {
		if (active && visible && isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_SPACE || event.key() == InputConstants.KEY_NUMPADENTER)) {
			playDownSound(Minecraft.getInstance().getSoundManager());
			onPress.accept(this);
			return true;
		}
		return false;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
