package dev.orecrumbling;

import dev.orecrumbling.net.Message;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Ore detection, vein search and crack counting. Shared by client and server so they agree. */
public final class Veins {
    private static final TagKey<Block> FORGE_ORES = blockTag("forge", "ores");
    private static final TagKey<Block> C_ORES = blockTag("c", "ores");
    /** Extra blocks a pack wants to crumble. */
    private static final TagKey<Block> CRUMBLES = blockTag(OreCrumbling.MOD_ID, "crumbles");
    /** Ores a pack wants excluded. */
    private static final TagKey<Block> NEVER_CRUMBLES = blockTag(OreCrumbling.MOD_ID, "never_crumbles");

    /** Crack texture stages. */
    public static final int STAGES = 8;

    private static final Map<Block, Set<String>> ORE_KINDS = new ConcurrentHashMap<>();
    private static final Map<Item, Boolean> HAMMERS = new ConcurrentHashMap<>();
    private static final Map<Block, Boolean> CRUMBLES_CACHE = new ConcurrentHashMap<>();

    /** A vein's blocks, nearest the broken one first, and each one's distance from it in steps. */
    public record Vein(List<BlockPos> blocks, int[] depth) {
        public int size() { return blocks.size(); }
    }

    private Veins() {}

    private static TagKey<Block> blockTag(String ns, String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    public static void clearCache() {
        ORE_KINDS.clear();
        HAMMERS.clear();
        CRUMBLES_CACHE.clear();
    }

    /**
     * Does this block crack and crumble? Ores (by tag), plus the crumbles tag and the config's extraBlocks, minus
     * the never_crumbles tag and the config's excludedBlocks. Cached per block until config/tags reload.
     */
    public static boolean crumbles(BlockState state) {
        return !state.isAir() && CRUMBLES_CACHE.computeIfAbsent(state.getBlock(), Veins::computeCrumbles);
    }

    private static boolean computeCrumbles(Block block) {
        if (block.defaultDestroyTime() < 0) return false; // unbreakable (bedrock, barriers), whatever the lists say
        var holder = block.builtInRegistryHolder();
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        Predicate<ResourceLocation> inTag = tag -> holder.is(TagKey.create(Registries.BLOCK, tag));
        if (holder.is(NEVER_CRUMBLES) || matchesRules(CrumbleConfig.excludedBlocks, id, inTag)) return false;
        return holder.is(FORGE_ORES) || holder.is(C_ORES) || holder.is(CRUMBLES)
                || matchesRules(CrumbleConfig.extraBlocks, id, inTag);
    }

    /**
     * "iron", "copper"... from forge:ores/<kind> and c:ores/<kind>, or c:<kind>_ores and vanilla's minecraft:<kind>_ores
     * (Fabric 1.20.1 has no per-ore block tags of its own).
     * Lets deepslate and stone variants share a vein.
     */
    private static Set<String> kinds(BlockState state) {
        return ORE_KINDS.computeIfAbsent(state.getBlock(), b -> {
            Set<String> out = new HashSet<>();
            state.getTags().forEach(t -> {
                ResourceLocation id = t.location();
                String ns = id.getNamespace(), path = id.getPath();
                if ((ns.equals("forge") || ns.equals("c")) && path.startsWith("ores/")) {
                    out.add(path.substring("ores/".length()));
                } else if ((ns.equals("c") || ns.equals("minecraft")) && path.endsWith("_ores") && path.indexOf('/') < 0) {
                    out.add(path.substring(0, path.length() - "_ores".length()));
                }
            });
            return out;
        });
    }

    private static boolean sameVein(BlockState from, BlockState other) {
        if (!crumbles(other)) return false;
        if (from.getBlock() == other.getBlock()) return true;
        Set<String> a = kinds(from);
        if (a.isEmpty()) return false;
        for (String k : kinds(other)) if (a.contains(k)) return true;
        return false;
    }

    /** Would this player crack (rather than plainly mine) this block? Vein size not checked here. */
    public static boolean shouldCrumble(Player player, BlockState state) {
        if (!CrumbleConfig.enabled || !crumbles(state)) return false;
        if (player.isShiftKeyDown() || player.isSpectator()) return false;
        if (player.isCreative() && !CrumbleConfig.crumbleInCreative) return false;
        ItemStack tool = player.getMainHandItem();
        if (!CrumbleConfig.hammersCrackOres && isHammer(tool)) return false;
        return !CrumbleConfig.requireCorrectTool || isRightTool(tool, state);
    }

    /**
     * The right tool, for any block: one that can harvest it (iron pickaxe for diamond ore), or for blocks that
     * drop without a tool, one meant for them (shovel for dirt, axe for logs) or that mines them faster than a hand
     * (shears on leaves). Blocks no tool is meant for, like glass, accept anything.
     */
    private static boolean isRightTool(ItemStack tool, BlockState state) {
        if (tool.isCorrectToolForDrops(state)) return true;
        if (state.requiresCorrectToolForDrops()) return false;
        return !hasPreferredTool(state) || tool.getDestroySpeed(state) > 1.0f;
    }

    private static boolean hasPreferredTool(BlockState state) {
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE) || state.is(BlockTags.MINEABLE_WITH_AXE)
                || state.is(BlockTags.MINEABLE_WITH_SHOVEL) || state.is(BlockTags.MINEABLE_WITH_HOE);
    }

