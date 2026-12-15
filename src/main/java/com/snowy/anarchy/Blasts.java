package com.snowy.anarchy;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;

final class Blasts {
	private Blasts() { }

	private abstract static class Bomb extends Module {
		final Setting minDamage = slider("Min damage", 6, 1, 36, 1);
		final Setting maxSelf = slider("Max self dmg", 12, 1, 36, 1);
		final Setting delay = slider("Place delay", 4, 0, 20, 1);
		int wait;

		Bomb(String name, String description) {
			super(name, Category.COMBAT, description);
		}

		/** Sets off or fills one that's already placed. Returns true if it used this tick. */
		abstract boolean existing(Player target, BlockPos p, BlockState s);

		/** Where the blast would be if placed on top of this block, or null if it can't go there. */
		abstract BlockPos blast(BlockPos floor);

		abstract int slot();

		abstract boolean worksHere();

		@Override
		public void tick() {
			if (wait > 0) wait--;
			if (Util.busy() || mc.player.isUsingItem() || !worksHere()) return;
			Player target = Util.nearestEnemy(8);
			if (target == null) return;
			BlockPos me = mc.player.blockPosition(), best = null;
			double most = 0;
			int slot = wait > 0 ? -1 : slot();
			for (BlockPos p : BlockPos.betweenClosed(me.offset(-4, -3, -4), me.offset(4, 3, 4))) {
				BlockState s = mc.level.getBlockState(p);
				if (s.isAir()) continue;
				if (existing(target, p, s)) return;
				if (slot < 0 || s.canBeReplaced() || s.hasBlockEntity() || !Util.canReachTop(p)) continue;
				BlockPos at = blast(p);
				if (at == null) continue;
				Vec3 middle = Vec3.atCenterOf(at);
				if (!safe(middle, false)) continue;
				double hit = Combat.damage(target, middle, 10, false);
				if (hit >= minDamage.get() && hit > most) {
					best = p.immutable();
					most = hit;
				}
			}
			if (best != null && Util.placeOnTop(best, slot)) wait = (int) delay.get();
		}

		boolean safe(Vec3 at, boolean open) {
			double self = Combat.damage(mc.player, at, 10, open);
			return self <= maxSelf.get() && self < Util.health(mc.player) - 1;
		}
	}

	static final class AnchorAura extends Bomb {
		AnchorAura() {
			super("Anchor Aura", "Blows up respawn anchors near enemies. Needs anchors and glowstone. Not in the Nether.");
		}

		@Override
		boolean worksHere() {
			return mc.level.dimension() != Level.NETHER;
		}

		@Override
		int slot() {
			return Util.hotbar(s -> s.is(Items.GLOWSTONE)) < 0 ? -1 : Util.hotbar(s -> s.is(Items.RESPAWN_ANCHOR));
		}

		@Override
		BlockPos blast(BlockPos floor) {
			BlockPos at = floor.above();
			return mc.level.getBlockState(at).canBeReplaced() && Util.free(at) ? at : null;
		}

		@Override
		boolean existing(Player target, BlockPos p, BlockState s) {
			if (!s.is(Blocks.RESPAWN_ANCHOR)) return false;
			Vec3 middle = Vec3.atCenterOf(p);
			if (target.position().distanceTo(middle) > 5 || !safe(middle, true)) return false;
			boolean charged = s.getValue(RespawnAnchorBlock.CHARGE) > 0;
			int slot = Util.hotbar(i -> i.is(Items.GLOWSTONE) != charged);
			return slot >= 0 && Util.interact(p, slot);
		}
	}

	static final class BedAura extends Bomb {
		BedAura() {
			super("Bed Aura", "Blows up beds near enemies. Only works in the Nether and the End.");
		}

		@Override
		boolean worksHere() {
			return mc.level.dimension() != Level.OVERWORLD;
		}

		@Override
		int slot() {
			return Util.hotbar(s -> s.getItem() instanceof BedItem);
		}

		@Override
		BlockPos blast(BlockPos floor) {
			// The head of the bed goes one block further the way you're facing.
			Vec3 way = Util.top(floor).subtract(mc.player.getEyePosition());
			BlockPos foot = floor.above();
			BlockPos head = foot.relative(Direction.fromYRot(Math.toDegrees(Math.atan2(way.z, way.x)) - 90));
			return mc.level.getBlockState(foot).canBeReplaced() && mc.level.getBlockState(head).canBeReplaced() ? head : null;
		}

