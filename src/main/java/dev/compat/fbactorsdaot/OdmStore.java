package dev.compat.fbactorsdaot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

/**
 * In-memory tracks keyed by take id, persisted as one file per take:
 * &lt;game dir&gt;/flashback/fbactors_daot/&lt;take id&gt;.json
 * Take ids are globally unique, so this does not depend on any Actors storage internals,
 * and the take format of Actors itself is never touched.
 */
final class OdmStore {

    private static final Map<UUID, OdmTrack> TRACKS = new ConcurrentHashMap<>();
    private static final Set<UUID> LOAD_TRIED = ConcurrentHashMap.newKeySet();

    private OdmStore() {}

    static OdmTrack track(UUID takeId) {
        return TRACKS.computeIfAbsent(takeId, k -> new OdmTrack());
    }

    static OdmTrack get(UUID takeId) {
        return TRACKS.get(takeId);
    }

    /** Memory first; otherwise try the saved file once per take id. */
    static OdmTrack getOrLoad(UUID takeId) {
        OdmTrack track = TRACKS.get(takeId);
        if (track != null || !LOAD_TRIED.add(takeId)) {
            return track;
        }
        try {
            Path file = file(takeId);
            if (Files.isRegularFile(file)) {
                track = read(file);
                TRACKS.put(takeId, track);
                FbActorsDaotCompat.LOG.info("Loaded ODM data for take {} ({} hook states, {} blade events, {} torpedo changes)",
                        takeId, track.size(), track.bladeSize(), track.torpedoSize());
                return track;
            }
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("load", "Failed to load ODM data for take " + takeId, t);
        }
        return null;
    }

    static void save(UUID takeId) {
        try {
            OdmTrack track = TRACKS.get(takeId);
            if (track == null || !track.consumeDirty()) {
                return;
            }
            Path file = file(takeId);
            write(file, track);
            FbActorsDaotCompat.LOG.info("Saved ODM data for take {} to {}", takeId, file);
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("save", "Failed to save ODM data for take " + takeId, t);
        }
    }

    /** Called when Actors deletes a take: drop the in-memory track and the saved file. */
    static void delete(UUID takeId) {
        try {
            TRACKS.remove(takeId);
            LOAD_TRIED.remove(takeId);
            Path file = file(takeId);
            if (Files.deleteIfExists(file)) {
                FbActorsDaotCompat.LOG.info("Removed ODM data of deleted take {}", takeId);
            }
        } catch (Throwable t) {
            FbActorsDaotCompat.warnOnce("delete", "Failed to remove ODM data for take " + takeId, t);
        }
    }

    private static Path file(UUID takeId) {
        return FabricLoader.getInstance().getGameDir()
                .resolve("flashback").resolve("fbactors_daot").resolve(takeId + ".json");
    }

    // ---- file format ----------------------------------------------------------------
    // v2: {"v":2,
    //      "e":[[tick, flags, orbitDir, lx,ly,lz, lsx,lsy,lsz, rx,ry,rz, rsx,rsy,rsz], ...],
    //      "t":[[tick, 0|1], ...],            torpedo changes
    //      "b":[[tick, action], ...],         blade animation events
    //      "op":[x,y,z, x,y,z, ...]}          original frame positions (for path-move detection)
    // v1 files (only "e") are read as-is.
    // flags bits: 0 lActive, 1 lExtending, 2 lRetracting, 3 rActive, 4 rExtending,
    //             5 rRetracting, 6 boosting, 7 ropeTilt

    private static void write(Path file, OdmTrack track) throws IOException {
        JsonArray rows = new JsonArray();
        for (OdmTrack.Entry e : track.snapshot()) {
            OdmState s = e.state();
            int flags = (s.lActive() ? 1 : 0) | (s.lExtending() ? 2 : 0) | (s.lRetracting() ? 4 : 0)
                    | (s.rActive() ? 8 : 0) | (s.rExtending() ? 16 : 0) | (s.rRetracting() ? 32 : 0)
                    | (s.boosting() ? 64 : 0) | (s.ropeTilt() ? 128 : 0);
            JsonArray a = new JsonArray();
            a.add(e.tick());
            a.add(flags);
            a.add(s.orbitDir());
            a.add(s.lx());
            a.add(s.ly());
            a.add(s.lz());
            a.add(s.lsx());
            a.add(s.lsy());
            a.add(s.lsz());
            a.add(s.rx());
            a.add(s.ry());
            a.add(s.rz());
            a.add(s.rsx());
            a.add(s.rsy());
            a.add(s.rsz());
            rows.add(a);
        }
        JsonObject root = new JsonObject();
        root.addProperty("v", 2);
        root.add("e", rows);

        JsonArray torpedo = new JsonArray();
        for (OdmTrack.TorpedoEntry t : track.snapshotTorpedo()) {
            JsonArray a = new JsonArray();
            a.add(t.tick());
            a.add(t.active() ? 1 : 0);
            torpedo.add(a);
        }
        root.add("t", torpedo);

        JsonArray blades = new JsonArray();
        for (OdmTrack.BladeEntry b : track.snapshotBlades()) {
            JsonArray a = new JsonArray();
            a.add(b.tick());
            a.add(b.action());
            blades.add(a);
        }
        root.add("b", blades);

        double[] orig = track.origPositions();
        if (orig != null) {
            JsonArray op = new JsonArray();
            for (double v : orig) {
                op.add(v);
            }
            root.add("op", op);
        }

        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
        Files.writeString(tmp, new Gson().toJson(root), StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static OdmTrack read(Path file) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        OdmTrack track = new OdmTrack();
        for (JsonElement el : root.getAsJsonArray("e")) {
            JsonArray a = el.getAsJsonArray();
            int flags = a.get(1).getAsInt();
            OdmState s = new OdmState(
                    (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                    a.get(3).getAsDouble(), a.get(4).getAsDouble(), a.get(5).getAsDouble(),
                    a.get(6).getAsDouble(), a.get(7).getAsDouble(), a.get(8).getAsDouble(),
                    (flags & 8) != 0, (flags & 16) != 0, (flags & 32) != 0,
                    a.get(9).getAsDouble(), a.get(10).getAsDouble(), a.get(11).getAsDouble(),
                    a.get(12).getAsDouble(), a.get(13).getAsDouble(), a.get(14).getAsDouble(),
                    (flags & 64) != 0, (flags & 128) != 0, a.get(2).getAsInt());
            track.addRaw(a.get(0).getAsInt(), s);
        }
        if (root.has("t")) {
            for (JsonElement el : root.getAsJsonArray("t")) {
                JsonArray a = el.getAsJsonArray();
                track.addRawTorpedo(a.get(0).getAsInt(), a.get(1).getAsInt() != 0);
            }
        }
        if (root.has("b")) {
            for (JsonElement el : root.getAsJsonArray("b")) {
                JsonArray a = el.getAsJsonArray();
                track.addRawBlade(a.get(0).getAsInt(), a.get(1).getAsInt());
            }
        }
        if (root.has("op")) {
            JsonArray op = root.getAsJsonArray("op");
            double[] orig = new double[op.size()];
            for (int i = 0; i < orig.length; i++) {
                orig[i] = op.get(i).getAsDouble();
            }
            track.setOrigPositionsRaw(orig);
        }
        return track;
    }
}
