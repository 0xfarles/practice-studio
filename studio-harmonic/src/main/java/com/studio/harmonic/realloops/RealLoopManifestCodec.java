package com.studio.harmonic.realloops;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studio.events.ActiveChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopChord;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopSection;
import com.studio.harmonic.realloops.RealLoopModels.RealLoopTrack;

/** Parses and validates Real Loops {@code track.json} v1 manifests. */
public final class RealLoopManifestCodec {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RealLoopManifestCodec() {
    }

    public static RealLoopTrack load(Path manifestPath) throws IOException {
        Path normManifest = manifestPath.toAbsolutePath().normalize();
        Path trackDir = normManifest.getParent();
        if (trackDir == null || !Files.isRegularFile(normManifest)) {
            throw new IOException("Manifest not found: " + normManifest);
        }
        JsonNode root = MAPPER.readTree(normManifest.toFile());
        if (root == null || !root.isObject()) {
            throw new IOException("Manifest root must be a JSON object: " + normManifest);
        }

        int version = root.path("schemaVersion").asInt(1);
        if (version != 1) {
            throw new IOException("Unsupported Real Loops schemaVersion=" + version + " in " + normManifest);
        }

        String id = text(root, "id");
        if (id.isBlank()) {
            id = trackDir.getFileName().toString();
        }
        String title = text(root, "title");
        if (title.isBlank()) {
            title = id;
        }
        String source = text(root, "source");
        String videoId = text(root, "videoId");
        String key = text(root, "key");
        String mode = text(root, "mode");
        double bpm = root.path("bpm").asDouble(-1.0);
        if (!(bpm > 0.0 && bpm <= 300.0)) {
            throw new IOException("Invalid bpm (" + bpm + ") in " + normManifest);
        }
        int beatsPerBar = root.path("beatsPerBar").asInt(4);
        if (beatsPerBar < 1 || beatsPerBar > 12) {
            throw new IOException("Invalid beatsPerBar (" + beatsPerBar + ") in " + normManifest);
        }

        List<String> tags = new ArrayList<>();
        JsonNode tagsNode = root.path("tags");
        if (tagsNode.isArray()) {
            for (JsonNode t : tagsNode) {
                String v = t.asText("").strip();
                if (!v.isEmpty()) {
                    tags.add(v);
                }
            }
        }
        StemMixMode defaultMix = StemMixMode.fromKey(text(root, "defaultStemMix"));
        String notes = text(root, "notes");
        Integer moneyNote = RealLoopChordParser.resolveMoneyNoteSemitone(key, mode);

        JsonNode sectionsNode = root.path("sections");
        if (!sectionsNode.isArray() || sectionsNode.isEmpty()) {
            throw new IOException("Manifest has no sections: " + normManifest);
        }

        List<RealLoopSection> sections = new ArrayList<>(sectionsNode.size());
        for (int i = 0; i < sectionsNode.size(); i++) {
            JsonNode sn = sectionsNode.get(i);
            String secId = text(sn, "id");
            if (secId.isBlank()) {
                secId = String.valueOf((char) ('A' + (i % 26)));
            }
            String secName = text(sn, "name");
            if (secName.isBlank()) {
                secName = "Section " + secId;
            }
            int bars = sn.path("bars").asInt(0);
            if (bars <= 0) {
                throw new IOException("Section '" + secName + "' has invalid bars=" + bars + " in " + normManifest);
            }
            String recRung = text(sn, "recommendedRung");
            Double recEnergy = sn.has("recommendedEnergy") && sn.get("recommendedEnergy").isNumber()
                    ? sn.get("recommendedEnergy").asDouble()
                    : null;

            JsonNode stemsNode = sn.path("stems");
            if (!stemsNode.isObject()) {
                throw new IOException("Section '" + secName + "' missing stems object in " + normManifest);
            }
            Path guitarPath = resolveStemPath(trackDir, text(stemsNode, "guitar"));
            Path otherPath = resolveStemPath(trackDir, text(stemsNode, "other"));
            Path bedPath = resolveStemPath(trackDir, text(stemsNode, "bed"));
            boolean singleBed = false;
            if (guitarPath == null && otherPath == null && bedPath != null) {
                otherPath = bedPath;
                singleBed = true;
            }
            if (guitarPath == null && otherPath == null) {
                throw new IOException("Section '" + secName + "' must declare guitar, other, or bed stem in " + normManifest);
            }

            List<RealLoopChord> chords = new ArrayList<>();
            JsonNode chordsNode = sn.path("chords");
            if (chordsNode.isArray()) {
                for (JsonNode cn : chordsNode) {
                    int bar = cn.path("bar").asInt(0);
                    double beat = cn.path("beat").asDouble(0.0);
                    double beats = cn.path("beats").asDouble(beatsPerBar);
                    String symbol = text(cn, "symbol");
                    if (symbol.isBlank()) {
                        continue;
                    }
                    ActiveChord active = RealLoopChordParser.parseChord(symbol, moneyNote, bar, beat, beats);
                    chords.add(new RealLoopChord(bar, beat, beats, symbol, active));
                }
            }

            sections.add(new RealLoopSection(
                    secId, secName, bars, recRung, recEnergy, guitarPath, otherPath, singleBed, chords));
        }

        return new RealLoopTrack(
                id, title, source, videoId, key, mode, bpm, beatsPerBar,
                tags, defaultMix, notes, trackDir, normManifest, sections
        );
    }

    private static Path resolveStemPath(Path trackDir, String rel) throws IOException {
        if (rel == null || rel.isBlank()) {
            return null;
        }
        Path p = Path.of(rel);
        Path resolved = p.isAbsolute() ? p.normalize() : trackDir.resolve(p).normalize();
        if (!Files.isRegularFile(resolved)) {
            throw new IOException("Missing stem audio file: " + resolved);
        }
        return resolved;
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return "";
        }
        return node.get(field).asText("").strip();
    }
}
