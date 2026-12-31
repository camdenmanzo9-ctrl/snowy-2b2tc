package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
 * The menu: tabs down the left, a grid of cards in the middle, and a panel that slides in from the
 * right holding one card's settings. The switch on a card turns it on and off, and clicking the
 * rest of the card opens its settings. Typing searches, or names a new waypoint or profile in
 * those two tabs.
 */
public final class ClickGui extends Screen {
	private enum Tab {
		ALL("All"), ACTIVE("Active"), COMBAT("Combat", Module.Category.COMBAT), PLAYER("Player", Module.Category.PLAYER),
		RENDER("Render", Module.Category.RENDER), VISUALS("Visuals", Module.Category.VISUALS), HUD("HUD", Module.Category.HUD),
		WAYPOINTS("Waypoints"), PROFILES("Profiles");

		final String title;
		final Module.Category category;

		Tab(String title) {
			this(title, null);
		}

		Tab(String title, Module.Category category) {
			this.title = title;
			this.category = category;
		}

		String icon() {
			if (category != null) return Look.icon(category);
			return switch (this) {
				case ALL -> Look.GRID;
				case ACTIVE -> Look.BOLT;
				case WAYPOINTS -> Look.PIN;
				default -> Look.STACK;
			};
		}

		/** These two hold things you name yourself, so typing there makes a new one. */
		boolean naming() {
			return this == WAYPOINTS || this == PROFILES;
		}

		static String titleOf(Module.Category c) {
			for (Tab t : values()) if (t.category == c) return t.title;
			return c.name();
		}
	}

	/** One thing in the grid: a card holding a module, waypoint or profile, or a category heading. */
	private record Slot(Object what, int x, int y, int w, int h) {
		boolean heading() {
			return what instanceof String;
		}
	}

	static final int MAX_W = 580, MAX_H = 320, SIDE = 124, HEAD = 32, FOOT = 21, PAD = 10;
	static final int CARD_H = 39, GAP = 6, NARROWEST_CARD = 132, DRAWER = 158, HEADING = 19, TAB = 23;
	private static final int PANE = DRAWER - 26;

	private static final List<Module> SORTED = Client.MODULES.stream().sorted(Comparator.comparing(m -> m.name)).toList();
	private static final Pattern WITH_SPOT = Pattern.compile("(.+?)\\s+(-?\\d{1,8})\\s+(-?\\d{1,8})");

	private static Tab tab = Tab.ALL;

	/** The game only sends typed letters to a real text box, so this one sits behind the search bar. */
	private EditBox box;
	/** Picking a letter as a key also types that letter. This drops it. */
	private boolean skipLetter;
	private final Map<Object, Double> slides = new HashMap<>();
	private String search = "";
	/** What the settings panel is showing: a Module, Waypoint or Profile, or null when it's closed. */
	private Object picked;
	private double scroll, shown, setScroll, setShown;
	private Setting sliding;
	/** Which of a color's two bars is being dragged. */
	private boolean shadeBar;
	/** True while waiting for the key to give whatever the panel is showing. */
	private boolean binding;
	/** What Delete was clicked on once. The second click really deletes it. */
	private Object sure;
	private long last = System.nanoTime();
	private double step;
	/** Animation progress from 0 to 1: the window, the cards coming in, and the settings panel. */
	private double opened, page, panel;
	private boolean closing;
	private int contentHeight;

	public ClickGui() {
		super(Component.literal("Snowy 2b2t"));
	}

	@Override
	protected void init() {
		box = new EditBox(font, left() + SIDE + PAD + 20, top() + 11, searchWidth() - 26, 10, Component.literal("Search"));
		box.setMaxLength(32);
		box.setValue(search);
		box.setResponder(this::find);
		addWidget(box);
		if (!opened()) Client.CUSTOM_SKIN.rescan();
		setFocused(box);
		if (picked != null && !(picked instanceof Module) && !list().contains(picked)) picked = null; // another server, or deleted
	}

	/** False the first time this menu sets itself up, true when it's only been resized. */
	private boolean opened() {
		return opened > 0;
	}

	private int w() {
		return Math.min(MAX_W, width - 20);
	}

	private int h() {
		return Math.min(MAX_H, height - 20);
	}

	private int left() {
		return (width - w()) / 2;
	}

	private int top() {
		return (height - h()) / 2;
	}

