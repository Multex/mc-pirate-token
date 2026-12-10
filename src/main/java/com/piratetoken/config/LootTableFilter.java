package com.piratetoken.config;

import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Loot table id matching. An entry containing ':' matches a full id exactly or as a prefix
 * ({@code minecraft:chests/}); an entry without ':' matches anywhere in the path
 * ({@code chests/} covers vanilla, modded and Lootr-replayed tables alike).
 */
public final class LootTableFilter {
    private LootTableFilter() {
    }

    public static boolean isAllowed(ResourceLocation tableId, List<? extends String> allowlist, List<? extends String> blocklist) {
        if (tableId == null) {
            return false;
        }
        if (!allowlist.isEmpty() && !matchesAny(tableId, allowlist)) {
            return false;
        }
        return !matchesAny(tableId, blocklist);
    }

    static boolean matchesAny(ResourceLocation tableId, List<? extends String> rules) {
        for (String rule : rules) {
            if (matches(tableId, rule)) {
                return true;
            }
        }
        return false;
    }

    static boolean matches(ResourceLocation tableId, String rule) {
        if (rule == null || rule.isBlank()) {
            return false;
        }
        String r = rule.trim();
        return r.indexOf(':') >= 0
                ? tableId.toString().startsWith(r)
                : tableId.getPath().contains(r);
    }
}
