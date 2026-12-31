package com.snowy.anarchy;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.CameraType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;

/** The Visuals tab, in a single-player world. */
final class VisualTests {
	private final GameTest t;

	VisualTests(GameTest t) {
		this.t = t;
	}

	private void part(String name, Runnable r) {
		try {
			t.reset();
			t.cmd("gamemode creative @s", "execute at @s align xyz run tp @s ~0.5 ~ ~0.5 0 0", "execute at @s run fill ~-8 ~ ~-8 ~8 ~8 ~30 air",
					"execute at @s run fill ~-8 ~-1 ~-8 ~8 ~-1 ~30 grass_block", "clear @s");
			t.cmd("kill @e[type=item]");
			look(0, 0);
			t.game.waitTicks(10);
			r.run();
		} catch (Throwable e) {
			System.out.println("SNOWY FAIL " + name + " broke the test: " + e);
			t.failed.add(name + " broke the test");
		}
		t.game.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			if (mc.screen != null) mc.setScreen(null);
			for (Module m : Client.MODULES) m.setEnabled(false);
		});
	}

	private void look(float yaw, float pitch) {
		t.game.runOnClient(mc -> {
			mc.player.setYRot(yaw);
			mc.player.setXRot(pitch);
		});
		t.game.waitTicks(2);
	}

	private void shot(String name) {
		t.game.waitTicks(4);
		t.game.takeScreenshot("vis_" + name);
	}

	private void color(String module, String name, int hue, int shade) {
		t.setting(module, name, hue * 1000 + shade);
	}

	void run() {
		t.game.getInput().resizeWindow(1920, 1080);
		t.game.runOnClient(mc -> {
			mc.options.guiScale().set(3);
			mc.resizeGui();
		});
		part("Crosshair", () -> {
			t.set("Crosshair", true);
			for (int i = 0; i < 5; i++) {
				t.setting("Crosshair", "Shape", i);
				shot("cross_" + i);
			}
		});
		part("Hand View", () -> {
			t.cmd("give @s netherite_sword");
			t.game.waitTicks(20);
			shot("hand_off");
			t.setting("Hand View", "Size", 0.6);
			t.setting("Hand View", "Sideways", 0.3);
			t.setting("Hand View", "Up", 0.2);
			t.setting("Hand View", "Roll", 30);
			t.setting("Hand View", "Swing time", 20);
			t.set("Hand View", true);
			shot("hand_on");
			t.game.getInput().pressKey(o -> o.keyAttack);
			t.game.waitTicks(10);
			t.result("Slow swing is still going after half a second", mc -> mc.player.swinging);
			t.set("Hand View", false);
			t.game.waitTicks(25);
			t.game.getInput().pressKey(o -> o.keyAttack);
			t.game.waitTicks(10);
			t.result("Normal swing is done after half a second", mc -> !mc.player.swinging);
		});
		part("Block Outline", () -> {
			t.cmd("execute at @s run setblock ~ ~1 ~2 diamond_block", "execute at @s run setblock ~1 ~1 ~2 oak_stairs");
			t.set("Block Outline", true);
			shot("outline_block");
			look(-30, 5);
			shot("outline_stairs");
		});
		part("Sky", () -> {
			long real = t.game.computeOnClient(mc -> mc.level.getDefaultClockTime());
			look(0, -15);
			shot("sky_real");
			t.setting("Sky", "Hour", 18);
			t.set("Sky", true);
			t.game.waitTicks(5);
			t.result("Sky time is 18:00 on screen", mc -> Math.floorMod(mc.level.getDefaultClockTime(), 24000) == 12000);
			t.result("Server time is untouched", mc -> Math.abs(mc.getSingleplayerServer().overworld().getDefaultClockTime() - real) < 600);
			shot("sky_sunset");
			t.setting("Sky", "Hour", 0);
			t.game.waitTicks(5);
			shot("sky_midnight");
			t.setting("Sky", "Hour", 12);
			t.setting("Sky", "Change sky", 1);
			t.setting("Sky", "Change fog", 1);
			t.game.waitTicks(5);
			shot("sky_colors");
			t.set("Sky", false);
			t.game.waitTicks(3);
			t.result("Real time comes back", mc -> Math.abs(mc.level.getDefaultClockTime() - real) < 600);
		});
		part("Player Glow", () -> {
			body();
			t.cmd("execute at @s run fill ~-1 ~ ~4 ~ ~2 ~4 stone");
			t.set("Player Glow", true);
			shot("glow");
			t.setting("Player Glow", "Fill", 1);
			t.setting("Player Glow", "Own color", 1);
			color("Player Glow", "Color", 280, 40);
			shot("glow_fill");
			t.result("Outline color is set", mc -> Hooks.glow(Client.FAKE_PLAYER.body) == find("Player Glow", "Color").rgb());
		});
		part("Hit Color", () -> {
			body();
			hurt();
			shot("hurt_normal");
			t.set("Hit Color", true);
			t.game.waitTicks(2);
			hurt();
			shot("hurt_color");
			t.result("Hurt tint changed", mc -> (Hooks.hurtTint.getPixels().getPixel(0, 0) & 0xFFFFFF) == (find("Hit Color", "Color").rgb() & 0xFFFFFF));
			t.set("Hit Color", false);
			t.result("Hurt tint is back to normal", mc -> Hooks.hurtTint.getPixels().getPixel(0, 0) == 0xB2FF0000);
		});
		part("Hit Effects", () -> {
			t.cmd("gamemode survival @s", "execute at @s run summon husk ~ ~ ~2 {NoAI:1b,Silent:1b,Health:20f}");
			t.game.waitTicks(15);
			t.setting("Hit Effects", "Screen flash", 1);
			t.set("Hit Effects", true);
			look(90, 0);
			t.game.getInput().pressKey(o -> o.keyAttack);
			t.game.waitTicks(15);
			t.result("No hit effect on a miss", mc -> Client.HIT_EFFECTS.landed == 0);
			look(0, 10);
			t.game.getInput().pressKey(o -> o.keyAttack);
			int n = 0;
			while (n++ < 20 && t.game.computeOnClient(mc -> Client.HIT_EFFECTS.landed) == 0) t.game.waitTick();
			t.result("Hit effect on a hit", mc -> Client.HIT_EFFECTS.landed == 1);
			t.game.waitTicks(2);
			t.game.takeScreenshot("vis_hit");
		});
		part("Trails", () -> {
			t.set("Trails", true);
			t.setting("Trails", "Seconds", 5);
			t.game.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			t.game.getInput().holdKeyFor(o -> o.keyUp, 25);
			look(70, 10);
			t.game.getInput().holdKeyFor(o -> o.keyUp, 8);
			shot("trail_self");
			t.result("Trail has points", mc -> Client.TRAILS.paths.containsKey(mc.player.getId()));
			t.game.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			t.cmd("give @s ender_pearl 4");
			look(20, -25);
			t.game.waitTicks(15);
			t.game.getInput().pressKey(o -> o.keyUse);
			t.game.waitTicks(5);
			look(0, -15);
			t.game.waitTicks(5);
			t.game.takeScreenshot("vis_trail_pearl");
			t.result("Pearl trail", mc -> Client.TRAILS.paths.keySet().stream().anyMatch(id -> id != mc.player.getId()));
		});
		part("Zoom", () -> {
			body();
			float before = t.game.computeOnClient(mc -> mc.gameRenderer.getMainCamera().getFov());
			t.set("Zoom", true);
			t.game.waitTicks(5);
			t.result("No zoom until the key is held", mc -> Math.abs(mc.gameRenderer.getMainCamera().getFov() - before) < 1);
			t.game.getInput().holdKey(GLFW.GLFW_KEY_C);
			t.game.waitTicks(40);
			t.result("Holding C zooms 4 times", mc -> Math.abs(mc.gameRenderer.getMainCamera().getFov() - before / 4) < 1);
			shot("zoom");
			t.game.getInput().releaseKey(GLFW.GLFW_KEY_C);
			t.game.waitTicks(40);
			t.result("Letting go zooms back out", mc -> Math.abs(mc.gameRenderer.getMainCamera().getFov() - before) < 1);
			t.result("Zoom stays switched on", mc -> Client.ZOOM.enabled());
			t.set("Smooth Camera", true);
			t.game.waitTicks(2);
			t.result("Smooth camera on", mc -> mc.options.smoothCamera);
			t.set("Smooth Camera", false);
			t.result("Smooth camera off", mc -> !mc.options.smoothCamera);
		});
		part("Dropper Results", this::dropper);
		part("Themes", () -> {
			t.game.setScreen(ClickGui::new);
			t.game.waitTicks(20);
			for (int i = 0; i < Look.STYLES.length; i++) {
				String name = Look.STYLES[i].name();
				t.game.waitTicks(4);
				t.game.takeScreenshot("theme_" + name);
				t.result("Theme " + name + " shows", mc -> Look.style.name().equals(name));
				t.tap(3, "theme", false);
			}
			t.result("Theme button goes round back to the first", mc -> Look.style == Look.STYLES[0]);
			t.game.runOnClient(mc -> mc.screen.onClose());
			t.game.waitTicks(10);
		});
		part("Custom Skin", () -> {
			t.game.runOnClient(mc -> {
				// A plain made-up skin: a purple top and a dark bottom.
				var image = new com.mojang.blaze3d.platform.NativeImage(64, 64, true);
				for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) image.setPixel(x, y, y < 32 ? 0xFFB06BFF : 0xFF2A1F45);
				try {
					image.writeToFile(Visuals.CustomSkin.SKINS.resolve("test purple.png"));
				} catch (java.io.IOException e) {
					throw new RuntimeException(e);
				}
				image.close();
			});
			t.game.setScreen(ClickGui::new);
			t.game.waitTicks(5);
			t.game.runOnClient(mc -> mc.screen.onClose());
			t.game.waitTicks(10);
			t.result("Skin list finds a skin added while the game runs", mc -> Client.CUSTOM_SKIN.skin.text().equals("test purple"));
			t.set("Custom Skin", true);
			t.game.waitTicks(5);
			t.result("Custom skin is on your player", mc -> mc.getConnection().getPlayerInfo(mc.player.getUUID()).getSkin()
					.body().texturePath().getNamespace().equals("snowy2b2t"));
			t.game.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			look(0, 10);
			shot("custom_skin");
			t.set("Custom Skin", false);
			t.game.waitTicks(3);
			t.result("Real skin comes back when it's off", mc -> !mc.getConnection().getPlayerInfo(mc.player.getUUID()).getSkin()
					.body().texturePath().getNamespace().equals("snowy2b2t"));
		});
		part("Menu", () -> {
			t.set("Theme", true);
			t.set("Crosshair", true);
			t.game.waitTicks(2);
			t.game.setScreen(ClickGui::new);
			t.game.waitTicks(20);
			t.tap(3, "tab:Visuals", false);
			t.game.waitTicks(14);
			shot("menu");
			String[] names = t.game.computeOnClient(mc -> Client.MODULES.stream().filter(m -> m.category == Module.Category.VISUALS).map(m -> m.name).sorted().toArray(String[]::new));
			for (String name : names) {
				t.tap(3, name, false);
				t.game.waitTicks(14);
				t.game.takeScreenshot("vis_menu_" + name.replace(' ', '_'));
			}
			t.tap(3, "Crosshair", false);
			t.game.waitTicks(10);
			t.game.getInput().setCursorPos(t.game.computeOnClient(mc -> mc.getWindow().getScreenWidth() / 2.0 + 260), 500);
			t.game.getInput().scroll(-5);
			t.game.waitTicks(12);
			t.game.takeScreenshot("vis_menu_scrolled");
			double hue = t.game.computeOnClient(mc -> find("Crosshair", "Color").hue());
			t.game.runOnClient(mc -> System.out.println("SNOWY SAY hue " + hue));
			t.set("Theme", false);
			t.result("Theme off goes back to ice blue", mc -> Look.ICE == Look.NORMAL_ICE);
		});
	}

	/** A real dropper with a real lever. What the panel shows has to match what the server dropped. */
	private void dropper() {
		t.set("Dropper Results", true);
		t.cmd("execute at @s run setblock ~ ~1 ~4 dropper[facing=north]", "execute at @s run setblock ~1 ~1 ~4 stone",
				"execute at @s run setblock ~1 ~2 ~4 lever[face=floor]");
		flick();
		t.result("An empty dropper shows nothing", mc -> Client.DROPPER_RESULTS.total == 0);
		shot("dropper_empty");
		t.cmd("give @s dirt 3");
		t.game.getInput().pressKey(o -> o.keyDrop);
		t.game.waitTicks(10);
		t.result("Throwing an item yourself doesn't count", mc -> Client.DROPPER_RESULTS.total == 0);
		t.cmd("kill @e[type=item]");
		t.cmd("execute at @s run data merge block ~ ~1 ~4 {Items:[{Slot:0b,id:\"minecraft:diamond\",count:10},{Slot:1b,id:\"minecraft:gold_ingot\",count:10},{Slot:2b,id:\"minecraft:ender_pearl\",count:10}]}");
		for (int i = 0; i < 8; i++) {
			flick();
			String n = String.valueOf(i + 1);
			int want = i + 1;
			t.result("Drop " + n + " was counted once", mc -> Client.DROPPER_RESULTS.total == want);
			if (i == 0) t.result("The item shown is the one that really dropped", mc -> {
				var shown = Client.DROPPER_RESULTS.last.getFirst().getItem();
				for (var e : mc.level.entitiesForRendering()) if (e instanceof ItemEntity it && it.getItem().is(shown)) return true;
				return mc.player.getInventory().contains(new net.minecraft.world.item.ItemStack(shown)); // already picked up
			});
		}
		int[] real = t.game.computeOnClient(mc -> {
			int[] n = new int[3];
			for (int i = 0; i < 36; i++) { // some land at our feet and get picked up
				var s = mc.player.getInventory().getItem(i);
				if (s.is(Items.DIAMOND)) n[0] += s.getCount();
				if (s.is(Items.GOLD_INGOT)) n[1] += s.getCount();
				if (s.is(Items.ENDER_PEARL)) n[2] += s.getCount();
			}
			for (var e : mc.level.entitiesForRendering()) if (e instanceof ItemEntity it) {
				if (it.getItem().is(Items.DIAMOND)) n[0] += it.getItem().getCount();
				if (it.getItem().is(Items.GOLD_INGOT)) n[1] += it.getItem().getCount();
				if (it.getItem().is(Items.ENDER_PEARL)) n[2] += it.getItem().getCount();
			}
			return n;
		});
		System.out.println("SNOWY SAY really dropped " + java.util.Arrays.toString(real));
		t.result("Counts match every item that really came out", mc -> count(Items.DIAMOND) == real[0] && count(Items.GOLD_INGOT) == real[1] && count(Items.ENDER_PEARL) == real[2]);
		shot("dropper");
	}

	private static int count(net.minecraft.world.item.Item i) {
		return Client.DROPPER_RESULTS.counts.stream().filter(c -> c.item.is(i)).mapToInt(c -> c.times).sum();
	}

	private void flick() {
		t.cmd("execute at @s run setblock ~1 ~2 ~4 lever[face=floor,powered=true]", "execute at @s run setblock ~1 ~1 ~4 redstone_block");
		t.game.waitTicks(12);
		t.cmd("execute at @s run setblock ~1 ~2 ~4 lever[face=floor,powered=false]", "execute at @s run setblock ~1 ~1 ~4 stone");
		t.game.waitTicks(6);
	}

	private void body() {
		t.cmd("item replace entity @s armor.chest with netherite_chestplate");
		t.set("Fake Player", true);
		t.game.waitTicks(3);
		t.game.runOnClient(mc -> Client.FAKE_PLAYER.body.snapTo(mc.player.getX() + 0.4, mc.player.getY(), mc.player.getZ() + 5, 180, 0));
		t.game.waitTicks(3);
	}

	private void hurt() {
		t.game.runOnClient(mc -> {
			LivingEntity e = Client.FAKE_PLAYER.body;
			e.hurtTime = e.hurtDuration = 60;
		});
		t.game.waitTick();
	}

	private static Setting find(String module, String name) {
		return GameTest.find(module).settings.stream().filter(s -> s.name.equals(name)).findFirst().orElseThrow();
	}
}
