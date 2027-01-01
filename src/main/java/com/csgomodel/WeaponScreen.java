package com.csgomodel;

import com.csgomodel.Lettering.Weight;
import com.csgomodel.Loadout.Choice;
import com.csgomodel.Loadout.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.IntConsumer;

/**
 * The list of items that are seen as another weapon, by class ({@link Loadout}): one is added by picking a class, an item
 * and a weapon, and unfolds to say which clicks are shown. Only reads the inventory, and changes nothing but what is drawn
 * and heard for the own player.
 */
final class WeaponScreen extends CsScreen {
	static final String NAME = "CS Items";
	private static final int TOP = 64, ABOUT = 44, ADD = 104 + ABOUT + 56 + 60 * 2, FOOT = 96, COLUMN = 1060, INSET = 64, ROW = 64, LINE_ROW = 52, HOTBAR = 9;
	private static final int PANEL_WIDE = 1260, PANEL_TALL = 900, EDGE = 40, PICK = 46, CELL = 62, FIRST = 158;
	private static final float COMING = 0.3F, NEXT = 0.03F, UNFOLDING = 0.2F;

	private record Entry(Role role, String item) {}

	private final long since = System.nanoTime();
	private @Nullable Entry unfolded, seek;
	private long unfoldedSince;
	/** What is held now, by its id. */
	private final Map<String, ItemStack> held = new HashMap<>();

	/** The panel for a new one is open, with what is picked so far. */
	private boolean adding;
	private long addingSince;
	private Role newRole = Role.ANY;
	private int newSlot;
	private @Nullable ItemStack newStack;
	private int newWeapon;

	private final boolean back;

	/** @param back whether closing it goes to the settings, else to the game */
	WeaponScreen(boolean back) {
		super("CSHUD " + NAME);
		this.back = back;
	}

	/** From the settings, where it goes back to. */
	static void open() {
		Minecraft.getInstance().gui.setScreen(new WeaponScreen(true));
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(back ? new SettingsScreen(false) : null);
	}

	@Override
	boolean isFront() {
		return open == null && !isSliding() && !scrolling && !adding;
	}

	@Override
	void clickedBeside() {
		super.clickedBeside();
		int w = px(PANEL_WIDE), h = px(PANEL_TALL);
		if (Math.abs(mouseX - screenWidth / 2) > w / 2 || Math.abs(mouseY - screenHeight / 2) > h / 2) adding = false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape() && adding) {
			adding = false;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		extractBlurredBackground(graphics);
	}

	@Override
	void drawAll(float passed) {
		held.clear();
		for (ItemStack stack : inventory()) {
			if (stack.isEmpty()) continue;
			held.putIfAbsent(Loadout.id(stack), stack);
			if (Loadout.single(stack) != null) held.putIfAbsent(Loadout.single(stack), stack);
		}
		graphics.fill(0, 0, screenWidth, screenHeight, 0xBF000000);
		int middle = px(TOP / 2F), close = px(44F), x = screenWidth - px(INSET) - close;
		text("CSHUD", px(INSET), middle, 28F, Weight.TITLE, WHITE);
		text(NAME.toUpperCase(Locale.ROOT), px(INSET + 14F) + width("CSHUD", 28F, Weight.TITLE), middle, 28F, Weight.TITLE, GOLD);
		boolean over = button("close", x, middle - close / 2, close, close, this::onClose);
		picture("failed", x + close / 2, middle, 24F, over ? WHITE : TEXT);
		int wide = Math.min(px(COLUMN), screenWidth), left = (screenWidth - wide) / 2 + px(INSET), right = (screenWidth + wide) / 2 - px(INSET);
		text("Items in this list look, move and sound like CS2 weapons in your first-person view. All other items stay as they are in Minecraft.", left, px(TOP + 28F), 17F, Weight.NORMAL, TEXT);
		addButton(left, right);
		option(Settings.SWAY, 0, left, right);
		option(Settings.ARROWS, 1, left, right);
		option(Settings.TRACERS, 2, left, right);
		list(passed, left, right);
		int top = screenHeight - px(FOOT), h = px(48F), y = top + (px(FOOT) - h) / 2;
		graphics.fill(0, top, screenWidth, top + 1, 0x0DFFFFFF);
		button("back", px(INSET - 14F), y, width("BACK", 20F, Weight.BOLD) + px(66F), h, this::onClose);
		graphics.pose().pushMatrix(); // the arrow of the lists, to the left
		graphics.pose().translate(px(INSET + 12F), y + h / 2F);
		graphics.pose().rotate((float) Math.PI / 2F);
		picture("expand", 0, 0, 18F, WHITE);
		graphics.pose().popMatrix();
		text("BACK", px(INSET + 38F), y + h / 2, 20F, Weight.BOLD, WHITE);
		menu(top);
		if (adding) panel();
	}