	/** How far apart the tabs are. They squeeze together a little on small screens. */
	private int tabStep() {
		return Math.min(TAB, (h() - HEAD - FOOT - PAD - 6) / Tab.values().length);
	}

	private int gridX() {
		return left() + SIDE + PAD;
	}

	private int gridTop() {
		return top() + HEAD + PAD;
	}

	private int gridWidth() {
		return w() - SIDE - PAD * 2;
	}

	private int gridHeight() {
		return h() - HEAD - FOOT - PAD;
	}

	private int searchWidth() {
		return w() - SIDE - PAD * 2 - 24;
	}

	private int drawerX() {
		return left() + w() - DRAWER;
	}

	private int paneX() {
		return drawerX() + 13;
	}

	private int columns() {
		return Math.max(1, (gridWidth() + GAP) / (NARROWEST_CARD + GAP));
	}

	private int cardWidth() {
		int columns = columns();
		return (gridWidth() - GAP * (columns - 1)) / columns;
	}

	private List<?> list() {
		if (tab == Tab.WAYPOINTS) return Places.list();
		if (tab == Tab.PROFILES) return Profile.ALL;
		String find = search.toLowerCase();
		if (!find.isEmpty()) {
			return SORTED.stream().filter(m -> m.name.toLowerCase().contains(find) || m.description.toLowerCase().contains(find)).toList();
		}
		if (tab == Tab.ALL) return SORTED;
		return SORTED.stream().filter(m -> tab == Tab.ACTIVE ? m.enabled() : m.category == tab.category).toList();
	}

	/** Where every card and heading sits, measured from the top of the grid before scrolling. */
	private List<Slot> layout() {
		List<Slot> slots = new ArrayList<>();
		int columns = columns(), cw = cardWidth(), y = 0;
		if (tab == Tab.ALL && search.isEmpty()) {
			for (Module.Category c : Module.Category.values()) {
				List<Module> in = SORTED.stream().filter(m -> m.category == c).toList();
				if (in.isEmpty()) continue;
				slots.add(new Slot(Tab.titleOf(c), 0, y, gridWidth(), HEADING));
				y += HEADING;
				y = cards(slots, in, y, columns, cw) + 8;
			}
			y -= 8;
		} else {
			y = cards(slots, list(), y, columns, cw);
		}
		contentHeight = Math.max(0, y);
		return slots;
	}

	private static int cards(List<Slot> slots, List<?> all, int y, int columns, int cw) {
		for (int i = 0; i < all.size(); i++) {
			slots.add(new Slot(all.get(i), i % columns * (cw + GAP), y + i / columns * (CARD_H + GAP), cw, CARD_H));
		}
		return all.isEmpty() ? y : y + ((all.size() + columns - 1) / columns) * (CARD_H + GAP) - GAP;
	}