    /** Matches the hammerItems config: ids, #tags and * wildcards. Cached per item until config/tags reload. */
    private static boolean isHammer(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return HAMMERS.computeIfAbsent(stack.getItem(), Veins::matchesHammerRule);
    }

    private static boolean matchesHammerRule(Item item) {
        var holder = item.builtInRegistryHolder();
        return matchesRules(CrumbleConfig.hammerItems, BuiltInRegistries.ITEM.getKey(item).toString(),
                tag -> holder.is(TagKey.create(Registries.ITEM, tag)));
    }

    /**
     * Config list matching: "mod:id", "#mod:tag" or a "*" wildcard pattern like "*:*hammer*".
     * Case doesn't matter, and an id or tag without a namespace means minecraft ("dirt", "#logs").
     */
    private static boolean matchesRules(List<String> rules, String id, Predicate<ResourceLocation> inTag) {
        for (String raw : rules) {
            String rule = raw.trim().toLowerCase(Locale.ROOT);
            if (rule.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(rule.substring(1));
                if (tag != null && inTag.test(tag)) return true;
            } else if (rule.indexOf('*') >= 0) {
                if (glob(rule, id)) return true;
            } else if (rule.indexOf(':') < 0 ? id.equals("minecraft:" + rule) : rule.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** "*" matches any run of characters. Never backtracks more than once per character, so no pattern can stall. */
    static boolean glob(String pattern, String text) {
        int p = 0, t = 0, star = -1, mark = 0;
        while (t < text.length()) {
            if (p < pattern.length() && pattern.charAt(p) == text.charAt(t)) { p++; t++; }
            else if (p < pattern.length() && pattern.charAt(p) == '*') { star = p++; mark = t; }
            else if (star >= 0) { p = star + 1; t = ++mark; }
            else return false;
        }
        while (p < pattern.length() && pattern.charAt(p) == '*') p++;
        return p == pattern.length();
    }

    /**
     * Breadth-first vein search; blocks come out nearest-first with their distance (in steps) from the origin.
     * Each ore joins through the neighbour that found it, so the vein is the same whichever ore you start from.
     * Blocks further than maxCrumbleDistance (straight line) from the origin are left out.
     */
    public static Vein find(Level level, BlockPos origin, BlockState originState) {
        int max = CrumbleConfig.maxVeinSize;
        boolean diagonal = CrumbleConfig.diagonalConnections;
        double reachSqr = (double) CrumbleConfig.maxCrumbleDistance * CrumbleConfig.maxCrumbleDistance;
        List<BlockPos> blocks = new ArrayList<>();
        List<BlockState> states = new ArrayList<>();
        IntArrayList depth = new IntArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        blocks.add(origin.immutable());
        states.add(originState);
        depth.add(0);
        seen.add(origin.asLong());

        search:
        for (int head = 0; head < blocks.size(); head++) {
            BlockPos p = blocks.get(head);
            BlockState from = states.get(head);
            int d = depth.getInt(head);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                int manhattan = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                if (manhattan == 0 || (!diagonal && manhattan > 1)) continue;
                BlockPos n = p.offset(dx, dy, dz);
                if (!seen.add(n.asLong()) || n.distSqr(origin) > reachSqr || !level.isLoaded(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (!sameVein(from, ns)) continue;
                blocks.add(n);
                states.add(ns);
                depth.add(d + 1);
                if (blocks.size() >= max) break search;
            }
        }
        return new Vein(blocks, depth.toIntArray());
    }

    /** Total cracks a vein of this size needs (rounded up). */
    public static int required(int ores) {
        if (ores <= 1) return 1;
        double c;
        if (CrumbleConfig.algorithm == CrumbleConfig.Algorithm.LOGARITHMIC) {
            double a = CrumbleConfig.logarithmicA;
            c = 1 + a * Math.log(1 + (ores - 1) / a);
        } else {
            c = CrumbleConfig.linearCracksPerOre * ores + CrumbleConfig.linearBaseCracks;
        }
        return Mth.clamp((int) Math.ceil(c - 1e-6), 1, ores); // 1e-6: float error mustn't round 5.0000001 up to 6
    }

    /** Crack texture stage for a vein's progress, or STAGE_NONE. */
    public static int stage(int cracks, int required) {
        if (cracks <= 0) return Message.Cracks.STAGE_NONE;
        return Mth.clamp(cracks * STAGES / Math.max(1, required), 0, STAGES - 1);
    }
}
