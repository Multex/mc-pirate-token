package com.piratetoken.config;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Parses {@code configuredPool} lines. Pure (no registry access) so it is unit-testable.
 * Accepted forms: {@code item_id|min|max|weight}, {@code item_id|count}, {@code item_id}.
 */
public final class PoolEntryParser {
    public static final int MAX_COUNT = 64;
    public static final int MAX_WEIGHT = 10_000;

    public static final List<PoolEntry> DEFAULT_FALLBACK_POOL = List.of(
            new PoolEntry(ResourceLocation.fromNamespaceAndPath("minecraft", "diamond"), 2, 6, 10),
            new PoolEntry(ResourceLocation.fromNamespaceAndPath("minecraft", "gold_ingot"), 6, 16, 15),
            new PoolEntry(ResourceLocation.fromNamespaceAndPath("minecraft", "emerald"), 4, 10, 12)
    );

    private PoolEntryParser() {
    }

    /** Returns the parsed entry, or empty after reporting why the line was rejected. */
    public static Optional<PoolEntry> parse(String line, Consumer<String> warn) {
        if (line == null || line.isBlank()) {
            warn.accept("Empty pool entry, skipped");
            return Optional.empty();
        }
        String[] parts = line.trim().split("\\|", -1);
        if (parts.length != 1 && parts.length != 2 && parts.length != 4) {
            warn.accept("Malformed pool entry '" + line + "': expected 'item_id', 'item_id|count' or 'item_id|min|max|weight'");
            return Optional.empty();
        }
        ResourceLocation id = ResourceLocation.tryParse(parts[0].trim());
        if (id == null || id.getPath().isEmpty()) {
            warn.accept("Invalid item id in pool entry '" + line + "'");
            return Optional.empty();
        }
        try {
            int min = 1;
            int max = 1;
            int weight = 1;
            if (parts.length == 2) {
                min = max = Integer.parseInt(parts[1].trim());
            } else if (parts.length == 4) {
                min = Integer.parseInt(parts[1].trim());
                max = Integer.parseInt(parts[2].trim());
                weight = Integer.parseInt(parts[3].trim());
            }
            if (min > max) {
                int tmp = min;
                min = max;
                max = tmp;
            }
            if (min < 1 || max > MAX_COUNT) {
                warn.accept("Count out of range 1.." + MAX_COUNT + " in pool entry '" + line + "'");
                return Optional.empty();
            }
            if (weight < 1 || weight > MAX_WEIGHT) {
                warn.accept("Weight out of range 1.." + MAX_WEIGHT + " in pool entry '" + line + "'");
                return Optional.empty();
            }
            return Optional.of(new PoolEntry(id, min, max, weight));
        } catch (NumberFormatException e) {
            warn.accept("Invalid number in pool entry '" + line + "'");
            return Optional.empty();
        }
    }

    /**
     * Parses every line, drops entries whose item does not exist, and falls back to
     * {@code fallback} when nothing valid remains.
     */
    public static List<PoolEntry> resolve(List<? extends String> lines, Predicate<ResourceLocation> itemExists,
                                          List<PoolEntry> fallback, Consumer<String> warn) {
        List<PoolEntry> result = new ArrayList<>();
        for (String line : lines) {
            parse(line, warn).ifPresent(entry -> {
                if (itemExists.test(entry.itemId())) {
                    result.add(entry);
                } else {
                    warn.accept("Unknown item '" + entry.itemId() + "' in pool entry '" + line + "', skipped");
                }
            });
        }
        if (result.isEmpty()) {
            warn.accept("configuredPool has no valid entries, using the built-in fallback pool");
            return fallback;
        }
        return List.copyOf(result);
    }
}