	private double maxScroll() {
		return Math.max(0, contentHeight - gridHeight());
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

	private static boolean in(double mx, double my, double x, double y, double w, double h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		long now = System.nanoTime();
		double seconds = Math.min(0.1, (now - last) / 1e9);
		last = now;
		step = 1 - Math.exp(-seconds * 16);
		opened += ((closing ? 0 : 1) - opened) * (1 - Math.exp(-seconds * (closing ? 26 : 15)));
		page += (1 - page) * step;
		panel += ((picked != null ? 1 : 0) - panel) * (1 - Math.exp(-seconds * 20));
		if (closing && opened < 0.05) {
			super.onClose();
			return;
		}
		List<Slot> slots = layout();
		scroll = Math.max(0, Math.min(maxScroll(), scroll));
		shown += (scroll - shown) * step;
		setScroll = Math.max(0, Math.min(maxSetScroll(), setScroll));
		setShown += (setScroll - setShown) * step;

		int x = left(), y = top();
		Look.alpha = opened;
		g.pose().pushMatrix();
		Look.fill(g, 0, 0, width, height, 0x80000000);
		g.pose().translate(0, (float) ((1 - opened) * 12));
		Look.glow(g, x, y, w(), h(), 13, 1.6);
		Look.round(g, x, y, w(), h(), 13, Look.fade(Look.ICE, 0.9));
		Look.sky(g, x + 1.5, y + 1.5, w() - 3, h() - 3);
		shootingStars(g);
		header(g, mx, my);
		tabs(g, mx, my);
		grid(g, slots, mx, my);
		footer(g, mx, my);
		drawer(g, mx, my);
		g.pose().popMatrix();
		Look.alpha = 1;
	}

	/** Every few seconds a star streaks across the top of the sky. */
	private void shootingStars(GuiGraphicsExtractor g) {
		long time = System.currentTimeMillis();
		long cycle = time / 4200;
		double p = (time % 4200) / 1400.0;
		if (p >= 1) return;
		java.util.Random r = new java.util.Random(cycle * 7919);
		double sx = left() + w() * (0.4 + 0.55 * r.nextDouble()), sy = top() + 8 + r.nextDouble() * h() * 0.25;
		double run = 70 + r.nextDouble() * 50, hx = sx - run * p, hy = sy + run * 0.45 * p;
		double fade = Math.sin(Math.PI * p);
		g.enableScissor(left() + 3, top() + 3, left() + w() - 3, top() + h() - 3);
		for (int i = 0; i < 14; i++) {
			double back = i * 2.2;
			Look.rect(g, hx + back, hy - back * 0.45, i == 0 ? 2 : 1.5, i == 0 ? 2 : 1, Look.fade(0xFFF2ECFF, fade * (1 - i / 14.0)));
		}
		g.disableScissor();
	}

	private void header(GuiGraphicsExtractor g, int mx, int my) {
		int x = left(), y = top();
		Look.text(g, Look.SNOWFLAKE, x + 16, y + 13, Look.ICE, Look.Type.ICONS);
		Look.text(g, "SNOWY", x + 33, y + 11, Look.WHITE, Look.Type.TITLE);
		int sx = gridX(), sw = searchWidth();
		boolean naming = tab.naming();
		Look.glass(g, sx, y + 8, sw, 18, 9, Look.fade(Look.ICE, 0.45), Look.GLASS);
		Look.text(g, naming ? "+" : Look.SEARCH, sx + 8, y + (naming ? 13 : 14), Look.ICE, naming ? Look.Type.BOLD : Look.Type.ICONS);
		String hint = tab == Tab.WAYPOINTS ? "Name it, Enter saves this spot"
				: tab == Tab.PROFILES ? "Name it, Enter saves what's on" : "Search features...";
		String text = search.isEmpty() ? hint : search;
		Look.text(g, Look.fit(text, Look.Type.TEXT, sw - 32), sx + 22, y + 13, search.isEmpty() ? Look.FAINT : Look.WHITE, Look.Type.TEXT);
		if (System.currentTimeMillis() / 500 % 2 == 0) {
			Look.rect(g, sx + 23 + (search.isEmpty() ? 0 : Look.width(search, Look.Type.TEXT)), y + 12, 1, 10, Look.ICE);
		}
		boolean over = in(mx, my, x + w() - 29, y + 8, 20, 18);
		Look.glass(g, x + w() - 29, y + 8, 20, 18, 7, Look.fade(Look.ICE, over ? 0.9 : 0.45), Look.GLASS);
		Look.text(g, Look.CLOSE, x + w() - 23, y + 13, over ? Look.WHITE : Look.DIM, Look.Type.ICONS);
	}

	/** Glass buttons down the left: icon, a thin line, the name and an arrow. */
	private void tabs(GuiGraphicsExtractor g, int mx, int my) {
		int bx = left() + 10, bw = SIDE - 18, bh = tabStep() - 4, row = top() + HEAD + PAD;
		boolean searching = !tab.naming() && !search.isEmpty();
		for (Tab t : Tab.values()) {
			boolean on = t == tab && !searching;
			double lit = ease(t, on), hover = ease("tab" + t, in(mx, my, bx, row, bw, bh));
			Look.glow(g, bx, row, bw, bh, 7, lit);
			Look.glass(g, bx, row, bw, bh, 7, Look.fade(Look.ICE, 0.3 + 0.6 * Math.max(lit, hover * 0.6)),
					Look.mix(Look.GLASS, Look.GLASS_LIT, Math.max(lit, hover * 0.5)));
			Look.text(g, t.icon(), bx + 6, row + bh / 2 - 6, Look.mix(Look.DIM, Look.ICE, Math.max(lit, hover)), Look.Type.ICONS);
			Look.rect(g, bx + 21, row + 4, 0.6, bh - 8, Look.fade(Look.ICE, 0.5));
			Look.text(g, t.title, bx + 27, row + bh / 2 - 4, Look.mix(Look.TEXT, Look.WHITE, lit), on ? Look.Type.BOLD : Look.Type.TEXT);
			Look.text(g, Look.NEXT, bx + bw - 13 + (int) Math.round(hover * 1.5), row + bh / 2 - 6, Look.mix(Look.FAINT, Look.ICE, Math.max(lit, hover)), Look.Type.ICONS);
			row += tabStep();
		}
	}

	private static String name(Object o) {
		return o instanceof Module m ? m.name : o instanceof Places.Waypoint w ? w.name : ((Profile) o).name;
	}

	private static boolean on(Object o) {
		return o instanceof Module m ? m.enabled() : o instanceof Places.Waypoint w ? w.shown : ((Profile) o).active();
	}

	private static String about(Object o) {
		if (o instanceof Module m) return m.description;
		if (o instanceof Places.Waypoint w) {
			return w.world + " " + w.x + " " + w.y + " " + w.z + (w.distance() < 0 ? "" : ", " + Places.far(w.distance()) + " away");
		}
		Profile p = (Profile) o;
		return p.on.size() + (p.on.size() == 1 ? " module" : " modules") + " saved. Click its switch to turn on just those.";
	}

	private void grid(GuiGraphicsExtractor g, List<Slot> slots, int mx, int my) {
		int gx = gridX(), from = gridTop(), to = from + gridHeight();
		if (slots.isEmpty()) {
			String none = tab == Tab.WAYPOINTS ? "No waypoints here yet" : tab == Tab.PROFILES ? "No profiles yet"
					: tab == Tab.ACTIVE && search.isEmpty() ? "Nothing is on" : "Nothing matches that";
			Look.text(g, none, gx + 2, from + 4, Look.FAINT, Look.Type.TEXT);
			return;
		}
		boolean inside = my >= from && my < to && mx < (picked != null ? drawerX() : left() + w());
		g.enableScissor(gx - 3, from, gx + gridWidth() + 7, to);
		for (Slot s : slots) {
			int sy = from + s.y() - (int) Math.round(shown), sx = gx + s.x();
			if (sy + s.h() <= from || sy >= to) continue;
			// Cards come in one after another from the top.
			double in = Math.max(0, Math.min(1, page * 1.7 - Math.max(0, s.y() - shown) / 900.0));
			Look.alpha = opened * in;
			if (s.heading()) heading(g, (String) s.what(), sx, sy, s.w());
			else card(g, s, sx, sy, inside && in(mx, my, sx, sy, s.w(), s.h()), mx, my);
			Look.alpha = opened;
		}
		g.disableScissor();
		if (maxScroll() > 0) {
			double room = gridHeight(), size = room * room / contentHeight;
			Look.round(g, gx + gridWidth() + 4, from + (room - size) * shown / maxScroll(), 2, size, 1, Look.TRACK);
		}
	}

	private static void heading(GuiGraphicsExtractor g, String title, int x, int y, int w) {
		int on = 0, all = 0;
		for (Module m : Client.MODULES) {
			if (!Tab.titleOf(m.category).equals(title)) continue;
			all++;
			if (m.enabled()) on++;
		}
		Look.text(g, title.toUpperCase(java.util.Locale.ROOT), x + 1, y + 6, Look.TEXT, Look.Type.BOLD);
		String count = on + "/" + all;
		int from = x + 6 + Look.width(title.toUpperCase(java.util.Locale.ROOT), Look.Type.BOLD);
		Look.rect(g, from, y + 10, w - 10 - Look.width(count, Look.Type.TEXT) - (from - x), 0.6, Look.fade(Look.ICE, 0.35));
		Look.right(g, count, x + w - 1, y + 6, on > 0 ? Look.ICE : Look.FAINT, Look.Type.TEXT);
	}

	private void card(GuiGraphicsExtractor g, Slot s, int x, int y, boolean over, int mx, int my) {
		Object o = s.what();
		int w = s.w();
		int id = System.identityHashCode(o);
		boolean lit = on(o);
		double onNow = ease(o, lit), hover = ease("card" + id, over), open = ease("open" + id, o == picked);
		double lift = Math.max(hover * 0.7, open);
		Look.glow(g, x, y, w, s.h(), 8, onNow * 0.6);
		Look.glass(g, x, y, w, s.h(), 8, Look.fade(Look.ICE, 0.22 + 0.5 * Math.max(onNow, lift)), Look.mix(Look.GLASS, Look.GLASS_LIT, lift));
		int text = w - 20 - (int) Look.SWITCH_W - 8;
		Look.text(g, Look.fit(name(o), Look.Type.BOLD, text), x + 10, y + 7,
				Look.mix(Look.DIM, Look.WHITE, Math.max(onNow, Math.max(hover, open) * 0.7)), Look.Type.BOLD);
		List<String> lines = Look.wrap(about(o), text);
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			String line = i == 1 && lines.size() > 2 ? Look.fit(lines.get(1) + " " + lines.get(2), Look.Type.TEXT, text) : lines.get(i);
			Look.text(g, line, x + 10, y + 18 + i * 9, Look.FAINT, Look.Type.TEXT);
		}
		boolean overSwitch = over && in(mx, my, switchX(s) - 5, y, Look.SWITCH_W + 10, s.h());
		Look.toggle(g, switchX(s), y + (s.h() - Look.SWITCH_H) / 2, Math.max(onNow, overSwitch && !lit ? 0.14 : 0));
	}

