package com.snowy.anarchy;

import net.minecraft.client.player.ClientInput;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Moves only the camera. Your body stays where it is, and the server isn't told anything. */
public final class Freecam extends Module {
	final Setting speed = slider("Speed", 1, 0.1, 5, 0.1);
	final Setting offWhenHit = toggle("Off when hit", true);

	private Vec3 pos, last;
	private float yaw, pitch, health;
	/** Your real movement keys, put back when Freecam turns off. */
	private ClientInput real, still;

	Freecam() {
		super("Freecam", Category.RENDER, "Fly your camera around while your body stays put. Clicks still come from your body.");
	}

	public boolean active() {
		return enabled() && still != null && mc.player.input == still;
	}

	@Override
	protected void onEnable() {
		pos = last = mc.player.getEyePosition();
		yaw = mc.player.getYRot();
		pitch = mc.player.getXRot();
		health = mc.player.getHealth();
		real = mc.player.input;
		still = new ClientInput();
		mc.player.input = still;
	}

	@Override
	protected void onDisable() {
		if (still != null && mc.player.input == still) mc.player.input = real;
		real = still = null;
	}

	@Override
	public void tick() {
		float now = mc.player.getHealth();
		// The input changes when you respawn or switch worlds, so the old camera spot no longer fits.
		if (!active() || offWhenHit.on() && now < health) {
			setEnabled(false);
			return;
		}
		health = now;
		last = pos;
		if (mc.screen != null) return;
		double forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
		double left = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
		double up = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
		double r = Math.toRadians(yaw), sin = Math.sin(r), cos = Math.cos(r);
		Vec3 flat = new Vec3(left * cos - forward * sin, 0, left * sin + forward * cos).normalize();
		double v = speed.get() * (mc.options.keySprint.isDown() ? 2 : 1);
		pos = pos.add(flat.scale(v)).add(0, up * v, 0);
	}

	public void turn(double dx, double dy) {
		yaw += (float) (dx * 0.15);
		pitch = Mth.clamp(pitch + (float) (dy * 0.15), -90, 90);
	}

	public Vec3 position(float t) {
		return last.add(pos.subtract(last).scale(t));
	}

	public float yaw() {
		return yaw;
	}

	public float pitch() {
		return pitch;
	}
}
