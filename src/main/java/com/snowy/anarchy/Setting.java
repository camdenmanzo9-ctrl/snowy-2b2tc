package com.snowy.anarchy;

/** A slider, a color, a list of choices, or an on/off switch when it goes from 0 to 1 in steps of 1. */
public final class Setting {
	public final String name;
	public final double min, step;
	public double max;
	private String[] choices;
	private boolean color;
	private double value;

	public Setting(String name, double value, double min, double max, double step) {
		this(name, value, min, max, step, null);
	}

	/** Clicking goes to the next choice. */
	public Setting(String name, String... choices) {
		this(name, 0, 0, choices.length - 1, 1, choices);
	}

	private Setting(String name, double value, double min, double max, double step, String[] choices) {
		this.name = name;
		this.choices = choices;
		this.min = min;
		this.max = max;
		this.step = step;
		set(value);
	}

	/** Swaps the list of choices, keeping the same one picked if it's still there. */
	void choices(String[] now) {
		String was = text();
		choices = now;
		max = now.length - 1;
		value = Math.max(0, java.util.Arrays.asList(now).indexOf(was));
	}

	public Setting(String name, boolean on) {
		this(name, on ? 1 : 0, 0, 1, 1);
	}

	/** Kept as one number: hue * 1000 + shade. */
	static Setting color(String name, int hue, int shade) {
		Setting s = new Setting(name, hue * 1000 + shade, 0, 360100, 1);
		s.color = true;
		return s;
	}

	public boolean isColor() {
		return color;
	}

	public double hue() {
		return Math.floor(value / 1000) / 360;
	}

	public double shade() {
		return Math.min(1, value % 1000 / 100);
	}

	public void setColor(double hue, double shade) {
		set(Math.round(Math.max(0, Math.min(1, hue)) * 360) * 1000 + Math.round(Math.max(0, Math.min(1, shade)) * 100));
	}

	/** The picked color, fully solid. */
	public int rgb() {
		return rgb(hue(), shade());
	}

	static int rgb(double hue, double shade) {
		int pure = 0xFF000000 | java.awt.Color.HSBtoRGB((float) hue, 1, 1);
		return shade < 0.5 ? Look.mix(0xFFFFFFFF, pure, shade * 2) : Look.mix(pure, 0xFF000000, shade * 2 - 1);
	}

	public boolean isSwitch() {
		return choices == null && min == 0 && max == 1 && step == 1;
	}

	public boolean isChoice() {
		return choices != null;
	}

	public void next() {
		set(value >= max ? min : value + step);
	}

	public double get() {
		return value;
	}

	public boolean on() {
		return value > 0.5;
	}

	public void set(double v) {
		v = min + Math.round((v - min) / step) * step;
		value = Math.round(Math.max(min, Math.min(max, v)) * 1e6) / 1e6; // no leftovers like 0.30000000004
	}

	public String text() {
		if (color) return String.format("#%06X", rgb() & 0xFFFFFF);
		if (isChoice()) return choices[(int) value];
		if (isSwitch()) return on() ? "on" : "off";
		return value == Math.rint(value) ? String.valueOf((int) value) : String.format("%.1f", value);
	}
}