	private double switchX(Slot s) {
		return gridX() + s.x() + s.w() - 10 - Look.SWITCH_W;
	}

	private void footer(GuiGraphicsExtractor g, int mx, int my) {
		int x = left(), y = top() + h() - FOOT;
		boolean overStyle = overTheme(mx, my);
		Look.glass(g, x + 10, y + 3, SIDE - 18, 15, 7.5, Look.fade(Look.ICE, overStyle ? 0.9 : 0.4), Look.GLASS);
		Look.round(g, x + 16, y + 7, 7, 7, 3.5, Look.ICE);
		Look.text(g, Look.style.name(), x + 27, y + 6, overStyle ? Look.WHITE : Look.TEXT, Look.Type.TEXT);
		Look.text(g, Look.NEXT, x + SIDE - 21 + (overStyle ? 1 : 0), y + 4, overStyle ? Look.ICE : Look.FAINT, Look.Type.ICONS);
		Look.text(g, "Right Shift closes", gridX(), y + 6, Look.DIM, Look.Type.TEXT);
		int on = 0;
		for (Module m : Client.MODULES) if (m.enabled() && !keepsLook(m)) on++;
		String count = on + " on";
		Look.right(g, count, x + w() - 82, y + 7, on > 0 ? Look.ICE : Look.FAINT, Look.Type.TEXT);
		boolean over = overAllOff(mx, my);
		Look.glass(g, x + w() - 74, y + 3, 64, 15, 7.5, Look.fade(over ? Look.BAD : Look.ICE, over ? 0.9 : 0.4), Look.GLASS);
		Look.text(g, Look.POWER, x + w() - 66, y + 6, over ? Look.BAD : Look.DIM, Look.Type.ICONS);
		Look.text(g, "Turn all off", x + w() - 53, y + 6, over ? Look.WHITE : Look.DIM, Look.Type.TEXT);
	}