	/** The hotbar first, then the rest; without what is worn. */
	private List<ItemStack> inventory() {
		return minecraft.player == null ? List.of() : minecraft.player.getInventory().getNonEquipmentItems();
	}

	private static List<@Nullable Kind> weapons() {
		List<@Nullable Kind> kinds = new ArrayList<>();
		for (Kind kind : Kind.values()) if (Assets.has(kind) && (kind == Kind.KARAMBIT || !Kind.KNIVES.contains(kind))) kinds.add(kind); // one stands for all knives
		kinds.add(null);
		return kinds;
	}

	private static String title(@Nullable Kind kind) {
		return kind == null ? "Minecraft item" : Kind.KNIVES.contains(kind) ? "Knife" : kind.title;
	}

	// ---- the list

	private void addButton(int left, int right) {
		int y = px(TOP + ABOUT + 8F), h = px(56F), middle = y + h / 2, arm = px(9F), thick = Math.max(1, px(3F)), plus = left + px(28F);
		boolean over = spot("add", left, y, right - left, h, () -> {
			adding = true;
			addingSince = System.nanoTime();
			newRole = Role.ANY;
			newStack = null;
			newSlot = newWeapon = -1;
			Sounds.menu(Sounds.Cue.MENU_OPEN);
		});
		panel(left, y, right - left, h, over ? 0x3382D7FF : SELECTED);
		graphics.fill(plus - arm, middle - thick / 2, plus + arm, middle - thick / 2 + thick, SELECTED_TEXT);
		graphics.fill(plus - thick / 2, middle - arm, plus - thick / 2 + thick, middle + arm, SELECTED_TEXT);
		text("ADD", left + px(52F), middle, 20F, Weight.BOLD, SELECTED_TEXT);
		text("Choose a class, an item and the weapon you want to see", left + px(108F), middle, 16F, Weight.NORMAL, 0xFF9A9A9A);
	}

	/** For all of them. */
	private void option(Settings.Option option, int row, int left, int right) {
		int middle = px(TOP + ABOUT + 98F + 60F * row), line = middle + px(30F);
		label(option.name, left, middle, 1F);
		text(option.help, left + width(option.name, 18F, Weight.NORMAL) + px(24F), middle, 16F, Weight.NORMAL, 0xFF9A9A9A);
		field(option.name, "", OFF_ON, option.value(), right - px(12F), middle, 0, 0, screenHeight, 1F, on -> {
			option.set(on);
			CsgoModelClient.LOGGER.info("[cshud] {}: {}", option.name, OFF_ON.get(on));
		});
		graphics.fill(left, line, right, line + 1, LINE);
	}

	/** How much of what is under it can be seen. */
	private float unfolding(Entry entry) {
		return entry.equals(unfolded) ? out(since(unfoldedSince) / UNFOLDING) : 0F;
	}

	private void unfold(@Nullable Entry entry) {
		unfolded = entry;
		unfoldedSince = System.nanoTime();
	}

