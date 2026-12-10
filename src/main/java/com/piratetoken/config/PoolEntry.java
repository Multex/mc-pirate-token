package com.piratetoken.config;

import net.minecraft.resources.ResourceLocation;

/** One weighted shop pool entry. Counts are inclusive and already normalized (min <= max). */
public record PoolEntry(ResourceLocation itemId, int minCount, int maxCount, int weight) {
}