	/** The HUD, theme and skin only change how things look, so Turn all off leaves them alone. */
	private static boolean keepsLook(Module m) {
		return m.category == Module.Category.HUD || m == Client.THEME || m == Client.CUSTOM_SKIN;
	}

	private boolean overTheme(double mx, double my) {
		return in(mx, my, left() + 10, top() + h() - FOOT + 3, SIDE - 18, 15);
	}

	private boolean overAllOff(double mx, double my) {
		return in(mx, my, left() + w() - 74, top() + h() - FOOT + 3, 64, 15);
	}

	private List<Setting> settings() {
		return picked instanceof Module m ? m.settings : List.of();
	}

	private boolean hasKey() {
		return picked instanceof Module || picked instanceof Profile;
	}

	private List<String> actions() {
		if (picked instanceof Profile) return List.of("Save over it", "Delete");
		return picked instanceof Places.Waypoint ? List.of("Delete") : List.of();
	}

	private int settingsTop() {
		return top() + HEAD + 30 + Look.wrap(picked == null ? "" : about(picked), PANE).size() * 9;
	}

	/** Where each setting starts, in order, with the key row last. */
	private int settingY(int index) {
		int y = settingsTop() - (int) Math.round(setShown);
		for (int i = 0; i < index; i++) y += rowHeight(settings().get(i));
		return y;
	}

