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
	static final int PANEL = 0xF0110B26, SIDE = 0xFF171032, RAISED = 0xFF2A2056, HOVER = 0xFF1C1540, LINE = 0xFF3B2F72, TRACK = 0xFF3A2F6E;
	static final int WHITE = 0xFFFFFFFF, TEXT = 0xFFDDD6F7, DIM = 0xFFA79DCF, FAINT = 0xFF8077AD, GOOD = 0xFF7FE0AE, WARN = 0xFFFFC857,
			BAD = 0xFFFF6B8A, OVERLAY = 0xD8110B26;
	/** The see-through glass the menu's buttons and cards are made of. The theme picks it. */
	static int GLASS = 0xF0150E33, GLASS_LIT = 0xF7271C58;

	/** A look for the menu: its accent color, glass, and the sky behind it (null for none). */
	record Palette(String name, int accent, int glass, int glassLit, String sky) { }

	static final Palette[] STYLES = {
			new Palette("Midnight", 0xFFB394FF, 0xF0150E33, 0xF7271C58, "midnight"),
			new Palette("Aurora", 0xFF6EF0C2, 0xF00A1E26, 0xF7143844, "aurora"),
			new Palette("Sunset", 0xFFFF9A6B, 0xF02A1028, 0xF747203E, "sunset"),
			new Palette("Ocean", 0xFF7CC4FF, 0xF00A1634, 0xF7142B58, "ocean"),
			new Palette("Sakura", 0xFFFF9CCB, 0xF0281030, 0xF7472050, "sakura"),
			new Palette("Frost", 0xFF8FD3FF, 0xF00B1A2C, 0xF7173250, "frost"),
			new Palette("Plain", 0xFFB394FF, 0xF0161226, 0xF0251E40, null)};
	static Palette style = STYLES[0];

	/** Switches the look. An accent of 0 uses the style's own. */
	static void use(int index, int accent) {
		style = STYLES[Math.max(0, Math.min(STYLES.length - 1, index))];
		ICE = accent != 0 ? accent : style.accent();
		GLASS = style.glass();
		GLASS_LIT = style.glassLit();
	}

	/** The accent color. The Theme module changes it. */
	static final int NORMAL_ICE = 0xFFB394FF;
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
	/** The skies behind the menu, one per style. Their corners are already rounded. */
	static final int SKY_W = 1280, SKY_H = 704;
	static final String SNOWFLAKE = "\uEC0B", SEARCH = "\uEB1C", BOLT = "\uEA38", PIN = "\uEAE8", STACK = "\uEEF7",
			GRID = "\uEDBA", CLOSE = "\uEB55", BACK = "\uEA60", POWER = "\uEB0D", NEXT = "\uEA61";
	private static final String[] CATEGORY_ICONS = {"\uF030", "\uEB4D", "\uFAFC", "\uEA9A", "\uEB01", "\uF02C"};

	static final double SWITCH_W = 18, SWITCH_H = 10;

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

	/** Cuts the text short with dots if it's wider than this. */
	static String fit(String s, Type type, int max) {
		if (width(s, type) <= max) return s;
		while (!s.isEmpty() && width(s + "...", type) > max) s = s.substring(0, s.length() - 1);
		return s + "...";
	}

	/** A plain box in real screen pixels, at least one pixel thick. */
	static void rect(GuiGraphicsExtractor g, double x, double y, double w, double h, int color) {
		color = fade(color, alpha);
		if (w <= 0 || h <= 0 || color >>> 24 == 0) return;
		int s = scale(), x1 = (int) Math.round(x * s), y1 = (int) Math.round(y * s);
		g.pose().pushMatrix();
		g.pose().scale(1f / s);
		solid(g, x1, y1, x1 + Math.max(1, (int) Math.round(w * s)), y1 + Math.max(1, (int) Math.round(h * s)), color);
		g.pose().popMatrix();
	}

	/** A box with its top left and bottom right corners cut off. */
	static void cut(GuiGraphicsExtractor g, double x, double y, double w, double h, double corner, int color) {
		cut(g, x, y, w, h, corner, corner, color);
	}

	static void cut(GuiGraphicsExtractor g, double x, double y, double w, double h, double topLeft, double bottomRight, int color) {
		color = fade(color, alpha);
		int s = scale();
		int x1 = (int) Math.round(x * s), y1 = (int) Math.round(y * s), x2 = (int) Math.round((x + w) * s), y2 = (int) Math.round((y + h) * s);
		if (x2 <= x1 || y2 <= y1 || color >>> 24 == 0) return;
		int most = Math.min(x2 - x1, (y2 - y1) / 2);
		int a = Math.min(most, (int) Math.round(topLeft * s)), b = Math.min(most, (int) Math.round(bottomRight * s));
		int soft = fade(color, 0.5); // half a pixel on the slope, so it isn't jagged
		g.nextStratum(); // the game can slip rows this thin under the box below, which shows as a line
		g.pose().pushMatrix();
		g.pose().scale(1f / s);
		for (int i = 0; i < a; i++) {
			solid(g, x1 + a - i - 1, y1 + i, x1 + a - i, y1 + i + 1, soft);
			solid(g, x1 + a - i, y1 + i, x2, y1 + i + 1, color);
		}
		solid(g, x1, y1 + a, x2, y2 - b, color);
		for (int i = 0; i < b; i++) {
			solid(g, x1, y2 - b + i, x2 - i - 1, y2 - b + i + 1, color);
			solid(g, x2 - i - 1, y2 - b + i, x2 - i, y2 - b + i + 1, soft);
		}
		g.pose().popMatrix();
	}

	/** A bar that leans to the right. */
	static void slant(GuiGraphicsExtractor g, double x, double y, double w, double h, int color) {
		color = fade(color, alpha);
		if (color >>> 24 == 0) return;
		int s = scale(), x1 = (int) Math.round(x * s), y1 = (int) Math.round(y * s);
		int wide = Math.max(1, (int) Math.round(w * s)), high = Math.max(1, (int) Math.round(h * s));
		g.pose().pushMatrix();
		g.pose().scale(1f / s);
		for (int i = 0; i < high; i++) {
			double lean = (high - 1 - i) * 0.25, part = lean - Math.floor(lean);
			int from = x1 + (int) lean;
			if (part > 0) {
				solid(g, from, y1 + i, from + 1, y1 + i + 1, fade(color, 1 - part));
				solid(g, from + wide, y1 + i, from + wide + 1, y1 + i + 1, fade(color, part));
			}
			solid(g, from + (part > 0 ? 1 : 0), y1 + i, from + wide, y1 + i + 1, color);
		}
		g.pose().popMatrix();
	}

	/** The style's sky, stretched to fill this box. */
	static void sky(GuiGraphicsExtractor g, double x, double y, double w, double h) {
		if (style.sky() == null) {
			round(g, x, y, w, h, 12, PANEL);
			return;
		}
		Identifier sky = Identifier.fromNamespaceAndPath("snowy2b2t", "textures/sky_" + style.sky() + ".png");
		int s = scale(), x1 = (int) Math.round(x * s), y1 = (int) Math.round(y * s);
		int x2 = (int) Math.round((x + w) * s), y2 = (int) Math.round((y + h) * s);
		int color = fade(WHITE, alpha);
		if (color >>> 24 == 0) return;
		g.pose().pushMatrix();
		g.pose().scale(1f / s);
		g.blit(RenderPipelines.GUI_TEXTURED, sky, x1, y1, 0, 0, x2 - x1, y2 - y1, SKY_W, SKY_H, SKY_W, SKY_H, color);
		g.pose().popMatrix();
	}

	static final int DRIFT_W = 1280, DRIFT_H = 300;

	/** The style's moving cloud band. */
	static void drift(GuiGraphicsExtractor g, double x, double y, double w, double h) {
		if (style.sky() == null) return;
		Identifier drift = Identifier.fromNamespaceAndPath("snowy2b2t", "textures/drift_" + style.sky() + ".png");
		int s = scale(), x1 = (int) Math.round(x * s), y1 = (int) Math.round(y * s);
		int x2 = (int) Math.round((x + w) * s), y2 = (int) Math.round((y + h) * s);
		int color = fade(WHITE, alpha * 0.85);
		if (color >>> 24 == 0) return;
		g.pose().pushMatrix();
		g.pose().scale(1f / s);
		g.blit(RenderPipelines.GUI_TEXTURED, drift, x1, y1, 0, 0, x2 - x1, y2 - y1, DRIFT_W, DRIFT_H, DRIFT_W, DRIFT_H, color);
		g.pose().popMatrix();
	}

	/** A glass box with a thin glowing edge. */
	static void glass(GuiGraphicsExtractor g, double x, double y, double w, double h, double r, int edge, int fill) {
		round(g, x, y, w, h, r, edge);
		round(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fill);
	}

	/** The soft light around something that's lit up. */
	static void glow(GuiGraphicsExtractor g, double x, double y, double w, double h, double r, double strength) {
		if (strength < 0.02) return;
		for (int i = 1; i <= 3; i++) round(g, x - i * 1.5, y - i * 1.5, w + i * 3, h + i * 3, r + i * 1.5, fade(ICE, 0.07 * strength));
	}

	/** The sliding on/off switch on a card. */
	static void toggle(GuiGraphicsExtractor g, double x, double y, double on) {
		round(g, x, y, SWITCH_W, SWITCH_H, SWITCH_H / 2, mix(TRACK, ICE, on));
		if (on > 0.02) round(g, x - 1, y - 1, SWITCH_W + 2, SWITCH_H + 2, SWITCH_H / 2 + 1, fade(ICE, 0.12 * on));
		g.nextStratum(); // the game may reorder pieces, so this keeps the knob on top
		round(g, x + 1.5 + on * (SWITCH_W - SWITCH_H), y + 1.5, SWITCH_H - 3, SWITCH_H - 3, (SWITCH_H - 3) / 2.0, mix(DIM, WHITE, on));
	}

	/** The little slash that lights up when something is on. */
	static void pip(GuiGraphicsExtractor g, double x, double y, double on) {
		if (on > 0.02) {
			slant(g, x - 1.5, y - 1, 5, 9, fade(ICE, 0.10 * on));
			slant(g, x - 0.7, y - 0.5, 3.4, 8, fade(ICE, 0.18 * on));
		}
		slant(g, x, y, 2, 7, mix(TRACK, ICE, on));
	}
}
