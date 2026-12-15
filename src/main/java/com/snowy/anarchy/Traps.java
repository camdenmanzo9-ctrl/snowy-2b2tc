package com.snowy.anarchy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Modules that place blocks around you or an enemy. Blocks come from your hotbar. */
final class Traps {
	private static final Predicate<ItemStack> OBSIDIAN = s -> s.is(Items.OBSIDIAN), WEB = s -> s.is(Items.COBWEB),
			ANVIL = s -> s.is(Items.ANVIL) || s.is(Items.CHIPPED_ANVIL) || s.is(Items.DAMAGED_ANVIL);

	private Traps() { }

	private abstract static class Placer extends Module {
		private final Predicate<ItemStack> block;
		private final boolean solid;

		Placer(String name, Predicate<ItemStack> block, boolean solid, String description) {
			super(name, Category.COMBAT, description);
			this.block = block;
			this.solid = solid;
		}

		/** Where blocks should go, most useful first. */
		abstract List<BlockPos> spots();

		@Override
		public void tick() {
			if (Util.busy() || mc.player.isUsingItem()) return;
			int slot = Util.hotbar(block);
			if (slot < 0) return;
			for (BlockPos p : spots()) {
				if (!mc.level.getBlockState(p).canBeReplaced() || solid && !Util.free(p)) continue;
				if (Util.place(p, slot)) return;
			}
			if (needsJump() && mc.player.onGround()) Util.tap(mc.options.keyJump);
		}

		/** True if the last block can only be reached from higher up. */
		boolean needsJump() {
			return false;
		}

		static List<BlockPos> onEnemy(int up) {
			Player p = Util.nearestEnemy(5);
			return p == null ? List.of() : List.of(p.blockPosition().above(up));
		}

		/**
		 * Walls and a roof. The far side goes first, so the near wall doesn't hide it. One extra
		 * roof block on the far side gives the middle one something to stick to.
		 */
		static List<BlockPos> cage(BlockPos feet) {
			List<BlockPos> out = new ArrayList<>();
			out.add(feet.above(2));
			List<Direction> sides = new ArrayList<>();
			Direction.Plane.HORIZONTAL.forEach(sides::add);
			sides.sort(Comparator.comparingDouble(d -> -Util.top(feet.relative(d)).distanceTo(Module.mc.player.position())));
			for (Direction d : sides) for (int up = 0; up < 2; up++) out.add(feet.relative(d).above(up));
			if (Module.mc.level.getBlockState(feet.above(2)).canBeReplaced()) out.add(feet.relative(sides.getFirst()).above(2));
			return out;
		}

		/** The walls are up but there's no roof. You can only see the top of a wall while jumping. */
		static boolean roofless(BlockPos feet) {
			if (!Module.mc.level.getBlockState(feet.above(2)).canBeReplaced()) return false;
			for (int up = 0; up < 2; up++) for (Direction d : Direction.Plane.HORIZONTAL) {
				if (Module.mc.level.getBlockState(feet.relative(d).above(up)).canBeReplaced()) return false;
			}
			return true;
		}
	}

	static final class AutoTrap extends Placer {
		AutoTrap() {
			super("Auto Trap", OBSIDIAN, true, "Boxes the closest enemy in with obsidian.");
		}

		@Override
		List<BlockPos> spots() {
			Player p = Util.nearestEnemy(5);
			return p == null ? List.of() : cage(p.blockPosition());
		}

		@Override
		boolean needsJump() {
			Player p = Util.nearestEnemy(5);
			return p != null && roofless(p.blockPosition());
		}
	}

	static final class SelfTrap extends Placer {
		private BlockPos feet;

		SelfTrap() {
			super("Self Trap", OBSIDIAN, true, "Boxes you in with obsidian, roof included.");
		}

		@Override
		List<BlockPos> spots() {
			// Keeps the same spot while jumping to place the roof.
			if (feet == null || mc.player.onGround()) feet = mc.player.blockPosition();
			return cage(feet);
		}

		@Override
		boolean needsJump() {
			return roofless(feet);
		}
	}

	static final class AutoWeb extends Placer {
		AutoWeb() {
			super("Auto Web", WEB, false, "Puts a cobweb on the closest enemy's feet.");
		}

		@Override
		List<BlockPos> spots() {
			return onEnemy(0);
		}
	}

	static final class SelfWeb extends Placer {
		SelfWeb() {
			super("Self Web", WEB, false, "Puts a cobweb on your own feet, so it's harder to move you.");
		}

		@Override
		List<BlockPos> spots() {
			return List.of(mc.player.blockPosition());
		}
	}

	static final class AutoAnvil extends Placer {
		AutoAnvil() {
			super("Auto Anvil", ANVIL, true, "Drops anvils on the closest enemy. Needs a block next to the spot above them.");
		}

		@Override
		List<BlockPos> spots() {
			return onEnemy(2);
		}
	}

	static final class SelfAnvil extends Placer {
		SelfAnvil() {
			super("Self Anvil", ANVIL, true, "Drops one anvil on you, then turns off. Needs a block next to the spot above you.");
		}

		@Override
		List<BlockPos> spots() {
			return List.of(mc.player.blockPosition().above(2));
		}

		@Override
		public void tick() {
			super.tick();
			BlockState above = mc.level.getBlockState(mc.player.blockPosition().above(2));
			if (above.getBlock() instanceof AnvilBlock) setEnabled(false);
		}
	}

	static final class AntiAnvil extends Placer {
		AntiAnvil() {
			super("Anti Anvil", OBSIDIAN, true, "Puts obsidian over your head when an anvil is falling on you.");
		}

		@Override
		List<BlockPos> spots() {
			for (Entity e : mc.level.entitiesForRendering()) {
				if (e instanceof FallingBlockEntity f && f.getBlockState().getBlock() instanceof AnvilBlock
						&& f.getY() > mc.player.getY() + 2 && Math.abs(f.getX() - mc.player.getX()) < 1.3
						&& Math.abs(f.getZ() - mc.player.getZ()) < 1.3) return List.of(mc.player.blockPosition().above(2));
			}
			return List.of();
		}
	}

	static final class AntiBed extends Placer {
		AntiBed() {
			super("Anti Bed", s -> s.is(Items.STRING), false, "Puts string at your feet so nobody can place a bed there.");
		}

		@Override
		List<BlockPos> spots() {
			return List.of(mc.player.blockPosition());
		}
	}

	static final class HoleFiller extends Placer {
		HoleFiller() {
			super("Hole Filler", OBSIDIAN, true, "Fills safe holes near an enemy before they get in.");
		}

		@Override
		List<BlockPos> spots() {
			Player enemy = Util.nearestEnemy(8);
			List<BlockPos> out = new ArrayList<>();
			if (enemy == null) return out;
			BlockPos me = mc.player.blockPosition();
			for (BlockPos p : BlockPos.betweenClosed(me.offset(-4, -3, -4), me.offset(4, 1, 4))) {
				if (!p.equals(me) && enemy.position().distanceTo(Util.top(p.below())) < 3 && hole(p)) out.add(p.immutable());
			}
			return out;
		}

		private static boolean hole(BlockPos p) {
			if (!mc.level.getBlockState(p).isAir() || !mc.level.getBlockState(p.above()).isAir() || !hard(p.below())) return false;
			for (Direction d : Direction.Plane.HORIZONTAL) if (!hard(p.relative(d))) return false;
			return true;
		}

		private static boolean hard(BlockPos p) {
			BlockState s = mc.level.getBlockState(p);
			return s.is(Blocks.OBSIDIAN) || s.is(Blocks.BEDROCK);
		}
	}
}