	private int actionY(int index) {
		return settingY(settings().size()) + (hasKey() ? 24 : 0) + index * 22;
	}

	private double maxSetScroll() {
		if (picked == null) return 0;
		int end = actionY(actions().size()) + (int) Math.round(setShown);
		return Math.max(0, end - (top() + h() - FOOT - 8));
	}

	private static int rowHeight(Setting s) {
		return s.isColor() ? 40 : s.isSwitch() || s.isChoice() ? 19 : 27;
	}

	/** The settings panel that slides over the right of the grid. */
	private void drawer(GuiGraphicsExtractor g, int mx, int my) {
		if (panel < 0.01 || picked == null) return;
		int x = drawerX(), y = top() + HEAD, tall = h() - HEAD - FOOT, w = PANE, px = paneX();
		g.nextStratum();
		Look.alpha = opened * panel;
		g.pose().pushMatrix();
		g.pose().translate((float) ((1 - panel) * DRAWER), 0);
		Look.glow(g, x, y, DRAWER - 8, tall, 10, 0.8);
		Look.glass(g, x, y, DRAWER - 8, tall, 10, Look.fade(Look.ICE, 0.7), 0xF5130C2C);
		boolean back = in(mx, my, x + 6, y + 6, 18, 16) && panel > 0.6;
		Look.round(g, x + 6, y + 6, 18, 16, 6, Look.fade(Look.GLASS_LIT, ease("back", back)));
		Look.text(g, Look.BACK, x + 11, y + 9, back ? Look.WHITE : Look.FAINT, Look.Type.ICONS);
		Look.text(g, Look.fit(name(picked), Look.Type.TITLE, w - 26), x + 28, y + 8, Look.WHITE, Look.Type.TITLE);
		int line = y + 24;
		for (String s : Look.wrap(about(picked), w)) {
			Look.text(g, s, px, line, Look.DIM, Look.Type.TEXT);
			line += 9;
		}
		int from = settingsTop(), to = top() + h() - FOOT - 8;
		if (my < from || my >= to) my = -1000;
		g.enableScissor(px - 5, from, px + w + 6, to);
		List<Setting> all = settings();
		for (int i = 0; i < all.size(); i++) {
			Setting s = all.get(i);
			int row = settingY(i);
			if (row + rowHeight(s) <= from || row >= to) continue;
			Look.text(g, Look.fit(s.name, Look.Type.TEXT, w - 42), px, row + 4, Look.TEXT, Look.Type.TEXT);
			if (s.isSwitch()) {
				Look.toggle(g, px + w - Look.SWITCH_W, row + 2, ease(s, s.on()));
			} else if (s.isColor()) {
				colorBars(g, s, px, row, w);
			} else if (s.isChoice()) {
				Look.right(g, s.text(), px + w, row + 4, in(mx, my, px, row, w, 19) ? Look.WHITE : Look.ICE, Look.Type.BOLD);
			} else {
				Look.right(g, s.text(), px + w, row + 4, Look.WHITE, Look.Type.BOLD);
				double part = follow(s, (s.get() - s.min) / (s.max - s.min));
				Look.rect(g, px, row + 18, w, 1.3, Look.TRACK);
				Look.rect(g, px, row + 18, 2 + (w - 5) * part, 1.3, Look.ICE);
				g.nextStratum(); // the game may reorder pieces, so this keeps the handle on top
				Look.slant(g, px + (w - 5) * part, row + 15.3, 3, 6.7, Look.WHITE);
			}
		}
		if (hasKey()) {
			int row = settingY(all.size()), key = picked instanceof Module m ? m.key : ((Profile) picked).key;
			boolean over = in(mx, my, px, row, w, 19);
			Look.text(g, "Key", px, row + 4, Look.TEXT, Look.Type.TEXT);
			Look.right(g, binding ? "Press a key" : keyName(key), px + w, row + 4, binding || over ? Look.ICE : Look.WHITE, Look.Type.BOLD);
		}
		List<String> actions = actions();
		for (int i = 0; i < actions.size(); i++) {
			String text = actions.get(i);
			boolean delete = text.equals("Delete");
			if (delete && sure == picked) text = "Click again to delete";
			int row = actionY(i);
			Look.glass(g, px, row, w, 18, 6, Look.fade(delete ? Look.BAD : Look.ICE, in(mx, my, px, row, w, 18) ? 0.9 : 0.4), Look.GLASS);
			Look.text(g, Look.fit(text, Look.Type.BOLD, w - 8), px + (w - Look.width(text, Look.Type.BOLD)) / 2, row + 5,
					delete ? Look.BAD : Look.WHITE, Look.Type.BOLD);
		}
		g.disableScissor();
		if (maxSetScroll() > 0) {
			double room = to - from, size = room * room / (room + maxSetScroll());
			Look.round(g, px + w + 3, from + (room - size) * setShown / maxSetScroll(), 2, size, 1, Look.TRACK);
		}
		g.pose().popMatrix();
		Look.alpha = opened;
	}

