package com.snowy.anarchy;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

final class Combat {
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private Combat() { }

	static final class KillAura extends Module {
		final Setting players = toggle("Players", true);
		final Setting mobs = toggle("Hostile mobs", true);

		KillAura() {
			super("Kill Aura", Category.COMBAT, "Hits the closest enemy within 3 blocks, or further with Reach on.");
		}

		@Override
		public void tick() {
			if (Util.busy() || mc.player.isUsingItem()) return;
			double range = Util.hitRange();
			LivingEntity best = null;
			double bestDist = range;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof LivingEntity l) || !l.isAlive()) continue;
				boolean wanted = l instanceof Player p ? players.on() && Util.isEnemy(p) : mobs.on() && l instanceof Enemy;
				if (!wanted) continue;
				double d = Util.distance(l.getBoundingBox());
				if (d <= bestDist && mc.player.hasLineOfSight(l)) {
					best = l;
					bestDist = d;
				}
			}
			if (best == null) return;
			if (Client.AUTO_WEAPON.enabled()) Client.AUTO_WEAPON.pick();
			// Starts turning two ticks before the hit is ready, so the camera stays yours in between.
			if (mc.player.getAttackStrengthScale(2.5f) < 1) return;
			if (!Util.lookingAt(best.getBoundingBox(), range)) {
				Vec3 near = Util.closest(best.getBoundingBox());
				Vec3 middle = new Vec3(best.getX(), near.y, best.getZ());
				boolean reach = middle.distanceTo(mc.player.getEyePosition()) <= range;
				Util.aimAt(reach ? middle : near);
				return;
			}
			Util.claim();
			if (mc.player.getAttackStrengthScale(0.5f) < 1 || Client.CRITICALS.enabled() && !Client.CRITICALS.ready()) return;
			mc.gameMode.attack(mc.player, best);
			mc.player.swing(InteractionHand.MAIN_HAND);
		}
	}

	static final class TriggerBot extends Module {
		final Setting players = toggle("Players", true);
		final Setting mobs = toggle("Hostile mobs", false);
		final Setting weapon = toggle("Weapon only", true);
		final Setting charge = slider("Charge %", 100, 50, 100, 5);
		final Setting fastest = slider("Min delay ms", 40, 0, 300, 10);
		final Setting slowest = slider("Max delay ms", 110, 0, 300, 10);
		final Setting fall = toggle("Wait to fall", false);
		private Entity target;
		private long fireAt;

		TriggerBot() {
			super("Trigger Bot", Category.COMBAT, "Hits whoever your crosshair is on, after a short random delay. It never moves your camera.");
		}

		@Override
		public void tick() {
			if (mc.screen != null || Util.busy() || mc.player.isUsingItem()) {
				target = null;
				return;
			}
			if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity l) || !l.isAlive()
					|| !(l instanceof Player p ? players.on() && Util.isEnemy(p) : mobs.on() && l instanceof Enemy)) {
				target = null;
				return;
			}
			if (weapon.on() && !holdingWeapon()) return;
			long now = System.currentTimeMillis();
			if (l != target) {
				target = l;
				fireAt = now + delay();
			}
			if (now < fireAt || mc.player.getAttackStrengthScale(0.5f) < charge.get() / 100) return;
			if (Client.CRITICALS.enabled() && !Client.CRITICALS.ready()) return;
			// Still going up after a jump: waiting until you fall makes it a critical hit.
			if (fall.on() && !mc.player.onGround() && !mc.player.isInWater() && mc.player.getDeltaMovement().y > -0.08) return;
			mc.gameMode.attack(mc.player, l);
			mc.player.swing(InteractionHand.MAIN_HAND);
			fireAt = now + delay();
		}

		/** Somewhere between the two delays, so it doesn't hit on the exact same beat every time. */
		private long delay() {
			double lo = Math.min(fastest.get(), slowest.get()), hi = Math.max(fastest.get(), slowest.get());
			return Math.round(lo + Math.random() * (hi - lo));
		}

		private static boolean holdingWeapon() {
			ItemStack held = mc.player.getMainHandItem();
			return held.is(ItemTags.SWORDS) || held.is(ItemTags.AXES) || held.is(Items.MACE) || held.is(Items.TRIDENT);
		}
	}

	static final class CrystalAura extends Module {
		final Setting minDamage = slider("Min damage", 6, 1, 36, 1);
		final Setting maxSelf = slider("Max self dmg", 12, 1, 36, 1);
		final Setting delay = slider("Place delay", 2, 0, 10, 1);
		private int wait, lastHit = -1, lastHitAge;

		CrystalAura() {
			super("Crystal Aura", Category.COMBAT, "Crystals the closest player. Keep crystals in your hotbar or offhand.");
		}

		@Override
		public void tick() {
			if (wait > 0) wait--;
			lastHitAge++;
			if (Util.busy() || mc.player.isUsingItem()) return;
			Player target = null;
			for (Player p : mc.level.players()) {
				if (Util.isEnemy(p) && p.distanceTo(mc.player) <= 10
						&& (target == null || p.distanceTo(mc.player) < target.distanceTo(mc.player))) target = p;
			}
			if (target == null || explode(target)) return;
			place(target);
		}

		private boolean explode(Player target) {
			double range = Util.hitRange();
			Entity best = null;
			double bestDamage = 0;
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof EndCrystal) || !e.isAlive()) continue;
				if (e.getId() == lastHit && lastHitAge < 5) continue;
				if (Util.distance(e.getBoundingBox()) > range || !mc.player.hasLineOfSight(e)) continue;
				double d = score(target, e.position());
				if (d > bestDamage) {
					best = e;
					bestDamage = d;
				}
			}
			if (best == null) return false;
			if (!Util.lookingAt(best.getBoundingBox(), range)) {
				Util.aimAt(Util.closest(best.getBoundingBox().deflate(0.1)));
				return true;
			}
			mc.gameMode.attack(mc.player, best);
			mc.player.swing(InteractionHand.MAIN_HAND);
			lastHit = best.getId();
			lastHitAge = 0;
			Util.claim();
			return true;
		}

		private void place(Player target) {
			if (wait > 0) return;
			boolean offhand = mc.player.getOffhandItem().is(Items.END_CRYSTAL);
			int slot = offhand ? -1 : Util.hotbar(s -> s.is(Items.END_CRYSTAL));
			if (slot < 0 && !offhand) return;
			BlockPos me = mc.player.blockPosition(), best = null;
			double bestDamage = 0;
			for (BlockPos p : BlockPos.betweenClosed(me.offset(-4, -4, -4), me.offset(4, 2, 4))) {
				BlockState s = mc.level.getBlockState(p);
				if (!s.is(Blocks.OBSIDIAN) && !s.is(Blocks.BEDROCK)) continue;
				BlockPos above = p.above();
				if (!mc.level.getBlockState(above).isAir() || !Util.canReachTop(p)) continue;
				if (!mc.level.getEntities(null, new AABB(above).expandTowards(0, 1, 0)).isEmpty()) continue;
				// Only where we could also reach the crystal to hit it.
				if (Util.distance(new AABB(above).inflate(0.5, 0, 0.5).expandTowards(0, 1, 0)) > Util.hitRange() - 0.1) continue;
				double d = score(target, Util.top(p));
				if (d > bestDamage) {
					best = p.immutable();
					bestDamage = d;
				}
			}
			if (best != null && Util.placeOnTop(best, slot)) wait = (int) delay.get();
		}

		/** Damage to the target, or 0 if it's too weak or too dangerous for us. */
		private double score(Player target, Vec3 at) {
			double self = damage(mc.player, at, 12, false);
			if (self > maxSelf.get() || self >= Util.health(mc.player) - 1) return 0;
			double hit = damage(target, at, 12, false);
			return hit >= minDamage.get() || hit >= Util.health(target) ? hit : 0;
		}
	}

	static final class OffhandSwitch extends Module {
		final Setting item = choice("Item", "crystal", "gapple");
		final Setting health = slider("Totem at health", 14, 1, 36, 1);

		OffhandSwitch() {
			super("Offhand Switch", Category.COMBAT, "Holds crystals or golden apples, and swaps to a totem when you're low.");
		}

		@Override
		public void tick() {
			if (Util.health(mc.player) > health.get()) {
				boolean got = item.get() == 0 ? Util.toOffhand(Items.END_CRYSTAL)
						: Util.toOffhand(Items.ENCHANTED_GOLDEN_APPLE) || Util.toOffhand(Items.GOLDEN_APPLE);
				if (got) return;
			}
			Util.toOffhand(Items.TOTEM_OF_UNDYING);
		}
	}

	static final class AntiKb extends Module {
		AntiKb() {
			super("Anti KB", Category.COMBAT, "Hits don't push you back. Explosions still do. Only works on 2b2t and in single player.");
		}

		boolean active() {
			if (!enabled()) return false;
			if (mc.hasSingleplayerServer()) return true;
			ServerData server = mc.getCurrentServer();
			if (server == null) return false;
			String host = server.ip.strip().toLowerCase(Locale.ROOT).replaceFirst(":\\d+$", "");
			return host.equals("2b2t.org") || host.endsWith(".2b2t.org");
		}
	}

	static final class Surround extends Module {
		private int startY;

		Surround() {
			super("Surround", Category.COMBAT, "Puts obsidian on your four sides. Turns off when you jump or fall.");
		}

		@Override
		protected void onEnable() {
			startY = mc.player.blockPosition().getY();
		}

		@Override
		public void tick() {
			BlockPos feet = mc.player.blockPosition();
			if (feet.getY() != startY) {
				setEnabled(false);
				return;
			}
			if (Util.busy() || mc.player.isUsingItem()) return;
			int slot = Util.hotbar(s -> s.is(Items.OBSIDIAN));
			if (slot < 0) return;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos side = feet.relative(d);
				if (!mc.level.getBlockState(side).canBeReplaced() || !Util.canReachTop(side.below())) continue;
				List<Entity> inWay = mc.level.getEntities(null, new AABB(side));
				if (inWay.stream().anyMatch(e -> e instanceof LivingEntity || e instanceof EndCrystal)) continue;
				Util.placeOnTop(side.below(), slot);
				return;
			}
		}
	}

	/**
	 * Explosion damage after armor and Protection. Ignores potion effects.
	 * Size is 12 for crystals and 10 for beds and anchors. "open" assumes nothing is in the way.
	 */
	static double damage(Player p, Vec3 at, double size, boolean open) {
		double far = p.position().distanceTo(at) / size;
		if (far >= 1) return 0;
		double impact = (1 - far) * (open ? 1 : exposure(p.getBoundingBox(), at));
		double d = Math.floor((impact * impact + impact) / 2 * 7 * 12 + 1);
		Difficulty diff = Module.mc.level.getDifficulty();
		if (diff == Difficulty.PEACEFUL) return 0;
		if (diff == Difficulty.EASY) d = Math.min(d / 2 + 1, d);
		if (diff == Difficulty.HARD) d *= 1.5;
		double armor = p.getArmorValue(), tough = p.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
		double cut = Math.max(armor * 0.2, Math.min(20, armor - d / (2 + tough / 4)));
		int guard = 0;
		for (EquipmentSlot e : ARMOR) {
			ItemStack worn = p.getItemBySlot(e);
			guard += Util.enchant(worn, Enchantments.PROTECTION) + 2 * Util.enchant(worn, Enchantments.BLAST_PROTECTION);
		}
		return d * (1 - cut / 25) * (1 - Math.min(20, guard) / 25.0);
	}

	private static double exposure(AABB b, Vec3 at) {
		int open = 0;
		for (int x = 0; x < 3; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 3; z++) {
			Vec3 from = new Vec3(b.minX + (b.maxX - b.minX) * x / 2, b.minY + (b.maxY - b.minY) * y / 3,
					b.minZ + (b.maxZ - b.minZ) * z / 2);
			if (Util.clear(from, at)) open++;
		}
		return open / 36.0;
	}
}
