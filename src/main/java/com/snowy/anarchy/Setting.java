package com.snowy.anarchy;

/** A slider, or an on/off switch when it goes from 0 to 1 in steps of 1. */
public final class Setting {
	public final String name;
	public final double min, max, step;
	private double value;

	public Setting(String name, double value, double min, double max, double step) {
		this.name = name;
		this.min = min;
		this.max = max;
		this.step = step;
		set(value);
	}

	public Setting(String name, boolean on) {
		this(name, on ? 1 : 0, 0, 1, 1);
	}

	public boolean isSwitch() {
		return min == 0 && max == 1 && step == 1;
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
		if (isSwitch()) return on() ? "on" : "off";
		return value == Math.rint(value) ? String.valueOf((int) value) : String.format("%.1f", value);
	}
}
