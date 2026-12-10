package com.piratetoken.config;

import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Parsed block allow/block list: exact ids ({@code mod:block}) and tags ({@code #namespace:tag}).
 * Tags stay as ids so matching needs no registry; callers check them lazily via {@code hasTag}.
 */
public record BlockFilterRule(Set<ResourceLocation> blockIds, Set<ResourceLocation> tagIds) {
    public static final BlockFilterRule EMPTY = new BlockFilterRule(Set.of(), Set.of());

    public static BlockFilterRule parse(List<? extends String> entries, Consumer<String> warn) {
        Set<ResourceLocation> blocks = new HashSet<>();
        Set<ResourceLocation> tags = new HashSet<>();
        for (String raw : entries) {
            String entry = raw == null ? "" : raw.trim();
            boolean tag = entry.startsWith("#");
            String idText = tag ? entry.substring(1) : entry;
            ResourceLocation id = idText.isEmpty() ? null : ResourceLocation.tryParse(idText);
            if (id == null || id.getPath().isEmpty()) {
                warn.accept("Invalid block filter entry '" + raw + "', skipped");
                continue;
            }
            (tag ? tags : blocks).add(id);
        }
        return new BlockFilterRule(Set.copyOf(blocks), Set.copyOf(tags));
    }

    public boolean isEmpty() {
        return blockIds.isEmpty() && tagIds.isEmpty();
    }

    public boolean matches(ResourceLocation blockId, Predicate<ResourceLocation> hasTag) {
        if (blockIds.contains(blockId)) {
            return true;
        }
        for (ResourceLocation tag : tagIds) {
            if (hasTag.test(tag)) {
                return true;
            }
        }
        return false;
    }

    /** Empty allowlist allows every block; the blocklist always wins. */
    public static boolean isAllowed(ResourceLocation blockId, Predicate<ResourceLocation> hasTag,
                                    BlockFilterRule allow, BlockFilterRule block) {
        return (allow.isEmpty() || allow.matches(blockId, hasTag)) && !block.matches(blockId, hasTag);
    }
}
