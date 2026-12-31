package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;

public abstract class Module {
	public enum Category { COMBAT, PLAYER, BUILD, RENDER, VISUALS, HUD }

	protected static final Minecraft mc = Minecraft.getInstance();

	public final String name, description;
	public final Category category;
	public final List<Setting> settings = new ArrayList<>();
	/** GLFW key code, or -1 for none. */
	public int key = -1;
	private boolean enabled;

	protected Module(String name, Category category, String description) {
		this.name = name;
		this.category = category;
		this.description = description;
	}

	protected Setting slider(String name, double value, double min, double max, double step) {
		Setting s = new Setting(name, value, min, max, step);
		settings.add(s);
		return s;
	}

	protected Setting toggle(String name, boolean on) {
		Setting s = new Setting(name, on);
		settings.add(s);
		return s;
	}

	/** Hue goes from 0 to 360. Shade goes from white (0) through the full color (50) to black (100). */
	protected Setting color(String name, int hue, int shade) {
		Setting s = Setting.color(name, hue, shade);
		settings.add(s);
		return s;
	}

	protected Setting choice(String name, String... choices) {
		Setting s = new Setting(name, choices);
		settings.add(s);
		return s;
	}

	public final boolean enabled() {
		return enabled;
	}

	public final void setEnabled(boolean on) {
		if (enabled == on) return;
		enabled = on;
		if (mc.player == null) return;
		if (on) onEnable();
		else onDisable();
	}

	/** Runs once per game tick while enabled and in a world. */
	public void tick() { }

	/** True if its key is held to use it, instead of turning it on and off. */
	public boolean holds() {
		return false;
	}

	/** True if it should also run on the death screen. */
	public boolean runsDead() {
		return false;
	}

	protected void onEnable() { }

	protected void onDisable() { }
}
