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
			super("Auto Armor", Category.SURVIVAL, "Wears your best armor. Swaps out pieces that are about to break.");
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
				int from = Util.menuSlot(best);
				Util.click(from, 0, ContainerInput.PICKUP);
				Util.click(8 - type.getIndex(), 0, ContainerInput.PICKUP);
				if (!mc.player.containerMenu.getCarried().isEmpty()) Util.click(from, 0, ContainerInput.PICKUP);
				wait = 5;
				return;
			}
		}

		private static double score(ItemStack s, EquipmentSlot type) {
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
			super("Auto Tool", Category.SURVIVAL, "Switches to the fastest tool in your hotbar while you hold mine.");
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

	static final class AutoMend extends Module {
		private static final EquipmentSlot[] ALL = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
				EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
		final Setting target = slider("Repair to %", 95, 10, 100, 5);
		final Setting delay = slider("Throw delay", 2, 1, 10, 1);
		private int wait;

		AutoMend() {
			super("Auto Mend", Category.SURVIVAL, "Throws XP bottles at your feet to fix Mending gear, then turns off.");
		}

		@Override
		public void tick() {
			if (wait > 0) wait--;
			if (Util.busy() || mc.player.isUsingItem() || mc.screen != null) return;
			if (!needsRepair()) {
				finish("your Mending gear is repaired");
				return;
			}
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

		private boolean needsRepair() {
			for (EquipmentSlot e : ALL) {
				ItemStack s = mc.player.getItemBySlot(e);
				if (!s.isDamageableItem() || Util.enchant(s, Enchantments.MENDING) == 0) continue;
				if (100.0 * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage() < target.get()) return true;
			}
			return false;
		}

		private void finish(String why) {
			setEnabled(false);
			mc.player.sendOverlayMessage(Component.literal("Auto Mend off: " + why));
		}
	}
}
