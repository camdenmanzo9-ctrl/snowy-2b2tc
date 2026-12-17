package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/** Colors, fonts and shapes shared by the menu and everything drawn on screen. */
final class Look {
	static final int PANEL = 0xF50E1013, RAISED = 0xFF1B2027, HOVER = 0xFF161A20, LINE = 0xFF252A31, TRACK = 0xFF2B313A;
	static final int WHITE = 0xFFFFFFFF, TEXT = 0xFFA9B2BC, DIM = 0xFF7C8793, GOOD = 0xFF7FE0AE, WARN = 0xFFFFC857,
			BAD = 0xFFFF6B6B, OVERLAY = 0xC80E1013;

	/** The accent color. The Theme module changes it. */
	static final int NORMAL_ICE = 0xFF8FD3FF;
	static int ICE = NORMAL_ICE;

	/** Each font has three sharpness levels, matched to the GUI scale. */
	enum Type {
		TEXT, BOLD, TITLE, ICONS;

		private final Style[] styles = new Style[3];

		Type() {
			for (int i = 0; i < 3; i++) {
				styles[i] = Style.EMPTY.withFont(new FontDescription.Resource(
						Identifier.fromNamespaceAndPath("snowy2b2t", name().toLowerCase(java.util.Locale.ROOT) + "_" + (i + 2))));
			}
		}
	}

	private static final Identifier ROUND = Identifier.fromNamespaceAndPath("snowy2b2t", "textures/round.png");
	static final String SNOWFLAKE = "", SEARCH = "";
	private static final String[] CATEGORY_ICONS = {"", "", "", "\uEB01", ""};

	/** Everything drawn gets multiplied by this, so the menu can fade as one piece. */
	static double alpha = 1;

	private Look() { }

	static void fill(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
		g.fill(x1, y1, x2, y2, fade(color, alpha));
	}

	static String icon(Module.Category c) {
		return CATEGORY_ICONS[c.ordinal()];
	}

	private static int scale() {
		return Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
	}

	private static Component styled(String s, Type type) {
		return Component.literal(s).withStyle(type.styles[Math.max(0, Math.min(2, scale() - 2))]);
	}

	static int width(String s, Type type) {
		return Minecraft.getInstance().font.width(styled(s, type));
	}

	static void text(GuiGraphicsExtractor g, String s, int x, int y, int color, Type type) {
		int c = fade(color, alpha);
		if (c >>> 24 < 8) return; // text this faint would draw solid
		g.text(Minecraft.getInstance().font, styled(s, type), x, y, c, false);
	}

	static void right(GuiGraphicsExtractor g, String s, int x, int y, int color, Type type) {
		text(g, s, x - width(s, type), y, color, type);
	}

	static List<String> wrap(String s, int max) {
		List<String> lines = new ArrayList<>();
		String line = "";
		for (String word : s.split(" ")) {
			String longer = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && width(longer, Type.TEXT) > max) {
				lines.add(line);
				line = word;
			} else {
				line = longer;
			}
		}
		lines.add(line);
		return lines;
	}

	static int fade(int color, double by) {
		return (int) Math.round((color >>> 24) * Math.max(0, Math.min(1, by))) << 24 | color & 0xFFFFFF;
	}

	static int mix(int a, int b, double t) {
		int out = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			int x = a >>> shift & 255, y = b >>> shift & 255;
			out |= (int) Math.round(x + (y - x) * t) << shift;
		}
		return out;
	}

	/**
	 * A smooth rounded box, drawn in real screen pixels so corners don't look blocky. The corners come
	 * from round.png, which holds a circle of every radius from 1 to 52 pixels, 8 to a row.
	 */
	static void round(GuiGraphicsExtractor g, double x, double y, double w, double h, double radius, int color) {
		int s = scale();
		// Sizes are rounded on their own, so a circle stays a perfect circle wherever it sits.
		int x1 = (int) Math.round(x * s), y1 = (int) Math.round(y * s);
		int x2 = x1 + (int) Math.round(w * s), y2 = y1 + (int) Math.round(h * s);
		color = fade(color, alpha);
		if (x2 <= x1 || y2 <= y1 || color >>> 24 == 0) return;
		// Rounds up on pills with an odd height, so the halves meet with no one-pixel strip between them.
		int r = Math.min(52, Math.min((int) Math.round(radius * s), (Math.min(x2 - x1, y2 - y1) + 1) / 2));
		g.pose().pushMatrix();
		g.pose().scale(1f / s);
		if (r < 1) {
			solid(g, x1, y1, x2, y2, color);
		} else {
			corner(g, x1, y1, r, 0, 0, color);
			corner(g, x2 - r, y1, r, 1, 0, color);
			corner(g, x1, y2 - r, r, 0, 1, color);
			corner(g, x2 - r, y2 - r, r, 1, 1, color);
			solid(g, x1 + r, y1, x2 - r, y1 + r, color);
			solid(g, x1 + r, y2 - r, x2 - r, y2, color);
			solid(g, x1, y1 + r, x2, y2 - r, color);
		}
		g.pose().popMatrix();
	}

	/** A plain part of a shape, from the middle of the biggest circle. Using one picture keeps the parts in order. */
	private static void solid(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
		if (x2 > x1 && y2 > y1) g.blit(RenderPipelines.GUI_TEXTURED, ROUND, x1, y1, 364, 676, x2 - x1, y2 - y1, 1, 1, 832, 728, color);
	}

	private static void corner(GuiGraphicsExtractor g, int x, int y, int r, int right, int bottom, int color) {
		int cell = r - 1;
		g.blit(RenderPipelines.GUI_TEXTURED, ROUND, x, y, cell % 8 * 104 + right * r, cell / 8 * 104 + bottom * r, r, r, 832, 728, color);
	}
}
