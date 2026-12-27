package com.csgomodel;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The chat as CS2 has it. Closed: each line on a dark strip as long as its text, an announcement of the server in one box ({@link ChatBlocks}). Open: one box with the messages and
 * below them the line to type in. The messages, their order and their lines stay the game's own. The whole is only
 * moved, and drawing and clicking both go through here, so a click still meets the word that is seen.
 */
public final class ChatLook implements ChatComponent.ChatGraphicsAccess {
	/** CS2's colours: black with an opacity of 0.75, and #00000099 on top of it for the messages. */
	private static final int BACK = 0xBF000000, HISTORY = 0x99000000, HINT = 0xFFA9A9A9;
	/** GUI pixels, as the game's own places are: the game has the messages end 40 and the line to type in start 12 above the bottom. */
	private static final int GAME_BOTTOM = 40, ENTRY_TOP = 16, MARGIN = 4, LEFT = 5, OPEN_BOTTOM = 28; // the game explains a command from 27 on
	/** What the game has beside the lines on the left and on the right. */
	private static final int LINE_LEFT = 4, LINE_RIGHT = 8;
	/** Closed, it stays above the score (CS2's pixels). */
	private static final float CLOSED_BOTTOM = 100F;
	private static final FontDescription[] FONTS = new FontDescription[4];

	static {
		for (int i = 0; i < FONTS.length; i++) {
			FONTS[i] = new FontDescription.Resource(Identifier.fromNamespaceAndPath(CsgoModelClient.MOD_ID, "chat_" + (i + 1)));
		}
	}

	private final ChatComponent.ChatGraphicsAccess original;
	private final boolean open;
	private final FontDescription font;
	/** Backgrounds of the lines: the game asks for all of them first and then for the texts, in the same order. */
	private final Deque<int[]> strips = new ArrayDeque<>();
	private final Map<FormattedCharSequence, ChatBlocks.Place> blocks;

	private ChatLook(ChatComponent.ChatGraphicsAccess original, boolean open, FontDescription font, List<GuiMessage.Line> lines) {
		this.original = original;
		this.open = open;
		this.font = font;
		Minecraft minecraft = Minecraft.getInstance();
		int widest = Mth.ceil(ChatComponent.getWidth(minecraft.options.chatWidth().get()) / minecraft.options.chatScale().get().floatValue());
		this.blocks = ChatBlocks.of(lines, widest, font, this::styled);
	}

	/** @param lines all that the chat has, the newest first */
	public static ChatComponent.ChatGraphicsAccess of(ChatComponent.ChatGraphicsAccess original, boolean open, List<GuiMessage.Line> lines) {
		if (Safety.disabled(Safety.Feature.HUD)) return original;
		try {
			if (!GameHud.isOn()) return original;
			Minecraft minecraft = Minecraft.getInstance();
			long pixels = Math.round(minecraft.getWindow().getGuiScale() * minecraft.options.chatScale().get());
			return new ChatLook(original, open, FONTS[(int) Math.clamp(pixels, 1L, FONTS.length) - 1], lines);
		} catch (Exception e) {
			Safety.fail(Safety.Feature.HUD, e);
			return original;
		}
	}

	private FormattedCharSequence styled(FormattedCharSequence message) {
		return sink -> {
			boolean[] started = {false};
			return message.accept((position, style, codePoint) -> {
				started[0] |= codePoint != ' ';
				// Spaces in front centre a line and count on the usual width; other fonts are the server's symbols.
				boolean change = started[0] && FontDescription.DEFAULT.equals(style.getFont());
				Style shown = change ? style.withFont(font).withBold(false) : style; // the letters are bold already
				return sink.accept(position, shown, codePoint);
			});
		};
	}

	@Override
	public void updatePose(Consumer<Matrix3x2f> updater) {
		original.updatePose(pose -> {
			int down = open ? GAME_BOTTOM - OPEN_BOTTOM : Math.min(0, GAME_BOTTOM - closedBottom());
			float scale = Minecraft.getInstance().options.chatScale().get().floatValue();
			pose.translate(open ? LEFT + (MARGIN + LINE_LEFT) * scale - 4F * scale : LEFT, down);
			updater.accept(pose);
		});
	}

