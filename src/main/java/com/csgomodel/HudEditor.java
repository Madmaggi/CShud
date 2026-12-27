package com.csgomodel;

import com.csgomodel.Lettering.Weight;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Moves, resizes, adds and takes away the parts of the display with the mouse. They are shown with made up numbers, so
 * that it works outside of a run too. Only changes how the display is drawn.
 */
final class HudEditor extends CsScreen {
	private static final int[] GRIDS = {10, 20, 40};
	/** How near something must be to stick to it, and how small a step the size makes then. */
	private static final float NEAR = 8F, SIZE_STEP = 0.05F;
	private static final int GUIDE = 0xFFFF5AC8;
	private static final int MOST_UNDO = 50;

	/** These stay the same until the game is closed. */
	private static boolean snap = true;
	private static int grid = 20;

	private @Nullable HudPart selected, held;
	/** Where the mouse has the part: from its corner, or which corner of it is pulled (0 to 3), else -1. */
	private float grabX, grabY;
	private int corner = -1;
	private float fixedX, fixedY;
	private String before = "";
	private final Deque<String> undo = new ArrayDeque<>();
	private boolean adding, movingBar;
	private float barX = Float.NaN, barY;
	private @Nullable Float guideX, guideY;
	private final long since = System.nanoTime();

	private final boolean back;

	/** @param back whether closing it goes to the settings, else to the game */
	HudEditor(boolean back) {
		super("CSHUD HUD Editor");
		this.back = back;
	}

	/** From the settings, where it goes back to. */
	static void open() {
		Minecraft.getInstance().gui.setScreen(new HudEditor(true));
	}

	static boolean isOpen() {
		return Minecraft.getInstance().gui.screen() instanceof HudEditor;
	}

	@Override
	public void onClose() {
		save();
		minecraft.gui.setScreen(back ? new SettingsScreen(false) : null);
	}

