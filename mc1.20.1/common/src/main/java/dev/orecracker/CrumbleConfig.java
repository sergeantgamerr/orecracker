package dev.orecracker;

import dev.orecracker.net.Message;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * config/orecracker.toml. Read by the server at startup and sent to every player who joins, so clients always
 * use the server's rules. Loader-independent (a TOML subset: sections, booleans, numbers, strings, string lists,
 * multi-line lists, # comments). The file is only ever written when it does not exist; an existing one is never changed.
 */
public final class CrumbleConfig {
    public enum Algorithm { LINEAR, LOGARITHMIC }

    private static final List<String> DEFAULT_HAMMERS =
            List.of("#orecracker:hammers", "#forge:tools/hammers", "#c:tools/hammers", "#c:hammers", "*:*hammer*");

    public static boolean enabled;
    public static int maxVeinSize;
    public static int maxCrumbleDistance;
    public static int crackTimeoutMinutes;
    public static boolean diagonalConnections;
    public static boolean requireCorrectTool;
    public static boolean crumbleInCreative;
    public static boolean gatherDrops;
    public static List<String> extraBlocks;
    public static List<String> excludedBlocks;
    public static List<String> hammerItems;
    public static boolean hammersCrackOres;
    public static Algorithm algorithm;
    public static double logarithmicA;
    public static double linearCracksPerOre;
    public static double linearBaseCracks;

    static { reset(); }

    /** Every setting's section.key, to spot typos. */
    private static final Set<String> KEYS = Set.of(
            "crumbling.enabled", "crumbling.maxVeinSize", "crumbling.maxCrumbleDistance", "crumbling.crackTimeoutMinutes",
            "crumbling.diagonalConnections", "crumbling.requireCorrectTool", "crumbling.crumbleInCreative",
            "crumbling.gatherDrops", "blocks.extraBlocks", "blocks.excludedBlocks", "hammers.hammerItems",
            "hammers.hammersCrackOres", "crackCounting.algorithm", "crackCounting.logarithmicA",
            "crackCounting.linearCracksPerOre", "crackCounting.linearBaseCracks");

    /** While the server reads its file: what was wrong with it, logged afterwards. Null otherwise. */
    private static List<String> problems;

    private CrumbleConfig() {}

    private static void reset() {
        enabled = true;
        maxVeinSize = 256;
        maxCrumbleDistance = 64;
        crackTimeoutMinutes = 10;
        diagonalConnections = true;
        requireCorrectTool = true;
        crumbleInCreative = false;
        gatherDrops = true;
        extraBlocks = List.of();
        excludedBlocks = List.of();
        hammerItems = DEFAULT_HAMMERS;
        hammersCrackOres = false;
        algorithm = Algorithm.LOGARITHMIC;
        logarithmicA = 10.0;
        linearCracksPerOre = 1.0;
        linearBaseCracks = 0.0;
        Veins.clearCache();
    }

