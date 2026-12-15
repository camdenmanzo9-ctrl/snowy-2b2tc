package com.snowy.anarchy;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * One window: categories on the left, modules in the middle, settings on the right.
 * Click a name to see its settings, click its switch to turn it on. Typing searches.
 */
public final class ClickGui extends Screen {
	private static final int W = 440, H = 244, SIDE = 94, SET = 152, ROW = 18, PAD = 8;
	private static final int LIST_TOP = 34;
	private static final List<Module> SORTED = Client.MODULES.stream().sorted(Comparator.comparing(m -> m.name)).toList();

	private static Module.Category category = Module.Category.COMBAT;
	private static Module selected = SORTED.stream().filter(m -> m.category == category).findFirst().orElseThrow();

	/** The game only sends typed letters to a real text box, so this one sits behind the search bar. */
	private EditBox box;
	/** Picking a letter as a key also types that letter. This drops it. */
	private boolean skipLetter;
	private final Map<Object, Double> slides = new HashMap<>();
	private String search = "";
	private double scroll, shown;
	private Setting sliding;
	private Module binding;
	private long last = System.nanoTime();
	private double step;

	public ClickGui() {
		super(Component.literal("Snowy 2b2t"));
	}

	@Override
	protected void init() {
		box = new EditBox(font, left() + SIDE + 31, top() + PAD + 6, listWidth() - 28, 10, Component.literal("Search"));
		box.setMaxLength(20);
		box.setValue(search);
		box.setResponder(this::find);
		addWidget(box);
		setFocused(box);
	}

	private int left() {
		return (width - W) / 2;
	}

	private int top() {
		return (height - H) / 2;
	}

	private List<Module> list() {
		String find = search.toLowerCase();
		return SORTED.stream().filter(m -> find.isEmpty() ? m.category == category : m.name.toLowerCase().contains(find)).toList();
	}

	private int listHeight() {
		return H - LIST_TOP - PAD;
	}

	private double maxScroll() {
		return Math.max(0, list().size() * ROW - listHeight());
	}

	/** Moves smoothly between off (0) and on (1). */
	private double ease(Object what, boolean on) {
		double goal = on ? 1 : 0, now = slides.getOrDefault(what, goal);
		now += (goal - now) * step;
		slides.put(what, now);
		return now;
	}

	private static boolean in(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		long now = System.nanoTime();
		step = 1 - Math.exp(-(now - last) / 1e9 * 18);
		last = now;
		scroll = Math.max(0, Math.min(maxScroll(), scroll));
		shown += (scroll - shown) * step;

		int x = left(), y = top();
		g.fill(0, 0, width, height, 0x66000000);
		Look.round(g, x - 0.5, y - 0.5, W + 1, H + 1, 8.5, Look.LINE);
		Look.round(g, x, y, W, H, 8, Look.PANEL | 0xFF000000);
		g.fill(x + SIDE, y, x + SIDE + 1, y + H, Look.LINE);
		g.fill(x + W - SET, y, x + W - SET + 1, y + H, Look.LINE);
		sidebar(g, x, y, mx, my);
		modules(g, x + SIDE + 1 + PAD, y, mx, my);
		settings(g, x + W - SET + 12, y, mx, my);
	}

	private void sidebar(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
		Look.text(g, Look.SNOWFLAKE, x + 14, y + 14, Look.ICE, Look.Type.ICONS);
		Look.text(g, "Snowy", x + 31, y + 13, Look.WHITE, Look.Type.TITLE);
		int row = y + LIST_TOP;
		for (Module.Category c : Module.Category.values()) {
			boolean on = c == category && search.isEmpty();
			if (on) Look.round(g, x + PAD, row, SIDE - 2 * PAD, 20, 5, Look.RAISED);
			else if (in(mx, my, x + PAD, row, SIDE - 2 * PAD, 20)) Look.round(g, x + PAD, row, SIDE - 2 * PAD, 20, 5, Look.HOVER);
			Look.text(g, Look.icon(c), x + 14, row + 8, on ? Look.ICE : Look.DIM, Look.Type.ICONS);
			Look.text(g, title(c), x + 31, row + 6, on ? Look.WHITE : Look.TEXT, Look.Type.BOLD);
			row += 23;
		}
		long on = Client.MODULES.stream().filter(Module::enabled).count();
		Look.text(g, on + " on", x + 14, y + H - 17, Look.DIM, Look.Type.TEXT);
	}

