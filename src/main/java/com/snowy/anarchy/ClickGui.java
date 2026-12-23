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
	/** The same for the settings side, when there are more than fit. */
	private double setScroll, setShown;
	private Setting sliding;
	/** Which of a color's two bars is being dragged. */
	private boolean shadeBar;
	private Module binding;
	private long last = System.nanoTime();
	private double step;
	/** Animation progress from 0 to 1: the window, the module list and the settings side. */
	private double open, page, panel;
	private boolean closing;
	/** Where the sliding highlights are right now. */
	private double navAt = category.ordinal(), pickAt = -1;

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
		return follow(what, on ? 1 : 0);
	}

	private double follow(Object what, double goal) {
		double now = slides.getOrDefault(what, goal);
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
		double seconds = Math.min(0.1, (now - last) / 1e9);
		step = 1 - Math.exp(-seconds * 16);
		open += ((closing ? 0 : 1) - open) * (1 - Math.exp(-seconds * (closing ? 26 : 16)));
		page += (1 - page) * step;
		panel += (1 - panel) * step;
		if (closing && open < 0.05) {
			super.onClose();
			return;
		}
		last = now;
		scroll = Math.max(0, Math.min(maxScroll(), scroll));
		shown += (scroll - shown) * step;
		setScroll = Math.max(0, Math.min(maxSetScroll(), setScroll));
		setShown += (setScroll - setShown) * step;

		int x = left(), y = top();
		Look.alpha = open;
		g.pose().pushMatrix();
		Look.fill(g, 0, 0, width, height, 0x66000000);
		g.pose().translate(0, (float) ((1 - open) * 10));
		Look.round(g, x - 0.5, y - 0.5, W + 1, H + 1, 8.5, Look.LINE);
		Look.round(g, x, y, W, H, 8, Look.PANEL | 0xFF000000);
		Look.fill(g, x + SIDE, y, x + SIDE + 1, y + H, Look.LINE);
		Look.fill(g, x + W - SET, y, x + W - SET + 1, y + H, Look.LINE);
		sidebar(g, x, y, mx, my);
		modules(g, x + SIDE + 1 + PAD, y, mx, my);
		Look.alpha = open * panel;
		g.pose().translate((float) ((1 - panel) * 8), 0);
		settings(g, x + W - SET + 12, y, mx, my);
		g.pose().popMatrix();
		Look.alpha = 1;
	}

	private void sidebar(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
		Look.text(g, Look.SNOWFLAKE, x + 14, y + 14, Look.ICE, Look.Type.ICONS);
		Look.text(g, "Snowy", x + 31, y + 13, Look.WHITE, Look.Type.TITLE);
		int row = y + LIST_TOP;
		navAt += (category.ordinal() - navAt) * step;
		Look.round(g, x + PAD, row + navAt * 23, SIDE - 2 * PAD, 20, 5, Look.fade(Look.RAISED, ease("nav pick", search.isEmpty())));
		for (Module.Category c : Module.Category.values()) {
			boolean on = c == category && search.isEmpty();
			double hover = ease("nav" + c, !on && in(mx, my, x + PAD, row, SIDE - 2 * PAD, 20)), lit = ease(c, on);
			Look.round(g, x + PAD, row, SIDE - 2 * PAD, 20, 5, Look.fade(Look.HOVER, hover));
			Look.text(g, Look.icon(c), x + 14, row + 8, Look.mix(Look.DIM, Look.ICE, lit), Look.Type.ICONS);
			Look.text(g, title(c), x + 31, row + 6, Look.mix(Look.TEXT, Look.WHITE, lit), Look.Type.BOLD);
			row += 23;
		}
		boolean allowed = Client.allowed(), running = Client.on && allowed;
		long on = Client.MODULES.stream().filter(Module::chosen).count();
		Look.text(g, running ? on + " on" : allowed ? "All off" : "2b2t only", x + 14, y + H - 17, Look.DIM, Look.Type.TEXT);
		toggle(g, x + SIDE - 26, y + H - 17, ease("power", running));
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
		if (blink) {
			int end = x + (search.isEmpty() ? 20 : 23 + Look.width(search, Look.Type.TEXT));
			Look.fill(g, end, y + PAD + 5, end + 1, y + PAD + 15, Look.ICE);
		}


		List<Module> list = list();
		int from = y + LIST_TOP, to = from + listHeight();
		if (list.isEmpty()) Look.text(g, "No modules found", x + 8, from + 5, Look.DIM, Look.Type.TEXT);
		boolean inside = my >= from && my < to;
		g.enableScissor(x, from, x + w, to);
		int row = from - (int) Math.round(shown), index = 0, picked = list.indexOf(selected);
		if (picked >= 0) {
			pickAt = pickAt < 0 ? picked : pickAt + (picked - pickAt) * step;
			Look.round(g, x, from - shown + pickAt * ROW, w, ROW - 1, 5, Look.RAISED);
		}
		for (Module m : list) {
			if (row + ROW > from && row < to) {
				double on = ease(m, m.chosen());
				double hover = ease("row" + m.name, m != selected && inside && in(mx, my, x, row, w, ROW));
				Look.round(g, x, row, w, ROW - 1, 5, Look.fade(Look.HOVER, hover));
				// Rows come in one after another from the top.
				double in = Math.max(0, Math.min(1, page * 1.6 - Math.max(0, index - shown / ROW) * 0.05));
				Look.alpha = open * in;
				Look.text(g, m.name, x + 8 + (int) Math.round((1 - in) * 8), row + 5, Look.mix(Look.TEXT, Look.WHITE, on), Look.Type.TEXT);
				toggle(g, x + w - 26, row + 4, on);
				Look.alpha = open;
			}
			row += ROW;
			index++;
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
		g.nextStratum(); // the game may reorder pieces, so this keeps the knob on top
		Look.round(g, x + 1.5 + 9 * on, y + 1.5, 6, 6, 3, Look.mix(Look.DIM, 0xFF0E1013, on));
	}

	/** Where each setting starts, in order, with the key row last. */
	private int settingY(int index) {
		int y = settingsTop() - (int) Math.round(setShown);
		for (int i = 0; i < index; i++) y += rowHeight(selected.settings.get(i));
		return index == selected.settings.size() ? y + 6 : y;
	}

	private int settingsTop() {
		return top() + 32 + Look.wrap(selected.description, SET - 24).size() * 10 + 8;
	}

	private double maxSetScroll() {
		int tall = 24;
		for (Setting s : selected.settings) tall += rowHeight(s);
		return Math.max(0, tall - (top() + H - 6 - settingsTop()));
	}

	private static int rowHeight(Setting s) {
		return s.isColor() ? 39 : s.isSwitch() || s.isChoice() ? 18 : 26;
	}

	private void settings(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
		int w = SET - 24;
		Look.text(g, selected.name, x, y + 13, Look.WHITE, Look.Type.TITLE);
		int line = y + 29;
		for (String s : Look.wrap(selected.description, w)) {
			Look.text(g, s, x, line, Look.DIM, Look.Type.TEXT);
			line += 10;
		}
		int from = settingsTop(), to = top() + H - 6;
		if (my < from || my >= to) my = -1000;
		g.enableScissor(x - 4, from, x + w + 4, to);
		for (int i = 0; i < selected.settings.size(); i++) {
			Setting s = selected.settings.get(i);
			int row = settingY(i);
			if (row + rowHeight(s) <= from || row >= to) continue;
			Look.text(g, s.name, x, row + 4, Look.TEXT, Look.Type.TEXT);
			if (s.isSwitch()) {
				toggle(g, x + w - 18, row + 4, ease(s, s.on()));
			} else if (s.isColor()) {
				colorBars(g, s, x, row, w);
			} else if (s.isChoice()) {
				chip(g, s.text(), x + w, row, in(mx, my, x, row, w, 18), Look.ICE);
			} else {
				Look.right(g, s.text(), x + w, row + 4, Look.WHITE, Look.Type.BOLD);
				double part = follow(s, (s.get() - s.min) / (s.max - s.min));
				Look.round(g, x, row + 17, w, 3, 1.5, Look.TRACK);
				Look.round(g, x, row + 17, 3 + (w - 3) * part, 3, 1.5, Look.ICE);
				g.nextStratum();
				Look.round(g, x + (w - 7) * part, row + 15, 7, 7, 3.5, Look.WHITE);
			}
		}
		int row = settingY(selected.settings.size());
		Look.fill(g, x, row - 4, x + w, row - 3, Look.LINE);
		Look.text(g, "Key", x, row + 5, Look.TEXT, Look.Type.TEXT);
		boolean waiting = binding == selected;
		chip(g, waiting ? "Press a key" : keyName(selected.key), x + w, row + 1, in(mx, my, x, row, w, 18), waiting ? Look.ICE : Look.WHITE);
		g.disableScissor();
		if (maxSetScroll() > 0) {
			double room = to - from, size = room * room / (room + maxSetScroll());
			Look.round(g, x + w + 6, from + (room - size) * setShown / maxSetScroll(), 2, size, 1, Look.TRACK);
		}
	}

	/** One bar picks the color, the other goes from white through it to black. */
	private static void colorBars(GuiGraphicsExtractor g, Setting s, int x, int row, int w) {
		Look.round(g, x + w - 18, row + 4, 18, 9, 4.5, Look.LINE);
		Look.round(g, x + w - 17, row + 5, 16, 7, 3.5, s.rgb());
		for (int i = 0; i < w; i += 2) {
			double at = i / (w - 2.0);
			Look.fill(g, x + i, row + 18, x + i + 2, row + 23, Setting.rgb(at, 0.5));
			Look.fill(g, x + i, row + 28, x + i + 2, row + 33, Setting.rgb(s.hue(), at));
		}
		g.nextStratum();
		Look.round(g, x + (w - 7) * s.hue(), row + 17, 7, 7, 3.5, Look.WHITE);
		Look.round(g, x + (w - 7) * s.shade(), row + 27, 7, 7, 3.5, Look.WHITE);
		g.nextStratum();
		Look.round(g, x + (w - 7) * s.hue() + 1.5, row + 18.5, 4, 4, 2, Setting.rgb(s.hue(), 0.5));
		Look.round(g, x + (w - 7) * s.shade() + 1.5, row + 28.5, 4, 4, 2, s.rgb());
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
				if (c != category || !search.isEmpty()) page = 0;
				category = c;
				box.setValue("");
				scroll = shown = 0;
				pickAt = -1;
				select(list().getFirst());
				return true;
			}
			row += 23;
		}
		if (in(mx, my, x + PAD, y + H - 22, SIDE - 2 * PAD, 18)) {
			if (Client.allowed()) Client.flip();
			return true;
		}
		int lx = x + SIDE + 1 + PAD, w = listWidth(), from = y + LIST_TOP;
		if (in(mx, my, lx, from, w, listHeight())) {
			int index = (int) ((my - from + Math.round(shown)) / ROW);
			List<Module> list = list();
			if (index < list.size()) {
				select(list.get(index));
				if (e.button() == 0 && mx >= lx + w - 32) selected.setEnabled(!selected.chosen());
			}
			return true;
		}
		int sx = x + W - SET + 12, sw = SET - 24;
		if (my < settingsTop() || my >= y + H - 6) return false;
		for (int i = 0; i < selected.settings.size(); i++) {
			Setting s = selected.settings.get(i);
			if (!in(mx, my, sx - 4, settingY(i), sw + 8, rowHeight(s))) continue;
			if (s.isSwitch() || s.isChoice()) {
				s.next();
			} else {
				sliding = s;
				shadeBar = my >= settingY(i) + 25.5;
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
		if (sliding.isColor()) {
			sliding.setColor(shadeBar ? sliding.hue() : part, shadeBar ? part : sliding.shade());
			return;
		}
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
		if (mx >= left() + W - SET) setScroll = Math.max(0, Math.min(maxSetScroll(), setScroll - amount * ROW * 2));
		else scroll = Math.max(0, Math.min(maxScroll(), scroll - amount * ROW * 2));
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

	private void select(Module m) {
		if (m != selected) panel = setScroll = setShown = 0;
		selected = m;
	}

	private void find(String what) {
		search = what.strip();
		scroll = shown = 0;
		List<Module> list = list();
		pickAt = -1;
		if (!list.isEmpty() && !list.contains(selected)) select(list.getFirst());
	}

	/** Fades out first. */
	@Override
	public void onClose() {
		closing = true;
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
