package dev.orbit.settings.api;

import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.function.Supplier;

/**
 * A small square picture: on a link in the header, or beside an entry of a list. One of the library's own icons, a
 * picture of the mod's, or an item.
 */
public final class Icon {
	private interface Drawer {
		void draw(OrbitGraphics graphics, int x, int y, int size, int color);
	}

	private final Drawer drawer;

	private Icon(Drawer drawer) {
		this.drawer = drawer;
	}

	/** One of the library's icons ({@code web}, {@code github}, {@code discord}...), coloured like the text around it. */
	public static Icon of(String name) {
		return new Icon((graphics, x, y, size, color) -> graphics.sprite(Theme.icon(name), x, y, size, size, color));
	}

	/**
	 * A picture of the mod's in its own colours: the full path of a square PNG, such as
	 * {@code my_mod:textures/gui/kofi.png}. Link icons show at 9 by 9 pixels, list entries at up to 16 by 16.
	 */
	public static Icon texture(Identifier texture) {
		return new Icon((graphics, x, y, size, color) -> graphics.texture(texture, x, y, 0, 0, size, size, size, size));
	}

	/** The same, coloured like the text around it (for a white picture): lit when pointed at, as the library's icons are. */
	public static Icon tinted(Identifier texture) {
		return new Icon((graphics, x, y, size, color) -> graphics.texture(texture, x, y, 0, 0, size, size, size, size, color));
	}

	/**
	 * An item, as in an inventory. It is asked for each time it is drawn: from 26.1 on, items cannot be made before a
	 * world was joined. Until then an empty slot shows.
	 */
	public static Icon item(Supplier<ItemStack> item) {
		return new Icon((graphics, x, y, size, color) -> {
			ItemStack stack;
			try {
				stack = item.get();
			} catch (RuntimeException e) {
				graphics.sprite(Theme.icon("slot"), x, y, size, size, Theme.FAINT);
				return;
			}
			graphics.push();
			graphics.translate(x, y);
			graphics.scale(size / 16f, size / 16f);
			graphics.item(stack, 0, 0);
			graphics.pop();
		});
	}

	/** Draws it (the library calls this). */
	public void draw(OrbitGraphics graphics, int x, int y, int size, int color) {
		drawer.draw(graphics, x, y, size, color);
	}
}
