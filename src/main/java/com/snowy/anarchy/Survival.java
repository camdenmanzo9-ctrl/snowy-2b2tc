package com.snowy.anarchy;

import java.util.Set;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.food.FoodProperties;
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
			super("Auto Totem", Category.PLAYER, "Keeps a totem in your offhand.");
		}

		@Override
		public void tick() {
			// Offhand Switch does this job itself while it's on.
			if (!Client.OFFHAND.enabled()) Util.toOffhand(Items.TOTEM_OF_UNDYING);
		}
	}

	/** Holds right click on a food item until it's eaten. Only one of these eats at a time. */
	private abstract static class Eater extends Module {
		private static Eater eating;
		private int oldSlot;

		Eater(String name, String description) {
			super(name, Category.PLAYER, description);
		}

		abstract boolean wanted();

		abstract int food();

		@Override
		public void tick() {
			if (eating != null && eating != this) return;
			boolean finishing = eating == this && mc.player.isUsingItem();
			int slot = wanted() || finishing ? food() : -1;
			if (slot < 0 || mc.screen != null || !finishing && facingContainer()) {
				stop();
				return;
			}
			if (eating == null) oldSlot = mc.player.getInventory().getSelectedSlot();
			eating = this;
			if (!finishing) mc.player.getInventory().setSelectedSlot(slot);
			mc.options.keyUse.setDown(true);
			Util.claim();
		}

		private static boolean facingContainer() {
			return mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
					&& mc.level.getBlockState(b.getBlockPos()).hasBlockEntity();
		}

		private void stop() {
			if (eating != this) return;
			eating = null;
			mc.options.keyUse.setDown(false);
			mc.player.getInventory().setSelectedSlot(oldSlot);
		}

		@Override
		protected void onDisable() {
			stop();
		}
	}

	static final class AutoEat extends Eater {
		private static final Set<Item> SKIP = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO,
				Items.PUFFERFISH, Items.CHICKEN, Items.CHORUS_FRUIT, Items.SUSPICIOUS_STEW,
				Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE);
		final Setting hunger = slider("Eat at hunger", 14, 1, 19, 1);

		AutoEat() {
			super("Auto Eat", "Eats food from your hotbar when you get hungry. Saves golden apples.");
		}

		@Override
		boolean wanted() {
			return mc.player.getFoodData().getFoodLevel() <= hunger.get();
		}

		@Override
		int food() {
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
	}

	static final class AutoGap extends Eater {
		final Setting health = slider("Eat at health", 10, 1, 19, 1);
		final Setting enchanted = toggle("Use enchanted", false);

		AutoGap() {
			super("Auto Gap", "Eats a golden apple from your hotbar when your health is low.");
		}

		@Override
		boolean wanted() {
			return mc.player.getHealth() <= health.get();
		}

		@Override
		int food() {
			int best = enchanted.on() ? Util.hotbar(s -> s.is(Items.ENCHANTED_GOLDEN_APPLE)) : -1;
			return best >= 0 ? best : Util.hotbar(s -> s.is(Items.GOLDEN_APPLE));
		}
	}

	static final class AutoRespawn extends Module {
		private int wait;

		AutoRespawn() {
			super("Auto Respawn", Category.PLAYER, "Respawns you right after you die.");
		}

		@Override
		public boolean runsDead() {
			return true;
		}

		@Override
		public void tick() {
			if (wait > 0) wait--;
			if (wait > 0 || !mc.player.isDeadOrDying()) return;
			mc.player.respawn();
			mc.setScreen(null);
			wait = 20;
		}
	}

	static final class AutoDisconnect extends Module {
		final Setting health = slider("Health", 6, 1, 19, 1);
		final Setting noTotems = toggle("No totems only", true);

		AutoDisconnect() {
			super("Auto Disconnect", Category.PLAYER, "Leaves the server when your health gets low, then turns itself off.");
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
		final Setting mode = choice("Mode", "straight", "water");
		private int placedAge = -1;

		NoFall() {
			super("No Fall", Category.PLAYER, "No fall damage. Straight needs no items. Water uses a bucket, for strict anti-cheats.");
		}

		@Override
		public void tick() {
			if (placedAge >= 0) {
				pickUp();
				return;
			}
			if (mode.get() == 0) {
				// Tells the server we're standing, so it never counts up the fall.
				if (mc.player.fallDistance > 2 && !mc.player.isFallFlying()) {
					mc.player.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
				}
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
				Util.use(slot);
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
				Util.use(slot);
				placedAge = -1;
			}
		}

		@Override
		protected void onDisable() {
			placedAge = -1;
		}
	}
}