	private int under(Entry entry) {
		Choice choice = Loadout.get(entry.role, entry.item);
		return px(LINE_ROW) * (choice == null || choice.kind() == null ? 2 : choice.isKnife() ? 8 : choice.kind() == Kind.AWP ? 7 : 6) + (Loadout.doubles(entry.role, entry.item).isEmpty() ? 0 : px(LINE_ROW)) + px(12F);
	}

	private void list(float passed, int left, int right) {
		int top = px(TOP + ADD), bottom = screenHeight - px(FOOT), tall = px(INSET);
		List<Entry> entries = new ArrayList<>();
		for (Role role : Role.values()) for (String item : Loadout.items(role)) entries.add(new Entry(role, item));
		for (Entry entry : entries) {
			if (entry.equals(seek)) scrollTo = Math.max(0, tall - px(INSET));
			tall += px(ROW) + 1 + (entry.equals(unfolded) ? under(entry) : 0);
		}
		seek = null;
		scroll(passed, tall - (bottom - top), true);
		clip(0, top, screenWidth, bottom);
		if (entries.isEmpty()) {
			String none = "Nothing here yet. Every item stays the Minecraft item.";
			text(none, (screenWidth - width(none, 18F, Weight.NORMAL)) / 2, top + px(70F), 18F, Weight.NORMAL, TEXT);
		}
		int y = top - Math.round(scroll) + px(10F), index = 0;
		for (Entry entry : entries) {
			float shown = out((since(since) - index++ * NEXT) / COMING), part = unfolding(entry);
			row(entry, left, right, y, top, bottom, shown, part);
			y += px(ROW);
			int more = Math.round(under(entry) * part), end = Math.min(bottom, y + more);
			if (more > 0 && end > top && y < bottom) {
				graphics.fill(left, y, right, y + more, 0x26000000);
				clip(0, Math.max(top, y), screenWidth, end);
				settings(entry, left + px(66F), right, y + px(6F), Math.max(top, y), end, part);
				unclip();
			}
			y += more;
			graphics.fill(left, y, right, y + 1, faded(LINE, shown));
			y++;
		}
		if (scrollMost > 0F) scrollBar(right + px(INSET / 2F), top + px(4F), bottom - px(4F), 1F);
		unclip();
	}

	/** Class, item, weapon. */
	private void row(Entry entry, int left, int right, int y, int top, int bottom, float shown, float part) {
		Choice choice = Loadout.get(entry.role, entry.item);
		int tall = px(ROW), middle = y + tall / 2, from = Math.max(y, top);
		if (choice == null || y + tall <= top || y >= bottom) return;
		if (spot("entry " + entry.role + " " + entry.item, left, from, right - left, Math.min(y + tall, bottom) - from, () -> {
			unfold(entry.equals(unfolded) ? null : entry);
			Sounds.menu(Sounds.Cue.MENU_TAB);
		})) panel(left, y, right - left, tall, 0x10FFFFFF);
		ItemStack stack = held.getOrDefault(entry.item, Loadout.stack(entry.item));
		if (!stack.isEmpty()) icon(stack, left + px(12F), middle - px(20F), 40F);
		text(name(entry.item, stack), left + px(66F), middle - px(10F), 18F, Weight.NORMAL, faded(TEXT, shown));
		int one = entry.item.indexOf(SkyBlockItem.ONE);
		text(one < 0 ? entry.item : entry.item.substring(0, one) + " / ONLY THIS ONE (" + entry.item.substring(entry.item.length() - 4) + ")", left + px(66F), middle + px(13F), 13F, Weight.NORMAL, faded(0xFF8F8F8F, shown));
		String role = entry.role.title.toUpperCase(Locale.ROOT);
		int chip = left + px(380F), wide = width(role, 16F, Weight.BOLD) + px(20F);
		panel(chip, middle - px(14F), wide, px(28F), faded(entry.role == Role.ANY ? 0x18FFFFFF : SELECTED, shown));
		text(role, chip + px(10F), middle, 16F, Weight.BOLD, faded(entry.role == Role.ANY ? TEXT : SELECTED_TEXT, shown));
		if (!Loadout.doubles(entry.role, entry.item).isEmpty()) {
			picture("warning", chip + wide + px(26F), middle, 20F, faded(WARNING, shown));
			text("DUPLICATE", chip + wide + px(44F), middle, 16F, Weight.BOLD, faded(WARNING, shown));
		}
		String weapon = (choice.isKnife() ? choice.kind().title : title(choice.kind())).toUpperCase(Locale.ROOT);
		int at = right - px(52F) - width(weapon, 18F, Weight.BOLD);
		text(weapon, at, middle, 18F, Weight.BOLD, faded(WHITE, shown));
		picture(choice.kind(), at - px(18F), middle, 28F, faded(GOLD, shown));
		arrow(right - px(20F), middle, 14F, 1F - part, faded(WHITE, shown));
	}