	private static int closedBottom() {
		Window window = Minecraft.getInstance().getWindow();
		return Math.ceilDiv(Math.round(window.getHeight() * CLOSED_BOTTOM / 1080F), window.getGuiScale());
	}

	/** The box behind the open chat, in place of the game's bar behind the line to type in. Returns false if it was not drawn. */
	public static boolean box(GuiGraphicsExtractor graphics, EditBox input, int screenHeight) {
		if (!GameHud.isOn()) return false;
		try {
			Minecraft minecraft = Minecraft.getInstance();
			float scale = minecraft.options.chatScale().get().floatValue();
			int lineHeight = (int) (9D * (minecraft.options.chatLineSpacing().get() + 1D));
			int top = screenHeight - OPEN_BOTTOM - Math.round(minecraft.gui.hud.getChat().getLinesPerPage() * lineHeight * scale) - MARGIN;
			int left = LEFT + Math.round(MARGIN * scale), right = right(), bottom = screenHeight - ENTRY_TOP - MARGIN;
			graphics.fill(LEFT, top - MARGIN, right + MARGIN, screenHeight, BACK);
			graphics.fill(left, top, right, bottom, BACK);
			graphics.fill(left, top, right, bottom, HISTORY);
			graphics.fill(left, screenHeight - ENTRY_TOP, right, screenHeight - 1, BACK);
			if (input.getValue().isEmpty()) {
				Component hint = Component.literal("Say").withStyle(Style.EMPTY.withFont(FONTS[Math.clamp(minecraft.getWindow().getGuiScale(), 1, FONTS.length) - 1]));
				graphics.text(minecraft.font, hint, input.getX() + 8, input.getY(), HINT, false);
			}
			return true;
		} catch (Exception e) {
			Safety.fail(Safety.Feature.HUD, e);
			return false;
		}
	}

	private static int right() {
		Minecraft minecraft = Minecraft.getInstance();
		float scale = minecraft.options.chatScale().get().floatValue();
		int lines = Mth.ceil(ChatComponent.getWidth(minecraft.options.chatWidth().get()) / scale);
		return LEFT + Math.round((MARGIN + LINE_LEFT + lines + LINE_RIGHT) * scale);
	}

	/** The line to type in ends where the box does; a longer text moves along in it, as it always does at the edge of the screen. */
	public static void place(EditBox input) {
		if (!GameHud.isOn()) return;
		try {
			input.setX(LEFT + 2 * MARGIN);
			input.setWidth(Math.max(40, right() - LEFT - 3 * MARGIN));
		} catch (Exception e) {
			Safety.fail(Safety.Feature.HUD, e);
		}
	}

	@Override
	public void fill(int x0, int y0, int x1, int y1, int color) {
		if ((color & 0xFFFFFF) != 0) original.fill(x0, y0, x1, y1, color); // the scroll bar
		else if (!open) strips.add(new int[]{y0, y1});
	}

	@Override
	public boolean handleMessage(int textTop, float opacity, FormattedCharSequence message) {
		ChatBlocks.Place place = blocks.get(message);
		FormattedCharSequence shown = place != null && place.rule() ? message : styled(message);
		if (place != null && place.start() >= 0) shown = ChatBlocks.startingAt(shown, place.start());
		int[] strip = strips.poll();
		if (strip != null) {
			int wide = place != null ? place.right() : Minecraft.getInstance().font.width(shown);
			if (wide > 0) original.fill(-LINE_LEFT, strip[0], wide + LINE_LEFT, strip[1], Math.round((BACK >>> 24) * Math.clamp(opacity, 0F, 1F)) << 24);
		}
		return original.handleMessage(textTop, opacity, shown);
	}

	@Override
	public void handleTag(int x0, int y0, int x1, int y1, float opacity, GuiMessageTag tag) {
		if (open) original.handleTag(x0, y0, x1, y1, opacity, tag);
	}

	@Override
	public void handleTagIcon(int left, int bottom, boolean forceVisible, GuiMessageTag tag, GuiMessageTag.Icon icon) {
		original.handleTagIcon(left, bottom, forceVisible, tag, icon);
	}
}
