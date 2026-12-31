package com.snowy.anarchy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.loader.api.FabricLoader;

/** Saved spots, and the module that finds bases and saves them. */
final class Places {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("snowy2b2t-waypoints.json");
	private static final int MAX_DEATHS = 3;

	static final class Waypoint {
		String name = "", server = "", world = "";
		/** "spot", "death" or "base". */
		String kind = "spot";
		int x, y, z;
		boolean shown = true;
		/** A deleted base stays in the file, hidden, so it doesn't get found again. */
		boolean gone;

		/** Where it is in the dimension you're in. The Nether is 8 times smaller. Null if you can't get there from here. */
		Vec3 here() {
			String now = world();
			double times = world.equals(now) ? 1 : world.equals("Overworld") && now.equals("Nether") ? 1 / 8.0
					: world.equals("Nether") && now.equals("Overworld") ? 8 : 0;
			return times == 0 ? null : new Vec3((x + 0.5) * times, y + 0.5, (z + 0.5) * times);
		}

		/** Blocks away on the ground, or -1 if it's in another dimension. */
		double distance() {
			Vec3 at = here();
			return at == null ? -1 : Math.hypot(at.x - Module.mc.player.getX(), at.z - Module.mc.player.getZ());
		}

		int color() {
			return kind.equals("death") ? Look.BAD : kind.equals("base") ? Look.WARN : Look.ICE;
		}
	}

	private static final List<Waypoint> ALL = new ArrayList<>();
	private static boolean loaded;

	private Places() { }

	static String far(double blocks) {
		return blocks < 0 ? "" : blocks < 1000 ? Math.round(blocks) + "m" : String.format(Locale.ROOT, "%.1fkm", blocks / 1000);
	}

	static String world() {
		var d = Module.mc.level.dimension();
		return d == Level.NETHER ? "Nether" : d == Level.END ? "End" : d == Level.OVERWORLD ? "Overworld" : "Other";
	}

	private static String server() {
		var mc = Module.mc;
		if (mc.hasSingleplayerServer()) return "world " + mc.getSingleplayerServer().getWorldData().getLevelName();
		ServerData s = mc.getCurrentServer();
		return s == null ? "unknown" : s.ip.strip().toLowerCase(Locale.ROOT);
	}

	/** The ones on this server, closest first. */
	static List<Waypoint> list() {
		load();
		String server = server();
		return ALL.stream().filter(w -> !w.gone && w.server.equals(server))
				.sorted(Comparator.comparingDouble(w -> w.distance() < 0 ? Double.MAX_VALUE : w.distance())).toList();
	}

	static Waypoint add(String name, String kind, int x, int y, int z) {
		load();
		Waypoint w = new Waypoint();
		w.name = name;
		w.kind = kind;
		w.server = server();
		w.world = world();
		w.x = x;
		w.y = y;
		w.z = z;
		ALL.add(w);
		save();
		return w;
	}

	static void delete(Waypoint w) {
		if (w.kind.equals("base")) w.gone = true;
		else ALL.remove(w);
		save();
	}

	static void save() {
		try {
			Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(ALL));
		} catch (IOException e) {
			Client.LOG.warn("Couldn't save waypoints", e);
		}
	}

	private static void load() {
		if (loaded) return;
		loaded = true;
		if (!Files.exists(FILE)) return;
		try {
			Waypoint[] all = new Gson().fromJson(Files.readString(FILE), Waypoint[].class);
			if (all != null) ALL.addAll(List.of(all));
		} catch (IOException | RuntimeException e) {
			Client.LOG.warn("Couldn't read waypoints, starting fresh", e);
			try {
				Files.copy(FILE, FILE.resolveSibling("snowy2b2t-waypoints-broken.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException x) {
				Client.LOG.warn("Couldn't keep a copy of them", x);
			}
		}
	}

	static final class BaseFinder extends Module {
		/** Bases closer together than this count as one. */
		private static final int APART = 160;
		final Setting chests = slider("Chests + barrels", 16, 4, 64, 2);
		final Setting shulkers = toggle("Any shulker box", true);
		private int age;

		BaseFinder() {
			super("Base Finder", Category.RENDER, "Tells you in chat when lots of storage is close together, and where.");
		}

		@Override
		public void tick() {
			if (age++ % 20 != 0) return;
			int cx = mc.player.getBlockX() >> 4, cz = mc.player.getBlockZ() >> 4;
			int r = mc.options.getEffectiveRenderDistance() + 1, size = 2 * r + 1;
			List<List<BlockEntity>> found = new ArrayList<>();
			for (int i = 0; i < size * size; i++) {
				int x = cx - r + i % size, z = cz - r + i / size;
				List<BlockEntity> here = new ArrayList<>();
				if (mc.level.hasChunk(x, z)) for (BlockEntity b : mc.level.getChunk(x, z).getBlockEntities().values()) {
					if (b instanceof ChestBlockEntity || b instanceof BarrelBlockEntity || b instanceof ShulkerBoxBlockEntity) here.add(b);
				}
				found.add(here);
			}
			// Each spot is 3 by 3 chunks, so a base on a chunk border isn't split up. The fullest one wins.
			List<BlockEntity> best = List.of();
			for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) {
				if (found.get(z * size + x).isEmpty()) continue;
				List<BlockEntity> near = new ArrayList<>();
				for (int a = Math.max(0, x - 1); a <= Math.min(size - 1, x + 1); a++) {
					for (int b = Math.max(0, z - 1); b <= Math.min(size - 1, z + 1); b++) near.addAll(found.get(b * size + a));
				}
				if (near.size() > best.size() && enough(near) && !known(near)) best = near;
			}
			if (!best.isEmpty()) report(best);
		}

		private static boolean shulker(BlockEntity b) {
			return b instanceof ShulkerBoxBlockEntity;
		}

		/** Shulker boxes never generate by themselves, so one is enough to know someone was here. */
		private boolean enough(List<BlockEntity> near) {
			long boxes = near.stream().filter(BaseFinder::shulker).count();
			return shulkers.on() && boxes > 0 || near.size() - boxes >= chests.get();
		}

		private static int[] middle(List<BlockEntity> near) {
			long x = 0, y = 0, z = 0;
			for (BlockEntity b : near) {
				x += b.getBlockPos().getX();
				y += b.getBlockPos().getY();
				z += b.getBlockPos().getZ();
			}
			int n = near.size();
			return new int[] {(int) Math.round((double) x / n), (int) Math.round((double) y / n), (int) Math.round((double) z / n)};
		}

		private static boolean known(List<BlockEntity> near) {
			load();
			int[] at = middle(near);
			String server = server(), world = world();
			return ALL.stream().anyMatch(w -> w.kind.equals("base") && w.server.equals(server) && w.world.equals(world)
					&& Math.hypot(w.x - at[0], w.z - at[2]) < APART);
		}

		private void report(List<BlockEntity> near) {
			int[] at = middle(near);
			String server = server();
			long n = 1 + ALL.stream().filter(w -> w.kind.equals("base") && w.server.equals(server)).count();
			add("Base " + n, "base", at[0], at[1], at[2]); // remembered, so the same base isn't reported twice
			mc.gui.getChat().addClientSystemMessage(Component.literal("Base found: " + near.size() + " storage blocks at " + at[0] + " " + at[2]));
			mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 1, 0.8f, false);
		}

		@Override
		protected void onEnable() {
			age = 0;
		}
	}
}
