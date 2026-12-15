package com.snowy.anarchy;

/** A slider, a list of choices, or an on/off switch when it goes from 0 to 1 in steps of 1. */
public final class Setting {
	public final String name;
	public final double min, max, step;
	private final String[] choices;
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

	public Setting(String name, boolean on) {
		this(name, on ? 1 : 0, 0, 1, 1);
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
		value = Math.max(min, Math.min(max, v));
	}

	public String text() {
		if (isChoice()) return choices[(int) value];
		if (isSwitch()) return on() ? "on" : "off";
		return value == Math.rint(value) ? String.valueOf((int) value) : String.format("%.1f", value);
	}
}
