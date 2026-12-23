package com.snowy.anarchy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;

public final class Client implements ClientModInitializer {
	static final Logger LOG = LoggerFactory.getLogger("Snowy 2b2t");
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("snowy2b2t.json");

	static final Set<String> FRIENDS = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

	static final Combat.OffhandSwitch OFFHAND = new Combat.OffhandSwitch();
	static final Blasts.AutoWeapon AUTO_WEAPON = new Blasts.AutoWeapon();
	static final Blasts.Criticals CRITICALS = new Blasts.Criticals();
	static final Helpers.FakePlayer FAKE_PLAYER = new Helpers.FakePlayer();
	static final Helpers.MiddleClick MIDDLE_CLICK = new Helpers.MiddleClick();
	static final Helpers.NameProtect NAME_PROTECT = new Helpers.NameProtect();
	static final Helpers.NoInteract NO_INTERACT = new Helpers.NoInteract();
	static final Helpers.NoMiningTrace NO_MINING_TRACE = new Helpers.NoMiningTrace();
	static final Helpers.Portals PORTALS = new Helpers.Portals();
	static final Helpers.Reach REACH = new Helpers.Reach();
	static final Helpers.Fly FLY = new Helpers.Fly();
	static final Freecam FREECAM = new Freecam();
	static final Render.PlayerEsp PLAYER_ESP = new Render.PlayerEsp();
	static final Render.StorageEsp STORAGE_ESP = new Render.StorageEsp();
	static final Render.Tracers TRACERS = new Render.Tracers();
	static final Render.NameTags NAME_TAGS = new Render.NameTags();
	static final Visuals.Crosshair CROSSHAIR = new Visuals.Crosshair();
	static final Visuals.HitEffects HIT_EFFECTS = new Visuals.HitEffects();
	static final Visuals.HitColor HIT_COLOR = new Visuals.HitColor();
	static final Visuals.HandView HAND_VIEW = new Visuals.HandView();
	static final Visuals.BlockOutline BLOCK_OUTLINE = new Visuals.BlockOutline();
	static final Visuals.Sky SKY = new Visuals.Sky();
	static final Visuals.PlayerGlow PLAYER_GLOW = new Visuals.PlayerGlow();
	static final Visuals.Trails TRAILS = new Visuals.Trails();
	static final Visuals.SmoothCamera SMOOTH_CAMERA = new Visuals.SmoothCamera();
	static final Visuals.Zoom ZOOM = new Visuals.Zoom();
	static final DropperResults DROPPER_RESULTS = new DropperResults();
	static final Hud.Info INFO = new Hud.Info();
	static final Hud.ModuleList MODULE_LIST = new Hud.ModuleList();

	/** Also the order they run in each tick: staying alive comes before fighting. */
	static final List<Module> MODULES = List.of(
			new Survival.AutoDisconnect(), new Survival.AutoRespawn(), new Survival.AutoTotem(), OFFHAND,
			new Survival.NoFall(), new Survival.AutoEat(), new Survival.AutoGap(),
			new Gear.AutoArmor(), new Gear.ChestSwap(), new Gear.AutoReplenish(), new Gear.AutoTool(),
			new Gear.AutoMend(), new Gear.AutoExp(), new Gear.ExpThrower(),
			new Traps.AntiAnvil(), new Traps.AntiBed(), new Combat.Surround(), new Traps.SelfTrap(), new Traps.SelfWeb(),
			new Traps.SelfAnvil(), new Traps.HoleFiller(), new Traps.AutoTrap(), new Traps.AutoWeb(), new Traps.AutoAnvil(),
			new Combat.CrystalAura(), new Blasts.AnchorAura(), new Blasts.BedAura(), new Blasts.AutoCity(),
			AUTO_WEAPON, CRITICALS, new Combat.KillAura(),
			new Bows.BowAimbot(), new Bows.BowSpam(), new Bows.Quiver(), new Bows.ArrowDodge(),
			new ElytraFly(), FLY, new Helpers.AirPlace(), new Helpers.LiquidInteract(), new Helpers.GhostHand(), new Helpers.AntiAfk(),
			new Helpers.AutoClicker(), new Helpers.AutoFish(), new Helpers.BreakDelay(), new Helpers.FastUse(),
			new Helpers.Rotation(), FAKE_PLAYER, MIDDLE_CLICK, NAME_PROTECT, NO_INTERACT, NO_MINING_TRACE, PORTALS, REACH,
			PLAYER_ESP, STORAGE_ESP, TRACERS, NAME_TAGS, FREECAM, new Render.Fullbright(),
			CROSSHAIR, HIT_EFFECTS, HIT_COLOR, HAND_VIEW, BLOCK_OUTLINE, SKY, PLAYER_GLOW, TRAILS, new Visuals.Theme(),
			SMOOTH_CAMERA, ZOOM, DROPPER_RESULTS,
			INFO, MODULE_LIST);

	private static final Set<Integer> HELD = new HashSet<>();
	private static boolean middleHeld;
	/** The switch for the whole client. */
	static boolean on = true;

