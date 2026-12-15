package com.snowy.anarchy;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

final class Gear {
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD, EquipmentSlot.FEET};

	private Gear() { }

	static final class AutoArmor extends Module {
		final Setting keepElytra = toggle("Keep elytra on", true);
		private int wait;

		AutoArmor() {
			super("Auto Armor", Category.PLAYER, "Wears your best armor. Swaps out pieces that are about to break.");
		}

		@Override
		public void tick() {
			// Waits while your inventory is open, so you can still take armor off.
			if (wait-- > 0 || mc.screen != null || !Util.canClickInventory()) return;
			for (EquipmentSlot type : ARMOR) {
				ItemStack worn = mc.player.getItemBySlot(type);
				if (keepElytra.on() && worn.has(DataComponents.GLIDER)) continue;
				int best = -1;
				double most = score(worn, type);
				for (int i = 0; i < 36; i++) {
					double s = score(mc.player.getInventory().getItem(i), type);
					if (s > most) {
						best = i;
						most = s;
					}
				}
				if (best < 0) continue;
				Util.wear(best, type);
				wait = 5;
				return;
			}
		}

		static double score(ItemStack s, EquipmentSlot type) {
			var wear = s.get(DataComponents.EQUIPPABLE);
			var stats = s.get(DataComponents.ATTRIBUTE_MODIFIERS);
			if (wear == null || wear.slot() != type || stats == null) return 0;
			double[] total = {0};
			stats.forEach(type, (what, amount) -> {
				if (what.equals(Attributes.ARMOR)) total[0] += amount.amount() * 5;
				if (what.equals(Attributes.ARMOR_TOUGHNESS)) total[0] += amount.amount() * 2;
			});
			if (total[0] <= 0) return 0;
			if (Util.nearlyBroken(s)) return 1;
			return total[0] + 3 * Util.enchant(s, Enchantments.PROTECTION) + 3 * Util.enchant(s, Enchantments.BLAST_PROTECTION);
		}
	}

	static final class AutoTool extends Module {
		final Setting goBack = toggle("Switch back", true);
		private int held, oldSlot = -1, toolSlot;

		AutoTool() {
			super("Auto Tool", Category.PLAYER, "Switches to the fastest tool in your hotbar while you hold mine.");
		}

		@Override
		public void tick() {
			if (mc.screen != null || !mc.options.keyAttack.isDown()) {
				stop();
				return;
			}
			// A quick click in a fight shouldn't swap your sword away.
			if (++held < 3 || mc.player.isUsingItem() || mc.player.isCreative()) return;
			if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
			BlockState block = mc.level.getBlockState(hit.getBlockPos());
			int now = mc.player.getInventory().getSelectedSlot(), best = now;
			double most = speed(mc.player.getInventory().getItem(now), block);
			for (int i = 0; i < 9; i++) {
				double s = speed(mc.player.getInventory().getItem(i), block);
				if (s > most) {
					best = i;
					most = s;
				}
			}
			if (best == now) return;
			if (oldSlot < 0) oldSlot = now;
			toolSlot = best;
			mc.player.getInventory().setSelectedSlot(best);
		}

		private static double speed(ItemStack s, BlockState block) {
			if (Util.nearlyBroken(s)) return 0;
			double v = s.getDestroySpeed(block);
			int efficiency = Util.enchant(s, Enchantments.EFFICIENCY);
			if (v > 1 && efficiency > 0) v += efficiency * efficiency + 1;
			return block.requiresCorrectToolForDrops() && !s.isCorrectToolForDrops(block) ? v * 0.3 : v;
		}

		private void stop() {
			held = 0;
			if (oldSlot < 0) return;
			// Leaves your slot alone if you picked a different one yourself.
			if (goBack.on() && mc.player.getInventory().getSelectedSlot() == toolSlot) {
				mc.player.getInventory().setSelectedSlot(oldSlot);
			}
			oldSlot = -1;
		}

		@Override
		protected void onDisable() {
			stop();
		}
	}

	private static final EquipmentSlot[] ALL = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
			EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

	/** True if any Mending gear is below this much durability. */
	private static boolean below(double percent) {
		for (EquipmentSlot e : ALL) {
			ItemStack s = Module.mc.player.getItemBySlot(e);
			if (!s.isDamageableItem() || Util.enchant(s, Enchantments.MENDING) == 0) continue;
			if (100.0 * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage() < percent) return true;
		}
		return false;
	}

	/** Shared by the modules that throw XP bottles at your feet. */
	private abstract static class XpModule extends Module {
		final Setting delay;
		private int wait;

		XpModule(String name, String description) {
			super(name, Category.PLAYER, description);
			delay = slider("Throw delay", 2, 1, 10, 1);
		}

		abstract boolean wanted();

		@Override
		public void tick() {
			if (wait > 0) wait--;
			if (Util.busy() || mc.player.isUsingItem() || mc.screen != null || !wanted()) return;
			int slot = Util.hotbar(s -> s.is(Items.EXPERIENCE_BOTTLE));
			if (slot < 0) {
				finish("no XP bottles in your hotbar");
				return;
			}
			boolean ready = mc.player.getXRot() > 89;
			Util.aim(mc.player.getYRot(), 90);
			if (!ready || wait > 0) return;
			Util.use(slot);
			mc.player.swing(InteractionHand.MAIN_HAND);
			wait = (int) delay.get();
		}

		void finish(String why) {
			setEnabled(false);
			mc.player.sendOverlayMessage(Component.literal(name + " off: " + why));
		}
	}

	static final class AutoMend extends XpModule {
		final Setting target = slider("Repair to %", 95, 10, 100, 5);

		AutoMend() {
			super("Auto Mend", "Throws XP bottles at your feet to fix Mending gear, then turns off.");
		}

		@Override
		boolean wanted() {
			if (below(target.get())) return true;
			finish("your Mending gear is repaired");
			return false;
		}
	}

	static final class AutoExp extends XpModule {
		final Setting start = slider("Start below %", 30, 5, 95, 5);
		final Setting stop = slider("Stop at %", 80, 10, 100, 5);
		private boolean going;

		AutoExp() {
			super("Auto Exp", "Stays on and throws XP bottles whenever Mending gear gets low.");
		}

		@Override
		boolean wanted() {
			return going = below(going ? Math.max(start.get(), stop.get()) : start.get());
		}
	}

	static final class ExpThrower extends XpModule {
		ExpThrower() {
			super("Exp Thrower", "Throws XP bottles at your feet for as long as it's on.");
		}

		@Override
		boolean wanted() {
			return true;
		}
	}

	static final class ChestSwap extends Module {
		ChestSwap() {
			super("Chest Swap", Category.PLAYER, "Swaps between your elytra and best chestplate, then turns off. Set a key for it.");
		}

		@Override
		public void tick() {
			setEnabled(false);
			if (!Util.canClickInventory()) return;
			int best = -1;
			if (mc.player.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER)) {
				double most = 0;
				for (int i = 0; i < 36; i++) {
					double s = AutoArmor.score(mc.player.getInventory().getItem(i), EquipmentSlot.CHEST);
					if (s > most) {
						best = i;
						most = s;
					}
				}
			} else {
				best = Util.find(s -> s.has(DataComponents.GLIDER), 36);
			}
			if (best >= 0) Util.wear(best, EquipmentSlot.CHEST);
		}
	}

	static final class AutoReplenish extends Module {
		final Setting min = slider("Refill at", 16, 1, 48, 1);
		private int wait;

		AutoReplenish() {
			super("Auto Replenish", Category.PLAYER, "Tops up hotbar stacks from your inventory before they run out.");
		}

		@Override
		public void tick() {
			if (wait-- > 0 || mc.screen != null || !Util.canClickInventory()) return;
			for (int i = 0; i < 9; i++) {
				ItemStack have = mc.player.getInventory().getItem(i);
				if (have.isEmpty() || have.getMaxStackSize() < 2) continue;
				if (have.getCount() > Math.min(min.get(), have.getMaxStackSize() / 2)) continue;
				for (int j = 9; j < 36; j++) {
					if (!ItemStack.isSameItemSameComponents(have, mc.player.getInventory().getItem(j))) continue;
					Util.click(j, 0, ContainerInput.PICKUP);
					Util.click(Util.menuSlot(i), 0, ContainerInput.PICKUP);
					if (!mc.player.containerMenu.getCarried().isEmpty()) Util.click(j, 0, ContainerInput.PICKUP);
					wait = 5;
					return;
				}
			}
		}
	}
}