	private void settings(Entry entry, int left, int right, int y, int top, int bottom, float shown) {
		Choice choice = Loadout.get(entry.role, entry.item);
		if (choice == null) return;
		int line = px(LINE_ROW), end = right - px(12F), w = px(260F), middle = y + line / 2;
		List<@Nullable Kind> kinds = weapons();
		String doubled = doubled(entry.role, entry.item);
		if (!doubled.isEmpty()) {
			warning(doubled, left, middle, shown);
			middle += line;
		}
		int selected = kinds.indexOf(choice.isKnife() ? Kind.KARAMBIT : choice.kind());
		label("Weapon", left, middle, shown);
		field("weapon", title(choice.kind()), kinds.stream().map(WeaponScreen::title).toList(), selected, end, middle, w, top, bottom, shown,
				chosen -> set(entry, choice.withKind(kinds.get(chosen))));
		middle += line;
		if (choice.isKnife()) {
			List<Kind> knives = Kind.KNIVES.stream().filter(Assets::has).toList();
			label("Knife", left, middle, shown);
			field("knife", choice.kind().title, knives.stream().map(kind -> kind.title).toList(), knives.indexOf(choice.kind()), end, middle, w, top, bottom, shown, chosen -> set(entry, choice.withKind(knives.get(chosen))));
			middle += line;
			label("Knife skin", left, middle, shown);
			field("skin", choice.finish().title, Arrays.stream(Finish.values()).map(finish -> finish.title).toList(), choice.finish().ordinal(), end, middle, w, top, bottom, shown,
					chosen -> set(entry, choice.withFinish(Finish.values()[chosen])));
			middle += line;
		}
		if (choice.kind() != null) {
			label("Left-click animation", left, middle, shown);
			field("left", choice.left() ? "On" : "Off", OFF_ON, choice.left() ? 1 : 0, end, middle, w, top, bottom, shown,
					chosen -> set(entry, choice.withLeft(chosen == 1)));
			middle += line;
			label("Right-click animation", left, middle, shown);
			field("right", choice.right() ? "On" : "Off", OFF_ON, choice.right() ? 1 : 0, end, middle, w, top, bottom, shown,
					chosen -> set(entry, choice.withRight(chosen == 1)));
			middle += line;
		}
		if (choice.kind() == Kind.AWP) {
			label("Scope while holding right-click", left, middle, shown);
			field("scope", choice.scope() ? "On" : "Off", OFF_ON, choice.scope() ? 1 : 0, end, middle, w, top, bottom, shown,
					chosen -> set(entry, choice.withScope(chosen == 1)));
			middle += line;
		}
		if (choice.kind() != null) {
			number(entry, "Volume", choice.volume(), 0, Loadout.USUAL, left, end, middle, top, bottom, shown, Choice::withVolume);
			middle += line;
			number(entry, "Size in first person", choice.size(), Loadout.LEAST_SIZE, Loadout.MOST_SIZE, left, end, middle, top, bottom, shown, Choice::withSize);
			middle += line;
		}
		int wide = width("REMOVE", 18F, Weight.BOLD) + px(28F), h = px(38F), from = Math.max(top, middle - h / 2);
		boolean over = spot("remove", end - wide, from, wide, Math.min(bottom, middle + h / 2) - from, () -> {
			set(entry, null);
			save();
			unfold(null);
			Sounds.menu(Sounds.Cue.MENU_PICK);
		});
		panel(end - wide, middle - h / 2, wide, h, faded(over ? 0x40FF5A4A : 0x10FFFFFF, shown));
		text("REMOVE", end - wide + px(14F), middle, 18F, Weight.BOLD, faded(over ? WHITE : TEXT, shown));
	}

