package com.csgomodel;

import com.csgomodel.Lettering.Weight;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The settings, looking like CS2's: the sizes and colours are from its settings.css, mainmenu.css and csgostyles.css.
 * CS2's just appears; here it opens as its messages and its panel for a won match do: white from the middle that clears
 * to the words, gold lines, the panel's stripes and torn letters. Opened with /cshud or a key.
 */
final class SettingsScreen extends CsScreen {
	private static final KeyMapping KEY = new KeyMapping("key.cshud.settings", InputConstants.UNKNOWN.getValue(), CsgoModelClient.KEYS);

	private static final int BACK = 0xBF000000, NAVIGATION = 0x40000000, TITLE = 0x99DEDEDE;
	private static final int TOP = 64, TABS = 48, SECTIONS = 42, FOOT = 96, COLUMN = 946, INSET = 64, ROW = 48, HEAD = 62;
	private static final float SLIDER = 0.255F, HIGHLIGHT = 2F, REST = 0.35F;
	/** Seconds: the bar opens, its white clears, and the lines come one after the other. */
	private static final float OPENING = 0.25F, CLEARING = 0.3F, LINES = 0.2F, NEXT = 0.03F, COMING = 0.3F, GLITCH = 0.55F;
	private static final int MOST_LETTERS = 24;

	/** These stay the same until the game is closed. */
	private static int tab;
	private static final Set<String> unfolded = new HashSet<>();

	private static @Nullable Supplier<Screen> wanted;
	private static boolean atStart = FabricLoader.getInstance().isDevelopmentEnvironment() && System.getenv("CSHUD_SETTINGS") != null;

	static {
		for (Settings.Tab tab : Settings.TABS) {
			for (Settings.Section section : tab.sections()) {
				if (!section.folds()) continue;
				unfolded.add(id(tab, section));
				if (!tab.together()) break;
			}
		}
	}

	/** How far each section is open, 0 to 1. */
	private final Map<String, Float> openness = new HashMap<>();
	private int[] sectionTops = {};
	private Settings.@Nullable Option sliding, hovered;
	private int sliderX, sliderWide;
	private boolean asking, unsaved;
	/** What is looked for, in all tabs; and whether the keys write there. */
	private String query = "";
	private boolean typing;
	private final long since;
	private long tabSince, hoveredSince;
	/** The section last asked for: near the end the list cannot go far enough up for it. */
	private int jumped;
	private long jumpedSince;

	/** @param opening with everything that moves then */
	SettingsScreen(boolean opening) {
		super("CSHUD Settings");
		since = tabSince = System.nanoTime() - (opening ? 0L : 10_000_000_000L);
		if (opening) Sounds.menu(Sounds.Cue.MENU_SHOW);
		if (Assets.isMissing() && Assets.state() != Assets.State.MEMORY) Assets.loadInBackground(); // they may be there by now
	}