	/** One bar picks the color, the other goes from white through it to black. */
	private static void colorBars(GuiGraphicsExtractor g, Setting s, int x, int row, int w) {
		Look.round(g, x + w - 18, row + 4, 18, 9, 4.5, Look.TRACK);
		Look.round(g, x + w - 17, row + 5, 16, 7, 3.5, s.rgb());
		for (int i = 0; i < w; i += 2) {
			double at = i / (w - 2.0);
			Look.fill(g, x + i, row + 18, x + i + 2, row + 22, Setting.rgb(at, 0.5));
			Look.fill(g, x + i, row + 29, x + i + 2, row + 33, Setting.rgb(s.hue(), at));
		}
		g.nextStratum();
		Look.slant(g, x + (w - 5) * s.hue() - 0.7, row + 15.5, 4.4, 9, 0xFF0B1117);
		Look.slant(g, x + (w - 5) * s.shade() - 0.7, row + 26.5, 4.4, 9, 0xFF0B1117);
		g.nextStratum();
		Look.slant(g, x + (w - 5) * s.hue(), row + 16, 3, 8, Look.WHITE);
		Look.slant(g, x + (w - 5) * s.shade(), row + 27, 3, 8, Look.WHITE);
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
		binding = false;
		Object asked = sure;
		sure = null;
		int x = left(), y = top();
		if (in(mx, my, x + w() - 29, y + 8, 20, 18)) {
			onClose();
			return true;
		}
		if (overTheme(mx, my)) {
			Client.THEME.setEnabled(true);
			Client.THEME.style.next();
			Client.THEME.tick();
			return true;
		}
		if (overAllOff(mx, my)) {
			for (Module m : Client.MODULES) if (!keepsLook(m)) m.setEnabled(false);
			Client.save();
			return true;
		}
		if (picked != null && mx >= drawerX() && my >= y + HEAD && my < y + h() - FOOT) return drawerClick(mx, my);
		int row = top() + HEAD + PAD;
		for (Tab t : Tab.values()) {
			if (!in(mx, my, x + 10, row + t.ordinal() * tabStep(), SIDE - 18, tabStep() - 4)) continue;
			if (t != tab || !search.isEmpty()) page = 0;
			tab = t;
			box.setValue("");
			scroll = shown = 0;
			show(null);
			return true;
		}
		if (in(mx, my, gridX() - 3, gridTop(), gridWidth() + 7, gridHeight())) {
			for (Slot s : layout()) {
				int sy = gridTop() + s.y() - (int) Math.round(shown), sx = gridX() + s.x();
				if (s.heading() || !in(mx, my, sx, sy, s.w(), s.h())) continue;
				if (e.button() == 0 && in(mx, my, switchX(s) - 5, sy, Look.SWITCH_W + 10, s.h())) flip(s.what());
				else show(s.what());
				return true;
			}
			return true;
		}
		return false;
	}

	private boolean drawerClick(double mx, double my) {
		int px = paneX(), w = PANE;
		if (in(mx, my, drawerX() + 6, top() + HEAD + 6, 18, 16)) {
			show(null);
			return true;
		}
		if (my < settingsTop() || my >= top() + h() - FOOT - 8) return true;
		List<Setting> all = settings();
		for (int i = 0; i < all.size(); i++) {
			Setting s = all.get(i);
			if (!in(mx, my, px - 5, settingY(i), w + 10, rowHeight(s))) continue;
			if (s.isSwitch() || s.isChoice()) {
				s.next();
			} else {
				sliding = s;
				shadeBar = my >= settingY(i) + 25.5;
				slide(mx);
			}
			return true;
		}
		if (hasKey() && in(mx, my, px, settingY(all.size()), w, 19)) {
			binding = true;
			return true;
		}
		List<String> actions = actions();
		for (int i = 0; i < actions.size(); i++) {
			if (!in(mx, my, px, actionY(i), w, 18)) continue;
			if (!actions.get(i).equals("Delete")) ((Profile) picked).copy();
			else if (sure != picked) sure = picked;
			else delete();
			return true;
		}
		return true;
	}