	/** In percent, of this entry only, with a button that sets it back. */
	private void number(Entry entry, String name, int value, int least, int most, int left, int right, int middle, int top, int bottom, float shown, BiFunction<Choice, Integer, Choice> with) {
		label(name, left, middle, shown);
		IntConsumer set = chosen -> {
			Choice choice = Loadout.get(entry.role, entry.item);
			if (choice != null) Loadout.set(entry.role, entry.item, with.apply(choice, chosen));
		}, done = chosen -> {
			Choice choice = Loadout.get(entry.role, entry.item);
			if (choice == null || choice.kind() == null) return;
			set(entry, choice);
			if (most == Loadout.USUAL) Sounds.sample(choice.kind(), choice.volume()); // to hear how loud it is
			else Sounds.menu(Sounds.Cue.MENU_PICK);
		};
		boolean usual = value == Loadout.USUAL;
		int wide = width("DEFAULT", 16F, Weight.BOLD) + px(28F), h = px(34F), x = right - wide, from = Math.max(top, middle - h / 2);
		boolean over = !usual && spot("default " + name, x, from, wide, Math.min(bottom, middle + h / 2) - from, () -> {
			set.accept(Loadout.USUAL);
			save();
			done.accept(Loadout.USUAL);
		});
		panel(x, middle - h / 2, wide, h, faded(over ? 0x28FFFFFF : 0x10FFFFFF, shown));
		text("DEFAULT", x + px(14F), middle, 16F, Weight.BOLD, faded(usual ? OFF : over ? WHITE : TEXT, shown));
		slider(name, value, least, most, x - px(16F), px(240F), middle, top, bottom, shown, set, done);
	}

	/** What happens to an item that is in the list for any class and for one as well; empty if it is not. */
	private static String doubled(Role role, String item) {
		List<Role> others = Loadout.doubles(role, item);
		if (others.isEmpty()) return "";
		if (role != Role.ANY) return "Duplicate: also set for Everywhere. In dungeons as " + role.title + ", the " + role.title + " entry is used.";
		return "Duplicate: also set for " + String.join(", ", others.stream().map(other -> other.title).toList()) + (others.size() == 1 ? ". That class uses its own entry." : ". Those classes use their own entries.");
	}

	private void label(String name, int left, int middle, float shown) {
		text(name, left, middle, 18F, Weight.NORMAL, faded(TEXT, shown));
	}

	private static void set(Entry entry, @Nullable Choice choice) {
		Loadout.set(entry.role, entry.item, choice);
		CsgoModelClient.LOGGER.info("[cshud] {}, {}: {}", entry.role.title, entry.item, choice == null ? "removed"
				: (choice.isKnife() ? choice.kind().title + " (" + choice.finish().title + ")" : title(choice.kind())) + ", left " + (choice.left() ? "on" : "off") + ", right " + (choice.right() ? "on" : "off") + (choice.kind() == Kind.AWP ? ", scope " + (choice.scope() ? "on" : "off") : "") + ", volume " + choice.volume() + ", size " + choice.size());
	}

	// ---- a new one

