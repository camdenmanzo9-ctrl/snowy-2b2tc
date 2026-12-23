package com.snowy.anarchy;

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
 * One window: tabs on the left, the list in the middle, details on the right.
 * Left click turns something on or off, right click only shows its details. Typing searches,
 * or names a new waypoint or profile in those tabs.
 */
public final class ClickGui extends Screen {
	private enum Tab {
		ACTIVE("Active", null), COMBAT("Combat", Module.Category.COMBAT), PLAYER("Player", Module.Category.PLAYER),
		RENDER("Render", Module.Category.RENDER), VISUALS("Visuals", Module.Category.VISUALS), HUD("HUD", Module.Category.HUD),
		WAYPOINTS("Waypoints", null), PROFILES("Profiles", null);

		final String title;
		final Module.Category category;

		Tab(String title, Module.Category category) {
			this.title = title;
			this.category = category;
		}

		String icon() {
			return category != null ? Look.icon(category) : this == ACTIVE ? Look.BOLT : this == WAYPOINTS ? Look.PIN : Look.STACK;
		}

		/** These two hold things you name yourself, so typing there makes a new one. */
		boolean naming() {
			return this == WAYPOINTS || this == PROFILES;
		}
	}

	static final int W = 440, H = 244, LIST_X = 94, LIST_W = 196, LIST_TOP = 38, ROW = 20, COL = 99, SET = 138, TAB_TOP = 38, TAB = 22;
	private static final int PANE_W = SET - 24;
	private static final List<Module> SORTED = Client.MODULES.stream().sorted(Comparator.comparing(m -> m.name)).toList();
	private static final Pattern WITH_SPOT = Pattern.compile("(.+?)\\s+(-?\\d{1,8})\\s+(-?\\d{1,8})");

	private static Tab tab = Tab.COMBAT;
	/** A Module, a Waypoint, a Profile, or null. */
	private static Object selected = SORTED.stream().filter(m -> m.category == tab.category).findFirst().orElseThrow();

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
	/** The Module or Profile that gets the next key you press. */
	private Object binding;
	/** What Delete was clicked on once. The second click really deletes it. */
	private Object sure;
	private long last = System.nanoTime();
	private double step;
	/** Animation progress from 0 to 1: the window, the list and the details side. */
	private double open, page, panel;
	private boolean closing;
	/** Where the line under the tab is right now. */
	private double tabAt = tab.ordinal();

	public ClickGui() {
		super(Component.literal("Snowy 2b2t"));
	}

	@Override
	protected void init() {
		box = new EditBox(font, left() + LIST_X + 20, top() + 14, LIST_W - 24, 10, Component.literal("Search"));
		box.setMaxLength(32);
		box.setValue(search);
		box.setResponder(this::find);
		addWidget(box);
		setFocused(box);
		if (!(selected instanceof Module) && !list().contains(selected)) selected = null; // another server, or deleted
	}

	private int left() {
		return (width - W) / 2;
	}

	private int top() {
		return (height - H) / 2;
	}

	private int paneX() {
		return left() + W - SET + 12;
	}

	private List<?> list() {
		if (tab == Tab.WAYPOINTS) return Places.list();
		if (tab == Tab.PROFILES) return Profile.ALL;
		String find = search.toLowerCase();
		if (!find.isEmpty()) return SORTED.stream().filter(m -> m.name.toLowerCase().contains(find)).toList();
		return SORTED.stream().filter(m -> tab == Tab.ACTIVE ? m.enabled() : m.category == tab.category).toList();
	}

	private int columns() {
		return tab.naming() ? 1 : 2;
	}

	private int listHeight() {
		return H - LIST_TOP - 6;
	}

	private double maxScroll() {
		int rows = (list().size() + columns() - 1) / columns();
		return Math.max(0, rows * ROW - listHeight());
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
		Look.cut(g, x, y, W - SET, H, 12, 0, Look.PANEL);
		Look.cut(g, x + W - SET, y, SET, H, 0, 12, Look.SIDE);
		tabs(g, x, y, mx, my);
		searchBar(g, x + LIST_X, y);
		items(g, x + LIST_X, y, mx, my);
		Look.alpha = open * panel;
		g.pose().translate((float) ((1 - panel) * 8), 0);
		details(g, paneX(), y, mx, my);
		g.pose().popMatrix();
		Look.alpha = 1;
	}

