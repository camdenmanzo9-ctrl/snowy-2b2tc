package com.snowy.anarchy;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag-around columns that scroll. Left click turns a module on, right click opens its settings. */
public final class ClickGui extends Screen {
	private static final int W = 110, HEAD = 16, ROW = 12;
	/** Column positions by category, saved with the config. */
	static final int[][] POS = {{8, 8}, {122, 8}, {236, 8}, {350, 8}};
	private static final Set<Module> OPEN = new HashSet<>();

	private static final List<Module> SORTED = Client.MODULES.stream().sorted(Comparator.comparing(m -> m.name)).toList();

	private int scroll, bottom;
	private int dragging = -1, grabX, grabY;
	private Setting sliding;
	private int slideX;
	private Module binding;

	public ClickGui() {
		super(Component.literal("Snowy 2b2t"));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		Module hovered = null;
		bottom = 0;
		for (Module.Category c : Module.Category.values()) {
			int x = POS[c.ordinal()][0], y = POS[c.ordinal()][1] + scroll;
			g.fill(x, y, x + W, y + HEAD, 0xFF1D3A52);
			g.text(font, c.name().charAt(0) + c.name().substring(1).toLowerCase(), x + 5, y + 4, 0xFFFFFFFF, true);
			y += HEAD;
			for (Module m : SORTED) {
				if (m.category != c) continue;
				boolean over = in(mx, my, x, y);
				if (over) hovered = m;
				g.fill(x, y, x + W, y + ROW, m.enabled() ? (over ? 0xF03C82B4 : 0xF0326E9A) : (over ? 0xF0262E37 : 0xF0171C22));
				g.text(font, m.name, x + 5, y + 2, m.enabled() ? 0xFFFFFFFF : 0xFFB8C2CC, true);
				g.text(font, OPEN.contains(m) ? "-" : "+", x + W - 10, y + 2, 0xFF8793A0, true);
				y += ROW;
				if (!OPEN.contains(m)) continue;
				for (Setting s : m.settings) {
					g.fill(x, y, x + W, y + ROW, 0xF00F1318);
					if (!s.isSwitch() && !s.isChoice()) {
						int fill = (int) Math.round((W - 4) * (s.get() - s.min) / (s.max - s.min));
						g.fill(x + 4, y + ROW - 2, x + 4 + Math.max(0, fill - 4), y + ROW - 1, 0xFF5CB3E8);
					}
					row(g, s.name, s.text(), x, y, s.isSwitch() && s.on() ? 0xFF6EE7A8 : 0xFFDDE5EC);
					y += ROW;
				}
				g.fill(x, y, x + W, y + ROW, 0xF00F1318);
				row(g, "Key", binding == m ? "press..." : keyName(m.key), x, y, 0xFFDDE5EC);
				y += ROW;
			}
			bottom = Math.max(bottom, y);
		}
		String help = hovered != null ? hovered.description : "Left click: on/off   Right click: settings   Scroll to see more";
		g.fill(0, height - 16, width, height, 0xC0101418);
		g.text(font, help, 6, height - 12, 0xFFDDE5EC, true);
	}

	private void row(GuiGraphicsExtractor g, String left, String right, int x, int y, int color) {
		g.text(font, left, x + 8, y + 2, 0xFF9AA6B2, true);
		g.text(font, right, x + W - 5 - font.width(right), y + 2, color, true);
	}

	private static boolean in(double mx, double my, int x, int y) {
		return mx >= x && mx < x + W && my >= y && my < y + ROW;
	}

	private static String keyName(int key) {
		return key < 0 ? "none" : InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		double mx = e.x(), my = e.y();
		binding = null;
		for (Module.Category c : Module.Category.values()) {
			int x = POS[c.ordinal()][0], y = POS[c.ordinal()][1] + scroll;
			if (mx >= x && mx < x + W && my >= y && my < y + HEAD) {
				dragging = c.ordinal();
				grabX = (int) mx - x;
				grabY = (int) my - y;
				return true;
			}
			y += HEAD;
			for (Module m : SORTED) {
				if (m.category != c) continue;
				if (in(mx, my, x, y)) {
					if (e.button() == 0) m.setEnabled(!m.enabled());
					else if (!OPEN.remove(m)) OPEN.add(m);
					return true;
				}
				y += ROW;
				if (!OPEN.contains(m)) continue;
				for (Setting s : m.settings) {
					if (in(mx, my, x, y)) {
						if (s.isSwitch() || s.isChoice()) {
							s.next();
						} else {
							sliding = s;
							slideX = x;
							slide(mx);
						}
						return true;
					}
					y += ROW;
				}
				if (in(mx, my, x, y)) {
					binding = m;
					return true;
				}
				y += ROW;
			}
		}
		return super.mouseClicked(e, twice);
	}

	private void slide(double mx) {
		sliding.set(sliding.min + (sliding.max - sliding.min) * (mx - slideX - 4) / (W - 8));
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (sliding != null) {
			slide(e.x());
			return true;
		}
		if (dragging >= 0) {
			POS[dragging][0] = Math.max(0, Math.min(width - W, (int) e.x() - grabX));
			POS[dragging][1] = Math.max(0, Math.min(height - HEAD, (int) e.y() - grabY - scroll));
			return true;
		}
		return super.mouseDragged(e, dx, dy);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sideways, double amount) {
		// Stops once the longest column's end is on screen.
		int lowest = Math.min(0, scroll + height - 20 - bottom);
		scroll = Math.max(lowest, Math.min(0, scroll + (int) (amount * 24)));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		dragging = -1;
		sliding = null;
		return super.mouseReleased(e);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (binding != null) {
			binding.key = e.key() == GLFW.GLFW_KEY_ESCAPE || e.key() == GLFW.GLFW_KEY_DELETE ? -1 : e.key();
			binding = null;
			return true;
		}
		if (e.key() == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			onClose();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void removed() {
		Client.save();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		// No blur, so you can still see the game.
	}
}
