package com.csgomodel;

import com.csgomodel.Lettering.Weight;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * A screen drawn like CS2's menus: lengths are CS2's pixels (for a screen 1080 high), drawn in those of the screen. What
 * can be clicked is noted while drawing. A screen that throws closes itself and does not come back.
 */
abstract class CsScreen extends Screen {
	static final int WARNING = 0xFFFFC83C;
	static final int TEXT = 0xFFCCCCCC, WHITE = 0xFFFFFFFF, LINE = 0x1AFFFFFF, MENU = 0xFF262626, OFF = 0xFF666666, SELECTED = 0x1A82D7FF, SELECTED_TEXT = 0xFF82D8FF, GOLD = 0xFFEABE54;

	/** The names of the two values of a switch. */
	static final List<String> OFF_ON = List.of("Off", "On");

	private record Spot(Object what, int x, int y, int w, int h, Runnable click) {
		boolean has(int atX, int atY) {
			return atX >= x && atX < x + w && atY >= y && atY < y + h;
		}
	}

	/** As last drawn; those of the front layer only. */
	private final List<Spot> spots = new ArrayList<>();
	GuiGraphicsExtractor graphics;
	int screenWidth, screenHeight, mouseX, mouseY;
	float unit = 1F;
	private int clips;
	/** A list that is open, in front of the rest. */
	private record Menu(Object what, int x, int y, int w, List<String> names, int selected, IntConsumer chosen) {}

	@Nullable Menu open;
	float scroll, scrollTo, scrollMost;
	boolean scrolling;
	private float grabbedAt;
	/** A number that is changed by dragging. @param set with each new value, done with the last one */
	private record Slide(Object what, int x, int wide, int least, int most, IntConsumer set, IntConsumer done) {}

	private @Nullable Slide sliding;
	private int slid;
	/** Something was changed by dragging, which is written when the mouse is let go. */
	private boolean unsaved;
	private @Nullable Object lit, litNow;
	private boolean failed;

	CsScreen(String title) {
		super(Component.literal(title));
	}

	/** In the pixels of the screen. @param passed seconds since the last time */
	abstract void drawAll(float passed);

	/** Whether nothing is in front of the usual things to click. */
	abstract boolean isFront();

	/** A click beside everything. */
	void clickedBeside() {
		open = null;
	}

	void save() {
		unsaved = false;
		ModConfig.save();
	}

	// ---- the game's side

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void tick() {
		if (failed) minecraft.gui.setScreen(null);
	}

	@Override
	public void resize(int width, int height) {
		Lettering.forget(); // other sizes from now on
		super.resize(width, height);
	}

