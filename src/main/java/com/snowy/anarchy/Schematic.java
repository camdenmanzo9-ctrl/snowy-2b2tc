package com.snowy.anarchy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * A build read from a file in the schematics folder: Litematica (.litematic), Sponge/WorldEdit (.schem)
 * or a structure block save (.nbt). Only the kind of block is kept, not which way it faces.
 */
final class Schematic {
	static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("snowy2b2t").resolve("schematics");
	private static final Map<Path, Schematic> CACHE = new HashMap<>();

	final String name;
	final Path file;
	final long changed;
	final int width, height, length;
	/** Every block you can place, from its lowest corner. Air and things like water are left out. */
	final Map<BlockPos, Block> blocks;

	private Schematic(String name, Path file, long changed, Map<BlockPos, Block> raw) {
		this.name = name;
		this.file = file;
		this.changed = changed;
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = 0, maxY = 0, maxZ = 0;
		for (BlockPos p : raw.keySet()) {
			minX = Math.min(minX, p.getX());
			minY = Math.min(minY, p.getY());
			minZ = Math.min(minZ, p.getZ());
		}
		Map<BlockPos, Block> out = new LinkedHashMap<>();
		for (Map.Entry<BlockPos, Block> e : raw.entrySet()) {
			BlockPos p = e.getKey().offset(-minX, -minY, -minZ);
			out.put(p, e.getValue());
			maxX = Math.max(maxX, p.getX());
			maxY = Math.max(maxY, p.getY());
			maxZ = Math.max(maxZ, p.getZ());
		}
		blocks = out;
		width = out.isEmpty() ? 0 : maxX + 1;
		height = out.isEmpty() ? 0 : maxY + 1;
		length = out.isEmpty() ? 0 : maxZ + 1;
	}

	String about() {
		return width + " x " + height + " x " + length + ", " + blocks.size() + (blocks.size() == 1 ? " block" : " blocks");
	}

	/** Every schematic in the folder, read again only if the file changed. The folder is made if it isn't there. */
	static List<Schematic> all() {
		List<Schematic> out = new ArrayList<>();
		try {
			Files.createDirectories(DIR);
			try (var files = Files.list(DIR)) {
				for (Path f : files.sorted().toList()) {
					String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
					if (!n.endsWith(".litematic") && !n.endsWith(".schem") && !n.endsWith(".nbt")) continue;
					long changed = Files.getLastModifiedTime(f).toMillis();
					Schematic s = CACHE.get(f);
					if (s == null || s.changed != changed) {
						s = load(f, changed);
						if (s == null) continue;
						CACHE.put(f, s);
					}
					out.add(s);
				}
			}
		} catch (IOException e) {
			Client.LOG.warn("Couldn't read the schematics folder", e);
		}
		return out;
	}

