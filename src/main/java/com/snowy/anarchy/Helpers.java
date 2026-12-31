package com.snowy.anarchy;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.snowy.anarchy.mixin.FishingHookAccessor;
import com.snowy.anarchy.mixin.GameModeAccessor;
import com.snowy.anarchy.mixin.MinecraftAccessor;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;

/** The smaller Player modules. */
final class Helpers {
	private Helpers() { }

	private static boolean placing() {
		var mc = Module.mc;
		return mc.screen == null && mc.options.keyUse.isDown() && !mc.player.isUsingItem()
				&& mc.player.getMainHandItem().getItem() instanceof BlockItem
				&& (mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS);
	}

	private static void placeAt(BlockHitResult hit) {
		Module.mc.gameMode.useItemOn(Module.mc.player, InteractionHand.MAIN_HAND, hit);
		Module.mc.player.swing(InteractionHand.MAIN_HAND);
	}

	static final class AirPlace extends Module {
		final Setting range = slider("Distance", 3.5, 2, 4.5, 0.5);
		private int wait;

		AirPlace() {
			super("Air Place", Category.PLAYER, "Places blocks in mid-air. The anti-cheat may block this.");
		}

		@Override
		public void tick() {
			if (wait-- > 0 || !placing()) return;
			BlockPos p = BlockPos.containing(mc.player.getEyePosition().add(mc.player.getViewVector(1).scale(range.get())));
			if (!mc.level.getBlockState(p).canBeReplaced() || !Util.free(p)) return;
			placeAt(new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false));
			wait = 4;
		}
	}

	static final class LiquidInteract extends Module {
		private int wait;

		LiquidInteract() {
			super("Liquid Interact", Category.PLAYER, "Lets you place blocks on water and lava.");
		}

		@Override
		public void tick() {
			if (wait-- > 0 || !placing()) return;
			if (mc.player.pick(mc.player.blockInteractionRange(), 1, true) instanceof BlockHitResult hit
					&& hit.getType() == HitResult.Type.BLOCK) {
				placeAt(hit);
				wait = 4;
			}
		}
	}

	static final class GhostHand extends Module {
		private boolean held;

		GhostHand() {
			super("Ghost Hand", Category.PLAYER, "Opens a chest or shulker behind the block you click. The anti-cheat may block this.");
		}

		@Override
		public void tick() {
			boolean down = mc.options.keyUse.isDown(), pressed = down && !held;
			held = down;
			if (!pressed || mc.screen != null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
			if (mc.level.getBlockState(hit.getBlockPos()).hasBlockEntity()) return;
			Vec3 eye = mc.player.getEyePosition(), look = mc.player.getViewVector(1);
			for (double d = 0; d < mc.player.blockInteractionRange(); d += 0.1) {
				Vec3 at = eye.add(look.scale(d));
				BlockPos p = BlockPos.containing(at);
				BlockEntity b = mc.level.getBlockEntity(p);
				if (b instanceof BaseContainerBlockEntity || b instanceof EnderChestBlockEntity) {
					placeAt(new BlockHitResult(at, hit.getDirection(), p, false));
					return;
				}
			}
		}
	}

	static final class AntiAfk extends Module {
		final Setting every = slider("Every (seconds)", 10, 2, 60, 1);
		final Setting jump = toggle("Jump", true);
		final Setting turn = toggle("Turn", true);
		private int age;

		AntiAfk() {
			super("Anti AFK", Category.PLAYER, "Moves a little now and then so you don't get kicked for being away.");
		}

		@Override
		public void tick() {
			if (++age < every.get() * 20) return;
			age = 0;
			if (jump.on() && mc.player.onGround()) Util.tap(mc.options.keyJump);
			if (turn.on()) mc.player.setYRot(mc.player.getYRot() + (float) (Math.random() * 60 - 30));
			mc.player.swing(InteractionHand.MAIN_HAND);
		}
	}

	static final class AutoClicker extends Module {
		final Setting button = choice("Button", "left", "right");
		final Setting delay = slider("Delay (ticks)", 4, 1, 40, 1);
		final Setting charged = toggle("Wait for charge", true);
		private int wait;

		AutoClicker() {
			super("Auto Clicker", Category.PLAYER, "Clicks over and over. Wait for charge only counts for left click.");
		}

		@Override
		public void tick() {
			if (wait-- > 0 || mc.screen != null) return;
			boolean left = button.get() == 0;
			if (left && charged.on() && mc.player.getAttackStrengthScale(0.5f) < 1) return;
			KeyMapping.click(KeyMappingHelper.getBoundKeyOf(left ? mc.options.keyAttack : mc.options.keyUse));
			wait = (int) delay.get() - 1;
		}
	}

	static final class AutoFish extends Module {
		private int dry, wait;

		AutoFish() {
			super("Auto Fish", Category.PLAYER, "Reels in and casts again. Hold the rod in your main hand.");
		}

		@Override
		public void tick() {
			if (wait-- > 0 || mc.screen != null || !mc.player.getMainHandItem().is(Items.FISHING_ROD)) return;
			FishingHook hook = mc.player.fishing;
			if (hook == null) {
				cast(40);
				return;
			}
			// Reels in on a bite, or if the bobber missed the water.
			dry = hook.isInWater() ? 0 : dry + 1;
			if (((FishingHookAccessor) hook).snowy$isBiting() || dry > 60) cast(20);
		}

		private void cast(int then) {
			mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
			mc.player.swing(InteractionHand.MAIN_HAND);
			dry = 0;
			wait = then;
		}
	}

	static final class BreakDelay extends Module {
		final Setting ticks = slider("Ticks", 1, 0, 5, 1);

		BreakDelay() {
			super("Break Delay", Category.PLAYER, "Shortens the pause between blocks you mine. Normal is 5 ticks.");
		}

		@Override
		public void tick() {
			GameModeAccessor g = (GameModeAccessor) mc.gameMode;
			if (g.snowy$getDestroyDelay() > ticks.get()) g.snowy$setDestroyDelay((int) ticks.get());
		}
	}

	static final class FastUse extends Module {
		final Setting ticks = slider("Ticks", 1, 0, 4, 1);

		FastUse() {
			super("Fast Use", Category.PLAYER, "Places and throws faster while you hold right click. Normal is 4 ticks.");
		}

		@Override
		public void tick() {
			MinecraftAccessor m = (MinecraftAccessor) mc;
			if (m.snowy$getRightClickDelay() > ticks.get()) m.snowy$setRightClickDelay((int) ticks.get());
		}
	}

	static final class Rotation extends Module {
		final Setting snap = choice("Snap to", "8 ways", "4 ways");
		final Setting level = toggle("Look level", false);

		Rotation() {
			super("Rotation", Category.PLAYER, "Locks your view to a straight line. Good for highways.");
		}

		@Override
		public void tick() {
			int step = snap.get() == 0 ? 45 : 90;
			mc.player.setYRot(Math.round(mc.player.getYRot() / step) * step);
			if (level.on()) mc.player.setXRot(0);
		}
	}

	static final class FakePlayer extends Module {
		/** The stand-in, or null. Only your game knows about it, so combat modules leave it alone. */
		Player body;

		FakePlayer() {
			super("Fake Player", Category.PLAYER, "Puts a copy of you in the world, to test ESP and Name Tags on.");
		}

		@Override
		protected void onEnable() {
			RemotePlayer p = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "FakePlayer"));
			p.copyPosition(mc.player);
			p.yHeadRot = p.yHeadRotO = mc.player.yHeadRot;
			p.getInventory().replaceWith(mc.player.getInventory());
			p.setId(-20262);
			mc.level.addEntity(p);
			body = p;
		}

		@Override
		public void tick() {
			if (body == null || body.level() != mc.level) setEnabled(false);
		}

		@Override
		protected void onDisable() {
			if (body != null && body.level() == mc.level) mc.level.removeEntity(body.getId(), Entity.RemovalReason.DISCARDED);
			body = null;
		}
	}

	static final class MiddleClick extends Module {
		final Setting item = choice("Throw", "pearl", "firework", "xp");

		MiddleClick() {
			super("Middle Click", Category.PLAYER, "Middle click throws an item from your hotbar. On a player it still adds a friend.");
		}

		void use() {
			Item want = item.get() == 0 ? Items.ENDER_PEARL : item.get() == 1 ? Items.FIREWORK_ROCKET : Items.EXPERIENCE_BOTTLE;
			int slot = Util.hotbar(s -> s.is(want));
			if (slot >= 0) Util.use(slot);
		}
	}

	static final class NameProtect extends Module {
		NameProtect() {
			super("Name Protect", Category.PLAYER, "Shows your name as Me on your screen. Good for streaming.");
		}

		String hide(String s) {
			return s.replace(mc.getUser().getName(), "Me");
		}
	}

	static final class NoInteract extends Module {
		final Setting beds = toggle("Beds", true);
		final Setting containers = toggle("Chests + more", false);
		final Setting entities = toggle("Clicking entities", false);
		final Setting friends = toggle("Hitting friends", true);

		NoInteract() {
			super("No Interact", Category.PLAYER, "Stops the clicks you turn on here, like beds that blow up in the Nether.");
		}

		void register() {
			UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
				if (!enabled() || Util.acting || player != mc.player) return InteractionResult.PASS;
				var s = level.getBlockState(hit.getBlockPos());
				boolean bed = s.getBlock() instanceof BedBlock;
				return bed && beds.on() || !bed && containers.on() && s.hasBlockEntity() ? InteractionResult.FAIL : InteractionResult.PASS;
			});
			UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
					enabled() && player == mc.player && entities.on() ? InteractionResult.FAIL : InteractionResult.PASS);
			AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
					enabled() && player == mc.player && friends.on() && entity instanceof Player p && Client.FRIENDS.contains(Util.name(p))
							? InteractionResult.FAIL : InteractionResult.PASS);
		}
	}

	static final class NoMiningTrace extends Module {
		NoMiningTrace() {
			super("No Mining Trace", Category.PLAYER, "Mine through players and mobs while you hold a pickaxe.");
		}

		boolean active() {
			return enabled() && mc.player != null && mc.player.getMainHandItem().is(ItemTags.PICKAXES);
		}
	}

	static final class Portals extends Module {
		Portals() {
			super("Portals", Category.PLAYER, "Lets you use chat and your inventory inside Nether portals.");
		}
	}

	static final class Reach extends Module {
		final Setting hits = slider("Hit distance", 5, 3, 6, 0.1);
		final Setting blocks = slider("Block distance", 5.5, 4.5, 5.5, 0.1);

		Reach() {
			super("Reach", Category.PLAYER, "Hit from up to 6 blocks and build from further away. Strong anti-cheats throw those hits out.");
		}
	}

	static final class Fly extends Module {
		final Setting speed = slider("Speed", 10, 2, 30, 1);
		private int age;

		Fly() {
			super("Fly", Category.PLAYER, "Fly with no elytra. 2b2t pulls you back. Use Elytra Fly there.");
		}

		@Override
		public void tick() {
			double forward = 0, left = 0, up = 0;
			if (mc.screen == null && !Client.FREECAM.active()) {
				forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
				left = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
				up = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
			}
			double r = Math.toRadians(mc.player.getYRot()), v = speed.get() / 20;
			Vec3 flat = new Vec3(left * Math.cos(r) - forward * Math.sin(r), 0, left * Math.sin(r) + forward * Math.cos(r)).normalize().scale(v);
			// Servers kick anyone who floats for 80 ticks, so it dips a tiny bit now and then.
			double y = ++age % 40 == 0 ? -0.05 : up * v;
			mc.player.setDeltaMovement(flat.x, y, flat.z);
		}

		@Override
		protected void onDisable() {
			mc.player.setDeltaMovement(Vec3.ZERO);
		}
	}
}