	private void panel() {
		float shown = out(since(addingSince) / UNFOLDING);
		int w = px(PANEL_WIDE), h = px(PANEL_TALL), x = (screenWidth - w) / 2, y = (screenHeight - h) / 2 + Math.round(px(24F) * (1F - shown)), edge = px(EDGE);
		graphics.nextStratum();
		graphics.fill(0, 0, screenWidth, screenHeight, faded(0x80000000, shown));
		shade(x, y, w, h);
		panel(x, y, w, h, MENU);
		text("ADD", x + edge, y + px(48F), 28F, Weight.TITLE, WHITE);
		int classes = x + edge, items = classes + px(230F), weapons = items + px(9 * CELL + 40F), end = x + w - edge, first = y + px(FIRST);
		step("1", "Class", classes, y);
		step("2", "Item", items, y);
		step("3", "Weapon", weapons, y);
		int at = first;
		for (Role role : Role.values()) {
			pick("class " + role, role.title, classes, at, px(190F), role == newRole, () -> newRole = role);
			at += px(PICK);
		}
		items(items, first);
		List<@Nullable Kind> kinds = weapons();
		for (int i = 0; i < kinds.size(); i++) {
			int index = i, row = first + i * px(PICK);
			pick("with " + i, title(kinds.get(i)), weapons, row, end - weapons, i == newWeapon, () -> newWeapon = index);
			picture(kinds.get(i), end - px(14F), row + px(PICK / 2F), 26F, i == newWeapon ? GOLD : 0xFF9A9A9A);
		}
		buttons(x + edge, end, y + h - px(28F) - px(48F));
	}

	private void step(String number, String name, int x, int y) {
		int size = px(30F), middle = y + px(112F);
		panel(x, middle - size / 2, size, size, SELECTED);
		text(number, x + (size - width(number, 18F, Weight.BOLD)) / 2, middle, 18F, Weight.BOLD, SELECTED_TEXT);
		text(name.toUpperCase(Locale.ROOT), x + size + px(12F), middle, 20F, Weight.BOLD, WHITE);
	}

	private void pick(String what, String name, int x, int y, int w, boolean is, Runnable click) {
		int h = px(PICK - 4F);
		boolean over = front(what, x, y, w, h, () -> {
			click.run();
			Sounds.menu(Sounds.Cue.MENU_PICK);
		});
		if (is || over) panel(x, y, w, h, is ? SELECTED : 0x18FFFFFF);
		text(name.toUpperCase(Locale.ROOT), x + px(14F), y + h / 2, 18F, Weight.BOLD, is ? SELECTED_TEXT : WHITE);
	}

	private void items(int x, int y) {
		List<ItemStack> all = inventory();
		int cell = px(CELL), caption = px(30F), size = cell - px(4F);
		ItemStack pointed = null;
		text("Hotbar", x, y + px(10F), 16F, Weight.NORMAL, 0xFF9A9A9A);
		int lower = y + caption + cell + px(14F);
		text("Inventory", x, lower + px(10F), 16F, Weight.NORMAL, 0xFF9A9A9A);
		for (int slot = 0; slot < all.size(); slot++) {
			ItemStack stack = all.get(slot);
			int index = slot, cellX = x + slot % HOTBAR * cell, cellY = slot < HOTBAR ? y + caption : lower + caption + (slot / HOTBAR - 1) * cell;
			boolean over = !stack.isEmpty() && front("slot " + slot, cellX, cellY, size, size, () -> {
				newSlot = index;
				newStack = stack.copy(); // the server may move things while the panel is open
				Sounds.menu(Sounds.Cue.MENU_PICK);
			}), is = slot == newSlot;
			panel(cellX, cellY, size, size, is ? 0x4082D7FF : over ? 0x28FFFFFF : 0x0CFFFFFF);
			if (is) frame(cellX, cellY, size, size, Math.max(1, px(2F)), SELECTED_TEXT);
			if (stack.isEmpty()) continue;
			icon(stack, cellX + (size - px(40F)) / 2, cellY + (size - px(40F)) / 2, 40F);
			if (over) pointed = stack;
		}
		int under = lower + caption + 3 * cell + px(26F);
		ItemStack told = pointed != null ? pointed : newStack;
		if (told == null) {
			text("Items you carry. Pick one.", x, under, 18F, Weight.NORMAL, 0xFF9A9A9A);
			return;
		}
		text(name(Loadout.id(told), told), x, under, 20F, Weight.NORMAL, told == pointed ? TEXT : SELECTED_TEXT);
		text(Loadout.id(told), x, under + px(26F), 14F, Weight.NORMAL, 0xFF9A9A9A);
		text(Loadout.single(told) != null ? "Only this one will change." : "Has no number of its own: all of these will change.", x, under + px(54F), 16F, Weight.NORMAL, 0xFF9A9A9A);
	}