	private void tabs(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
		Look.text(g, Look.SNOWFLAKE, x + 16, y + 15, Look.ICE, Look.Type.ICONS);
		Look.text(g, "Snowy", x + 32, y + 13, Look.WHITE, Look.Type.TITLE);
		boolean searching = !tab.naming() && !search.isEmpty();
		int row = y + TAB_TOP;
		tabAt += (tab.ordinal() - tabAt) * step;
		double wide = follow("line", 18 + Look.width(tab.title, Look.Type.BOLD));
		Look.rect(g, x + 14, row + tabAt * TAB + 16, wide, 1, Look.fade(Look.ICE, ease("line on", !searching)));
		for (Tab t : Tab.values()) {
			boolean on = t == tab && !searching;
			double lit = ease(t, on), hover = ease("tab" + t, in(mx, my, x + 10, row, LIST_X - 18, TAB));
			Look.text(g, t.icon(), x + 15, row + 5, Look.mix(Look.FAINT, Look.ICE, lit), Look.Type.ICONS);
			Look.text(g, t.title, x + 32, row + 4, Look.mix(Look.DIM, Look.WHITE, Math.max(lit, hover * 0.7)), on ? Look.Type.BOLD : Look.Type.TEXT);
			row += TAB;
		}
	}

	private void searchBar(GuiGraphicsExtractor g, int x, int y) {
		String hint = tab == Tab.WAYPOINTS ? "Name it, Enter saves this spot" : tab == Tab.PROFILES ? "Name it, Enter saves what's on" : "Search";
		Look.text(g, tab.naming() ? "+" : Look.SEARCH, x + 4, y + 15, tab.naming() ? Look.ICE : Look.FAINT, tab.naming() ? Look.Type.BOLD : Look.Type.ICONS);
		Look.text(g, search.isEmpty() ? hint : search, x + 20, y + 14, search.isEmpty() ? Look.FAINT : Look.WHITE, Look.Type.TEXT);
		if (System.currentTimeMillis() / 500 % 2 == 0) {
			int end = x + (search.isEmpty() ? 18 : 21 + Look.width(search, Look.Type.TEXT));
			Look.rect(g, end, y + 13, 1, 10, Look.ICE);
		}
		Look.rect(g, x + 4, y + 29, LIST_W - 4, 0.6, Look.LINE);
	}

	private static String name(Object o) {
		return o instanceof Module m ? m.name : o instanceof Places.Waypoint w ? w.name : ((Profile) o).name;
	}

	private static boolean on(Object o) {
		return o instanceof Module m ? m.enabled() : o instanceof Places.Waypoint w ? w.shown : ((Profile) o).active();
	}

	private static String note(Object o) {
		if (o instanceof Places.Waypoint w) return w.distance() < 0 ? w.world : Places.far(w.distance());
		return o instanceof Profile p ? p.on.size() + " on" : "";
	}

	private void items(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
		List<?> list = list();
		int from = y + LIST_TOP, to = from + listHeight(), columns = columns(), w = columns == 1 ? LIST_W : COL - 2;
		if (list.isEmpty()) {
			String none = tab == Tab.WAYPOINTS ? "No waypoints here yet" : tab == Tab.PROFILES ? "No profiles yet"
					: tab == Tab.ACTIVE && search.isEmpty() ? "Nothing is on" : "No modules found";
			Look.text(g, none, x + 5, from + 5, Look.FAINT, Look.Type.TEXT);
		}
		boolean inside = my >= from && my < to;
		g.enableScissor(x - 2, from, x + LIST_W + 8, to);
		for (int i = 0; i < list.size(); i++) {
			Object o = list.get(i);
			int cx = x + i % columns * COL, row = from + i / columns * ROW - (int) Math.round(shown);
			if (row + ROW <= from || row >= to) continue;
			double on = ease(o, on(o));
			double picked = ease("pick" + System.identityHashCode(o), o == selected);
			double hover = ease("row" + System.identityHashCode(o), inside && in(mx, my, cx, row, w, ROW));
			// Rows come in one after another from the top.
			double in = Math.max(0, Math.min(1, page * 1.6 - Math.max(0, i / columns - shown / ROW) * 0.05));
			Look.alpha = open * in;
			Look.cut(g, cx, row + 1, w, ROW - 2, 4, Look.fade(Look.mix(Look.HOVER, Look.RAISED, picked), Math.max(picked, hover)));
			Look.pip(g, cx + 6, row + 6.5, on);
			String note = note(o);
			int color = Look.mix(Look.DIM, Look.WHITE, Math.max(on, hover * 0.6));
			Look.Type type = on(o) ? Look.Type.BOLD : Look.Type.TEXT;
			Look.text(g, Look.fit(name(o), type, w - 24 - Look.width(note, Look.Type.TEXT)), cx + 14, row + 5, color, type);
			if (!note.isEmpty()) Look.right(g, note, cx + w - 6, row + 5, Look.FAINT, Look.Type.TEXT);
			Look.alpha = open;
		}
		g.disableScissor();
		if (maxScroll() > 0) {
			double all = maxScroll() + listHeight(), size = listHeight() * listHeight() / all;
			Look.rect(g, x + LIST_W + 5, from + (listHeight() - size) * shown / maxScroll(), 1, size, Look.TRACK);
		}
	}

