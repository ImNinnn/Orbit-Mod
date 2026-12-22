package dev.orbit.settings.ui;

import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitChar;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//? if >=1.21.9 {
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//?}
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import dev.orbit.settings.impl.UiCompat;
import dev.orbit.settings.impl.UiPreferences;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * Every screen of Orbit's: it draws with {@link OrbitGraphics} in {@link #draw} and {@link #drawBackground}, and
 * hears keys, characters and clicks as {@link OrbitKey}, {@link OrbitChar} and {@link OrbitClick} (in methods named
 * like Minecraft's: {@code keyPressed(OrbitKey)}...; calling {@code super} lets Minecraft handle them). This class is
 * the one place that knows how each Minecraft version hands a screen its drawing and input. {@link OrbitScreen}
 * adds Orbit's look (the grid, going back to the screen it was opened from); overlays like the emote wheel extend
 * this one directly.
 */
public abstract class OrbitBaseScreen extends Screen {
	protected OrbitBaseScreen(Component title) {
		super(title);
	}

	/** Shows friends' messages, codes or keys: left out of recordings (the world behind it is recorded). */
	public boolean isPrivate() {
		return false;
	}

	//? if <1.21.6 {
	/*/^* While Minecraft draws the widgets: its drawing would put the background (and its blur) over the screen. ^/
	private boolean drawingWidgets;
	*///?}

	@Override
	//? if >=26.4 {
	/*public final void extractRenderState(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();
		float partialTick = graphics.partialTicks();
	*///?} else {
	public final void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
	//?}
		// The widgets and Theme draw in this screen's style (another mod's accent and background).
		dev.orbit.settings.api.Style was = Theme.use(style());
		try {
			drawScreen(graphics, mouseX, mouseY, partialTick);
		} finally {
			Theme.use(was);
		}
	}

	/** The look this screen is drawn in: Orbit's, unless a mod's screen says otherwise. */
	protected dev.orbit.settings.api.Style style() {
		return dev.orbit.settings.api.Style.ORBIT;
	}

	private void drawScreen(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		stepScrolls();
		OrbitGraphics.forgetClips();
		//? if <1.21.6 {
		/*// Before 1.21.6 the game asks a screen for its background from within its own drawing, before the widgets (and
		// before 1.20.2 not at all): it is drawn first here instead, as later versions do.
		background(OrbitGraphics.of(graphics), mouseX, mouseY, partialTick);
		*///?}
		OrbitGraphics orbit = OrbitGraphics.of(graphics);
		float moved = beginMoving(orbit);
		// (Nothing under an open list lights up.)
		int seenX = dropdown != null ? -1 : mouseX;
		int seenY = dropdown != null ? -1 : mouseY;
		try {
			draw(orbit, seenX, seenY, partialTick);
		} finally {
			endMoving(orbit, moved);
		}
		if (dropdown != null) {
			dropdown.draw(orbit, width, height, mouseX, mouseY);
		}
		lastDrawn = getClass();
		lastAnimated = animatesOpening();
		lastDrawnAt = System.nanoTime();
		if (opening == Opening.OPEN && progress() < 1) {
			drawOpeningLine(orbit);
		}
	}

	// ---------------------------------------------------------------- opening, switching, smooth lists

	/** How a screen came: opened over the game or a menu, from another of Orbit's screens, back from one; or still. */
	private enum Opening {
		NONE, OPEN, FORWARD, BACK
	}

	/** How long the buttons' wave lasts, from the first to the last one's start (each then comes as Motion says). */
	private static final float WAVE_SECONDS = 0.18f;

	/** The kind of Orbit screen drawn last, whether it moved as it opened, and when: what a new screen came from. */
	private static @Nullable Class<?> lastDrawn;
	private static boolean lastAnimated;
	private static long lastDrawnAt;
	/** The next screen is the one this one went back to. */
	private static boolean goingBack;

	/** The next screen takes this one's place without sliding in. */
	private static boolean inPlace;

	private Opening opening = Opening.NONE;
	private long openedAt;
	private final List<SmoothScroll> scrolls = new ArrayList<>();
	/** The background began moving with the content (see {@link #contentBegins}): the fade it found, NaN for not. */
	private float backgroundMoved = Float.NaN;

	/** Whether the screen opens and switches with movement (Orbit's full screens; not overlays like the emote wheel). */
	protected boolean animatesOpening() {
		return false;
	}

	/** Where the screen's content begins: the line the opening screen unfolds down from. */
	protected int contentTop() {
		return 0;
	}

	/** The width of the line the opening screen unfolds from, as x and width. */
	protected int[] contentSpan() {
		return new int[] {0, width};
	}

	@Override
	public void added() {
		super.added();
		long now = System.nanoTime();
		Class<?> before = now - lastDrawnAt < 250_000_000L ? lastDrawn : null;
		boolean back = goingBack;
		goingBack = false;
		boolean replaces = inPlace && before != null;
		inPlace = false;
		if (replaces || !animatesOpening() || !UiPreferences.get().menuAnimations() || before == getClass()) {
			// (The same screen made again, to show a change: nothing moves.)
			opening = Opening.NONE;
			return;
		}
		opening = before == null || !lastAnimated ? Opening.OPEN : back ? Opening.BACK : Opening.FORWARD;
		openedAt = now;
	}

	/** The next screen shown is the one this goes back to (it comes in from the other side). */
	protected static void goingBack() {
		goingBack = true;
	}

	/** The next screen shown takes this one's place where it is, as if it were the same one (it moves its parts itself). */
	protected static void nextInPlace() {
		inPlace = true;
	}

	private float seconds() {
		return (System.nanoTime() - openedAt) / 1e9f;
	}

	/** How far the opening or switch has come: 0 to 1, eased. */
	private float progress() {
		if (opening == Opening.NONE) {
			return 1;
		}
		return Motion.at(seconds());
	}

	/** How far the background has faded in (from the game or menu behind): 1 unless the screen is opening. */
	protected final float backgroundShown() {
		if (opening != Opening.OPEN) {
			return 1;
		}
		float t = Math.min(1, seconds() / 0.22f);
		return t * (2 - t);
	}

	/** The bottom of what has unfolded so far, while the screen opens. */
	private int unfolded() {
		int top = contentTop();
		return top + Math.round(progress() * (height - top));
	}

	/**
	 * Starts moving what the screen draws, fading it in: unfolding down from its top line as it opens, sliding in
	 * from the side as it switches. The fade it found (to end in {@link #endMoving}), NaN when nothing moves.
	 */
	private float beginMoving(OrbitGraphics graphics) {
		if (opening == Opening.NONE || progress() >= 1) {
			return Float.NaN;
		}
		if (opening == Opening.OPEN) {
			graphics.enableScissor(0, 0, width, unfolded());
		} else {
			graphics.push();
			graphics.translate((opening == Opening.BACK ? -1 : 1) * 20 * (1 - progress()), 0);
		}
		return OrbitGraphics.fade(0.25f + 0.75f * progress());
	}

	private void endMoving(OrbitGraphics graphics, float moved) {
		if (Float.isNaN(moved)) {
			return;
		}
		OrbitGraphics.endFade(moved);
		if (opening == Opening.OPEN) {
			graphics.disableScissor();
		} else {
			graphics.pop();
		}
	}

	/**
	 * Called by a background once its backdrop (the grid) is drawn: what it draws next (its panels) moves with the
	 * content as the screen opens or switches.
	 */
	protected final void contentBegins(OrbitGraphics graphics) {
		if (Float.isNaN(backgroundMoved)) {
			backgroundMoved = beginMoving(graphics);
		}
	}

	/** The bright line at the bottom of what has unfolded. */
	private void drawOpeningLine(OrbitGraphics graphics) {
		int[] span = contentSpan();
		int y = unfolded();
		float fade = 1 - progress();
		graphics.layer();
		graphics.fill(span[0], y - 1, span[0] + span[1], y, Theme.faded(Theme.accent(), Math.min(1, fade * 2.5f)));
	}

	/**
	 * How far a widget at this place has faded in (0 to 1; 1 once done): the buttons come in a wave from the top as
	 * the screen opens or switches.
	 */
	static float waveAt(int x, int y) {
		if (!(UiCompat.screen() instanceof OrbitBaseScreen screen) || screen.opening == Opening.NONE) {
			return 1;
		}
		float elapsed = screen.seconds();
		if (elapsed > WAVE_SECONDS + Motion.SECONDS + 0.1f) {
			return 1;
		}
		int top = screen.contentTop();
		float down = Math.max(0, Math.min(1, (y - top) / (float) Math.max(1, screen.height - top)));
		float across = Math.max(0, Math.min(1, x / (float) Math.max(1, screen.width)));
		float start = (screen.opening == Opening.OPEN ? 0.06f : 0) + WAVE_SECONDS * (0.8f * down + 0.2f * across);
		return Motion.at(elapsed - start);
	}

	/**
	 * A list's scroll that glides (see {@link SmoothScroll}): made once per screen, with the field it moves, and
	 * stepped before every frame. What to do each time it moves, or null.
	 */
	protected final SmoothScroll smoothScroll(DoubleSupplier get, DoubleConsumer set, @Nullable Runnable moved) {
		SmoothScroll scroll = new SmoothScroll(get, set, moved);
		scrolls.add(scroll);
		return scroll;
	}

	protected final SmoothScroll smoothScroll(DoubleSupplier get, DoubleConsumer set) {
		return smoothScroll(get, set, null);
	}

	private void stepScrolls() {
		for (SmoothScroll scroll : scrolls) {
			scroll.step();
		}
	}

	/** The background, then the end of what its panels started moving. */
	private void background(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		backgroundMoved = Float.NaN;
		try {
			drawBackground(graphics, mouseX, mouseY, partialTick);
		} finally {
			endMoving(graphics, backgroundMoved);
			backgroundMoved = Float.NaN;
		}
	}

	/** Draws the screen over its background: by default only its widgets (see {@link #drawWidgets}). */
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}

	/** Draws the screen's widgets (buttons, text boxes...), as Minecraft does. */
	protected final void drawWidgets(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		//? if >=26.4 {
		/*super.extractRenderState(graphics.raw());
		*///?} else if >=1.21.6 {
		super.extractRenderState(graphics.raw(), mouseX, mouseY, partialTick);
		//?} else {
		/*drawingWidgets = true;
		try {
			super.extractRenderState(graphics.raw(), mouseX, mouseY, partialTick);
		} finally {
			drawingWidgets = false;
		}
		*///?}
	}

	//? if >=1.20.2 {
	@Override
	//? if >=26.4 {
	/*public final void extractBackground(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();
		float partialTick = graphics.partialTicks();
	*///?} else {
	public final void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
	//?}
		//? if <1.21.6 {
		/*if (drawingWidgets) {
			return;
		}
		*///?}
		stepScrolls();
		dev.orbit.settings.api.Style was = Theme.use(style());
		try {
			background(OrbitGraphics.of(graphics), mouseX, mouseY, partialTick);
		} finally {
			Theme.use(was);
		}
	}
	//?}
	// (Before 1.20.2 a screen draws its background itself, as this one does in extractRenderState.)

	/** The screen's background: by default Minecraft's own (see {@link #drawMinecraftBackground}). */
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawMinecraftBackground(graphics, mouseX, mouseY, partialTick);
	}

	/** Minecraft's own menu background (the blurred world, or the panorama). */
	protected final void drawMinecraftBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		//? if >=26.4 {
		/*super.extractBackground(graphics.raw());
		*///?} else if >=1.20.2 {
		super.extractBackground(graphics.raw(), mouseX, mouseY, partialTick);
		//?} else {
		/*super.extractBackground(graphics.raw());
		*///?}
	}

	//? if <1.20.2 {
	/*/^*
	 * Before 1.20.2 the mouse wheel only scrolls up and down: Orbit's screens take it as the later two amounts
	 * (sideways, then up and down), and their {@code super} calls come back to Minecraft here.
	 ^/
	@Override
	public final boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		if (dropdown != null) {
			dropdown.scroll(this, amount);
			return true;
		}
		if (wheelAdjusts(mouseX, mouseY, amount)) {
			return true;
		}
		return wheelScrolled(mouseX, mouseY, 0, amount);
	}

	/^* The mouse wheel, sideways and up and down. ^/
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		return super.mouseScrolled(mouseX, mouseY, scrollY);
	}
	*///?} else {
	@Override
	public final boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (dropdown != null) {
			dropdown.scroll(this, scrollY);
			return true;
		}
		if (scrollY != 0 && wheelAdjusts(mouseX, mouseY, scrollY)) {
			return true;
		}
		return wheelScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	/** The mouse wheel, sideways and up and down. */
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}
	//?}

	/** When the wheel last scrolled a list: for a moment after, passing over a slider does not change it. */
	private static long listWheeledAt;

	/** The wheel changes what is under the pointer (a slider), unless a list was scrolled a moment ago. */
	private boolean wheelAdjusts(double mouseX, double mouseY, double amount) {
		long now = System.nanoTime();
		if (now - listWheeledAt > 400_000_000L && adjustByWheel(mouseX, mouseY, amount)) {
			return true;
		}
		listWheeledAt = now;
		return false;
	}

	/**
	 * Changes what is under the pointer by one wheel movement, before the screen's lists scroll: by default a
	 * {@link WheelAdjustable} widget. False when nothing there takes the wheel.
	 */
	protected boolean adjustByWheel(double mouseX, double mouseY, double amount) {
		for (var child : children()) {
			if (child instanceof WheelAdjustable adjustable && child.isMouseOver(mouseX, mouseY)) {
				return adjustable.wheel(amount);
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- a choice's open list

	private @Nullable Dropdown dropdown;

	/**
	 * Opens the list of a choice's values under its box, over everything else on the screen.
	 *
	 * @param current the value it has now (index)
	 * @param tooltip what a value does, by index, or null
	 * @param picked told when another value is picked
	 */
	public final void openDropdown(int x, int y, int boxWidth, int boxHeight, List<Component> values, int current,
		java.util.function.@Nullable IntFunction<@Nullable Component> tooltip, java.util.function.IntConsumer picked) {
		dropdown = new Dropdown(x, y, boxWidth, boxHeight, values, current, tooltip, picked);
	}

	public final boolean isDropdownOpen() {
		return dropdown != null;
	}

	final void closeDropdown() {
		dropdown = null;
	}

	// ---------------------------------------------------------------- input

	//? if >=1.21.9 {
	@Override
	public final boolean keyPressed(KeyEvent event) {
		if (dropdown != null) {
			dropdown.key(this, new OrbitKey(event));
			return true;
		}
		return keyPressed(new OrbitKey(event));
	}

	public boolean keyPressed(OrbitKey key) {
		return super.keyPressed(key.raw());
	}

	@Override
	public final boolean keyReleased(KeyEvent event) {
		return keyReleased(new OrbitKey(event));
	}

	public boolean keyReleased(OrbitKey key) {
		return super.keyReleased(key.raw());
	}

	@Override
	public final boolean charTyped(CharacterEvent event) {
		return charTyped(new OrbitChar(event));
	}

	public boolean charTyped(OrbitChar character) {
		return super.charTyped(character.raw());
	}

	@Override
	public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (dropdown != null) {
			dropdown.click(this, new OrbitClick(event));
			return true;
		}
		return mouseClicked(new OrbitClick(event), doubleClick);
	}

	public boolean mouseClicked(OrbitClick click, boolean doubleClick) {
		return super.mouseClicked(click.raw(), doubleClick);
	}

	@Override
	public final boolean mouseReleased(MouseButtonEvent event) {
		if (dropdown != null) {
			dropdown.release();
		}
		return mouseReleased(new OrbitClick(event));
	}

	public boolean mouseReleased(OrbitClick click) {
		return super.mouseReleased(click.raw());
	}

	@Override
	public final boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (dropdown != null && dropdown.drag(event.y())) {
			return true;
		}
		return mouseDragged(new OrbitClick(event), dragX, dragY);
	}

	public boolean mouseDragged(OrbitClick click, double dragX, double dragY) {
		return super.mouseDragged(click.raw(), dragX, dragY);
	}
	//?} else {
	/*@Override
	public final boolean keyPressed(int key, int scanCode, int modifiers) {
		if (dropdown != null) {
			dropdown.key(this, new OrbitKey(key, scanCode, modifiers));
			return true;
		}
		return keyPressed(new OrbitKey(key, scanCode, modifiers));
	}

	public boolean keyPressed(OrbitKey key) {
		return super.keyPressed(key.key(), key.scanCode(), key.modifiers());
	}

	@Override
	public final boolean keyReleased(int key, int scanCode, int modifiers) {
		return keyReleased(new OrbitKey(key, scanCode, modifiers));
	}

	public boolean keyReleased(OrbitKey key) {
		return super.keyReleased(key.key(), key.scanCode(), key.modifiers());
	}

	@Override
	public final boolean charTyped(char character, int modifiers) {
		return charTyped(new OrbitChar(character, modifiers));
	}

	public boolean charTyped(OrbitChar character) {
		return super.charTyped(character.character(), character.modifiers());
	}

	@Override
	public final boolean mouseClicked(double x, double y, int button) {
		if (dropdown != null) {
			dropdown.click(this, new OrbitClick(x, y, button));
			return true;
		}
		return mouseClicked(new OrbitClick(x, y, button), OrbitClick.isDoubleClick());
	}

	public boolean mouseClicked(OrbitClick click, boolean doubleClick) {
		return super.mouseClicked(click.x(), click.y(), click.button());
	}

	@Override
	public final boolean mouseReleased(double x, double y, int button) {
		if (dropdown != null) {
			dropdown.release();
		}
		return mouseReleased(new OrbitClick(x, y, button));
	}

	public boolean mouseReleased(OrbitClick click) {
		return super.mouseReleased(click.x(), click.y(), click.button());
	}

	@Override
	public final boolean mouseDragged(double x, double y, int button, double dragX, double dragY) {
		if (dropdown != null && dropdown.drag(y)) {
			return true;
		}
		return mouseDragged(new OrbitClick(x, y, button), dragX, dragY);
	}

	public boolean mouseDragged(OrbitClick click, double dragX, double dragY) {
		return super.mouseDragged(click.x(), click.y(), click.button(), dragX, dragY);
	}
	*///?}
}