	private void buttons(int left, int right, int y) {
		ItemStack stack = newStack;
		String item = stack == null ? "" : Loadout.entry(stack);
		boolean ready = stack != null && newWeapon >= 0;
		boolean known = stack != null && Loadout.get(newRole, item) != null;
		String warning = stack == null ? "" : known ? "Already in the list for " + newRole.title + ". It will be replaced." : doubled(newRole, item);
		String say = ready ? "" : "Pick " + (stack == null ? newWeapon < 0 ? "an item and a weapon." : "an item." : "a weapon.");
		int h = px(48F);
		text(say, left, y + h / 2, 16F, Weight.NORMAL, 0xFF9A9A9A);
		if (!warning.isEmpty()) warning(warning, left, y + h / 2 - px(ready ? 0F : 26F), 1F);
		for (String name : new String[]{"CANCEL", known ? "REPLACE" : "ADD"}) {
			boolean yes = !name.equals("CANCEL");
			int wide = width(name, 20F, Weight.BOLD) + px(44F), x = right - wide;
			boolean over = (!yes || ready) && front(yes ? "done" : "cancel", x, y, wide, h, () -> {
				adding = false;
				if (!yes) return;
				Entry entry = new Entry(newRole, item);
				set(entry, Loadout.usual(weapons().get(newWeapon)));
				save();
				unfold(entry);
				seek = entry;
				Sounds.menu(Sounds.Cue.MENU_PICK);
			});
			panel(x, y, wide, h, yes && ready ? over ? 0x5082D7FF : 0x3082D7FF : over ? 0x28FFFFFF : 0x10FFFFFF);
			text(name, x + px(22F), y + h / 2, 20F, Weight.BOLD, !yes ? WHITE : ready ? SELECTED_TEXT : OFF);
			right = x - px(12F);
		}
	}

	// ---- both

	private void icon(ItemStack stack, int x, int y, float size) {
		ItemStack one = stack.copyWithCount(1); // without the number
		GameHud.at(graphics, unit, () -> GameHud.icon(one, x, y, size));
	}

	/** Nothing for one that has none. */
	private void picture(@Nullable Kind kind, int right, int middle, float tall, int color) {
		if (kind != null && kind.picture != null) GameHud.at(graphics, unit, () -> GameHud.picture(kind.picture, right, middle, tall, color, true));
	}

	/** Without the stars and signs of SkyBlock, which the letters do not have; from the id if it is not carried. */
	private static String name(String item, ItemStack stack) {
		if (!stack.isEmpty()) return stack.getHoverName().getString().replaceAll("\u00a7.", "").replaceAll("[^\\p{L}\\p{N}\\p{P} ]", "").replaceAll(" {2,}", " ").strip();
		StringBuilder name = new StringBuilder();
		if (Loadout.isSingle(item)) item = item.substring(0, item.indexOf(SkyBlockItem.ONE));
		for (String word : item.substring(item.indexOf(':') + 1).toLowerCase(Locale.ROOT).split("_")) {
			if (!word.isEmpty()) name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return name.toString();
	}
}