	@Override
	public void removed() {
		if (unsaved) save();
		Lettering.forget();
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		scrolling = false;
		if (sliding != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			moveTo(event);
			drag();
			sliding.done.accept(slid);
			sliding = null;
		}
		if (unsaved) save();
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (isFront()) scrollTo = Math.clamp(scrollTo - (float) scrollY * px(98F), 0F, scrollMost);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape() && open != null) {
			open = null;
			return true;
		}
		return super.keyPressed(event);
	}

	private long lastFrame;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (failed) return;
		graphics.pose().pushMatrix();
		try {
			Window window = minecraft.getWindow();
			this.graphics = graphics;
			screenWidth = window.getWidth();
			screenHeight = window.getHeight();
			unit = screenHeight / 1080F;
			this.mouseX = (int) (minecraft.mouseHandler.getScaledXPos(window) * window.getGuiScale());
			this.mouseY = (int) (minecraft.mouseHandler.getScaledYPos(window) * window.getGuiScale());
			graphics.pose().scale(1F / window.getGuiScale());
			long now = System.nanoTime();
			float passed = lastFrame == 0L ? 0F : Math.min(0.1F, (now - lastFrame) / 1e9F);
			lastFrame = now;
			spots.clear();
			litNow = null;
			drag();
			drawAll(passed);
			if (litNow != null && !litNow.equals(lit)) Sounds.menu(Sounds.Cue.MENU_HOVER);
			lit = litNow;
		} catch (Exception e) {
			failed = true;
			Safety.fail(Safety.Feature.SETTINGS, e);
		} finally {
			while (clips > 0) unclip();
			graphics.pose().popMatrix();
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		moveTo(event);
		for (Spot spot : List.copyOf(spots)) {
			if (!spot.has(mouseX, mouseY)) continue;
			spot.click.run();
			return true;
		}
		clickedBeside();
		return true;
	}

	void moveTo(MouseButtonEvent event) {
		int scale = minecraft.getWindow().getGuiScale();
		mouseX = (int) (event.x() * scale);
		mouseY = (int) (event.y() * scale);
	}

	// ---- places to click

	/** Unless something is in front. Whether the mouse is over it. */
	boolean spot(Object what, int x, int y, int w, int h, Runnable click) {
		return isFront() && front(what, x, y, w, h, click);
	}

	boolean front(Object what, int x, int y, int w, int h, Runnable click) {
		if (h <= 0) return false;
		Spot spot = new Spot(what, x, y, w, h, click);
		boolean over = litNow == null && spot.has(mouseX, mouseY); // the first one gets the click
		spots.add(spot);
		if (over) litNow = what;
		return over;
	}

	/** With a light behind it when the mouse is there. */
	boolean button(Object what, int x, int y, int w, int h, Runnable click) {
		boolean over = spot(what, x, y, w, h, click);
		if (over) panel(x, y, w, h, 0x18FFFFFF);
		return over;
	}

	// ---- lists

	/** The list moves smoothly to where it should be. @param most how far it goes, settled whether that is so for good */
	void scroll(float passed, int most, boolean settled) {
		scrollMost = Math.max(0, most);
		scrollTo = Math.clamp(scrollTo, 0F, settled ? scrollMost : Float.MAX_VALUE);
		scroll = scrolling || Math.abs(scrollTo - scroll) < 0.5F ? Math.min(scrollTo, scrollMost) : Math.min(scroll + (scrollTo - scroll) * (1F - (float) Math.exp(-18F * passed)), scrollMost);
	}

	void scrollBar(int x, int top, int bottom, float shown) {
		int tall = bottom - top, thumb = Math.max(px(32F), Math.round(tall * tall / (tall + scrollMost))), way = tall - thumb, wide = px(8F);
		int at = top + Math.round(way * scroll / scrollMost);
		boolean over = spot("scroll", x - wide / 2, at, 2 * wide, thumb, () -> {
			scrolling = true;
			grabbedAt = mouseY - at;
		});
		if (scrolling) {
			scrollTo = Math.clamp((mouseY - grabbedAt - top) / way, 0F, 1F) * scrollMost;
		}
		panel(x, top + Math.round(way * (scrolling ? scrollTo : scroll) / scrollMost), wide, thumb, faded(over || scrolling ? 0x99FFFFFF : 0x40FFFFFF, shown));
	}

	/** What is chosen, and its list with a click; one between off and on just changes with a click. @param top, bottom what can be seen of it */
	void field(Object what, String shownText, List<String> names, int selected, int right, int middle, int w, int top, int bottom, float shown, IntConsumer chosen) {
		if (names.equals(OFF_ON)) {
			toggle(what, selected, right, middle, top, bottom, shown, chosen);
			return;
		}
		int inside = px(12F), mark = px(14F), h = px(40F), x = right - w, at = middle - h / 2, from = Math.max(at, top);
		boolean over = spot(what, x, from, w, Math.min(at + h, bottom) - from, () -> {
			open = new Menu(what, x, at, w, names, selected, chosen);
			Sounds.menu(Sounds.Cue.MENU_OPEN);
		}), is = open != null && open.what.equals(what);
		if (over || is) panel(x, at, w, h, faded(is ? 0x50000000 : 0x18FFFFFF, shown));
		text(shownText.toUpperCase(Locale.ROOT), x + inside, middle, 18F, Weight.BOLD, faded(WHITE, shown));
		arrow(right - inside - mark / 2, middle, 14F, 0F, faded(WHITE, shown));
	}

	/** A switch, with its state beside it. @param is 0 off, 1 on, less: some of several, which a click turns on */
	private void toggle(Object what, int is, int right, int middle, int top, int bottom, float shown, IntConsumer chosen) {
		int w = px(44F), h = px(22F), x = right - w, edge = px(3F), knob = h - 2 * edge, all = px(120F), high = px(40F), from = Math.max(middle - high / 2, top);
		boolean over = spot(what, right - all, from, all, Math.min(middle + high / 2, bottom) - from, () -> {
			chosen.accept(is == 1 ? 0 : 1);
			save();
			Sounds.menu(Sounds.Cue.MENU_PICK);
		});
		panel(x, middle - h / 2, w, h, faded(is == 1 ? over ? 0xFF9BE0FF : SELECTED_TEXT : over ? 0x50FFFFFF : 0x30FFFFFF, shown));
		int at = is == 1 ? x + w - edge - knob : is == 0 ? x + edge : x + (w - knob) / 2;
		panel(at, middle - h / 2 + edge, knob, knob, faded(is == 1 ? MENU : TEXT, shown));
		String name = is == 1 ? "ON" : is == 0 ? "OFF" : "CUSTOM";
		text(name, x - px(12F) - width(name, 18F, Weight.BOLD), middle, 18F, Weight.BOLD, faded(is == 0 ? 0xFF9A9A9A : WHITE, shown));
	}

	boolean isSliding() {
		return sliding != null;
	}

	private void drag() {
		if (sliding == null) return;
		int value = Math.round(sliding.least + Math.clamp((mouseX - sliding.x) / (float) sliding.wide, 0F, 1F) * (sliding.most - sliding.least));
		if (value == slid) return;
		slid = value;
		unsaved = true;
		sliding.set.accept(value);
	}

	/** A bar with its number to the right of it. @param wide of the bar, in pixels of the screen; set with each new value, done when the mouse is let go */
	void slider(Object what, int value, int least, int most, int right, int wide, int middle, int top, int bottom, float shown, IntConsumer set, IntConsumer done) {
		int box = px(80F), high = px(34F), x = right - box - px(20F) - wide, track = px(8F), thumb = px(16F), tall = px(14F);
		int from = Math.max(middle - high / 2, top), to = Math.min(middle + high / 2, bottom);
		boolean over = spot(what, x - thumb / 2, from, wide + thumb, to - from, () -> {
			sliding = new Slide(what, x, wide, least, most, set, done);
			slid = value;
			drag();
		}), is = sliding != null && sliding.what.equals(what);
		int at = x + Math.round(wide * (value - least) / (float) (most - least));
		graphics.fill(x, middle - track / 2, x + wide, middle - track / 2 + track, faded(0x20CCCCCC, shown));
		graphics.fill(x, middle - track / 2, at, middle - track / 2 + track, faded(0x80CCCCCC, shown));
		panel(at - thumb / 2, middle - tall / 2, thumb, tall, faded(over || is ? WHITE : TEXT, shown));
		frame(right - box, middle - high / 2, box, high, Math.max(1, px(2F)), faded(0x25CCCCCC, shown));
		String number = Integer.toString(value);
		text(number, right - box + (box - width(number, 20F, Weight.BOLD)) / 2, middle, 20F, Weight.BOLD, faded(TEXT, shown));
	}

	/** The values that can be chosen. */
	void menu(int limit) {
		Menu menu = open;
		if (menu == null) return;
		int edge = px(8F), line = px(38F), tall = 2 * edge + menu.names.size() * line;
		int y = menu.y + px(42F) + tall > limit ? Math.max(px(8F), menu.y - tall - px(2F)) : menu.y + px(42F);
		graphics.nextStratum();
		shade(menu.x, y, menu.w, tall);
		panel(menu.x, y, menu.w, tall, MENU);
		for (int i = 0; i < menu.names.size(); i++) {
			int at = y + edge + i * line, index = i;
			boolean over = front("menu" + i, menu.x, at, menu.w, line, () -> {
				open = null;
				if (index == menu.selected) return;
				menu.chosen.accept(index);
				save();
				Sounds.menu(Sounds.Cue.MENU_PICK);
			});
			if (over) graphics.fill(menu.x, at, menu.x + menu.w, at + line, 0x80000000);
			text(menu.names.get(i).toUpperCase(Locale.ROOT), menu.x + px(12F), at + line / 2, 18F, Weight.BOLD, menu.selected == i ? SELECTED_TEXT : WHITE);
		}
	}

	// ---- drawing

	int px(float length) {
		return Math.round(length * unit);
	}

	void clip(int left, int top, int right, int bottom) {
		graphics.enableScissor(left, top, right, Math.max(top, bottom));
		clips++;
	}

	void unclip() {
		graphics.disableScissor();
		clips--;
	}

	static int faded(int color, float shown) {
		return ARGB.color(Math.round((color >>> 24) * Math.clamp(shown, 0F, 1F)), color);
	}

	/** Fast at first. */
	static float out(float time) {
		float left = 1F - Math.clamp(time, 0F, 1F);
		return 1F - left * left * left;
	}

	static float since(long time) {
		return (System.nanoTime() - time) / 1e9F;
	}

	int width(String text, float size, Weight weight) {
		return Lettering.width(text, size * unit, weight);
	}

	void text(String text, int x, int middle, float size, Weight weight, int color) {
		Lettering.draw(graphics, text, x, middle, size * unit, weight, color);
	}

	/** With a sign on both sides. */
	void warning(String text, int x, int middle, float shown) {
		int sign = px(20F), gap = px(8F), color = faded(WARNING, shown);
		picture("warning", x + sign / 2, middle, 20F, color);
		text(text, x + sign + gap, middle, 16F, Weight.BOLD, color);
		picture("warning", x + sign + 2 * gap + width(text, 16F, Weight.BOLD) + sign / 2, middle, 20F, color);
	}

	void picture(String name, int middleX, int middleY, float size, int color) {
		GameHud.at(graphics, unit, () -> GameHud.picture(name, middleX + px(size) / 2, middleY, size, color, false)); // these are square
	}

	/** To close it; drawn here, for CS2's picture may be missing. */
	void cross(int middleX, int middleY, int color) {
		for (int turn = -1; turn <= 1; turn += 2) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(middleX, middleY);
			graphics.pose().rotate((float) Math.PI / 4F * turn);
			graphics.fill(-px(10F), -Math.max(1, px(1.5F)), px(10F), Math.max(1, px(1.5F)), color);
			graphics.pose().popMatrix();
		}
	}

	/** The arrow of a list or of what folds. @param turned 0: down, 1: to the right */
	void arrow(int middleX, int middleY, float size, float turned, int color) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(middleX, middleY);
		graphics.pose().rotate((float) Math.toRadians(-90F * turned));
		picture("expand", 0, 0, size, color);
		graphics.pose().popMatrix();
	}

	/** With corners a little round. */
	void panel(int x, int y, int w, int h, int color) {
		int round = Math.min(px(3F), Math.min(w, h) / 2);
		for (int i = 0; i < round; i++) {
			double up = round - i - 0.5D;
			int in = (int) Math.round(round - Math.sqrt(round * round - up * up));
			graphics.fill(x + in, y + i, x + w - in, y + i + 1, color);
			graphics.fill(x + in, y + h - i - 1, x + w - in, y + h - i, color);
		}
		graphics.fill(x, y + round, x + w, y + h - round, color);
	}

	void frame(int x, int y, int w, int h, int thick, int color) {
		graphics.fill(x, y, x + w, y + thick, color);
		graphics.fill(x, y + h - thick, x + w, y + h, color);
		graphics.fill(x, y + thick, x + thick, y + h - thick, color);
		graphics.fill(x + w - thick, y + thick, x + w, y + h - thick, color);
	}

	void shade(int x, int y, int w, int h) {
		for (int i = px(6F); i > 0; i--) graphics.fill(x - i, y - i + 1, x + w + i, y + h + i + 1, 0x0A000000);
	}

	/** What something does, by the mouse. */
	void hint(String help) {
		float size = 16F;
		int edge = px(14F), line = px(25F), wide = 0;
		List<String> lines = Lettering.lines(help, size * unit, px(480F));
		for (String text : lines) wide = Math.max(wide, width(text, size, Weight.NORMAL));
		int w = wide + 2 * edge, h = lines.size() * line + 2 * edge - px(4F);
		int x = Math.min(mouseX + px(16F), screenWidth - w - px(8F)), y = mouseY + px(28F);
		if (y + h > screenHeight - px(8F)) y = mouseY - h - px(12F);
		graphics.nextStratum();
		shade(x, y, w, h);
		panel(x, y, w, h, MENU);
		for (int i = 0; i < lines.size(); i++) text(lines.get(i), x + edge, y + edge + i * line + line / 2 - px(2F), size, Weight.NORMAL, WHITE);
	}
}