	private static void flip(Object o) {
		if (o instanceof Module m) m.setEnabled(!m.enabled());
		if (o instanceof Profile p) p.use();
		if (o instanceof Places.Waypoint w) {
			w.shown = !w.shown;
			Places.save();
		}
	}

	private void delete() {
		if (picked instanceof Places.Waypoint w) Places.delete(w);
		else Profile.ALL.remove(picked);
		show(null);
	}

	/** Enter in the Waypoints or Profiles tab. */
	private void create() {
		String name = search;
		if (name.isEmpty()) return;
		if (tab == Tab.PROFILES) {
			show(Profile.save(name));
		} else {
			Matcher m = WITH_SPOT.matcher(name);
			var me = Module.mc.player.blockPosition();
			show(m.matches() ? Places.add(m.group(1), "spot", Integer.parseInt(m.group(2)), me.getY(), Integer.parseInt(m.group(3)))
					: Places.add(name, "spot", me.getX(), me.getY(), me.getZ()));
		}
		box.setValue("");
	}

	private void slide(double mx) {
		double part = (mx - paneX() - 2.5) / (PANE - 5);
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
		if (picked != null && mx >= drawerX()) setScroll = Math.max(0, Math.min(maxSetScroll(), setScroll - amount * 20));
		else scroll = Math.max(0, Math.min(maxScroll(), scroll - amount * 26));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		sliding = null;
		return super.mouseReleased(e);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (binding) {
			int key = e.key() == GLFW.GLFW_KEY_ESCAPE || e.key() == GLFW.GLFW_KEY_DELETE ? -1 : e.key();
			if (picked instanceof Module m) m.key = key;
			else if (picked instanceof Profile p) p.key = key;
			binding = false;
			skipLetter = true;
			return true;
		}
		skipLetter = false;
		if (e.key() == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			onClose();
			return true;
		}
		if (e.key() == GLFW.GLFW_KEY_ESCAPE && picked != null) {
			show(null);
			return true;
		}
		if (tab.naming() && (e.key() == GLFW.GLFW_KEY_ENTER || e.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			create();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		if (binding || skipLetter) return true;
		return super.charTyped(e);
	}

	/** Opens the settings panel on something, or closes it with null. */
	private void show(Object o) {
		if (o != picked) setScroll = setShown = 0;
		picked = o;
		sure = null;
		binding = false;
	}

	private void find(String what) {
		search = what.strip();
		if (tab.naming()) return;
		scroll = shown = 0;
		page = 0;
		if (picked != null && !list().contains(picked)) show(null);
	}

	/**
	 * For the in-game tests: where to click, in GUI units. "tab:Combat" is a tab, a module's name is its
	 * card (or its switch), and "setting:Name" is 80% of the way along that slider in the open panel.
	 */
	double[] where(String what, boolean onSwitch) {
		if (what.equals("theme")) return new double[] {left() + SIDE / 2.0, top() + h() - FOOT + 10};
		if (what.startsWith("tab:")) {
			for (Tab t : Tab.values()) {
				if (t.title.equals(what.substring(4))) return new double[] {left() + 30, top() + HEAD + PAD + t.ordinal() * tabStep() + (tabStep() - 4) / 2.0};
			}
		}
		if (what.startsWith("setting:")) {
			List<Setting> all = settings();
			for (int i = 0; i < all.size(); i++) {
				if (all.get(i).name.equals(what.substring(8))) return new double[] {paneX() + 2.5 + (PANE - 5) * 0.8, settingY(i) + 18};
			}
		}
		for (Slot s : layout()) {
			if (s.heading() || !name(s.what()).equals(what)) continue;
			double sy = gridTop() + s.y() - shown;
			return onSwitch ? new double[] {switchX(s) + Look.SWITCH_W / 2, sy + s.h() / 2.0}
					: new double[] {gridX() + s.x() + 30, sy + s.h() / 2.0};
		}
		return null;
	}

	Object picked() {
		return picked;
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
