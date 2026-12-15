package com.snowy.anarchy;

import net.minecraft.client.KeyMapping;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Bows {
	private Bows() { }

	private static boolean drawing() {
		return Module.mc.player.isUsingItem() && Module.mc.player.getUseItem().is(Items.BOW);
	}

	static final class BowAimbot extends Module {
		BowAimbot() {
			super("Bow Aimbot", Category.COMBAT, "Aims at the closest enemy you can see while you draw a bow.");
		}

		@Override
		public void tick() {
			if (!drawing()) return;
			double speed = BowItem.getPowerForTime(mc.player.getTicksUsingItem()) * 3;
			if (speed < 0.5) return;
			Player target = null;
			for (Player p : mc.level.players()) {
				if (Util.isEnemy(p) && p.distanceTo(mc.player) < 80 && mc.player.hasLineOfSight(p)
						&& (target == null || p.distanceTo(mc.player) < target.distanceTo(mc.player))) target = p;
			}
			if (target == null) return;
			// Leads the target by how long the arrow takes, then tilts up for the drop.
			Vec3 moving = target.position().subtract(new Vec3(target.xOld, target.yOld, target.zOld));
			double time = target.distanceTo(mc.player) / speed;
			Vec3 d = target.getBoundingBox().getCenter().add(moving.x * time, 0, moving.z * time).subtract(mc.player.getEyePosition());
			double flat = Math.sqrt(d.x * d.x + d.z * d.z), g = 0.05, v2 = speed * speed;
			double root = v2 * v2 - g * (g * flat * flat + 2 * d.y * v2);
			if (root < 0 || flat < 0.1) return; // too far for this much draw
			double pitch = -Math.toDegrees(Math.atan((v2 - Math.sqrt(root)) / (g * flat)));
			Util.aim((float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90, (float) pitch);
		}
	}

	static final class BowSpam extends Module {
		final Setting charge = slider("Draw ticks", 5, 3, 20, 1);

		BowSpam() {
			super("Bow Spam", Category.COMBAT, "Hold right click with a bow to keep firing quick shots.");
		}

		@Override
		public void tick() {
			if (drawing() && mc.options.keyUse.isDown() && mc.player.getTicksUsingItem() >= charge.get()) {
				mc.gameMode.releaseUsingItem(mc.player);
			}
		}
	}

	static final class Quiver extends Module {
		private int age, oldSlot = -1;

		Quiver() {
			super("Quiver", Category.COMBAT, "Shoots one arrow straight up at yourself. Your bow uses the first arrows in your inventory.");
		}

		@Override
		protected void onEnable() {
			age = 0;
			oldSlot = -1;
		}

		@Override
		public void tick() {
			int bow = Util.hotbar(s -> s.is(Items.BOW));
			if (bow < 0 || age > 40 || mc.screen != null) {
				setEnabled(false);
				return;
			}
			if (age++ == 0) oldSlot = mc.player.getInventory().getSelectedSlot();
			mc.player.getInventory().setSelectedSlot(bow);
			Util.aim(mc.player.getYRot(), -90);
			if (age < 2) return;
			mc.options.keyUse.setDown(true);
			if (drawing() && mc.player.getTicksUsingItem() >= 4) {
				mc.gameMode.releaseUsingItem(mc.player);
				setEnabled(false);
			}
		}

		@Override
		protected void onDisable() {
			mc.options.keyUse.setDown(false);
			if (oldSlot >= 0) mc.player.getInventory().setSelectedSlot(oldSlot);
			oldSlot = -1;
		}
	}

	static final class ArrowDodge extends Module {
		private KeyMapping held;

		ArrowDodge() {
			super("Arrow Dodge", Category.COMBAT, "Steps out of the way of arrows coming at you.");
		}

		@Override
		public void tick() {
			KeyMapping go = null;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof AbstractArrow a) || a.getOwner() == mc.player) continue;
				Vec3 v = a.position().subtract(new Vec3(a.xOld, a.yOld, a.zOld));
				if (v.lengthSqr() < 0.2) continue; // stuck in a block
				Vec3 miss = nearMiss(a.position(), v);
				if (miss == null) continue;
				double r = Math.toRadians(mc.player.getYRot());
				double left = miss.x * Math.cos(r) + miss.z * Math.sin(r), ahead = -miss.x * Math.sin(r) + miss.z * Math.cos(r);
				if (Math.abs(left) >= Math.abs(ahead)) go = left > 0 ? mc.options.keyLeft : mc.options.keyRight;
				else go = ahead > 0 ? mc.options.keyUp : mc.options.keyDown;
				break;
			}
			if (held != null && held != go) held.setDown(false);
			held = go;
			if (go != null) go.setDown(true);
		}

		/** Follows the arrow's curve. Returns which way to step if it would hit, or null if it's going to miss. */
		private static Vec3 nearMiss(Vec3 at, Vec3 v) {
			AABB body = mc.player.getBoundingBox().inflate(0.5);
			for (int i = 0; i < 40; i++) {
				Vec3 next = at.add(v);
				if (body.contains(at) || body.clip(at, next).isPresent()) {
					// Steps away from the side the arrow passes on, at a right angle to its path.
					Vec3 side = new Vec3(-v.z, 0, v.x).normalize();
					Vec3 toMe = mc.player.position().subtract(at);
					return toMe.x * side.x + toMe.z * side.z < 0 ? side.scale(-1) : side;
				}
				if (!Util.clear(at, next)) return null;
				at = next;
				v = v.scale(0.99).add(0, -0.05, 0);
			}
			return null;
		}

		@Override
		protected void onDisable() {
			if (held != null) held.setDown(false);
			held = null;
		}
	}
}