	private static String title(Module.Category c) {
		return c == Module.Category.HUD ? "HUD" : c.name().charAt(0) + c.name().substring(1).toLowerCase();
	}

	private int listWidth() {
		return W - SIDE - SET - 2 * PAD - 1;
	}

	private void modules(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
		int w = listWidth();
		Look.round(g, x, y + PAD, w, 20, 5, Look.HOVER);
		Look.text(g, Look.SEARCH, x + 6, y + PAD + 8, Look.DIM, Look.Type.ICONS);
		boolean blink = System.currentTimeMillis() / 500 % 2 == 0;
		Look.text(g, search.isEmpty() ? "Type to search" : search, x + 22, y + PAD + 6, search.isEmpty() ? Look.DIM : Look.WHITE, Look.Type.TEXT);
		if (!search.isEmpty() && blink) {
			int end = x + 23 + Look.width(search, Look.Type.TEXT);
			g.fill(end, y + PAD + 5, end + 1, y + PAD + 15, Look.ICE);
		}

		List<Module> list = list();
		int from = y + LIST_TOP, to = from + listHeight();
		if (list.isEmpty()) Look.text(g, "No modules found", x + 8, from + 5, Look.DIM, Look.Type.TEXT);
		boolean inside = my >= from && my < to;
		g.enableScissor(x, from, x + w, to);
		int row = from - (int) Math.round(shown);
		for (Module m : list) {
			if (row + ROW > from && row < to) {
				double on = ease(m, m.enabled());
				if (m == selected) Look.round(g, x, row, w, ROW - 1, 5, Look.RAISED);
				else if (inside && in(mx, my, x, row, w, ROW)) Look.round(g, x, row, w, ROW - 1, 5, Look.HOVER);
				Look.text(g, m.name, x + 8, row + 5, Look.mix(Look.TEXT, Look.WHITE, on), Look.Type.TEXT);
				toggle(g, x + w - 26, row + 4, on);
			}
			row += ROW;
		}
		g.disableScissor();
		if (maxScroll() > 0) {
			double size = (double) listHeight() * listHeight() / (list.size() * ROW);
			double at = (listHeight() - size) * shown / maxScroll();
			Look.round(g, x + w + 2.5, from + at, 2, size, 1, Look.TRACK);
		}
	}

	private static void toggle(GuiGraphicsExtractor g, int x, int y, double on) {
		Look.round(g, x, y, 18, 9, 4.5, Look.mix(Look.TRACK, Look.ICE, on));
		Look.round(g, x + 1.5 + 9 * on, y + 1.5, 6, 6, 3, Look.mix(Look.DIM, 0xFF0E1013, on));
	}

	/** Where each setting starts, in order, with the key row last. */
	private int settingY(int index) {
		int y = top() + 32 + Look.wrap(selected.description, SET - 24).size() * 10 + 8;
		for (int i = 0; i < index; i++) y += rowHeight(selected.settings.get(i));
		return index == selected.settings.size() ? y + 6 : y;
	}

	private static int rowHeight(Setting s) {
		return s.isSwitch() || s.isChoice() ? 18 : 26;
	}

