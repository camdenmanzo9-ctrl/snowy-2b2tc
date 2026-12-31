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
		part("Auto Miner", () -> {
			int feet = t.game.computeOnClient(mc -> mc.player.blockPosition().getY());
			t.setting("Auto Miner", "Stop at Y", feet - 3);
			t.set("Auto Miner", true);
			int n = 0;
			while (n++ < 600 && t.game.computeOnClient(mc -> Client.AUTO_MINER.enabled())) t.game.waitTick();
			t.result("Auto Miner digs a 3 by 3 hole 3 deep and stops", mc -> {
				var me = mc.player.blockPosition();
				for (int y = 1; y <= 3; y++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
					if (!mc.level.getBlockState(new net.minecraft.core.BlockPos(me.getX() + dx, feet - y, me.getZ() + dz)).isAir()) return false;
				}
				return !Client.AUTO_MINER.enabled();
			});
			t.result("You went down with it", mc -> mc.player.blockPosition().getY() <= feet - 3);
			t.result("Auto Miner lets go of the mouse when off", mc -> !mc.options.keyAttack.isDown());
			t.game.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			look(0, 60);
			shot("miner_hole");
		});
		part("Schematic", () -> {
			// A small made-up build: a 3 wide, 2 high wall of cobblestone with a glass block in the middle.
			t.game.runOnClient(mc -> {
				var root = new net.minecraft.nbt.CompoundTag();
				var palette = new net.minecraft.nbt.ListTag();
				for (String name : new String[] {"minecraft:cobblestone", "minecraft:glass"}) {
					var p = new net.minecraft.nbt.CompoundTag();
					p.putString("Name", name);
					palette.add(p);
				}
				var blocks = new net.minecraft.nbt.ListTag();
				for (int x = 0; x < 3; x++) for (int y = 0; y < 2; y++) {
					var b = new net.minecraft.nbt.CompoundTag();
					var pos = new net.minecraft.nbt.ListTag();
					pos.add(net.minecraft.nbt.IntTag.valueOf(x));
					pos.add(net.minecraft.nbt.IntTag.valueOf(y));
					pos.add(net.minecraft.nbt.IntTag.valueOf(0));
					b.put("pos", pos);
					b.putInt("state", x == 1 && y == 1 ? 1 : 0);
					blocks.add(b);
				}
				root.put("palette", palette);
				root.put("blocks", blocks);
				try {
					java.nio.file.Files.createDirectories(Schematic.DIR);
					net.minecraft.nbt.NbtIo.writeCompressed(root, Schematic.DIR.resolve("test wall.nbt"));
				} catch (java.io.IOException e) {
					throw new RuntimeException(e);
				}
			});
			t.cmd("give @s cobblestone 16", "give @s glass 4");
			look(0, 0);
			t.game.setScreen(ClickGui::new);
			t.game.waitTicks(20);
			t.tap(3, "tab:Build", false);
			t.game.waitTicks(15);
			shot("menu_build");
			t.result("The schematic shows in the Build tab", mc -> Schematic.all().stream().anyMatch(s -> s.name.equals("test wall") && s.blocks.size() == 6));
			t.tap(3, "test wall", true);
			t.game.waitTicks(3);
			t.result("Its switch starts Auto Builder", mc -> Client.AUTO_BUILDER.enabled());
			t.game.runOnClient(mc -> mc.screen.onClose());
			t.game.waitTicks(4);
			shot("schematic_preview");
			int n = 0;
			while (n++ < 300 && t.game.computeOnClient(mc -> Client.AUTO_BUILDER.enabled())) t.game.waitTick();
			t.result("Auto Builder builds the schematic with the right blocks", mc -> {
				var corner = mc.player.blockPosition().south();
				for (int x = 0; x < 3; x++) for (int y = 0; y < 2; y++) {
					var want = x == 1 && y == 1 ? net.minecraft.world.level.block.Blocks.GLASS : net.minecraft.world.level.block.Blocks.COBBLESTONE;
					if (!mc.level.getBlockState(corner.west(x).above(y)).is(want)) return false;
				}
				return true;
			});
			t.game.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			shot("schematic_built");
		});
		part("Auto Builder", () -> {
			t.cmd("give @s cobblestone 64");
			look(0, 0);
			int n = 0;
			t.setting("Auto Builder", "Shape", 1);
			t.set("Auto Builder", true);
			n = 0;
			while (n++ < 300 && t.game.computeOnClient(mc -> Client.MODULES.stream().filter(m -> m.name.equals("Auto Builder")).findFirst().orElseThrow().enabled())) {
				t.game.waitTick();
			}
			t.result("Auto Builder builds a 3 by 3 wall", mc -> {
				int count = 0;
				for (int a = -1; a <= 1; a++) for (int up = 0; up < 3; up++) {
					if (mc.level.getBlockState(mc.player.blockPosition().south(2).offset(a, up, 0)).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) count++;
				}
				return count == 9;
			});
			t.setting("Auto Builder", "Shape", 3);
			t.set("Auto Builder", true);
			n = 0;
			while (n++ < 200 && t.game.computeOnClient(mc -> Client.MODULES.stream().filter(m -> m.name.equals("Auto Builder")).findFirst().orElseThrow().enabled())) {
				t.game.waitTick();
			}
			t.result("Auto Builder builds a pillar", mc -> {
				for (int up = 0; up < 3; up++) {
					if (!mc.level.getBlockState(mc.player.blockPosition().south().above(up)).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) return false;
				}
				return true;
			});
			t.game.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			shot("builder_wall");
		});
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