    /** Load the file, or write the defaults if there is none. An existing file is never modified. */
    public static void load(Path configDir) {
        Path file = configDir.resolve(OreCracker.MOD_ID + ".toml");
        reset();
        try {
            Path old = configDir.resolve("orecrumbling.toml");
            if (!Files.exists(file) && Files.exists(old)) {
                // Up to 1.0.0 the mod was "Ore Crumbling" with id orecrumbling: carry those settings over once.
                // The old file is left as it was.
                String text = Files.readString(old, StandardCharsets.UTF_8)
                        .replace("orecrumbling:", OreCracker.MOD_ID + ":")
                        .replace("# Ore Crumbling config", "# Ore Cracker config");
                Files.writeString(file, text, StandardCharsets.UTF_8);
                OreCracker.LOG.info("Ore Cracker: copied your settings from {} to {}", old.getFileName(), file.getFileName());
            }
            if (Files.exists(file)) {
                problems = new ArrayList<>();
                apply(Files.readString(file, StandardCharsets.UTF_8));
                checkRules("blocks.extraBlocks", extraBlocks, BuiltInRegistries.BLOCK);
                checkRules("blocks.excludedBlocks", excludedBlocks, BuiltInRegistries.BLOCK);
                checkRules("hammers.hammerItems", hammerItems, BuiltInRegistries.ITEM);
                for (String p : problems) OreCracker.LOG.warn("Ore Cracker: {}: {}", file.getFileName(), p);
            } else {
                Files.createDirectories(configDir);
                Files.writeString(file, serialize(), StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException e) {
            reset();
            OreCracker.LOG.error("Ore Cracker: could not read {}, using defaults", file, e);
        } finally {
            problems = null;
        }
        int size = serialize().length();
        if (size > Message.Config.MAX_LENGTH) {
            OreCracker.LOG.error("Ore Cracker: {} is too big to send to players ({} characters, the limit is {}). "
                    + "Players with the mod will be unable to join until its block and item lists are shortened.",
                    file.getFileName(), size, Message.Config.MAX_LENGTH);
        }
    }

    /** Client side: use exactly the server's rules (unset keys fall back to defaults, never to local values). */
    public static void applyFromServer(String text) {
        reset();
        try {
            apply(text);
        } catch (RuntimeException e) {
            awaitServer();
            OreCracker.LOG.error("Ore Cracker: could not read the server's settings, staying off", e);
        }
    }

    /** Client side, while not connected or before the server has sent its rules: do nothing. */
    public static void awaitServer() {
        reset();
        enabled = false;
    }

    /** The settings as TOML: the default file's contents, and also what the server sends to players. */
    public static String serialize() {
        StringBuilder s = new StringBuilder();
        s.append("# Ore Cracker config. The server's copy applies to everyone on it.\n\n");
        s.append("[crumbling]\n");
        line(s, "Master switch. Sneaking always mines a single ore normally.", "enabled", enabled);
        line(s, "Largest vein that is detected and crumbled at once (2 - 4096).", "maxVeinSize", maxVeinSize);
        line(s, "Furthest a crumbling block can be from the ore you hit, in blocks, straight line (1 - 4096).\n"
                + "# Keeps a long chain of ores from reaching across to someone's build.",
                "maxCrumbleDistance", maxCrumbleDistance);
        line(s, "Minutes after a vein was last hit before its cracks fade (1 - 1440). Cracks are never saved:\n"
                + "# they also fade when nobody is near enough to keep the chunk loaded, or the server stops.",
                "crackTimeoutMinutes", crackTimeoutMinutes);
        line(s, "Ores touching only at edges/corners count as part of the same vein.", "diagonalConnections", diagonalConnections);
        line(s, "Only crack with a suitable tool. Blocks that need a tool to drop anything (ores, stone) need one that\n"
                + "# can harvest them, e.g. an iron pickaxe or better for diamond ore. Blocks that drop without a tool but\n"
                + "# have a tool type (dirt, logs, leaves) need one that mines them faster than a bare hand: a shovel for\n"
                + "# dirt, an axe for logs, shears or a hoe for leaves. Blocks with no tool type, like glass, crack with\n"
                + "# anything. false: anything cracks, bare hand included.",
                "requireCorrectTool", requireCorrectTool);
        line(s, "Crack ores in creative mode too (still needs the right tool if requireCorrectTool is on).", "crumbleInCreative", crumbleInCreative);
        line(s, "Drop the whole vein's items and XP at the ore you broke instead of inside the rock.", "gatherDrops", gatherDrops);
        s.append("\n[blocks]\n");
        s.append("# Anything tagged as an ore (c:ores, forge:ores) crumbles. These lists add or remove blocks, e.g. for\n");
        s.append("# modded ores missing the tag. Entries: a block id \"mod:block\", a block tag \"#mod:tag\",\n");
        s.append("# or a wildcard pattern \"*:*_ore\". Case doesn't matter; no namespace means minecraft.\n");
        s.append("# Any breakable block works and the tool rule above applies to it. Careful with building blocks\n");
        s.append("# (stone, dirt, planks, glass): one hit can crumble up to maxVeinSize connected blocks, builds included.\n");
        s.append("# A vein is connected blocks of the same type (or the same ore, e.g. stone and deepslate iron).\n");
        list(s, "extraBlocks", extraBlocks);
        s.append("# Never crumble these, even if tagged as ores. Wins over extraBlocks.\n");
        list(s, "excludedBlocks", excludedBlocks);
        s.append("\n[hammers]\n");
        s.append("# Items treated as hammers. Entries: an item id \"mod:item\", an item tag \"#mod:tag\",\n");
        s.append("# or a wildcard pattern \"*:*hammer*\" (any item with 'hammer' in its id).\n");
        list(s, "hammerItems", hammerItems);
        s.append("# false (default): hammers ignore cracking completely and mine ores normally.\n");
        s.append("# true: hammers crack ores like a pickaxe.\n");
        s.append("# WARNING: hammers already break an area of blocks on their own. Enabling this can cause\n");
        s.append("# unintended effects, e.g. ores in the hammer's area being cracked or crumbled in surprising ways.\n");
        s.append("hammersCrackOres = ").append(hammersCrackOres).append("\n");
        s.append("\n# How many cracks a vein needs before it crumbles. Each hit adds one crack, and any ore in the vein counts.\n");
        s.append("# Always rounded up, at least 1, and never more than the number of ores, so a vein never takes more hits\n");
        s.append("# than mining every ore by hand. A single ore on its own just mines normally.\n");
        s.append("#\n");
        s.append("# Cracks needed, for example:          5 ores  10 ores  20 ores  50 ores  100 ores\n");
        s.append("#   LOGARITHMIC, a = 3                     4        6        7       10        12\n");
        s.append("#   LOGARITHMIC, a = 5                     4        7        9       13        17\n");
        s.append("#   LOGARITHMIC, a = 10 (default)          5        8       12       19        25\n");
        s.append("#   LOGARITHMIC, a = 25                    5        9       16       29        42\n");
        s.append("#   LINEAR, perOre 1.0, base 0             5       10       20       50       100   (same as mining by hand)\n");
        s.append("#   LINEAR, perOre 0.5, base 0             3        5       10       25        50   (half the hits)\n");
        s.append("#   LINEAR, perOre 0.5, base 2             5        7       12       27        52\n");
        s.append("#   LINEAR, perOre 0.0, base 3             3        3        3        3         3   (any vein in 3 hits)\n");
        s.append("[crackCounting]\n");
        s.append("# LOGARITHMIC: big veins get cheaper per ore. LINEAR: every ore costs the same.\n");
        s.append("algorithm = ").append(quote(algorithm.name())).append("\n");
        s.append("# LOGARITHMIC: cracks = 1 + a * ln(1 + (ores - 1) / a). Higher a means more cracks (closer to one per ore),\n");
        s.append("# lower a means big veins crumble sooner. 0.1 - 10000.\n");
        s.append("logarithmicA = ").append(logarithmicA).append("\n");
        s.append("# LINEAR: cracks = linearCracksPerOre * ores + linearBaseCracks. perOre 0 - 100, base -1000 - 1000.\n");
        s.append("linearCracksPerOre = ").append(linearCracksPerOre).append("\n");
        s.append("linearBaseCracks = ").append(linearBaseCracks).append("\n");
        return s.toString();
    }

    /** Apply TOML text (from the file or from the server). Unknown keys are ignored, bad values keep the default. */
    private static void apply(String text) {
        Map<String, String> v = parse(text);
        for (String key : v.keySet()) if (!KEYS.contains(key)) problem("unknown setting '" + key + "', ignored");
        enabled = bool(v, "crumbling.enabled", enabled);
        maxVeinSize = (int) num(v, "crumbling.maxVeinSize", maxVeinSize, 2, 4096);
        maxCrumbleDistance = (int) num(v, "crumbling.maxCrumbleDistance", maxCrumbleDistance, 1, 4096);
        crackTimeoutMinutes = (int) num(v, "crumbling.crackTimeoutMinutes", crackTimeoutMinutes, 1, 1440);
        diagonalConnections = bool(v, "crumbling.diagonalConnections", diagonalConnections);
        requireCorrectTool = bool(v, "crumbling.requireCorrectTool", requireCorrectTool);
        crumbleInCreative = bool(v, "crumbling.crumbleInCreative", crumbleInCreative);
        gatherDrops = bool(v, "crumbling.gatherDrops", gatherDrops);
        if (v.containsKey("blocks.extraBlocks")) extraBlocks = list(v.get("blocks.extraBlocks"));
        if (v.containsKey("blocks.excludedBlocks")) excludedBlocks = list(v.get("blocks.excludedBlocks"));
        if (v.containsKey("hammers.hammerItems")) hammerItems = list(v.get("hammers.hammerItems"));
        hammersCrackOres = bool(v, "hammers.hammersCrackOres", hammersCrackOres);
        if (v.containsKey("crackCounting.algorithm")) {
            String name = unquote(v.get("crackCounting.algorithm")).toUpperCase(Locale.ROOT);
            try {
                algorithm = Algorithm.valueOf(name);
            } catch (IllegalArgumentException e) {
                problem("crackCounting.algorithm must be \"LOGARITHMIC\" or \"LINEAR\", not " + v.get("crackCounting.algorithm")
                        + "; using " + algorithm);
            }
        }
        logarithmicA = num(v, "crackCounting.logarithmicA", logarithmicA, 0.1, 10000);
        linearCracksPerOre = num(v, "crackCounting.linearCracksPerOre", linearCracksPerOre, 0, 100);
        linearBaseCracks = num(v, "crackCounting.linearBaseCracks", linearBaseCracks, -1000, 1000);
        Veins.clearCache();
    }

    private static void problem(String message) {
        if (problems != null) problems.add(message);
    }

    /** Server only, at startup: entries that can never match (bad syntax, or no such block/item). */
    private static void checkRules(String key, List<String> rules, Registry<?> registry) {
        for (String raw : rules) {
            String rule = raw.trim().toLowerCase(Locale.ROOT);
            if (rule.indexOf('*') >= 0) continue; // a pattern matching nothing is fine
            boolean tag = rule.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? rule.substring(1) : rule);
            if (id == null) problem(key + ": '" + raw + "' is not a valid " + (tag ? "tag" : "id") + ", ignored");
            else if (!tag && !registry.containsKey(id)) problem(key + ": nothing called '" + id + "' (mod not installed?)");
        }
    }

    private static Map<String, String> parse(String text) {
        Map<String, String> out = new HashMap<>();
        String section = "", key = null;
        StringBuilder pending = null; // a list spread over several lines
        for (String raw : text.split("\\R")) {
            String line = stripComment(raw).trim();
            if (pending != null) {
                pending.append(' ').append(line);
                if (depth(pending) <= 0) { out.put(key, pending.toString()); pending = null; }
                continue;
            }
            if (line.isEmpty()) continue;
            int eq = line.indexOf('=');
            if (line.startsWith("[") && line.endsWith("]") && eq < 0) { section = line.substring(1, line.length() - 1).trim() + "."; continue; }
            if (eq <= 0) continue;
            key = section + line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (value.startsWith("[") && depth(value) > 0) pending = new StringBuilder(value);
            else out.put(key, value);
        }
        if (pending != null) out.put(key, pending.toString());
        return out;
    }

    /** The line without a trailing # comment (a # inside quotes is kept). */
    private static String stripComment(String line) {
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) { if (c == quote) quote = 0; }
            else if (c == '"' || c == '\'') quote = c;
            else if (c == '#') return line.substring(0, i);
        }
        return line;
    }

    /** Open [ minus closed ], ignoring brackets inside quotes. */
    private static int depth(CharSequence s) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) { if (c == quote) quote = 0; }
            else if (c == '"' || c == '\'') quote = c;
            else if (c == '[') depth++;
            else if (c == ']') depth--;
        }
        return depth;
    }

    private static boolean bool(Map<String, String> v, String key, boolean def) {
        String s = v.get(key);
        if (s == null) return def;
        if (s.equalsIgnoreCase("true")) return true;
        if (s.equalsIgnoreCase("false")) return false;
        problem(key + " must be true or false, not " + s + "; using " + def);
        return def;
    }

    /** A number between min and max; out-of-range values are moved to the nearest end. */
    private static double num(Map<String, String> v, String key, double def, double min, double max) {
        String s = v.get(key);
        if (s == null) return def;
        double d;
        try {
            d = Double.parseDouble(s);
        } catch (NumberFormatException e) {
            d = Double.NaN;
        }
        if (!Double.isFinite(d)) {
            problem(key + " must be a number, not " + s + "; using " + def);
            return def;
        }
        if (d < min || d > max) {
            double clamped = Math.max(min, Math.min(max, d));
            problem(key + " = " + s + " is outside " + fmt(min) + " - " + fmt(max) + "; using " + fmt(clamped));
            return clamped;
        }
        return d;
    }

    private static String fmt(double d) {
        return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
    }

    private static List<String> list(String s) {
        List<String> out = new ArrayList<>();
        String body = s.trim();
        if (body.startsWith("[")) body = body.substring(1);
        if (body.endsWith("]")) body = body.substring(0, body.length() - 1);
        for (String part : body.split(",")) {
            String item = unquote(part.trim());
            if (!item.isEmpty()) out.add(item);
        }
        return List.copyOf(out);
    }

    private static String unquote(String s) {
        if (s.length() < 2) return s;
        char first = s.charAt(0);
        return (first == '"' || first == '\'') && s.charAt(s.length() - 1) == first ? s.substring(1, s.length() - 1) : s;
    }

    private static String quote(String s) {
        return "\"" + s.replace("\"", "") + "\"";
    }

    private static void list(StringBuilder s, String key, List<String> values) {
        s.append(key).append(" = [");
        for (int i = 0; i < values.size(); i++) s.append(i == 0 ? "" : ", ").append(quote(values.get(i)));
        s.append("]\n");
    }

    private static void line(StringBuilder s, String comment, String key, Object value) {
        s.append("# ").append(comment).append('\n').append(key).append(" = ").append(value).append('\n');
    }
}
