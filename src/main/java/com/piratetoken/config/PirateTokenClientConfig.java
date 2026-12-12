package com.piratetoken.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** Per-player visual settings, file {@code piratetoken-client.toml}. Plain spec, safe to class-load on a server. */
public final class PirateTokenClientConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ANIMATION_ENABLED;
    public static final ForgeConfigSpec.DoubleValue DURATION_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue SKIP_TO_SHOP_DIRECTLY;
    public static final ForgeConfigSpec.BooleanValue PLAY_VANILLA_TOTEM_POP;
    public static final ForgeConfigSpec.DoubleValue SOUND_VOLUME;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("animation");
        ANIMATION_ENABLED = b.comment("Play the 3-act chest-drop token reveal animation.")
                .define("enabled", true);
        DURATION_MULTIPLIER = b.comment("Scales the reveal animation length (0.25 = 4x faster, 2.5 = 2.5x slower).")
                .defineInRange("durationMultiplier", 1.0, 0.25, 2.5);
        SKIP_TO_SHOP_DIRECTLY = b.comment("Legacy option kept for config compatibility; right-clicking a token now opens the shop directly.")
                .define("skipToShopDirectly", false);
        PLAY_VANILLA_TOTEM_POP = b.comment("Show the vanilla totem pop effect at the chest reveal climax.")
                .define("playVanillaTotemPop", true);
        SOUND_VOLUME = b.comment("Volume of the token reveal and shop UI sounds.")
                .defineInRange("soundVolume", 0.85, 0.0, 1.0);
        b.pop();
        SPEC = b.build();
    }

    private PirateTokenClientConfig() {
    }
}