	@Override
	public void onInitializeClient() {
		INFO.setEnabled(true);
		MODULE_LIST.setEnabled(true);
		load();
		KeyMapping.Category group = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("snowy2b2t", "main"));
		KeyMapping menu = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.snowy2b2t.menu",
				InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, group));
		KeyMapping power = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.snowy2b2t.power",
				InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_BACKSLASH, group));

		// At the start of the tick, so nothing runs in a new world before this has checked where you are.
		ClientTickEvents.START_CLIENT_TICK.register(mc -> {
			if (mc.player == null || mc.level == null) return;
			while (power.consumeClick()) {
				if (allowed()) flip();
				mc.player.sendOverlayMessage(Component.literal(!allowed() ? "Snowy only runs on 2b2t and in single player"
						: on ? "Snowy on" : "Snowy off"));
			}
			Module.setRunning(on && allowed());
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null || mc.level == null) return;
			while (menu.consumeClick()) if (mc.screen == null) mc.setScreen(new ClickGui());
			if (!Module.running()) return;
			keys(mc);
			Util.newTick();
			for (Module m : MODULES) {
				if (mc.player == null || mc.level == null) return; // a module may have disconnected us
				if (m.enabled() && (mc.player.isAlive() || m.runsDead())) m.tick();
			}
		});
		NO_INTERACT.register();
		AUTO_WEAPON.register();
		HIT_EFFECTS.register();
		Hooks.ready = true;
		LevelRenderEvents.END_MAIN.register(Render::world);
		LevelRenderEvents.END_MAIN.register(Visuals::world);
		LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register(BLOCK_OUTLINE::draw);
		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, normal -> (g, time) -> {
			if (CROSSHAIR.enabled()) CROSSHAIR.draw(g);
			else normal.extractRenderState(g, time);
		});
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath("snowy2b2t", "hud"), Hud::draw);
	}

	static void flip() {
		on = !on;
		save();
	}

	/** Only 2b2t and your own single player worlds. */
	static boolean allowed() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.hasSingleplayerServer()) return true;
		ServerData server = mc.getCurrentServer();
		if (server == null) return false;
		String host = server.ip.strip().toLowerCase(Locale.ROOT).replaceFirst(":\\d+$", "");
		return host.equals("2b2t.org") || host.endsWith(".2b2t.org");
	}

	private static void keys(Minecraft mc) {
		for (Module m : MODULES) {
			if (m.key < 0) continue;
			if (!InputConstants.isKeyDown(mc.getWindow(), m.key)) HELD.remove(m.key);
		}
		Set<Integer> pressed = new HashSet<>();
		for (Module m : MODULES) {
			if (m.holds() || m.key < 0 || HELD.contains(m.key) || !InputConstants.isKeyDown(mc.getWindow(), m.key)) continue;
			pressed.add(m.key);
			if (mc.screen == null) {
				m.setEnabled(!m.enabled());
				mc.player.sendOverlayMessage(Component.literal(m.name + (m.enabled() ? " on" : " off")));
				save();
			}
		}
		HELD.addAll(pressed);

		boolean middle = GLFW.glfwGetMouseButton(mc.getWindow().handle(), GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;
		if (middle && !middleHeld && mc.screen == null) toggleFriend(mc);
		middleHeld = middle;
	}

	private static void toggleFriend(Minecraft mc) {
		Player best = null;
		for (Player p : mc.level.players()) {
			if (p != mc.player && p != FAKE_PLAYER.body && Util.lookingAt(p.getBoundingBox(), 64) && mc.player.hasLineOfSight(p)
					&& (best == null || p.distanceTo(mc.player) < best.distanceTo(mc.player))) best = p;
		}
		if (best == null) {
			if (MIDDLE_CLICK.enabled()) MIDDLE_CLICK.use();
			return;
		}
		String name = Util.name(best);
		boolean added = FRIENDS.add(name);
		if (!added) FRIENDS.remove(name);
		mc.player.sendOverlayMessage(Component.literal(name + (added ? " added as a friend" : " removed from friends")));
		save();
	}

	static void save() {
		JsonObject root = new JsonObject(), mods = new JsonObject();
		root.addProperty("on", on);
		for (Module m : MODULES) {
			JsonObject o = new JsonObject(), set = new JsonObject();
			o.addProperty("on", m.chosen());
			o.addProperty("key", m.key);
			for (Setting s : m.settings) set.addProperty(s.name, s.get());
			o.add("settings", set);
			mods.add(m.name, o);
		}
		root.add("modules", mods);
		JsonArray friends = new JsonArray();
		FRIENDS.forEach(friends::add);
		root.add("friends", friends);
		try {
			Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(root));
		} catch (IOException e) {
			LOG.warn("Couldn't save settings", e);
		}
	}

	private static void load() {
		if (!Files.exists(FILE)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
			if (root.has("on")) on = root.get("on").getAsBoolean();
			JsonObject mods = root.getAsJsonObject("modules");
			for (Module m : MODULES) {
				JsonObject o = mods.getAsJsonObject(m.name);
				if (o == null) continue;
				m.setEnabled(o.get("on").getAsBoolean());
				m.key = o.get("key").getAsInt();
				for (Setting s : m.settings) {
					JsonElement v = o.getAsJsonObject("settings").get(s.name);
					if (v != null) s.set(v.getAsDouble());
				}
			}
			for (JsonElement e : root.getAsJsonArray("friends")) FRIENDS.add(e.getAsString());
		} catch (IOException | RuntimeException e) {
			LOG.warn("Couldn't read settings, using defaults", e);
		}
	}
}