	static void register() {
		KeyMappingHelper.registerKeyMapping(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			while (KEY.consumeClick()) wanted = SettingsScreen::first;
			if (atStart && minecraft.player != null && minecraft.player.tickCount > 40) { // for trying it out
				atStart = false;
				Dungeon.pretend = true;
				wanted = SettingsScreen::first;
			}
			if (wanted == null || minecraft.gui.screen() != null) return; // the chat closes first
			Supplier<Screen> screen = wanted;
			wanted = null;
			if (minecraft.player != null && !Safety.disabled(Safety.Feature.SETTINGS)) minecraft.gui.setScreen(screen.get());
		});
	}

	/** What /cshud shows. */
	static Screen first() {
		return new SettingsScreen(true);
	}

	static void openSoon() {
		openSoon(SettingsScreen::first);
	}

	/** One of the screens of the settings, once no other is there. */
	static void openSoon(Supplier<Screen> screen) {
		wanted = screen;
	}

	private static String id(Settings.Tab tab, Settings.Section section) {
		return tab.name() + "/" + section.name();
	}

	/** A section as it is shown. @param fixed never folded: what was looked for */
	private record Shown(String id, String title, Settings.Section section, List<Settings.Option> options, boolean fixed) {}

	private List<Shown> shown() {
		List<Shown> shown = new ArrayList<>();
		if (query.isBlank()) {
			Settings.Tab now = Settings.TABS.get(tab);
			for (Settings.Section section : now.shownSections()) shown.add(new Shown(id(now, section), section.name(), section, section.shownOptions(), section.stays()));
			return shown;
		}
		for (Settings.Tab tab : Settings.TABS) {
			for (Settings.Section section : tab.shownSections()) {
				List<Settings.Option> options = section.shownOptions().stream().filter(option -> isWanted(section.name() + " " + option.name + " " + option.help + " " + option.warning)).toList();
				if (!options.isEmpty() || section.open() != null && isWanted(section.name() + " " + section.help())) {
					shown.add(new Shown("search " + id(tab, section), tab.name() + " / " + section.name(), section, options, true));
				}
			}
		}
		return shown;
	}

	/** Every word of what is looked for is in it. */
	private boolean isWanted(String text) {
		String all = text.toLowerCase(Locale.ROOT);
		for (String word : query.toLowerCase(Locale.ROOT).strip().split(" +")) if (!all.contains(word)) return false;
		return true;
	}

	private void search(String text) {
		query = text;
		scroll = scrollTo = 0F;
		jumpedSince = 0L;
	}

	/** Folds the others of the tab, unless they may stay. */
	private void unfold(Settings.Section section) {
		if (!section.folds()) return;
		Settings.Tab now = Settings.TABS.get(tab);
		if (!now.together()) for (Settings.Section other : now.sections()) unfolded.remove(id(now, other));
		unfolded.add(id(now, section));
	}

	/** How far down a section is when those above it are folded. */
	private int foldedTop(int index) {
		if (index == 0) return 0;
		int down = px(INSET / 2F) - px(12F) + index * (px(HEAD) + px(10F));
		for (Settings.Section section : Settings.TABS.get(tab).shownSections().subList(0, index)) if (section.stays()) down += section.shownOptions().size() * (px(ROW) + 1);
		return down;
	}

	@Override
	public void removed() {
		if (unsaved) save();
		super.removed();
	}

	@Override
	void save() {
		unsaved = false;
		super.save();
	}

	@Override
	boolean isFront() {
		return open == null && !asking && sliding == null && !scrolling;
	}

	// ---- drawing

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		extractBlurredBackground(graphics);
	}

	@Override
	void drawAll(float passed) {
		float age = since(since), shown = out((age - OPENING) / CLEARING);
		drag();
		graphics.fill(0, 0, screenWidth, screenHeight, faded(BACK, age / OPENING));
		top(age, shown);
		tabs(age, shown);
		content(passed, age);
		foot(out((age - LINES) / COMING));
		if (open != null) menu(screenHeight - px(FOOT));
		else if (asking) question();
		else if (hovered != null && !hovered.help.isEmpty() && isFront() && since(hoveredSince) >= REST) hint(hovered.isLocked() ? Settings.NO_MODELS : hovered.help);
	}

	private void top(float age, float shown) {
		int middle = px(TOP / 2F);
		text("CSHUD", px(INSET) - Math.round(px(60F) * (1F - shown)), middle, 28F, Weight.TITLE, faded(WHITE, shown));
		int wide = width("CSHUD", 28F, Weight.TITLE), close = px(44F), x = screenWidth - px(INSET) - close, y = middle - close / 2;
		text("SETTINGS", px(INSET + 14F) + wide - Math.round(px(90F) * (1F - shown)), middle, 28F, Weight.TITLE, faded(GOLD, shown));
		boolean over = button("close", x, y, close, close, this::onClose);
		cross(x + close / 2, y + close / 2, faded(over ? WHITE : TEXT, shown));
	}

	/** The bar with the tabs: opens from the middle, white at first. */
	private void tabs(float age, float shown) {
		int y = px(TOP), tall = px(TABS), middle = screenWidth / 2;
		int half = Math.round(middle * out(age / OPENING));
		graphics.fill(middle - half, y, middle + half, y + tall, NAVIGATION);
		row(Settings.TABS.stream().map(Settings.Tab::name).toList(), y, tall, 18F, query.isBlank() ? tab : -1, shown, chosen -> {
			if (tab == chosen && query.isBlank()) return;
			search("");
			tab = chosen;
			tabSince = System.nanoTime();
			jumped = 0;
			Sounds.menu(Sounds.Cue.MENU_TAB);
		});
		if (age < 2F) opening(age, middle, half, y, tall);
		if (!query.isBlank()) {
			int found = shown().stream().mapToInt(one -> Math.max(1, one.options.size())).sum();
			String result = found == 0 ? "NOTHING FOUND" : found == 1 ? "1 RESULT" : found + " RESULTS";
			text(result, (screenWidth - width(result, 16F, Weight.BOLD)) / 2, y + tall + px(SECTIONS / 2F), 16F, Weight.BOLD, faded(TITLE, shown));
			return;
		}
		Settings.Tab now = Settings.TABS.get(tab);
		List<Settings.Section> sections = now.shownSections();
		int current = -1;
		if (now.together()) {
			for (int i = 0; i < Math.min(sections.size(), sectionTops.length); i++) if (sectionTops[i] <= scrollTo + 1F && sections.get(i).open() == null || current < 0) current = i;
			if (scrollTo >= scrollMost - 1F) current = Math.max(current, Math.min(jumped, sections.size() - 1));
			if (sections.get(current).open() != null) current++;
		} else {
			for (int i = 0; i < sections.size(); i++) if (unfolded.contains(id(now, sections.get(i))) || current < 0 && sections.get(i).stays()) current = i;
		}
		row(sections.stream().map(Settings.Section::name).toList(), y + tall, px(SECTIONS), 16F, current, shown, chosen -> {
			Settings.Section section = sections.get(chosen);
			if (section.open() != null) {
				open(section);
				return;
			}
			jumped = chosen;
			jumpedSince = System.nanoTime();
			unfold(section);
			scrollTo = now.together() && chosen < sectionTops.length ? sectionTops[chosen] : foldedTop(chosen);
			Sounds.menu(Sounds.Cue.MENU_TAB);
		});
	}

	private void open(Settings.Section section) {
		if (section.isLocked()) return;
		Sounds.menu(Sounds.Cue.MENU_OPEN);
		if (section.open() != null && !section.isLocked()) section.open().run();
	}

	private void opening(float age, int middle, int half, int y, int tall) {
		float white = 1F - Math.clamp((age - OPENING) / CLEARING, 0F, 1F), gold = Math.clamp(2F - age, 0F, 1F) * out(age / OPENING);
		GameHud.at(graphics, unit, () -> { // as on the panel for a won match
			int pattern = Math.max(1, px(804F)), torn = Math.max(1, px(720F));
			for (int from = middle - half; from < middle + half; from += pattern) {
				int w = Math.min(pattern, middle + half - from);
				GameHud.strip("lines", from, y, w, tall, age * 0.25F, (float) w / pattern, faded(GOLD, 0.5F * gold * gold));
			}
			if (age > OPENING && age < OPENING + GLITCH) {
				float left = 1F - (age - OPENING) / GLITCH;
				for (int from = middle - half; from < middle + half; from += torn) {
					int w = Math.min(torn, middle + half - from);
					GameHud.strip("glitch_" + (int) ((1F - left) * 9.99F), from, y, w, tall, 0F, (float) w / torn, faded(GOLD, 0.7F * left));
				}
			}
		});
		if (white > 0F) graphics.fill(middle - half, y, middle + half, y + tall, faded(WHITE, white * white));
		int line = Math.max(1, px(2F));
		graphics.fill(middle - half, y, middle + half, y + line, faded(GOLD, gold));
		graphics.fill(middle - half, y + tall - line, middle + half, y + tall, faded(GOLD, gold));
	}

	private void row(List<String> names, int y, int tall, float size, int selected, float shown, IntConsumer chosen) {
		int gap = px(12F), inside = px(10F), wide = -gap, high = px(size + 14F);
		for (String name : names) wide += width(name.toUpperCase(Locale.ROOT), size, Weight.BOLD) + 2 * inside + gap;
		int x = (screenWidth - wide) / 2, top = y + (tall - high) / 2;
		for (int i = 0; i < names.size(); i++) {
			String name = names.get(i).toUpperCase(Locale.ROOT);
			int w = width(name, size, Weight.BOLD) + 2 * inside, index = i;
			boolean over = spot("tab " + names.get(i), x, top, w, high, () -> chosen.accept(index));
			if (i == selected || over) panel(x, top, w, high, faded(i == selected ? SELECTED : 0x10FFFFFF, shown));
			text(name, x + inside, top + high / 2, size, Weight.BOLD, faded(i == selected ? SELECTED_TEXT : WHITE, shown));
			x += w + gap;
		}
	}

	/** One after the other they slide in from the left. */
	private float coming(int index, float age) {
		return out(Math.min((age - LINES - index * NEXT) / COMING, (since(tabSince) - index * NEXT * 0.6F) / COMING));
	}

	private void content(float passed, float age) {
		List<Shown> sections = shown();
		boolean settled = true;
		for (Settings.Section section : Settings.TABS.get(tab).sections()) if (!section.isShown()) openness.put(id(Settings.TABS.get(tab), section), 0F); // unfolds when it comes
		int top = px(TOP + TABS + SECTIONS), bottom = screenHeight - px(FOOT);
		int wide = Math.min(px(COLUMN), screenWidth), left = (screenWidth - wide) / 2 + px(INSET), right = (screenWidth + wide) / 2 - px(INSET);
		int head = px(HEAD), row = px(ROW), tall = px(INSET / 2F);
		sectionTops = new int[sections.size()];
		int[] heights = new int[sections.size()];
		for (int i = 0; i < sections.size(); i++) {
			boolean unfold = sections.get(i).fixed || unfolded.contains(sections.get(i).id);
			float is = openness.getOrDefault(sections.get(i).id, unfold ? 1F : 0F), step = passed / 0.18F;
			is = Math.clamp(unfold ? is + step : is - step, 0F, 1F);
			openness.put(sections.get(i).id, is);
			settled &= is == 0F || is == 1F;
			heights[i] = Math.round(sections.get(i).options.size() * (row + 1) * is * is * (3F - 2F * is));
			sectionTops[i] = i == 0 ? 0 : tall - px(12F);
			tall += head + heights[i] + px(10F);
		}
		scroll(passed, tall - (bottom - top), settled);

		clip(0, top, screenWidth, bottom);
		Settings.Option over = null;
		int y = top - Math.round(scroll) + px(INSET / 2F), index = 0;
		for (int i = 0; i < sections.size(); i++) {
			Shown section = sections.get(i);
			float light = jumpedSince == 0L || i != jumped ? 0F : 1F - since(jumpedSince) / HIGHLIGHT;
			if (light > 0F) panel(left - px(INSET / 4F), y, right - left + 2 * px(INSET / 4F), head + heights[i], faded(LINE, light));
			head(section, i, left, right, y, head, top, bottom, coming(index++, age));
			y += head;
			int end = y + heights[i], from = Math.max(top, y), to = Math.min(bottom, end);
			if (heights[i] > 0) {
				clip(0, y, screenWidth, end);
				int at = y;
				for (Settings.Option option : section.options) {
					float shown = coming(index++, age);
					int middle = at + row / 2, aside = Math.round(px(60F) * (1F - shown));
					if (at + row > top && at < bottom && at < end) {
						if (isFront() && mouseX >= left && mouseX < right && mouseY >= Math.max(at, from) && mouseY < Math.min(at + row, to)) over = option;
						graphics.fill(left - aside, at, right - aside, at + 1, faded(LINE, shown));
						option(option, left - aside, right - aside, middle, from, to, shown);
					}
					at += row + 1;
				}
				unclip();
			}
			y = end + px(10F);
		}
		if (scrollMost > 0F) scrollBar(right + px(INSET / 2F), top + px(4F), bottom - px(4F), out((age - LINES) / COMING));
		unclip();
		if (over != hovered) {
			hovered = over;
			hoveredSince = System.nanoTime();
		}
	}

	/** The name of a section; a click folds it, or opens the screen it stands for. */
	private void head(Shown shownSection, int index, int left, int right, int y, int tall, int top, int bottom, float shown) {
		Settings.Section section = shownSection.section;
		int aside = Math.round(px(60F) * (1F - shown)), middle = y + tall / 2, from = Math.max(y, top);
		boolean opens = section.open() != null, still = shownSection.fixed && !opens || section.isLocked();
		boolean over = !still && spot("section " + section.name(), left, from, right - left, Math.min(y + tall, bottom) - from, () -> {
			if (opens) {
				open(section);
				return;
			}
			if (!unfolded.remove(shownSection.id)) {
				unfold(section);
				if (!Settings.TABS.get(tab).together()) scrollTo = Math.min(scrollTo, foldedTop(index)); // what was above it is gone
			}
			Sounds.menu(Sounds.Cue.MENU_OPEN);
		});
		String title = shownSection.title.toUpperCase(Locale.ROOT);
		text(title, left - aside, middle, 28F, Weight.TITLE, faded(over ? WHITE : TITLE, shown));
		if (opens) {
			String help = section.isLocked() ? Settings.NO_MODELS : section.help();
			int x = openSign(right - aside, middle, over, section.isLocked() ? 0.35F * shown : shown), helpX = left - aside + width(title, 28F, Weight.TITLE) + px(16F);
			if (helpX + width(help, 16F, Weight.NORMAL) < x) text(help, helpX, middle, 16F, Weight.NORMAL, faded(TITLE, shown));
		} else if (!still) {
			float is = openness.getOrDefault(shownSection.id, 0F);
			String count = Integer.toString(shownSection.options.size());
			text(count, right - aside - px(44F) - width(count, 18F, Weight.BOLD), middle, 18F, Weight.BOLD, faded(TITLE, shown * (1F - is)));
			arrow(right - aside - px(19F), middle, 16F, 1F - is, faded(over ? WHITE : TITLE, shown));
		}
		graphics.fill(left - aside, y + tall - 1, right - aside, y + tall, faded(LINE, shown));
	}

	/** Looks like a button. Returns where it begins. */
	private int openSign(int right, int middle, boolean over, float shown) {
		int w = width("OPEN", 18F, Weight.BOLD) + px(48F), h = px(36F), x = right - w;
		panel(x, middle - h / 2, w, h, faded(over ? 0x5082D7FF : 0x2882D7FF, shown));
		text("OPEN", x + px(24F), middle, 18F, Weight.BOLD, faded(SELECTED_TEXT, shown));
		return x;
	}

	private void option(Settings.Option option, int left, int right, int middle, int top, int bottom, float shown) {
		if (option.isLocked()) shown *= 0.35F;
		text(option.name, left, middle, 18F, Weight.NORMAL, faded(TEXT, shown));
		if (!option.warning.isEmpty()) {
			warning(option.warning, left + width(option.name, 18F, Weight.NORMAL) + px(24F), middle, shown);
		}
		List<String> choices = option.choices;
		if (choices == null) {
			slider(option, left, right, middle, top, bottom, shown);
			return;
		}
		int value = option.value();
		field(option, value < 0 ? "Custom" : choices.get(value), choices, value, right, middle + 1, Math.max(width("CUSTOM", 18F, Weight.BOLD), choices.stream().mapToInt(name -> width(name.toUpperCase(Locale.ROOT), 18F, Weight.BOLD)).max().orElse(0)) + px(56F), top, option.isLocked() ? top : bottom, shown, chosen -> {
			option.set(chosen);
			CsgoModelClient.LOGGER.info("[cshud] {}: {}", option.name, choices.get(chosen));
		});
	}

	private void slider(Settings.Option option, int left, int right, int middle, int top, int bottom, float shown) {
		int box = px(80F), high = px(34F), wide = Math.round((right - left) * SLIDER), x = right - box - px(20F) - wide, track = px(8F), thumb = px(16F), tall = px(14F);
		int from = Math.max(middle - high / 2, top), to = Math.min(middle + high / 2, bottom);
		boolean over = spot(option, x - thumb / 2, from, wide + thumb, to - from, () -> {
			sliding = option;
			sliderX = x;
			sliderWide = wide;
			drag();
		});
		int at = x + Math.round(wide * option.value() / 100F);
		graphics.fill(x, middle - track / 2, x + wide, middle - track / 2 + track, faded(0x20CCCCCC, shown));
		graphics.fill(x, middle - track / 2, at, middle - track / 2 + track, faded(0x80CCCCCC, shown));
		panel(at - thumb / 2, middle - tall / 2, thumb, tall, faded(over || sliding == option ? WHITE : TEXT, shown));
		frame(right - box, middle - high / 2, box, high, Math.max(1, px(2F)), faded(0x25CCCCCC, shown));
		String value = Integer.toString(option.value());
		text(value, right - box + (box - width(value, 20F, Weight.BOLD)) / 2, middle, 20F, Weight.BOLD, faded(TEXT, shown));
	}

	/** Comes up from below. */
	private void foot(float shown) {
		int top = screenHeight - Math.round(px(FOOT) * shown), h = px(48F), y = top + (px(FOOT) - h) / 2;
		graphics.fill(0, top, screenWidth, top + 1, 0x0DFFFFFF);
		String name = "RESET TO DEFAULT";
		int icon = px(24F), inside = px(14F), w = 3 * inside + icon + width(name, 20F, Weight.BOLD), x = screenWidth - px(INSET) - w;
		button("reset", x, y, w, h, () -> {
			asking = true;
			Sounds.menu(Sounds.Cue.MENU_OPEN);
		});
		picture("reset", x + inside + icon / 2, y + h / 2, 24F, faded(WHITE, shown));
		text(name, x + 2 * inside + icon, y + h / 2, 20F, Weight.BOLD, faded(WHITE, shown));

		Settings.Tab now = Settings.TABS.get(tab);
		List<Settings.Section> folding = now.shownSections().stream().filter(Settings.Section::folds).toList();
		if (!folding.isEmpty()) foldAll(now, folding, y, h, icon, inside, shown);
		searchField(y, h, shown);
	}

	private void foldAll(Settings.Tab now, List<Settings.Section> folding, int y, int h, int icon, int inside, float shown) {
		boolean all = folding.stream().allMatch(section -> unfolded.contains(id(now, section)));
		String fold = all ? "COLLAPSE ALL" : "EXPAND ALL";
		int left = px(INSET) - inside;
		button("fold", left, y, 3 * inside + icon + width(fold, 20F, Weight.BOLD), h, () -> {
			search("");
			for (Settings.Section section : folding) {
				if (all) unfolded.remove(id(now, section));
				else unfolded.add(id(now, section));
			}
			Sounds.menu(Sounds.Cue.MENU_OPEN);
		});
		arrow(left + inside + icon / 2, y + h / 2, 18F, all ? 1F : 0F, faded(WHITE, shown));
		text(fold, left + 2 * inside + icon, y + h / 2, 20F, Weight.BOLD, faded(WHITE, shown));
	}

	private void searchField(int y, int h, float shown) {
		int w = px(420F), x = (screenWidth - w) / 2, middle = y + h / 2, sign = px(20F), inside = px(14F), clear = px(36F), textX = x + 2 * inside + sign;
		if (!query.isEmpty()) {
			boolean over = spot("search clear", x + w - clear - px(4F), middle - clear / 2, clear, clear, () -> search(""));
			picture("failed", x + w - clear / 2 - px(4F), middle, 18F, faded(over ? WHITE : TEXT, shown));
		}
		boolean over = spot("search", x, y, w, h, () -> typing = true);
		panel(x, y, w, h, faded(typing ? 0x80000000 : over ? 0x28FFFFFF : 0x14FFFFFF, shown));
		frame(x, y, w, h, Math.max(1, px(1F)), faded(typing ? SELECTED_TEXT : 0x30FFFFFF, shown));
		picture("secrets", x + inside + sign / 2, middle, 20F, faded(typing ? WHITE : TEXT, shown));
		if (query.isEmpty() && !typing) text("Search settings", textX, middle, 18F, Weight.NORMAL, faded(0xFF9A9A9A, shown));
		text(query, textX, middle, 18F, Weight.NORMAL, faded(WHITE, shown));
		if (typing && System.nanoTime() / 500_000_000L % 2L == 0L) {
			int caret = textX + (query.isEmpty() ? 0 : width(query, 18F, Weight.NORMAL)) + px(1F);
			graphics.fill(caret, middle - px(11F), caret + Math.max(1, px(2F)), middle + px(11F), faded(WHITE, shown));
		}
	}

	private void question() {
		int w = px(620F), h = px(220F), x = (screenWidth - w) / 2, y = (screenHeight - h) / 2, edge = px(32F);
		graphics.nextStratum();
		graphics.fill(0, 0, screenWidth, screenHeight, 0x80000000);
		shade(x, y, w, h);
		panel(x, y, w, h, MENU);
		text("RESET TO DEFAULT", x + edge, y + px(46F), 28F, Weight.BOLD, WHITE);
		text("Reset every setting of the " + Settings.TABS.get(tab).name() + " tab?", x + edge, y + px(98F), 18F, Weight.NORMAL, TEXT);
		int right = x + w - edge, high = px(48F), at = y + h - px(24F) - high;
		for (String name : new String[]{"CANCEL", "RESET"}) {
			int wide = width(name, 20F, Weight.BOLD) + px(36F), left = right - wide;
			boolean yes = name.equals("RESET"), over = front(name, left, at, wide, high, () -> {
				asking = false;
				if (!yes) return;
				for (Settings.Section section : Settings.TABS.get(tab).sections()) section.options().forEach(Settings.Option::reset);
				if (Settings.TABS.get(tab).name().equals("Dungeon")) {
					for (HudPart part : HudPart.values()) part.reset();
					ModConfig.scoreboard = false;
				}
				if (Settings.TABS.get(tab).name().equals("Cosmetic")) {
					Loadout.clear();
					Settings.SWAY.reset();
					Settings.ARROWS.reset();
				}
				save();
				Sounds.menu(Sounds.Cue.MENU_PICK);
				CsgoModelClient.LOGGER.info("[cshud] {}: back to the defaults", Settings.TABS.get(tab).name());
			});
			panel(left, at, wide, high, over ? 0x28FFFFFF : 0x10FFFFFF);
			text(name, left + px(18F), at + high / 2, 20F, Weight.BOLD, WHITE);
			right = left - px(12F);
		}
	}

	// ---- the mouse

	private void drag() {
		if (sliding == null) return;
		int value = Math.round(Math.clamp((mouseX - sliderX) / (float) sliderWide, 0F, 1F) * 100F);
		if (value == sliding.value()) return;
		sliding.set(value);
		unsaved = true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		typing = false; // unless it is on the search
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		if (sliding != null) {
			moveTo(event);
			drag();
			CsgoModelClient.LOGGER.info("[cshud] {}: {}", sliding.name, sliding.value());
			Sounds.menu(sliding.sample); // to hear how loud it is
		}
		sliding = null;
		super.mouseReleased(event);
		if (unsaved) save();
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!typing || !event.isAllowedChatCharacter()) return false;
		if (query.length() < MOST_LETTERS) search(query + event.codepointAsString());
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape() && asking) {
			asking = false;
			return true;
		}
		if (event.key() == InputConstants.KEY_F && event.hasControlDown() && isFront()) {
			typing = true;
			return true;
		}
		if (event.isEscape() && open == null && (typing || !query.isEmpty())) {
			typing = false;
			search("");
			return true;
		}
		if (typing) { // the letters come by themselves
			if (event.key() == InputConstants.KEY_BACKSPACE && !query.isEmpty()) search(event.hasControlDown() ? "" : query.substring(0, query.offsetByCodePoints(query.length(), -1)));
			else if (event.key() == InputConstants.KEY_RETURN) typing = false;
			return true;
		}
		if (KEY.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
