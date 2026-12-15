import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;

/** Audits or converts terrain water palettes in a stopped Minecraft 1.21.1 world copy. */
public class WorldWaterMigration {
    private static final Pattern REGION = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
    private static final String WATER = "minecraft:water";
    private static final String FLOWING_WATER = "minecraft:flowing_water";
    private static final Map<String, String> FLUID_TICKS = Map.of(
        "dynamicwaters:river_water", WATER,
        "streamsreflowing:stream", WATER,
        "streamsreflowing:flowing_stream", FLOWING_WATER
    );

    public static void main(String[] args) throws IOException {
        if (args.length == 3 && args[0].equals("verify")) {
            new WorldWaterMigration().verify(Path.of(args[1]).toRealPath(), Path.of(args[2]).toRealPath());
            return;
        }
        if (args.length != 2 || (!args[0].equals("scan") && !args[0].equals("apply"))) {
            throw new IllegalArgumentException("Usage: scan|apply <stopped world copy> or verify <before> <after>");
        }
        boolean apply = args[0].equals("apply");
        Path world = Path.of(args[1]).toRealPath();
        if (!Files.isRegularFile(world.resolve("level.dat"))) {
            throw new IOException("Missing level.dat: " + world);
        }

        try (FileChannel session = FileChannel.open(world.resolve("session.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock lock = session.tryLock()) {
            if (lock == null) {
                throw new IOException("World is in use: " + world);
            }
            new WorldWaterMigration().run(world, apply);
        }
    }

    private final Map<String, Long> waterBlocks = new TreeMap<>();
    private final Map<String, Long> fluidTicks = new TreeMap<>();
    private int chunks;
    private int changedChunks;

    private static boolean isTerrainRegion(Path path) {
        return Files.isRegularFile(path) && path.getParent().getFileName().toString().equals("region")
            && REGION.matcher(path.getFileName().toString()).matches();
    }

    private void run(Path world, boolean apply) throws IOException {
        try (var paths = Files.walk(world)) {
            for (Path path : paths.filter(WorldWaterMigration::isTerrainRegion).sorted().toList()) {
                var name = REGION.matcher(path.getFileName().toString());
                if (name.matches()) {
                    visitRegion(path, Integer.parseInt(name.group(1)), Integer.parseInt(name.group(2)), apply);
                }
            }
        }
        System.out.printf("mode=%s chunks=%d updated=%d water=%s ticks=%s%n",
            apply ? "apply" : "scan", chunks, changedChunks, waterBlocks, fluidTicks);
    }

    private void verify(Path before, Path after) throws IOException {
        try (var beforePaths = Files.walk(before); var afterPaths = Files.walk(after)) {
            var beforeRegions = beforePaths.filter(WorldWaterMigration::isTerrainRegion).map(before::relativize).sorted().toList();
            var afterRegions = afterPaths.filter(WorldWaterMigration::isTerrainRegion).map(after::relativize).sorted().toList();
            if (!beforeRegions.equals(afterRegions)) throw new IOException("Terrain region set changed");
            for (Path relative : beforeRegions) {
                Path original = before.resolve(relative);
                Path migrated = after.resolve(relative);
                if (Files.mismatch(original, migrated) == -1) continue;
                var name = REGION.matcher(relative.getFileName().toString());
                if (!name.matches()) throw new IOException("Unexpected region path: " + relative);
                verifyRegion(original, migrated, Integer.parseInt(name.group(1)), Integer.parseInt(name.group(2)));
            }
        }
        System.out.printf("verified modified regions: chunks=%d converted=%d water=%s ticks=%s%n",
            chunks, changedChunks, waterBlocks, fluidTicks);
    }

    private void verifyRegion(Path original, Path migrated, int regionX, int regionZ) throws IOException {
        var storage = new RegionStorageInfo("hydromechanics-water-migration", Level.OVERWORLD, "chunk");
        try (RegionFile before = new RegionFile(storage, original, original.getParent(), true);
             RegionFile after = new RegionFile(storage, migrated, migrated.getParent(), true)) {
            for (int index = 0; index < 1024; index++) {
                var pos = new ChunkPos(regionX * 32 + index % 32, regionZ * 32 + index / 32);
                if (before.hasChunk(pos) != after.hasChunk(pos)) throw new IOException("Chunk set changed at " + pos);
                if (!before.hasChunk(pos)) continue;
                try (DataInputStream originalInput = before.getChunkDataInputStream(pos);
                     DataInputStream migratedInput = after.getChunkDataInputStream(pos)) {
                    if (originalInput == null || migratedInput == null) throw new IOException("Unreadable chunk " + pos);
                    CompoundTag expected = NbtIo.read(originalInput);
                    if (visitChunk(expected, true)) changedChunks++;
                    if (!expected.equals(NbtIo.read(migratedInput))) throw new IOException("Unexpected chunk change at " + pos);
                    chunks++;
                }
            }
        }
    }

    private void visitRegion(Path path, int regionX, int regionZ, boolean apply) throws IOException {
        var storage = new RegionStorageInfo("hydromechanics-water-migration", Level.OVERWORLD, "chunk");
        try (RegionFile region = new RegionFile(storage, path, path.getParent(), true)) {
            for (int index = 0; index < 1024; index++) {
                var pos = new ChunkPos(regionX * 32 + index % 32, regionZ * 32 + index / 32);
                if (!region.hasChunk(pos)) continue;
                CompoundTag chunk;
                try (DataInputStream input = region.getChunkDataInputStream(pos)) {
                    if (input == null) throw new IOException("Unreadable chunk " + pos + " in " + path);
                    chunk = NbtIo.read(input);
                }
                if (chunk.getInt("xPos") != pos.x || chunk.getInt("zPos") != pos.z) {
                    throw new IOException("Chunk coordinates disagree with header: " + pos + " in " + path);
                }
                chunks++;
                if (visitChunk(chunk, apply) && apply) {
                    try (DataOutputStream output = region.getChunkDataOutputStream(pos)) {
                        NbtIo.write(chunk, output);
                    }
                    changedChunks++;
                }
            }
        }
    }

    private boolean visitChunk(CompoundTag chunk, boolean apply) throws IOException {
        boolean changed = false;
        for (Tag sectionTag : chunk.getList("sections", Tag.TAG_COMPOUND)) {
            CompoundTag section = (CompoundTag) sectionTag;
            CompoundTag states = section.getCompound("block_states");
            ListTag palette = states.getList("palette", Tag.TAG_COMPOUND);
            long[] counts = null;
            boolean changedSection = false;
            for (int index = 0; index < palette.size(); index++) {
                CompoundTag entry = palette.getCompound(index);
                String name = entry.getString("Name");
                if (!name.startsWith("streamsreflowing:") && !name.startsWith("dynamicwaters:")) continue;
                if (counts == null) counts = countStates(states.getLongArray("data"), palette.size());
                waterBlocks.merge(name, counts[index], Long::sum);
                if (apply && isWaterBlock(name)) {
                    String level = entry.getCompound("Properties").getString("level");
                    if (level.isEmpty()) level = "0";
                    if (!level.matches("[0-9]|1[0-5]")) throw new IOException("Invalid water level " + level);
                    CompoundTag properties = new CompoundTag();
                    properties.putString("level", level);
                    entry.putString("Name", WATER);
                    entry.put("Properties", properties);
                    changedSection = true;
                }
            }
            if (changedSection) {
                compactPalette(states, palette);
                changed = true;
            }
        }
        for (Tag tickTag : chunk.getList("fluid_ticks", Tag.TAG_COMPOUND)) {
            CompoundTag tick = (CompoundTag) tickTag;
            String name = tick.getString("i");
            String replacement = FLUID_TICKS.get(name);
            if (replacement == null) continue;
            fluidTicks.merge(name, 1L, Long::sum);
            if (apply) {
                tick.putString("i", replacement);
                changed = true;
            }
        }
        return changed;
    }

    private static boolean isWaterBlock(String name) {
        return name.equals("dynamicwaters:river_water") || name.equals("streamsreflowing:stream");
    }

    private static void compactPalette(CompoundTag states, ListTag palette) {
        Map<Tag, Integer> indices = new HashMap<>();
        ListTag compact = new ListTag();
        int[] remap = new int[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            Tag entry = palette.get(i);
            remap[i] = indices.computeIfAbsent(entry, key -> {
                int index = compact.size();
                compact.add(key);
                return index;
            });
        }
        if (compact.size() == palette.size()) return;
        states.put("palette", compact);
        if (compact.size() == 1) {
            states.remove("data");
            return;
        }

        long[] oldData = states.getLongArray("data");
        int oldBits = bitsFor(palette.size());
        int oldPerLong = Long.SIZE / oldBits;
        long oldMask = (1L << oldBits) - 1;
        int bits = bitsFor(compact.size());
        int perLong = Long.SIZE / bits;
        long[] data = new long[(4096 + perLong - 1) / perLong];
        for (int i = 0; i < 4096; i++) {
            int previous = (int) ((oldData[i / oldPerLong] >>> (oldBits * (i % oldPerLong))) & oldMask);
            data[i / perLong] |= (long) remap[previous] << (bits * (i % perLong));
        }
        states.putLongArray("data", data);
    }

    private static long[] countStates(long[] data, int paletteSize) throws IOException {
        long[] counts = new long[paletteSize];
        if (paletteSize == 1) {
            counts[0] = 4096;
            return counts;
        }
        int bits = bitsFor(paletteSize);
        int perLong = Long.SIZE / bits;
        long mask = (1L << bits) - 1;
        if (data.length != (4096 + perLong - 1) / perLong) throw new IOException("Invalid block palette storage");
        for (int i = 0; i < 4096; i++) {
            int entry = (int) ((data[i / perLong] >>> (bits * (i % perLong))) & mask);
            if (entry >= paletteSize) throw new IOException("Invalid block palette index: " + entry);
            counts[entry]++;
        }
        return counts;
    }

    private static int bitsFor(int size) {
        return Math.max(4, Integer.SIZE - Integer.numberOfLeadingZeros(size - 1));
    }
}