	@Override
	boolean isFront() {
		return !adding && held == null && !movingBar;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {}

	// ---- drawing

	@Override
	void drawAll(float passed) {
		float shown = out(since(since) / 0.3F);
		drag();
		graphics.fill(0, 0, screenWidth, screenHeight, faded(0x8C000000, shown));
		if (snap) grid(shown);
		HudPart over = held;
		if (over == null && isFront() && !isOverBar()) over = at(mouseX, mouseY);
		for (HudPart part : HudPart.values()) {
			if (!part.isShown()) continue;
			GameHud.sample(graphics, part, unit);
			if (part != selected) outline(part, part == over ? 0xFFFFFFFF : 0x60FFFFFF, part == over);
		}
		graphics.nextStratum();
		if (selected != null && selected.isShown()) {
			outline(selected, SELECTED_TEXT, true);
			handles(selected);
		}
		if (guideX != null) graphics.fill(Math.round(guideX), 0, Math.round(guideX) + 1, screenHeight, GUIDE);
		if (guideY != null) graphics.fill(0, Math.round(guideY), screenWidth, Math.round(guideY) + 1, GUIDE);
		bar(shown);
	}

	/** Lines from the middle of the screen outwards, so that the middle is on one. */
	private void grid(float shown) {
		float step = grid * unit;
		int fourth = 0;
		for (float at = 0F; at < Math.max(screenWidth, screenHeight) / 2F; at += step, fourth++) {
			int color = faded(fourth == 0 ? 0x5082D8FF : fourth % 4 == 0 ? 0x24FFFFFF : 0x10FFFFFF, shown);
			for (int side = fourth == 0 ? 1 : -1; side <= 1; side += 2) {
				int x = Math.round(screenWidth / 2F + side * at), y = Math.round(screenHeight / 2F + side * at);
				graphics.fill(x, 0, x + 1, screenHeight, color);
				if (y >= 0 && y < screenHeight) graphics.fill(0, y, screenWidth, y + 1, color);
			}
		}
	}

	private void outline(HudPart part, int color, boolean named) {
		int x = Math.round(part.left(screenWidth, unit)), y = Math.round(part.top(unit)), w = Math.round(part.wide(unit)), h = Math.round(part.tall(unit));
		frame(x, y, w, h, Math.max(1, px(part == selected ? 2F : 1F)), color);
		if (!named) return;
		String name = part.title.toUpperCase(Locale.ROOT) + "  " + Math.round(part.scale * 100F) + "%";
		int wide = width(name, 15F, Weight.BOLD) + px(12F), tall = px(22F), top = y - tall >= 0 ? y - tall : y + h, left = Math.clamp(x, 0, Math.max(0, screenWidth - wide));
		graphics.fill(left, top, left + wide, top + tall, 0xD0000000);
		text(name, left + px(6F), top + tall / 2, 15F, Weight.BOLD, color);
	}

	/** The corners to pull, and the cross to take it away. */
	private void handles(HudPart part) {
		float x = part.left(screenWidth, unit), y = part.top(unit), w = part.wide(unit), h = part.tall(unit);
		int size = px(12F), cross = px(24F);
		int crossX = Math.clamp(Math.round(x + w) + px(8F), 0, screenWidth - cross), crossY = Math.clamp(Math.round(y) - px(6F), 0, screenHeight - cross);
		boolean over = !isOverBar() && spot("remove", crossX, crossY, cross, cross, () -> remove(part));
		cross(crossX + cross / 2, crossY + cross / 2, over ? 0xFFFF5A4D : WHITE);
		for (int i = 0; i < 4; i++) {
			int cornerX = Math.round(i % 2 == 0 ? x : x + w), cornerY = Math.round(i < 2 ? y : y + h);
			boolean lit = corner == i || corner < 0 && isFront() && Math.abs(mouseX - cornerX) <= size && Math.abs(mouseY - cornerY) <= size;
			graphics.fill(cornerX - size / 2, cornerY - size / 2, cornerX + size / 2, cornerY + size / 2, 0xFF000000);
			graphics.fill(cornerX - size / 2 + 1, cornerY - size / 2 + 1, cornerX + size / 2 - 1, cornerY + size / 2 - 1, lit ? WHITE : SELECTED_TEXT);
		}
	}

	private int barWide, barTall;

	private boolean isOverBar() {
		return mouseX >= barX && mouseX < barX + barWide && mouseY >= barY && mouseY < barY + barTall;
	}

	private void bar(float shown) {
		String[] names = {"ELEMENTS", snap ? "SNAP: ON" : "SNAP: OFF", "GRID: " + grid, "UNDO", "RESET ALL", "DONE"};
		Runnable[] clicks = {() -> adding = !adding, () -> snap = !snap, HudEditor::nextGrid, this::undo, this::resetAll, this::onClose};
		int edge = px(12F), gap = px(8F), inside = px(16F), high = px(38F), wide = 2 * edge - gap;
		for (String name : names) wide += width(name, 18F, Weight.BOLD) + 2 * inside + gap;
		barWide = wide;
		barTall = 2 * edge + high + px(28F);
		if (Float.isNaN(barX)) {
			barX = (screenWidth - barWide) / 2F;
			barY = screenHeight * 0.56F;
		}
		barX = Math.clamp(barX, 0F, Math.max(0F, screenWidth - barWide));
		barY = Math.clamp(barY, 0F, Math.max(0F, screenHeight - barTall));
		int x = Math.round(barX), y = Math.round(barY);
		graphics.nextStratum();
		shade(x, y, barWide, barTall);
		panel(x, y, barWide, barTall, faded(0xF0262626, shown));
		graphics.fill(x, y, x + barWide, y + Math.max(1, px(2F)), faded(GOLD, shown));
		int at = x + edge, addX = at;
		for (int i = 0; i < names.length; i++) {
			int w = width(names[i], 18F, Weight.BOLD) + 2 * inside, index = i;
			boolean done = i == names.length - 1, over = spot("bar " + i, at, y + edge, w, high, () -> {
				Sounds.menu(Sounds.Cue.MENU_OPEN);
				clicks[index].run();
			});
			boolean on = i == 0 ? adding : i == 1 && snap;
			panel(at, y + edge, w, high, faded(on || done ? over ? 0x5082D7FF : 0x2882D7FF : over ? 0x28FFFFFF : 0x10FFFFFF, shown));
			text(names[i], at + inside, y + edge + high / 2, 18F, Weight.BOLD, faded(on || done ? SELECTED_TEXT : i == 3 && undo.isEmpty() ? OFF : WHITE, shown));
			at += w + gap;
		}
		HudPart part = selected;
		String line = part == null ? "Drag to move, pull a corner or scroll to resize, DEL to remove. Hold ALT to move freely."
				: part.title + "   X " + Math.round(part.left(screenWidth, unit) / unit) + "   Y " + Math.round(part.top(unit) / unit) + "   " + Math.round(part.scale * 100F) + "%";
		text(line, x + edge, y + edge + high + px(18F), 15F, Weight.NORMAL, faded(TEXT, shown));
		if (adding) adding(addX, y + edge + high + px(4F));
	}

	private static void nextGrid() {
		for (int i = 0; i < GRIDS.length; i++) {
			if (GRIDS[i] != grid) continue;
			grid = GRIDS[(i + 1) % GRIDS.length];
			break;
		}
		snap = true;
	}

	/** Every part with a switch, and the game's scoreboard, which is where the run timers are. */
	private void adding(int x, int y) {
		HudPart[] parts = HudPart.values();
		int line = px(34F), edge = px(8F), wide = px(400F), tall = 2 * edge + (parts.length + 1) * line;
		if (y + tall > screenHeight) y = Math.max(0, Math.round(barY) - tall >= 0 ? Math.round(barY) - tall : screenHeight - tall);
		x = Math.clamp(x, 0, Math.max(0, screenWidth - wide));
		graphics.nextStratum();
		shade(x, y, wide, tall);
		panel(x, y, wide, tall, MENU);
		y += edge;
		for (HudPart part : parts) {
			element("element " + part, part.title, part.isShown(), x, y, wide, line, () -> {
				remember();
				part.show(!part.isShown());
				selected = part.isShown() ? part : null;
			});
			y += line;
		}
		element("element SCOREBOARD", "Vanilla Scoreboard", ModConfig.scoreboard, x, y, wide, line, () -> ModConfig.scoreboard = !ModConfig.scoreboard);
	}

	private void element(String what, String title, boolean on, int x, int y, int wide, int tall, Runnable change) {
		int inside = px(14F), middle = y + tall / 2, w = px(40F), h = px(20F), left = x + wide - inside - w, rim = px(3F), knob = h - 2 * rim;
		boolean over = front(what, x, y, wide, tall, () -> {
			change.run();
			save();
			Sounds.menu(Sounds.Cue.MENU_PICK);
		});
		if (over) graphics.fill(x, y, x + wide, y + tall, 0x80000000);
		text(title.toUpperCase(Locale.ROOT), x + inside, middle, 17F, Weight.BOLD, on ? WHITE : 0xFF9A9A9A);
		panel(left, middle - h / 2, w, h, on ? SELECTED_TEXT : 0x30FFFFFF);
		panel(on ? left + w - rim - knob : left + rim, middle - h / 2 + rim, knob, knob, on ? MENU : TEXT);
	}

	// ---- changing

	/** For undoing what comes next. */
	private void remember() {
		remember(HudPart.write());
	}

	private void remember(String layout) {
		undo.addLast(layout);
		if (undo.size() > MOST_UNDO) undo.removeFirst();
	}

	private void undo() {
		if (undo.isEmpty()) return;
		HudPart.read(undo.removeLast());
		save();
	}

	private void resetAll() {
		remember();
		for (HudPart part : HudPart.values()) part.reset();
		ModConfig.scoreboard = false;
		selected = null;
		save();
	}

	private void remove(HudPart part) {
		remember();
		part.show(false);
		selected = null;
		save();
		Sounds.menu(Sounds.Cue.MENU_PICK);
	}

	/** Around its middle. */
	private void resize(HudPart part, float scale) {
		float middleX = part.left(screenWidth, unit) + part.wide(unit) / 2F, middleY = part.top(unit) + part.tall(unit) / 2F;
		part.scale = Math.clamp(scale, HudPart.LEAST, HudPart.MOST);
		place(part, middleX - part.wide(unit) / 2F, middleY - part.tall(unit) / 2F);
	}

	/** Not beyond the edges of the screen. */
	private void place(HudPart part, float left, float top) {
		part.moveTo(Math.clamp(left, 0F, Math.max(0F, screenWidth - part.wide(unit))), Math.clamp(top, 0F, Math.max(0F, screenHeight - part.tall(unit))), screenWidth, unit);
	}

	/** The smallest one there; the selected one first. */
	private @Nullable HudPart at(int x, int y) {
		if (selected != null && selected.isShown() && has(selected, x, y)) return selected;
		return java.util.Arrays.stream(HudPart.values()).filter(part -> part.isShown() && has(part, x, y)).min(Comparator.comparingDouble(part -> part.wide(unit) * part.tall(unit))).orElse(null);
	}

	private boolean has(HudPart part, int x, int y) {
		float left = part.left(screenWidth, unit), top = part.top(unit);
		return x >= left && x < left + part.wide(unit) && y >= top && y < top + part.tall(unit);
	}

	private void drag() {
		guideX = guideY = null;
		if (movingBar) {
			barX = mouseX - grabX;
			barY = mouseY - grabY;
		}
		HudPart part = held;
		if (part == null) return;
		boolean sticks = snap && !minecraft.hasAltDown();
		if (corner >= 0) {
			float usualWide = part.wide(unit) / part.scale, usualTall = part.tall(unit) / part.scale;
			float scale = Math.max(Math.abs(mouseX - fixedX) / usualWide, Math.abs(mouseY - fixedY) / usualTall) * (part.isFixed() ? 2F : 1F);
			if (sticks) scale = Math.round(scale / SIZE_STEP) * SIZE_STEP;
			part.scale = Math.clamp(scale, HudPart.LEAST, HudPart.MOST);
			place(part, corner % 2 == 0 ? fixedX - part.wide(unit) : fixedX, corner < 2 ? fixedY - part.tall(unit) : fixedY);
			return;
		}
		float left = mouseX - grabX, top = mouseY - grabY;
		if (sticks) {
			List<Float> across = new ArrayList<>(List.of(screenWidth / 2F)), down = new ArrayList<>(List.of(screenHeight / 2F));
			for (HudPart other : HudPart.values()) {
				if (other == part || !other.isShown()) continue;
				float x = other.left(screenWidth, unit), y = other.top(unit);
				across.addAll(List.of(x, x + other.wide(unit)));
				down.addAll(List.of(y, y + other.tall(unit)));
			}
			float[] x = stick(left, part.wide(unit), across, screenWidth / 2F), y = stick(top, part.tall(unit), down, screenHeight / 2F);
			left = x[0];
			top = y[0];
			if (!Float.isNaN(x[1])) guideX = x[1];
			if (!Float.isNaN(y[1])) guideY = y[1];
		}
		place(part, left, top);
	}

	/** The place near there where an edge or the middle is on one of the lines, and that line; else the edge is on the grid, and no line. */
	private float[] stick(float at, float size, List<Float> lines, float middle) {
		float best = NEAR * unit, to = Float.NaN, line = Float.NaN;
		for (float candidate : lines) {
			for (float part : candidate == middle ? new float[]{0F, 0.5F, 1F} : new float[]{0F, 1F}) {
				float away = Math.abs(at + part * size - candidate);
				if (away >= best) continue;
				best = away;
				to = candidate - part * size;
				line = candidate;
			}
		}
		if (!Float.isNaN(to)) return new float[]{to, line};
		float step = grid * unit;
		return new float[]{middle + Math.round((at - middle) / step) * step, Float.NaN};
	}

	// ---- the mouse and the keys

	/** Beside the buttons. */
	@Override
	void clickedBeside() {
		if (adding) {
			adding = false;
			return;
		}
		if (isOverBar()) {
			movingBar = true;
			grabX = mouseX - barX;
			grabY = mouseY - barY;
			return;
		}
		HudPart part = selected;
		if (part != null && part.isShown()) {
			float x = part.left(screenWidth, unit), y = part.top(unit), w = part.wide(unit), h = part.tall(unit);
			for (int i = 0; i < 4; i++) {
				if (Math.abs(mouseX - (i % 2 == 0 ? x : x + w)) > px(12F) || Math.abs(mouseY - (i < 2 ? y : y + h)) > px(12F)) continue;
				corner = i;
				fixedX = part.isFixed() ? x + w / 2F : i % 2 == 0 ? x + w : x;
				fixedY = part.isFixed() ? y + h / 2F : i < 2 ? y + h : y;
				held = part;
				before = HudPart.write();
				return;
			}
		}
		selected = part = at(mouseX, mouseY);
		if (part == null) return;
		held = part;
		before = HudPart.write();
		grabX = mouseX - part.left(screenWidth, unit);
		grabY = mouseY - part.top(unit);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		moveTo(event);
		if (held != null) {
			// a click alone does not make it stick to the grid
			drag();
			if (!before.equals(HudPart.write())) {
				remember(before);
				save();
			}
		}
		held = null;
		corner = -1;
		movingBar = false;
		guideX = guideY = null;
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		HudPart part = isFront() && !isOverBar() ? at(mouseX, mouseY) : null;
		if (part == null || scrollY == 0D) return true;
		selected = part;
		remember();
		resize(part, Math.round((part.scale + (float) Math.signum(scrollY) * SIZE_STEP) / SIZE_STEP) * SIZE_STEP);
		save();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		HudPart part = selected;
		if (event.isEscape() && adding) {
			adding = false;
			return true;
		}
		if (event.key() == InputConstants.KEY_Z && event.hasControlDown()) {
			undo();
			return true;
		}
		if (part != null && held == null) {
			if (event.key() == InputConstants.KEY_DELETE) {
				remove(part);
				return true;
			}
			int across = event.isLeft() ? -1 : event.isRight() ? 1 : 0, down = event.isUp() ? -1 : event.isDown() ? 1 : 0;
			if (across != 0 || down != 0) {
				remember();
				float step = event.hasShiftDown() ? 10F * unit : Math.max(1F, unit);
				place(part, part.left(screenWidth, unit) + across * step, part.top(unit) + down * step);
				save();
				return true;
			}
		}
		return super.keyPressed(event);
	}
}
