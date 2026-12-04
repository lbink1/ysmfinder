package com.example.ysmfinder.client;

import net.neoforged.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class YsmFileLocator {
    private static final String CUSTOM_PATH_FILE = "ysmfinder_custom_path.txt";

    public static void saveCustomSearchDir(String rawPath) throws Exception {
        Path cfg = FMLPaths.CONFIGDIR.get().resolve(CUSTOM_PATH_FILE);
        if (rawPath == null || rawPath.isBlank()) {
            Files.deleteIfExists(cfg);
            return;
        }
        String cleaned = rawPath.trim();
        if ((cleaned.startsWith("\"") && cleaned.endsWith("\"")) || (cleaned.startsWith("'") && cleaned.endsWith("'"))) {
            cleaned = cleaned.substring(1, cleaned.length() - 1).trim();
        }
        Files.writeString(cfg, cleaned, StandardCharsets.UTF_8);
    }

    public static Path loadCustomSearchDir() {
        try {
            Path cfg = FMLPaths.CONFIGDIR.get().resolve(CUSTOM_PATH_FILE);
            if (Files.isRegularFile(cfg)) {
                String line = Files.readString(cfg, StandardCharsets.UTF_8).trim();
                if (!line.isBlank()) {
                    Path p = Paths.get(line);
                    if (Files.isDirectory(p)) {
                        return p;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static List<Path> getSearchRoots() {
        Set<Path> roots = new LinkedHashSet<>();

        Path custom = loadCustomSearchDir();
        if (custom != null) {
            roots.add(custom.toAbsolutePath().normalize());
        }

        Path gameDir = FMLPaths.GAMEDIR.get();
        Path configDir = FMLPaths.CONFIGDIR.get();
        Path[] defaults = new Path[]{
                gameDir.resolve("yes_steve_model"),
                configDir.resolve("yes_steve_model"),
                gameDir.resolve("ysm"),
                configDir.resolve("ysm")
        };
        for (Path p : defaults) {
            if (Files.isDirectory(p)) {
                roots.add(p.toAbsolutePath().normalize());
            }
        }
        return new ArrayList<>(roots);
    }

    public static List<Path> locateModelFiles(String modelId, String displayName) {
        List<Path> exactMatches = new ArrayList<>();
        List<Path> fuzzyMatches = new ArrayList<>();
        if (modelId == null || modelId.isBlank()) {
            return exactMatches;
        }

        String fullId = modelId.trim();
        String shortId = stripPrefix(fullId);
        String normShort = normalize(shortId);
        String cleanDisplay = (displayName == null) ? "" : displayName.trim();

        for (Path root : getSearchRoots()) {
            scanDirectory(root, fullId, shortId, normShort, cleanDisplay, 0, 6, exactMatches, fuzzyMatches);
        }

        if (!exactMatches.isEmpty()) {
            return exactMatches;
        }
        return fuzzyMatches;
    }

    public static boolean isBuiltinModel(String modelId) {
        if (modelId == null) return false;
        String lower = modelId.trim().toLowerCase(Locale.ROOT);
        return lower.equals("default")
                || lower.startsWith("builtin/")
                || lower.startsWith("wine_fox/")
                || lower.startsWith("misc/");
    }

    private static String stripPrefix(String modelId) {
        int idx = modelId.lastIndexOf('/');
        if (idx < 0) idx = modelId.lastIndexOf(':');
        return idx >= 0 ? modelId.substring(idx + 1) : modelId;
    }

    private static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[\\s_\\-]+", "");
    }

    private static void scanDirectory(
            Path dir,
            String fullId,
            String shortId,
            String normShort,
            String displayName,
            int depth,
            int maxDepth,
            List<Path> exactOut,
            List<Path> fuzzyOut
    ) {
        if (depth > maxDepth || !Files.isDirectory(dir)) return;
        String parentName = dir.getFileName() != null ? dir.getFileName().toString() : "";
        if (parentName.equalsIgnoreCase("cache") || parentName.equalsIgnoreCase("export")) {
            return;
        }

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                String fn = entry.getFileName().toString();
                if (fn.startsWith(".")) continue;
                String lower = fn.toLowerCase(Locale.ROOT);

                if (Files.isDirectory(entry)) {
                    if (fn.equalsIgnoreCase(shortId) || (parentName + "/" + fn).equalsIgnoreCase(fullId)) {
                        exactOut.add(entry);
                        continue;
                    }
                    if (!normShort.isEmpty() && normalize(fn).equals(normShort)) {
                        fuzzyOut.add(entry);
                    } else if (isModelFolder(entry)) {
                        if (folderContainsMetadata(entry, shortId, displayName)) {
                            fuzzyOut.add(entry);
                        }
                        continue;
                    }
                    scanDirectory(entry, fullId, shortId, normShort, displayName, depth + 1, maxDepth, exactOut, fuzzyOut);
                } else if (lower.endsWith(".ysm") || lower.endsWith(".zip")) {
                    String base = fn.substring(0, fn.length() - 4);
                    if (base.equalsIgnoreCase(shortId) || (parentName + "/" + base).equalsIgnoreCase(fullId)) {
                        exactOut.add(entry);
                    } else if (!normShort.isEmpty() && (normalize(base).equals(normShort) || normalize(base).contains(normShort))) {
                        fuzzyOut.add(entry);
                    } else if (lower.endsWith(".zip") && zipContainsMetadata(entry, shortId, displayName)) {
                        fuzzyOut.add(entry);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean isModelFolder(Path folder) {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            for (Path f : stream) {
                String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
                if (n.equals("ysm.json") || n.equals("info.json") || n.endsWith(".geo.json")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean folderContainsMetadata(Path folder, String shortId, String displayName) {
        if ((shortId == null || shortId.isBlank()) && (displayName == null || displayName.isBlank())) {
            return false;
        }
        Path[] candidates = new Path[]{
                folder.resolve("ysm.json"),
                folder.resolve("info.json"),
                folder.resolve("lang").resolve("zh_cn.json"),
                folder.resolve("lang").resolve("en_us.json")
        };
        for (Path c : candidates) {
            if (Files.isRegularFile(c)) {
                try {
                    String text = Files.readString(c, StandardCharsets.UTF_8);
                    if (matchesText(text, shortId, displayName)) {
                        return true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    private static boolean zipContainsMetadata(Path zipPath, String shortId, String displayName) {
        if ((shortId == null || shortId.isBlank()) && (displayName == null || displayName.isBlank())) {
            return false;
        }
        try (ZipFile zf = new ZipFile(zipPath.toFile())) {
            Enumeration<? extends ZipEntry> entries = zf.entries();
            int checked = 0;
            while (entries.hasMoreElements() && checked < 20) {
                ZipEntry ze = entries.nextElement();
                if (ze.isDirectory()) continue;
                String name = ze.getName().toLowerCase(Locale.ROOT);
                if (name.endsWith("ysm.json") || name.endsWith("info.json")
                        || name.endsWith("zh_cn.json") || name.endsWith("en_us.json")) {
                    checked++;
                    if (ze.getSize() > 256_000) continue;
                    String text = new String(zf.getInputStream(ze).readAllBytes(), StandardCharsets.UTF_8);
                    if (matchesText(text, shortId, displayName)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean matchesText(String text, String shortId, String displayName) {
        if (text == null || text.isEmpty()) return false;
        if (displayName != null && !displayName.isBlank() && text.contains(displayName)) {
            return true;
        }
        if (shortId != null && shortId.length() >= 3 && text.toLowerCase(Locale.ROOT).contains(shortId.toLowerCase(Locale.ROOT))) {
            return true;
        }
        return false;
    }
}