	/** The words under the name on the right. */
	private String about() {
		if (selected instanceof Module m) return m.description;
		if (selected instanceof Places.Waypoint w) {
			return w.world + " " + w.x + " " + w.y + " " + w.z + (w.distance() < 0 ? "" : ", " + Places.far(w.distance()) + " away");
		}
		if (selected instanceof Profile p) return p.on.size() + (p.on.size() == 1 ? " module" : " modules") + ". Click its name to turn on just those.";
		if (tab == Tab.WAYPOINTS) return "Type a name and press Enter to save where you are. To save somewhere else, add X and Z, like: base 1200 -400";
		if (tab == Tab.PROFILES) return "Type a name and press Enter to save which modules are on. Give each profile a key to switch fast.";
		return "Click a module to turn it on. Right click shows its settings.";
	}

	private List<Setting> settings() {
		return selected instanceof Module m ? m.settings : List.of();
	}

	private boolean hasKey() {
		return selected instanceof Module || selected instanceof Profile;
	}

	private List<String> actions() {
		if (selected instanceof Profile) return List.of("Save over it", "Delete");
		return selected instanceof Places.Waypoint ? List.of("Delete") : List.of();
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

	private int settingsTop() {
		return top() + 32 + Look.wrap(about(), PANE_W).size() * 10 + 8;
	}

	private double maxSetScroll() {
		int end = actionY(actions().size()) + (int) Math.round(setShown);
		return Math.max(0, end - (top() + H - 8));
	}

	private static int rowHeight(Setting s) {
		return s.isColor() ? 40 : s.isSwitch() || s.isChoice() ? 19 : 27;
	}

	private void details(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
		int w = PANE_W;
		String title = selected != null ? name(selected) : tab.title;
		Look.text(g, Look.fit(title, Look.Type.TITLE, w), x, y + 13, Look.WHITE, Look.Type.TITLE);
		int line = y + 30;
		for (String s : Look.wrap(about(), w)) {
			Look.text(g, s, x, line, Look.DIM, Look.Type.TEXT);
			line += 10;
		}
		int from = settingsTop(), to = top() + H - 8;
		if (my < from || my >= to) my = -1000;
		g.enableScissor(x - 4, from, x + w + 4, to);
		List<Setting> all = settings();
		for (int i = 0; i < all.size(); i++) {
			Setting s = all.get(i);
			int row = settingY(i);
			if (row + rowHeight(s) <= from || row >= to) continue;
			Look.text(g, s.name, x, row + 4, Look.TEXT, Look.Type.TEXT);
			if (s.isSwitch()) {
				double on = ease(s, s.on());
				Look.right(g, s.on() ? "On" : "Off", x + w - 9, row + 4, Look.mix(Look.FAINT, Look.WHITE, on), Look.Type.BOLD);
				Look.pip(g, x + w - 5, row + 5.5, on);
			} else if (s.isColor()) {
				colorBars(g, s, x, row, w);
			} else if (s.isChoice()) {
				Look.right(g, s.text(), x + w, row + 4, in(mx, my, x, row, w, 19) ? Look.WHITE : Look.ICE, Look.Type.BOLD);
			} else {
				Look.right(g, s.text(), x + w, row + 4, Look.WHITE, Look.Type.BOLD);
				double part = follow(s, (s.get() - s.min) / (s.max - s.min));
				Look.rect(g, x, row + 18, w, 1.3, Look.TRACK);
				Look.rect(g, x, row + 18, 2 + (w - 5) * part, 1.3, Look.ICE);
				g.nextStratum(); // the game may reorder pieces, so this keeps the handle on top
				Look.slant(g, x + (w - 5) * part, row + 15.3, 3, 6.7, Look.WHITE);
			}
		}
		if (hasKey()) {
			int row = settingY(all.size()), key = selected instanceof Module m ? m.key : ((Profile) selected).key;
			boolean waiting = binding != null && binding == selected, over = in(mx, my, x, row, w, 19);
			Look.text(g, "Key", x, row + 4, Look.TEXT, Look.Type.TEXT);
			Look.right(g, waiting ? "Press a key" : keyName(key), x + w, row + 4, waiting || over ? Look.ICE : Look.WHITE, Look.Type.BOLD);
		}
		List<String> actions = actions();
		for (int i = 0; i < actions.size(); i++) {
			String text = actions.get(i);
			boolean delete = text.equals("Delete");
			if (delete && sure == selected) text = "Click again to delete";
			int row = actionY(i);
			Look.cut(g, x, row, w, 18, 4, in(mx, my, x, row, w, 18) ? Look.TRACK : Look.RAISED);
			Look.text(g, text, x + (w - Look.width(text, Look.Type.BOLD)) / 2, row + 5, delete ? Look.BAD : Look.WHITE, Look.Type.BOLD);
		}
		g.disableScissor();
		if (maxSetScroll() > 0) {
			double room = to - from, size = room * room / (room + maxSetScroll());
			Look.rect(g, x + w + 6, from + (room - size) * setShown / maxSetScroll(), 1, size, Look.TRACK);
		}
	}

	/** One bar picks the color, the other goes from white through it to black. */
	private static void colorBars(GuiGraphicsExtractor g, Setting s, int x, int row, int w) {
		Look.cut(g, x + w - 18, row + 4, 18, 9, 3, Look.TRACK);
		Look.cut(g, x + w - 17, row + 5, 16, 7, 2.5, s.rgb());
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
		binding = null;
		Object asked = sure;
		sure = null;
		int x = left(), y = top();
		for (Tab t : Tab.values()) {
			if (!in(mx, my, x + 10, y + TAB_TOP + t.ordinal() * TAB, LIST_X - 18, TAB)) continue;
			if (t != tab || !search.isEmpty()) page = 0;
			tab = t;
			box.setValue("");
			scroll = shown = 0;
			List<?> list = list();
			select(list.isEmpty() || t.naming() ? null : list.getFirst());
			return true;
		}
		int lx = x + LIST_X, from = y + LIST_TOP;
		if (in(mx, my, lx, from, LIST_W, listHeight())) {
			int row = (int) ((my - from + Math.round(shown)) / ROW), index = row * columns() + (columns() == 1 || mx < lx + COL ? 0 : 1);
			List<?> list = list();
			if (index < list.size()) {
				select(list.get(index));
				if (e.button() == 0) flip(selected);
			}
			return true;
		}
		int sx = paneX(), sw = PANE_W;
		if (my < settingsTop() || my >= y + H - 8) return false;
		List<Setting> all = settings();
		for (int i = 0; i < all.size(); i++) {
			Setting s = all.get(i);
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
		if (hasKey() && in(mx, my, sx, settingY(all.size()), sw, 19)) {
			binding = selected;
			return true;
		}
		List<String> actions = actions();
		for (int i = 0; i < actions.size(); i++) {
			if (!in(mx, my, sx, actionY(i), sw, 18)) continue;
			if (!actions.get(i).equals("Delete")) ((Profile) selected).copy();
			else if (asked != selected) sure = selected;
			else delete();
			return true;
		}
		return false;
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
		if (selected instanceof Places.Waypoint w) Places.delete(w);
		else Profile.ALL.remove(selected);
		select(null);
	}

	/** Enter in the Waypoints or Profiles tab. */
	private void create() {
		String name = search;
		if (name.isEmpty()) return;
		if (tab == Tab.PROFILES) {
			select(Profile.save(name));
		} else {
			Matcher m = WITH_SPOT.matcher(name);
			var me = Module.mc.player.blockPosition();
			select(m.matches() ? Places.add(m.group(1), "spot", Integer.parseInt(m.group(2)), me.getY(), Integer.parseInt(m.group(3)))
					: Places.add(name, "spot", me.getX(), me.getY(), me.getZ()));
		}
		box.setValue("");
	}

	private void slide(double mx) {
		double part = (mx - paneX() - 2.5) / (PANE_W - 5);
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
			int key = e.key() == GLFW.GLFW_KEY_ESCAPE || e.key() == GLFW.GLFW_KEY_DELETE ? -1 : e.key();
			if (binding instanceof Module m) m.key = key;
			else ((Profile) binding).key = key;
			binding = null;
			skipLetter = true;
			return true;
		}
		skipLetter = false;
		if (e.key() == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			onClose();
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
		if (binding != null || skipLetter) return true;
		return super.charTyped(e);
	}

	private void select(Object o) {
		if (o != selected) panel = setScroll = setShown = 0;
		selected = o;
	}

	private void find(String what) {
		search = what.strip();
		if (tab.naming()) return;
		scroll = shown = 0;
		List<?> list = list();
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