		@Override
		boolean existing(Player target, BlockPos p, BlockState s) {
			if (!(s.getBlock() instanceof BedBlock)) return false;
			Vec3 middle = Vec3.atCenterOf(p);
			return target.position().distanceTo(middle) <= 5 && safe(middle, true)
					&& Util.interact(p, mc.player.getInventory().getSelectedSlot());
		}
	}

	static final class AutoCity extends Module {
		private boolean mining;

		AutoCity() {
			super("Auto City", Category.COMBAT, "Mines the obsidian next to an enemy so crystals can hit them. Use with Auto Tool.");
		}

		@Override
		public void tick() {
			Player enemy = Util.busy() || mc.player.isUsingItem() || mc.screen != null ? null : Util.nearestEnemy(6);
			BlockPos target = enemy == null ? null : side(enemy.blockPosition());
			if (target == null) {
				stop();
				return;
			}
			Util.aimAt(Vec3.atCenterOf(target));
			// Holds the mine key only once you're really looking at that block.
			boolean onIt = mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && b.getBlockPos().equals(target);
			if (onIt) {
				mining = true;
				mc.options.keyAttack.setDown(true);
			} else {
				stop();
			}
		}

		private static BlockPos side(BlockPos feet) {
			BlockPos best = null;
			Vec3 eye = mc.player.getEyePosition();
			double near = mc.player.blockInteractionRange();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos p = feet.relative(d);
				Vec3 middle = Vec3.atCenterOf(p);
				if (!mc.level.getBlockState(p).is(Blocks.OBSIDIAN) || eye.distanceTo(middle) > near) continue;
				if (!Util.ray(eye, middle).getBlockPos().equals(p)) continue;
				best = p;
				near = eye.distanceTo(middle);
			}
			return best;
		}

		private void stop() {
			if (mining) mc.options.keyAttack.setDown(false);
			mining = false;
		}

		@Override
		protected void onDisable() {
			stop();
		}
	}

	static final class AutoWeapon extends Module {
		final Setting prefer = choice("Prefer", "sword", "axe", "strongest");

		AutoWeapon() {
			super("Auto Weapon", Category.COMBAT, "Switches to your best weapon when you or Kill Aura hit something.");
		}

		/** Switches just before your own hits land. Kill Aura calls pick() itself. */
		void register() {
			AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
				if (enabled() && player == mc.player && entity instanceof LivingEntity) pick();
				return InteractionResult.PASS;
			});
		}

		void pick() {
			int now = mc.player.getInventory().getSelectedSlot(), best = now;
			double most = score(mc.player.getInventory().getItem(now));
			for (int i = 0; i < 9; i++) {
				double s = score(mc.player.getInventory().getItem(i));
				if (s > most) {
					best = i;
					most = s;
				}
			}
			if (best != now) mc.player.getInventory().setSelectedSlot(best);
		}

		private double score(ItemStack s) {
			var stats = s.get(DataComponents.ATTRIBUTE_MODIFIERS);
			if (stats == null || Util.nearlyBroken(s)) return 0;
			double[] damage = {0};
			stats.forEach(EquipmentSlot.MAINHAND, (what, amount) -> {
				if (what.equals(Attributes.ATTACK_DAMAGE)) damage[0] += amount.amount();
			});
			if (damage[0] <= 0) return 0;
			boolean liked = prefer.get() == 0 && s.is(ItemTags.SWORDS) || prefer.get() == 1 && s.is(ItemTags.AXES);
			return damage[0] + Util.enchant(s, Enchantments.SHARPNESS) * 0.5 + (liked ? 100 : 0);
		}
	}

	static final class Criticals extends Module {
		Criticals() {
			super("Criticals", Category.COMBAT, "Kill Aura jumps and hits on the way down, for critical hits.");
		}

		/** True when a hit right now would be critical. Jumps if you're standing. */
		boolean ready() {
			if (mc.player.isInWater() || mc.player.onClimbable() || mc.player.isPassenger()) return true;
			if (mc.player.onGround()) {
				Util.tap(mc.options.keyJump);
				return false;
			}
			return mc.player.fallDistance > 0;
		}
	}
}
