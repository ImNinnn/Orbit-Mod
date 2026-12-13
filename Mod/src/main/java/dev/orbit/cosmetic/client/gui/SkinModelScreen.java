package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.skin.SkinImport;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Asks, for each skin added from a file, whether it has classic (4 pixels wide) or slim (3 pixels wide) arms: the
 * picture alone can be wrong (a classic skin with a see-through edge looks slim). The arms the picture looks like are
 * the suggested answer. Skipping one leaves it out.
 */
public final class SkinModelScreen extends OrbitScreen {
	private static final int WIDTH = 280;
	private final List<SkinImport.Pending> skins;
	private int index;

	public SkinModelScreen(@Nullable Screen parent, List<SkinImport.Pending> skins) {
		super(Component.translatable("orbit_cosmetic.skins.model.title"), parent);
		this.skins = new ArrayList<>(skins);
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private int left() {
		return (width - WIDTH) / 2;
	}

	private int top() {
		return height / 2 - 50;
	}

	private SkinImport.Pending current() {
		return skins.get(index);
	}

	@Override
	protected void init() {
		int left = left();
		int y = top() + 56;
		int third = (WIDTH - 8) / 3;
		boolean slim = current().looksSlim();
		addRenderableWidget(new FlatButton(left, y, third, 18, Component.translatable("orbit_cosmetic.skins.model.classic"), null,
			slim ? FlatButton.Style.SECONDARY : FlatButton.Style.PRIMARY, b -> answer(false)));
		addRenderableWidget(new FlatButton(left + third + 4, y, third, 18, Component.translatable("orbit_cosmetic.skins.model.slim"), null,
			slim ? FlatButton.Style.PRIMARY : FlatButton.Style.SECONDARY, b -> answer(true)));
		addRenderableWidget(new FlatButton(left + 2 * (third + 4), y, third, 18, Component.translatable("orbit_cosmetic.skins.model.skip"), null, FlatButton.Style.SECONDARY,
			b -> next()));
	}

	private void answer(boolean slim) {
		SkinImport.save(current(), slim);
		next();
	}

	/** The next skin to ask about, or back where the files were added from. */
	private void next() {
		index++;
		if (index >= skins.size()) {
			onClose();
		} else {
			rebuildWidgets();
		}
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		int left = left();
		int top = top();
		Theme.panel(graphics, left - 10, top - 10, WIDTH + 20, 94, Theme.PANEL);
		Component heading = skins.size() > 1 ? title.copy().append(" (" + (index + 1) + "/" + skins.size() + ")") : title;
		graphics.text(font, heading, left, top, Theme.TEXT, false);
		int y = top + 16;
		Component question = Component.translatable("orbit_cosmetic.skins.model.question", Component.literal(current().name()).withStyle(net.minecraft.ChatFormatting.WHITE),
			Component.translatable(current().looksSlim() ? "orbit_cosmetic.skins.model.looks_slim" : "orbit_cosmetic.skins.model.looks_classic"));
		for (FormattedCharSequence line : font.split(question, WIDTH)) {
			graphics.text(font, line, left, y, Theme.MUTED, false);
			y += 10;
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