	private static Schematic load(Path f, long changed) {
		String file = f.getFileName().toString();
		try {
			CompoundTag root = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap());
			String lower = file.toLowerCase(Locale.ROOT);
			Map<BlockPos, Block> raw = lower.endsWith(".litematic") ? litematic(root) : lower.endsWith(".schem") ? sponge(root) : structure(root);
			raw.values().removeIf(b -> b.asItem() == Items.AIR);
			if (raw.isEmpty()) return null;
			return new Schematic(file.substring(0, file.lastIndexOf('.')), f, changed, raw);
		} catch (IOException | RuntimeException e) {
			Client.LOG.warn("Couldn't read schematic {}", file, e);
			return null;
		}
	}

	/** "minecraft:oak_stairs[facing=east]" becomes the oak stairs block. */
	private static Block block(String name) {
		int cut = name.indexOf('[');
		Identifier id = Identifier.tryParse(cut < 0 ? name : name.substring(0, cut));
		return id == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getValue(id);
	}

	private static Map<BlockPos, Block> litematic(CompoundTag root) {
		Map<BlockPos, Block> out = new HashMap<>();
		CompoundTag regions = root.getCompoundOrEmpty("Regions");
		for (String key : regions.keySet()) {
			CompoundTag region = regions.getCompoundOrEmpty(key), pos = region.getCompoundOrEmpty("Position"), size = region.getCompoundOrEmpty("Size");
			int sx = size.getIntOr("x", 0), sy = size.getIntOr("y", 0), sz = size.getIntOr("z", 0);
			// A negative size means the region runs the other way from its corner.
			int ox = pos.getIntOr("x", 0) + (sx < 0 ? sx + 1 : 0), oy = pos.getIntOr("y", 0) + (sy < 0 ? sy + 1 : 0), oz = pos.getIntOr("z", 0) + (sz < 0 ? sz + 1 : 0);
			sx = Math.abs(sx);
			sy = Math.abs(sy);
			sz = Math.abs(sz);
			ListTag paletteTag = region.getListOrEmpty("BlockStatePalette");
			Block[] palette = new Block[paletteTag.size()];
			for (int i = 0; i < palette.length; i++) palette[i] = block(paletteTag.getCompoundOrEmpty(i).getStringOr("Name", "minecraft:air"));
			long[] data = region.getLongArray("BlockStates").orElse(new long[0]);
			int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, palette.length - 1)));
			long mask = (1L << bits) - 1;
			for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
				int v = packed(data, (y * sz + z) * sx + x, bits, mask);
				if (v < palette.length && !palette[v].defaultBlockState().isAir()) out.put(new BlockPos(ox + x, oy + y, oz + z), palette[v]);
			}
		}
		return out;
	}

	/** Litematica packs each block's number tightly, so one can be split across two longs. */
	private static int packed(long[] data, int index, int bits, long mask) {
		long start = (long) index * bits;
		int first = (int) (start >> 6), last = (int) ((start + bits - 1) >> 6), offset = (int) (start & 63);
		if (last >= data.length) return 0;
		if (first == last) return (int) ((data[first] >>> offset) & mask);
		return (int) (((data[first] >>> offset) | (data[last] << (64 - offset))) & mask);
	}

	private static Map<BlockPos, Block> sponge(CompoundTag root) {
		CompoundTag s = root.getCompound("Schematic").orElse(root); // version 3 wraps everything in this
		int w = s.getIntOr("Width", 0), l = s.getIntOr("Length", 0);
		CompoundTag paletteTag;
		byte[] data;
		if (s.getCompound("Blocks").isPresent()) {
			CompoundTag blocks = s.getCompoundOrEmpty("Blocks");
			paletteTag = blocks.getCompoundOrEmpty("Palette");
			data = blocks.getByteArray("Data").orElse(new byte[0]);
		} else {
			paletteTag = s.getCompoundOrEmpty("Palette");
			data = s.getByteArray("BlockData").orElse(new byte[0]);
		}
		Map<Integer, Block> palette = new HashMap<>();
		for (String key : paletteTag.keySet()) palette.put(paletteTag.getIntOr(key, 0), block(key));
		Map<BlockPos, Block> out = new HashMap<>();
		if (w <= 0 || l <= 0) return out;
		int i = 0, index = 0;
		while (i < data.length) {
			int value = 0, shift = 0;
			byte b;
			do {
				b = data[i++];
				value |= (b & 0x7F) << shift;
				shift += 7;
			} while ((b & 0x80) != 0 && i < data.length);
			Block block = palette.getOrDefault(value, Blocks.AIR);
			if (!block.defaultBlockState().isAir()) out.put(new BlockPos(index % w, index / (w * l), index % (w * l) / w), block);
			index++;
		}
		return out;
	}

	private static Map<BlockPos, Block> structure(CompoundTag root) {
		ListTag paletteTag = root.getListOrEmpty("palette");
		if (paletteTag.size() == 0) paletteTag = root.getListOrEmpty("palettes").getListOrEmpty(0);
		Block[] palette = new Block[paletteTag.size()];
		for (int i = 0; i < palette.length; i++) palette[i] = block(paletteTag.getCompoundOrEmpty(i).getStringOr("Name", "minecraft:air"));
		Map<BlockPos, Block> out = new HashMap<>();
		ListTag blocks = root.getListOrEmpty("blocks");
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompoundOrEmpty(i);
			int state = b.getIntOr("state", -1);
			ListTag pos = b.getListOrEmpty("pos");
			if (state < 0 || state >= palette.length || palette[state].defaultBlockState().isAir()) continue;
			out.put(new BlockPos(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0)), palette[state]);
		}
		return out;
	}
}
