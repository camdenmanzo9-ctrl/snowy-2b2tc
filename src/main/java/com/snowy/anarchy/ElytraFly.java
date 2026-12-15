package com.snowy.anarchy;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Flies a normal elytra for you. Only looks up and down and uses rockets, like a player would. You pick the direction. */
final class ElytraFly extends Module {
	final Setting mode = choice("Mode", "rockets", "no rockets");
	final Setting height = slider("Fly height", 200, 80, 320, 10);
	final Setting slow = slider("Rocket if under", 25, 15, 35, 1);

	private double target;
	private boolean flying, diving;
	private int rocketWait, jumpWait, warnWait;

	ElytraFly() {
		super("Elytra Fly", Category.PLAYER, "Flies your elytra. You steer left and right. No rockets needs a high start.");
	}

	@Override
	protected void onEnable() {
		flying = false;
		rocketWait = jumpWait = warnWait = 0;
	}

	@Override
	public void tick() {
		if (rocketWait > 0) rocketWait--;
		if (warnWait > 0) warnWait--;
		ItemStack elytra = mc.player.getItemBySlot(EquipmentSlot.CHEST);
		if (!elytra.has(DataComponents.GLIDER)) {
			setEnabled(false);
			mc.player.sendOverlayMessage(Component.literal("Elytra Fly off: put an elytra on first"));
			return;
		}
		if (Util.nearlyBroken(elytra)) replace();
		if (!mc.player.isFallFlying()) {
			flying = false;
			takeOff();
			return;
		}
		if (!flying) {
			flying = true;
			diving = true;
			// The Nether has a roof, so there it just keeps the height you started at.
			boolean open = mc.level.dimension() != Level.NETHER && mode.get() == 0;
			target = open ? Math.max(mc.player.getY(), height.get()) : mc.player.getY();
		}
		if (mode.get() == 0) rockets();
		else glide();
	}

	private void takeOff() {
		if (jumpWait-- > 0 || mc.player.isInWater()) return;
		// One jump to leave the ground, then another on the way down to open the elytra.
		if (mc.player.onGround() || mc.player.getDeltaMovement().y < -0.1) {
			Util.tap(mc.options.keyJump);
			jumpWait = 2;
		}
	}

	private void rockets() {
		Vec3 v = mc.player.getDeltaMovement(), eye = mc.player.getEyePosition();
		boolean wall = Util.ray(eye, eye.add(v.scale(25))).getType() != HitResult.Type.MISS;
		// Climbs when low, eases down when high, and goes up hard if there's ground ahead.
		double want = wall ? -50 : Mth.clamp((mc.player.getY() - target) * 1.5, -40, 15);
		look(want, 6);
		if (v.length() * 20 < slow.get() && rocketWait == 0) {
			int slot = Util.hotbar(s -> s.is(Items.FIREWORK_ROCKET));
			if (slot < 0) {
				warn("no rockets in your hotbar");
				return;
			}
			Util.use(slot);
			rocketWait = 20;
		}
	}

	/** Trades height for speed and back again. Diving 60 blocks gives enough speed to climb them back. */
	private void glide() {
		double y = mc.player.getY(), speed = mc.player.getDeltaMovement().length() * 20;
		if (diving && y < target - 60) diving = false;
		if (!diving && (y >= target + 5 || speed < 14)) diving = true;
		look(diving ? 40 : -40, diving ? 4 : 8);
	}

	private void look(double pitch, float step) {
		float now = mc.player.getXRot();
		mc.player.setXRot(now + Mth.clamp((float) pitch - now, -step, step));
	}

	private void replace() {
		int spare = Util.find(s -> s.has(DataComponents.GLIDER) && !Util.nearlyBroken(s), 36);
		if (spare < 0) warn("your elytra is about to break. Land now!");
		else if (mc.screen == null && Util.canClickInventory()) Util.wear(spare, EquipmentSlot.CHEST);
	}

	private void warn(String what) {
		if (warnWait > 0) return;
		mc.player.sendOverlayMessage(Component.literal("Elytra Fly: " + what));
		warnWait = 40;
	}
}
