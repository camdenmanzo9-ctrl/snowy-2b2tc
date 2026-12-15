package com.snowy.anarchy;

import java.util.Set;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class Survival {
	private Survival() { }

	static final class AutoTotem extends Module {
		AutoTotem() {
			super("Auto Totem", Category.SURVIVAL, "Keeps a totem in your offhand.");
		}

		@Override
		public void tick() {
			if (mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return;
			if (mc.player.containerMenu != mc.player.inventoryMenu || !mc.player.containerMenu.getCarried().isEmpty()) return;
			int slot = Util.find(s -> s.is(Items.TOTEM_OF_UNDYING), 36);
			if (slot < 0) return;
			// Button 40 swaps the slot with the offhand. Hotbar slots are numbered 36-44 in the menu.
			mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, slot < 9 ? slot + 36 : slot, 40,
					ContainerInput.SWAP, mc.player);
		}
	}

	static final class AutoEat extends Module {
		private static final Set<Item> SKIP = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO,
				Items.PUFFERFISH, Items.CHICKEN, Items.CHORUS_FRUIT, Items.SUSPICIOUS_STEW,
				Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE);
		final Setting hunger = slider("Eat at hunger", 14, 1, 19, 1);
		private int oldSlot = -1;

		AutoEat() {
			super("Auto Eat", Category.SURVIVAL, "Eats food from your hotbar when you get hungry. Saves golden apples.");
		}

		@Override
		public void tick() {
			boolean hungry = mc.player.getFoodData().getFoodLevel() <= hunger.get();
			boolean finishing = oldSlot >= 0 && mc.player.isUsingItem();
			int slot = hungry || finishing ? bestFood() : -1;
			if (slot < 0 || mc.screen != null || !finishing && facingContainer()) {
				stop();
				return;
			}
			if (oldSlot < 0) oldSlot = mc.player.getInventory().getSelectedSlot();
			if (!finishing) mc.player.getInventory().setSelectedSlot(slot);
			mc.options.keyUse.setDown(true);
			Util.claim();
		}

		private int bestFood() {
			int best = -1;
			float most = -1;
			for (int i = 0; i < 9; i++) {
				ItemStack s = mc.player.getInventory().getItem(i);
				FoodProperties food = s.get(DataComponents.FOOD);
				if (food != null && !SKIP.contains(s.getItem()) && food.saturation() > most) {
					best = i;
					most = food.saturation();
				}
			}
			return best;
		}

		private boolean facingContainer() {
			return mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
					&& mc.level.getBlockState(b.getBlockPos()).hasBlockEntity();
		}

		private void stop() {
			if (oldSlot < 0) return;
			mc.options.keyUse.setDown(false);
			mc.player.getInventory().setSelectedSlot(oldSlot);
			oldSlot = -1;
		}

		@Override
		protected void onDisable() {
			stop();
		}
	}

	static final class AutoDisconnect extends Module {
		final Setting health = slider("Health", 6, 1, 19, 1);
		final Setting noTotems = toggle("No totems only", true);

		AutoDisconnect() {
			super("Auto Disconnect", Category.SURVIVAL, "Leaves the server when your health gets low, then turns itself off.");
		}

		@Override
		public void tick() {
			float hp = mc.player.getHealth();
			if (hp <= 0 || hp > health.get()) return;
			if (noTotems.on() && (mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
					|| Util.find(s -> s.is(Items.TOTEM_OF_UNDYING), 36) >= 0)) return;
			setEnabled(false);
			Client.save();
			mc.player.connection.handleDisconnect(new ClientboundDisconnectPacket(
					Component.literal("Auto Disconnect: health was " + Math.round(hp))));
		}
	}

	static final class NoFall extends Module {
		private int placedAge = -1;

		NoFall() {
			super("No Fall", Category.SURVIVAL, "Lands you on water, then picks it up. Keep a water bucket in your hotbar.");
		}

		@Override
		public void tick() {
			if (placedAge >= 0) {
				pickUp();
				return;
			}
			double fall = -mc.player.getDeltaMovement().y;
			if (mc.player.fallDistance < 3 || fall <= 0 || mc.player.isFallFlying() || mc.player.isInWater()
					|| mc.level.dimension() == Level.NETHER) return;
			int slot = Util.hotbar(s -> s.is(Items.WATER_BUCKET));
			if (slot < 0) return;
			Vec3 eye = mc.player.getEyePosition();
			double reach = mc.player.blockInteractionRange();
			BlockHitResult ground = Util.ray(eye, eye.add(0, -(reach + fall * 3), 0));
			if (ground.getType() == HitResult.Type.MISS) return;
			boolean ready = mc.player.getXRot() > 89.5f;
			Util.aim(mc.player.getYRot(), 90);
			if (ready && eye.y - ground.getLocation().y <= reach) {
				use(slot);
				placedAge = 0;
			}
		}

		private void pickUp() {
			placedAge++;
			int slot = Util.hotbar(s -> s.is(Items.BUCKET));
			if (placedAge > 40 || placedAge > 3 && slot < 0) {
				placedAge = -1;
				return;
			}
			Util.aim(mc.player.getYRot(), 90);
			if (slot >= 0 && placedAge > 2 && (mc.player.isInWater() || mc.player.onGround())) {
				use(slot);
				placedAge = -1;
			}
		}

		private static void use(int slot) {
			int old = mc.player.getInventory().getSelectedSlot();
			mc.player.getInventory().setSelectedSlot(slot);
			mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
			mc.player.getInventory().setSelectedSlot(old);
		}

		@Override
		protected void onDisable() {
			placedAge = -1;
		}
	}
}