	private void settings(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
		int w = SET - 24;
		Look.text(g, selected.name, x, y + 13, Look.WHITE, Look.Type.TITLE);
		int line = y + 29;
		for (String s : Look.wrap(selected.description, w)) {
			Look.text(g, s, x, line, Look.DIM, Look.Type.TEXT);
			line += 10;
		}
		for (int i = 0; i < selected.settings.size(); i++) {
			Setting s = selected.settings.get(i);
			int row = settingY(i);
			Look.text(g, s.name, x, row + 4, Look.TEXT, Look.Type.TEXT);
			if (s.isSwitch()) {
				toggle(g, x + w - 18, row + 4, ease(s, s.on()));
			} else if (s.isChoice()) {
				chip(g, s.text(), x + w, row, in(mx, my, x, row, w, 18), Look.ICE);
			} else {
				Look.right(g, s.text(), x + w, row + 4, Look.WHITE, Look.Type.BOLD);
				double part = (s.get() - s.min) / (s.max - s.min);
				Look.round(g, x, row + 17, w, 3, 1.5, Look.TRACK);
				Look.round(g, x, row + 17, 3 + (w - 3) * part, 3, 1.5, Look.ICE);
				Look.round(g, x + (w - 7) * part, row + 15, 7, 7, 3.5, Look.WHITE);
			}
		}
		int row = settingY(selected.settings.size());
		g.fill(x, row - 4, x + w, row - 3, Look.LINE);
		Look.text(g, "Key", x, row + 5, Look.TEXT, Look.Type.TEXT);
		boolean waiting = binding == selected;
		chip(g, waiting ? "Press a key" : keyName(selected.key), x + w, row + 1, in(mx, my, x, row, w, 18), waiting ? Look.ICE : Look.WHITE);
	}

	private static void chip(GuiGraphicsExtractor g, String s, int right, int y, boolean over, int color) {
		int w = Look.width(s, Look.Type.BOLD) + 12;
		Look.round(g, right - w, y + 1, w, 15, 4, over ? Look.TRACK : Look.RAISED);
		Look.text(g, s, right - w + 6, y + 4, color, Look.Type.BOLD);
	}

	private static String keyName(int key) {
		return key < 0 ? "None" : InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		boolean used = click(e) || super.mouseClicked(e, twice);
		setFocused(box);
		return used;
	}

	private boolean click(MouseButtonEvent e) {
		double mx = e.x(), my = e.y();
		binding = null;
		int x = left(), y = top(), row = y + LIST_TOP;
		for (Module.Category c : Module.Category.values()) {
			if (in(mx, my, x + PAD, row, SIDE - 2 * PAD, 20)) {
				category = c;
				box.setValue("");
				scroll = shown = 0;
				selected = list().getFirst();
				return true;
			}
			row += 23;
		}
		int lx = x + SIDE + 1 + PAD, w = listWidth(), from = y + LIST_TOP;
		if (in(mx, my, lx, from, w, listHeight())) {
			int index = (int) ((my - from + Math.round(shown)) / ROW);
			List<Module> list = list();
			if (index < list.size()) {
				selected = list.get(index);
				if (e.button() == 0 && mx >= lx + w - 32) selected.setEnabled(!selected.enabled());
			}
			return true;
		}
		int sx = x + W - SET + 12, sw = SET - 24;
		for (int i = 0; i < selected.settings.size(); i++) {
			Setting s = selected.settings.get(i);
			if (!in(mx, my, sx - 4, settingY(i), sw + 8, rowHeight(s))) continue;
			if (s.isSwitch() || s.isChoice()) {
				s.next();
			} else {
				sliding = s;
				slide(mx);
			}
			return true;
		}
		if (in(mx, my, sx, settingY(selected.settings.size()), sw, 18)) {
			binding = selected;
			return true;
		}
		return false;
	}

	private void slide(double mx) {
		double part = (mx - (left() + W - SET + 12) - 3.5) / (SET - 24 - 7);
		sliding.set(sliding.min + (sliding.max - sliding.min) * part);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (sliding == null) return super.mouseDragged(e, dx, dy);
		slide(e.x());
		return true;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sideways, double amount) {
		scroll = Math.max(0, Math.min(maxScroll(), scroll - amount * ROW * 2));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		sliding = null;
		return super.mouseReleased(e);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (binding != null) {
			binding.key = e.key() == GLFW.GLFW_KEY_ESCAPE || e.key() == GLFW.GLFW_KEY_DELETE ? -1 : e.key();
			binding = null;
			skipLetter = true;
			return true;
		}
		skipLetter = false;
		if (e.key() == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			onClose();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		if (binding != null || skipLetter) return true;
		return super.charTyped(e);
	}

	private void find(String what) {
		search = what.strip();
		scroll = shown = 0;
		List<Module> list = list();
		if (!list.isEmpty() && !list.contains(selected)) selected = list.getFirst();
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
