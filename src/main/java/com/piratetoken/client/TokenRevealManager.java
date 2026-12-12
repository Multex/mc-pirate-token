package com.piratetoken.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.piratetoken.PirateTokenMod;
import com.piratetoken.config.PirateTokenClientConfig;
import com.piratetoken.registry.ModItems;
import com.piratetoken.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Orchestrates the 3-act chest-drop Pirate Token reveal, frame-locked to pirate_token_reveal.ogg (6.45s):
 * Act 1 (0.00-1.60s): chest pop SFX + shockwave rings + rising, hovering, spinning-up Pirate Token.
 * Act 2 (1.60-5.60s): Climax burst on the 1.60-1.90s audio swell, banner slam, then watermark fade.
 * Act 3 (5.60-6.45s): matches the 5.60s closing whoosh; banner shrinks and fades out as the track dies.
 */
public final class TokenRevealManager {
    private static final ResourceLocation MEDALLION_TEX =
            ResourceLocation.fromNamespaceAndPath(PirateTokenMod.MOD_ID, "textures/gui/pirate_medallion.png");

    private static final float ACT1_END = 1.60f;
    private static final float SHOCKWAVE_END = 0.85f;
    private static final float SHOCKWAVE_PEAK = 0.22f;
    private static final float DOME_END = 0.48f;
    private static final float CHEST_SHELL_END = 0.60f;
    private static final float CLIMAX_SNAP_END = 1.85f;
    private static final float TOKEN_START = 0.08f;
    private static final float RISE_DURATION = 1.05f;
    private static final float TOKEN_POP_DURATION = 0.65f;
    private static final float TOKEN_BASE_Y = 0.45f;
    private static final float TOKEN_TOP_Y = 1.95f;
    private static final float CLIMAX_BURST_END = 2.40f;
    private static final float WATERMARK_FADE_START = 4.60f;
    private static final float WATERMARK_END = 5.30f;
    private static final float ACT2_END = 5.60f;
    private static final float ACT3_END = 6.45f;

    private static final float SKY_PILLAR_HEIGHT = 5.5f;
    private static final double CAMERA_SHAKE_RANGE_SQ = 144.0; // 12 blocks
    private static final float SHAKE_HIT1_END = 0.30f;
    private static final float SHAKE_HIT2_DURATION = 0.28f;

    private static final int COL_BACKING = 0xFF2B1A0E;
    private static final int COL_GOLD_DARK = 0xFFB87A14;
    private static final int COL_GOLD_MID = 0xFFF4C542;
    private static final int COL_GOLD_BRIGHT = 0xFFFFF3B0;

    private record BurstShard(
            float angleRad,
            float speed,
            float size,
            float spinSpeed,
            int color
    ) {
    }

    private static boolean active = false;
    private static Vec3 chestPos = Vec3.ZERO;
    private static long startTimeMs = 0L;
    private static float durationMult = 1.0f;
    private static boolean climaxTriggered = false;
    private static List<BurstShard> burstShards = List.of();

    private TokenRevealManager() {
    }

    public static void startReveal(double x, double y, double z) {
        if (!PirateTokenClientConfig.ANIMATION_ENABLED.get()) {
            return;
        }

        chestPos = new Vec3(x, y, z);
        startTimeMs = Util.getMillis();
        climaxTriggered = false;
        active = true;
        burstShards = createBurstShards(Double.doubleToLongBits(x * 31.0 + y * 17.0 + z) ^ startTimeMs);

        Minecraft mc = Minecraft.getInstance();
        float volume = PirateTokenClientConfig.SOUND_VOLUME.get().floatValue();
        // The OGG has a fixed 6.45s length, so an audible reveal stays 1:1 with it; only a muted one may stretch.
        durationMult = (volume > 0.0f)
                ? 1.0f
                : Mth.clamp(PirateTokenClientConfig.DURATION_MULTIPLIER.get().floatValue(), 0.25f, 2.5f);
        if (volume > 0.0f) {
            mc.getSoundManager().play(
                    SimpleSoundInstance.forUI(ModSounds.PIRATE_TOKEN_REVEAL.get(), 1.0f, volume));
        }

        if (mc.level != null) {
            spawnChestPopParticles(mc.level);
        }
    }

    public static void reset() {
        active = false;
        climaxTriggered = false;
        burstShards = List.of();
    }

    public static void onClientTick() {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            reset();
            return;
        }

        float t = getCanonicalElapsedSeconds();
        if (t >= ACT3_END) {
            reset();
            return;
        }

        if (t < ACT1_END) {
            if (t < TOKEN_START) {
                return;
            }
            double riseY = tokenWorldY(t);
            float buildUp = buildUp(t);
            // Rising double-helix spiral accelerating toward the 1.60s climax.
            double spiralRadius = 0.34 - 0.10 * buildUp + 0.05 * Math.sin(t * 9.0f);
            double angularRate = 8.0 + buildUp * 15.0;
            int subSteps = (buildUp > 0.45f) ? 2 : 1;
            for (int step = 0; step < subSteps; step++) {
                float stepT = t - step * 0.025f;
                double stepY = tokenWorldY(Math.max(TOKEN_START, stepT));
                double angle = stepT * angularRate;
                double ox = Math.cos(angle) * spiralRadius;
                double oz = Math.sin(angle) * spiralRadius;
                double upwardVel = 0.06 + buildUp * 0.08;

                level.addParticle(ParticleTypes.WAX_ON,
                        chestPos.x + ox, stepY, chestPos.z + oz,
                        ox * 0.12, upwardVel, oz * 0.12);
                level.addParticle(ParticleTypes.END_ROD,
                        chestPos.x - ox, stepY + 0.04, chestPos.z - oz,
                        -ox * 0.10, upwardVel + 0.02, -oz * 0.10);

                if (step == 0) {
                    level.addParticle(ParticleTypes.END_ROD,
                            chestPos.x + ox * 0.7, stepY + 0.06, chestPos.z + oz * 0.7,
                            ox * 0.08, upwardVel + 0.03, oz * 0.08);
                    level.addParticle(ParticleTypes.WAX_ON,
                            chestPos.x - ox * 0.7, stepY + 0.02, chestPos.z - oz * 0.7,
                            -ox * 0.08, upwardVel + 0.01, -oz * 0.08);
                }
            }
        } else {
            checkClimax(mc, t);
        }
    }

    public static void applyCameraShake(ViewportEvent.ComputeCameraAngles event) {
        if (!active || !PirateTokenClientConfig.ANIMATION_ENABLED.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        double distSq = event.getCamera().getPosition().distanceToSqr(chestPos);
        if (distSq > CAMERA_SHAKE_RANGE_SQ) {
            return;
        }

        float t = getCanonicalElapsedSeconds();
        float distAtten = Mth.clamp(1.0f - (float) (Math.sqrt(distSq) / 16.0), 0.30f, 1.0f);
        float pitchOffset = 0.0f;
        float yawOffset = 0.0f;
        float rollOffset = 0.0f;

        if (t >= 0.0f && t <= SHAKE_HIT1_END) {
            float decay = 1.0f - (t / SHAKE_HIT1_END);
            float amp = 0.85f * decay * decay * distAtten;
            pitchOffset += Mth.sin(t * 58.0f) * amp;
            yawOffset += Mth.cos(t * 47.0f + 0.7f) * amp * 0.8f;
            rollOffset += Mth.sin(t * 63.0f + 1.4f) * amp * 0.7f;
        } else if (t >= ACT1_END && t <= ACT1_END + SHAKE_HIT2_DURATION) {
            float dt = t - ACT1_END;
            float decay = 1.0f - (dt / SHAKE_HIT2_DURATION);
            float amp = 1.15f * decay * decay * distAtten;
            pitchOffset += Mth.sin(dt * 64.0f) * amp;
            yawOffset += Mth.cos(dt * 53.0f + 1.1f) * amp * 0.8f;
            rollOffset += Mth.sin(dt * 71.0f + 2.0f) * amp * 0.75f;
        }

        if (pitchOffset != 0.0f || yawOffset != 0.0f || rollOffset != 0.0f) {
            event.setPitch(event.getPitch() + pitchOffset);
            event.setYaw(event.getYaw() + yawOffset);
            event.setRoll(event.getRoll() + rollOffset);
        }
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            reset();
            return;
        }

        float t = getCanonicalElapsedSeconds();
        if (t >= ACT3_END) {
            reset();
            return;
        }

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        Quaternionf camRot = event.getCamera().rotation();

        if (t >= ACT1_END) {
            checkClimax(mc, t);
            if (t <= CLIMAX_SNAP_END) {
                renderClimaxSnapFlash(pose, cam, camRot, t);
            }
            return;
        }

        if (t <= SHOCKWAVE_END) {
            renderShockwaveRings(pose, cam, t);
        }
        if (t <= DOME_END) {
            renderGoldenBurstDome(pose, cam, t);
        }
        if (t <= CHEST_SHELL_END) {
            renderChestOverchargeShell(pose, cam, t);
        }
        renderSkyPillar(pose, cam, t);

        if (t < TOKEN_START) {
            return;
        }

        double riseY = tokenWorldY(t);
        float popFrac = Mth.clamp((t - TOKEN_START) / TOKEN_POP_DURATION, 0.0f, 1.0f);
        // Overshoots 0.25 -> ~1.55 -> 1.35 for a snappy pop without overpowering the view.
        float scale = 0.25f + 1.10f * easeOutBackCustom(popFrac, 2.20f);
        // Spin rate ramps from 240 to ~730 deg/s by the climax: angle = 240t + 60t^2.
        float spinDeg = t * 240.0f + t * t * 60.0f;

        renderTokenSunburstAndAura(pose, cam, camRot, riseY + 0.14, scale, t, buildUp(t));

        pose.pushPose();
        pose.translate(chestPos.x - cam.x, riseY - cam.y, chestPos.z - cam.z);
        pose.mulPose(Axis.YP.rotationDegrees(spinDeg));
        pose.scale(scale, scale, scale);
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
        mc.getItemRenderer().renderStatic(
                new ItemStack(ModItems.PIRATE_TOKEN.get()),
                ItemDisplayContext.GROUND,
                LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY,
                pose,
                bufferSource,
                mc.level,
                0);
        bufferSource.endBatch();
        pose.popPose();
    }

    public static void renderOverlay(GuiGraphics guiGraphics, int screenW, int screenH, boolean fromScreenEvent) {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!fromScreenEvent && mc.screen != null) {
            return;
        }
        if (fromScreenEvent && (mc.screen == null || mc.screen instanceof PirateShopScreen)) {
            return;
        }

        float t = getCanonicalElapsedSeconds();
        if (t >= ACT3_END) {
            reset();
            return;
        }
        if (t < ACT1_END) {
            return;
        }
        checkClimax(mc, t);

        float act3Frac = (t >= ACT2_END) ? Mth.clamp((t - ACT2_END) / (ACT3_END - ACT2_END), 0.0f, 1.0f) : 0.0f;
        float exitAlpha = 1.0f - easeOutCubic(act3Frac);
        float exitScale = Mth.lerp(act3Frac, 1.0f, 0.85f);
        if (exitAlpha <= 0.01f) {
            return;
        }

        int cx = screenW / 2;
        float anchorY = screenH * 0.22f;
        Font font = mc.font;

        if (t <= CLIMAX_BURST_END) {
            renderClimaxBurst(guiGraphics, screenW, screenH, cx, anchorY, t);
        }

        renderWatermark(guiGraphics, font, screenW, cx, anchorY, t, exitAlpha);
        renderMedallion(guiGraphics, cx, anchorY, t, exitAlpha, exitScale);
        renderWingedBanner(guiGraphics, font, screenW, cx, anchorY + 39.0f, t, exitAlpha, exitScale);
    }

    private static float getCanonicalElapsedSeconds() {
        return Math.max(0.0f, (Util.getMillis() - startTimeMs) / 1000.0f) / durationMult;
    }

    private static float riseFrac(float t) {
        return Mth.clamp((t - TOKEN_START) / RISE_DURATION, 0.0f, 1.0f);
    }

    /** 0 at token spawn, 1 at the climax slam; drives spin, halo and sparkle intensity. */
    private static float buildUp(float t) {
        return Mth.clamp((t - TOKEN_START) / (ACT1_END - TOKEN_START), 0.0f, 1.0f);
    }

    private static double tokenWorldY(float t) {
        double y = chestPos.y + Mth.lerp(easeOutCubic(riseFrac(t)), TOKEN_BASE_Y, TOKEN_TOP_Y);
        float hoverT = t - (TOKEN_START + RISE_DURATION);
        if (hoverT > 0.0f) {
            // Bob eases in over 0.3s so the rise hands off without a jump.
            y += Mth.sin(hoverT * 4.2f) * 0.06f * Mth.clamp(hoverT / 0.3f, 0.0f, 1.0f);
        }
        return y;
    }

    private static void spawnChestPopParticles(ClientLevel level) {
        ItemParticleOption nuggetParticle = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET));
        double popY = chestPos.y + 0.25;

        for (int i = 0; i < 22; i++) {
            double angle = (Math.PI * 2.0 * i) / 22.0 + (level.random.nextDouble() - 0.5) * 0.25;
            double radial = 0.12 + level.random.nextDouble() * 0.18;
            double vy = 0.20 + level.random.nextDouble() * 0.22;
            level.addParticle(nuggetParticle,
                    chestPos.x, popY, chestPos.z,
                    Math.cos(angle) * radial, vy, Math.sin(angle) * radial);
        }
        for (int i = 0; i < 8; i++) {
            double angle = (Math.PI * 2.0 * i) / 8.0 + level.random.nextDouble() * 0.2;
            double radial = 0.10 + level.random.nextDouble() * 0.15;
            level.addParticle(ParticleTypes.TOTEM_OF_UNDYING,
                    chestPos.x, popY, chestPos.z,
                    Math.cos(angle) * radial, 0.16 + level.random.nextDouble() * 0.20, Math.sin(angle) * radial);
        }
        for (int i = 0; i < 6; i++) {
            double angle = (Math.PI * 2.0 * i) / 6.0 + level.random.nextDouble() * 0.25;
            double radial = 0.08 + level.random.nextDouble() * 0.14;
            level.addParticle(ParticleTypes.WAX_ON,
                    chestPos.x, popY, chestPos.z,
                    Math.cos(angle) * radial, 0.14 + level.random.nextDouble() * 0.16, Math.sin(angle) * radial);
        }
        for (int i = 0; i < 8; i++) {
            double angle = (Math.PI * 2.0 * i) / 8.0;
            double radial = 0.09 + level.random.nextDouble() * 0.13;
            level.addParticle(ParticleTypes.END_ROD,
                    chestPos.x, popY, chestPos.z,
                    Math.cos(angle) * radial, 0.16 + level.random.nextDouble() * 0.20, Math.sin(angle) * radial);
        }
        level.addParticle(ParticleTypes.FLASH, chestPos.x, popY + 0.15, chestPos.z, 0.0, 0.0, 0.0);
    }

    private static void checkClimax(Minecraft mc, float t) {
        if (climaxTriggered || t < ACT1_END) {
            return;
        }
        climaxTriggered = true;

        ClientLevel level = mc.level;
        if (level != null) {
            double topY = tokenWorldY(ACT1_END);
            level.addParticle(ParticleTypes.FLASH, chestPos.x, topY, chestPos.z, 0.0, 0.0, 0.0);

            ItemParticleOption nuggetParticle = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET));
            for (int i = 0; i < 16; i++) {
                double angle = (Math.PI * 2.0 * i) / 16.0 + level.random.nextDouble() * 0.18;
                double speed = 0.18 + level.random.nextDouble() * 0.18;
                double vy = (level.random.nextDouble() - 0.25) * 0.28;
                level.addParticle(nuggetParticle,
                        chestPos.x, topY, chestPos.z,
                        Math.cos(angle) * speed, vy, Math.sin(angle) * speed);
            }
            for (int i = 0; i < 10; i++) {
                double angle = (Math.PI * 2.0 * i) / 10.0 + level.random.nextDouble() * 0.2;
                double speed = 0.15 + level.random.nextDouble() * 0.16;
                level.addParticle(ParticleTypes.TOTEM_OF_UNDYING,
                        chestPos.x, topY, chestPos.z,
                        Math.cos(angle) * speed,
                        (level.random.nextDouble() - 0.2) * 0.26,
                        Math.sin(angle) * speed);
            }
            for (int i = 0; i < 8; i++) {
                double angle = (Math.PI * 2.0 * i) / 8.0;
                double speed = 0.14 + level.random.nextDouble() * 0.14;
                level.addParticle(ParticleTypes.END_ROD,
                        chestPos.x, topY, chestPos.z,
                        Math.cos(angle) * speed,
                        (level.random.nextDouble() - 0.2) * 0.22,
                        Math.sin(angle) * speed);
            }
        }

        if (PirateTokenClientConfig.PLAY_VANILLA_TOTEM_POP.get()) {
            mc.gameRenderer.displayItemActivation(new ItemStack(ModItems.PIRATE_TOKEN.get()));
        }
    }

    private static void renderShockwaveRings(PoseStack pose, Vec3 cam, float t) {
        renderStaggeredRing(pose, cam, t, 0.00f, SHOCKWAVE_END, 0.30f, 3.80f, 0.36f, 0.16f, 0.72f);
        renderStaggeredRing(pose, cam, t, 0.12f, 0.80f, 0.22f, 2.75f, 0.24f, 0.10f, 0.60f);
    }

    private static void renderStaggeredRing(
            PoseStack pose, Vec3 cam, float t,
            float startT, float endT, float minR, float maxR, float startThick, float endThick, float peakAlpha) {
        if (t < startT || t > endT) {
            return;
        }
        float ringFrac = Mth.clamp((t - startT) / (endT - startT), 0.0f, 1.0f);
        float outerR = Mth.lerp(easeOutCubic(ringFrac), minR, maxR);
        float thickness = Mth.lerp(ringFrac, startThick, endThick);

        float peakFrac = Mth.clamp((SHOCKWAVE_PEAK - startT) / (endT - startT), 0.08f, 0.30f);
        float alpha;
        if (ringFrac < peakFrac) {
            alpha = Mth.lerp(easeOutCubic(ringFrac / peakFrac), 0.55f, 1.0f);
        } else {
            float fall = (ringFrac - peakFrac) / (1.0f - peakFrac);
            alpha = 1.0f - fall * fall * (3.0f - 2.0f * fall);
        }
        drawGroundRing(pose, cam, outerR, thickness, alpha * peakAlpha);
    }

    private static void drawGroundRing(PoseStack pose, Vec3 cam, float outerR, float thickness, float alpha) {
        float innerR = Math.max(0.05f, outerR - thickness);
        float midR = Mth.lerp(0.42f, innerR, outerR);

        int coreA = Math.round(alpha * 245.0f);
        int midA = Math.round(alpha * 225.0f);
        int outerA = Math.round(alpha * 45.0f);

        pose.pushPose();
        pose.translate(chestPos.x - cam.x, chestPos.y + 0.06 - cam.y, chestPos.z - cam.z);
        Matrix4f mat = pose.last().pose();

        beginAdditiveEffect();
        try {
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            int segments = 40;
            for (int i = 0; i < segments; i++) {
                float a0 = (float) (2.0 * Math.PI * i / segments);
                float a1 = (float) (2.0 * Math.PI * (i + 1) / segments);
                float c0 = Mth.cos(a0);
                float s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1);
                float s1 = Mth.sin(a1);

                // Inner ivory-white core (#FFFFE0) -> gold mid (#FFD84D)
                buf.vertex(mat, c0 * innerR, 0.0f, s0 * innerR).color(255, 255, 224, coreA).endVertex();
                buf.vertex(mat, c0 * midR, 0.0f, s0 * midR).color(255, 216, 77, midA).endVertex();
                buf.vertex(mat, c1 * midR, 0.0f, s1 * midR).color(255, 216, 77, midA).endVertex();
                buf.vertex(mat, c1 * innerR, 0.0f, s1 * innerR).color(255, 255, 224, coreA).endVertex();

                // Gold mid (#FFD84D) -> amber outer (#FF8C1A)
                buf.vertex(mat, c0 * midR, 0.0f, s0 * midR).color(255, 216, 77, midA).endVertex();
                buf.vertex(mat, c0 * outerR, 0.0f, s0 * outerR).color(255, 140, 26, outerA).endVertex();
                buf.vertex(mat, c1 * outerR, 0.0f, s1 * outerR).color(255, 140, 26, outerA).endVertex();
                buf.vertex(mat, c1 * midR, 0.0f, s1 * midR).color(255, 216, 77, midA).endVertex();
            }
            tess.end();
        } finally {
            endAdditiveEffect();
            pose.popPose();
        }
    }

    private static void renderGoldenBurstDome(PoseStack pose, Vec3 cam, float t) {
        float frac = Mth.clamp(t / DOME_END, 0.0f, 1.0f);
        float radius = Mth.lerp(easeOutCubic(frac), 0.40f, 2.60f);
        float fadeIn = Mth.clamp(t / 0.05f, 0.0f, 1.0f);
        float fadeOut = 1.0f - frac;
        float alpha = fadeIn * fadeOut * fadeOut;
        if (alpha <= 0.01f) {
            return;
        }

        pose.pushPose();
        pose.translate(chestPos.x - cam.x, chestPos.y - 0.12 - cam.y, chestPos.z - cam.z);
        Matrix4f mat = pose.last().pose();

        beginAdditiveEffect();
        try {
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            appendDomeShell(buf, mat, radius, alpha * 0.28f, 255, 216, 77, 255, 140, 26);
            appendDomeShell(buf, mat, radius * 0.65f, alpha * 0.22f, 255, 255, 224, 255, 216, 77);
            tess.end();
        } finally {
            endAdditiveEffect();
            pose.popPose();
        }
    }

    private static void appendDomeShell(
            BufferBuilder buf, Matrix4f mat, float radius, float alpha,
            int topR, int topG, int topB, int rimR, int rimG, int rimB) {
        int stacks = 7;
        int slices = 18;
        float halfPi = (float) (Math.PI * 0.5);

        for (int st = 0; st < stacks; st++) {
            float v0 = (float) st / stacks;
            float v1 = (float) (st + 1) / stacks;
            float phi0 = v0 * halfPi;
            float phi1 = v1 * halfPi;

            float y0 = Mth.sin(phi0) * radius;
            float r0 = Mth.cos(phi0) * radius;
            float y1 = Mth.sin(phi1) * radius;
            float r1 = Mth.cos(phi1) * radius;

            int red0 = Math.round(Mth.lerp(v0, rimR, topR));
            int grn0 = Math.round(Mth.lerp(v0, rimG, topG));
            int blu0 = Math.round(Mth.lerp(v0, rimB, topB));
            int a0 = Math.round(alpha * Mth.lerp(v0, 0.30f, 0.95f) * 255.0f);

            int red1 = Math.round(Mth.lerp(v1, rimR, topR));
            int grn1 = Math.round(Mth.lerp(v1, rimG, topG));
            int blu1 = Math.round(Mth.lerp(v1, rimB, topB));
            int a1 = Math.round(alpha * Mth.lerp(v1, 0.30f, 0.95f) * 255.0f);

            for (int sl = 0; sl < slices; sl++) {
                float theta0 = (float) (2.0 * Math.PI * sl / slices);
                float theta1 = (float) (2.0 * Math.PI * (sl + 1) / slices);
                float ct0 = Mth.cos(theta0);
                float st0 = Mth.sin(theta0);
                float ct1 = Mth.cos(theta1);
                float st1 = Mth.sin(theta1);

                float x00 = ct0 * r0;
                float z00 = st0 * r0;
                float x10 = ct1 * r0;
                float z10 = st1 * r0;
                float x01 = ct0 * r1;
                float z01 = st0 * r1;
                float x11 = ct1 * r1;
                float z11 = st1 * r1;

                buf.vertex(mat, x00, y0, z00).color(red0, grn0, blu0, a0).endVertex();
                buf.vertex(mat, x01, y1, z01).color(red1, grn1, blu1, a1).endVertex();
                buf.vertex(mat, x11, y1, z11).color(red1, grn1, blu1, a1).endVertex();

                buf.vertex(mat, x00, y0, z00).color(red0, grn0, blu0, a0).endVertex();
                buf.vertex(mat, x11, y1, z11).color(red1, grn1, blu1, a1).endVertex();
                buf.vertex(mat, x10, y0, z10).color(red0, grn0, blu0, a0).endVertex();
            }
        }
    }

    private static void renderChestOverchargeShell(PoseStack pose, Vec3 cam, float t) {
        float frac = Mth.clamp(t / CHEST_SHELL_END, 0.0f, 1.0f);
        float fade = 1.0f - frac * frac;
        if (fade <= 0.01f) {
            return;
        }

        float pulse = 1.0f + 0.04f * Mth.sin(t * 46.0f);
        float half = 0.54f * pulse; // 1.08x cube around the chest
        float jitterX = Mth.sin(t * 79.0f) * 0.022f * fade;
        float jitterY = Mth.cos(t * 67.0f) * 0.018f * fade;
        float jitterZ = Mth.sin(t * 91.0f + 1.3f) * 0.022f * fade;

        int shellA = Math.round(fade * (0.42f + 0.18f * Mth.sin(t * 36.0f)) * 255.0f);
        shellA = Mth.clamp(shellA, 0, 255);

        pose.pushPose();
        pose.translate(chestPos.x + jitterX - cam.x, chestPos.y + jitterY - cam.y, chestPos.z + jitterZ - cam.z);
        Matrix4f mat = pose.last().pose();

        beginAdditiveEffect();
        try {
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            appendCubeShell(buf, mat, half, 255, 224, 96, shellA);
            tess.end();
        } finally {
            endAdditiveEffect();
            pose.popPose();
        }
    }

    private static void appendCubeShell(
            BufferBuilder buf, Matrix4f mat, float h, int r, int g, int b, int a) {
        // +Y / -Y
        buf.vertex(mat, -h, h, -h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, -h, h, h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, h, h, h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, h, h, -h).color(255, 255, 224, a).endVertex();

        buf.vertex(mat, -h, -h, -h).color(r, g, b, a).endVertex();
        buf.vertex(mat, h, -h, -h).color(r, g, b, a).endVertex();
        buf.vertex(mat, h, -h, h).color(r, g, b, a).endVertex();
        buf.vertex(mat, -h, -h, h).color(r, g, b, a).endVertex();

        // +Z / -Z
        buf.vertex(mat, -h, -h, h).color(r, g, b, a).endVertex();
        buf.vertex(mat, h, -h, h).color(r, g, b, a).endVertex();
        buf.vertex(mat, h, h, h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, -h, h, h).color(255, 255, 224, a).endVertex();

        buf.vertex(mat, -h, -h, -h).color(r, g, b, a).endVertex();
        buf.vertex(mat, -h, h, -h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, h, h, -h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, h, -h, -h).color(r, g, b, a).endVertex();

        // +X / -X
        buf.vertex(mat, h, -h, -h).color(r, g, b, a).endVertex();
        buf.vertex(mat, h, h, -h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, h, h, h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, h, -h, h).color(r, g, b, a).endVertex();

        buf.vertex(mat, -h, -h, -h).color(r, g, b, a).endVertex();
        buf.vertex(mat, -h, -h, h).color(r, g, b, a).endVertex();
        buf.vertex(mat, -h, h, h).color(255, 255, 224, a).endVertex();
        buf.vertex(mat, -h, h, -h).color(255, 255, 224, a).endVertex();
    }

    private static void renderSkyPillar(PoseStack pose, Vec3 cam, float t) {
        float shootFrac = easeOutCubic(Mth.clamp(t / 0.14f, 0.0f, 1.0f));
        float height = Mth.lerp(shootFrac, 1.5f, SKY_PILLAR_HEIGHT);
        float progress = Mth.clamp(t / ACT1_END, 0.0f, 1.0f);
        float pulse = 1.0f + 0.09f * Mth.sin(t * 20.0f);
        float baseWidth = Mth.lerp(progress, 0.48f, 0.22f) * pulse;
        float topWidth = Mth.lerp(progress, 0.14f, 0.10f);

        float climaxSurge = Mth.clamp((t - 1.20f) / (ACT1_END - 1.20f), 0.0f, 1.0f);
        float outerAlpha = Mth.lerp(climaxSurge, 0.22f, 0.44f);
        float coreAlpha = Mth.lerp(climaxSurge, 0.42f, 0.68f);

        pose.pushPose();
        pose.translate(chestPos.x - cam.x, chestPos.y - 0.10 - cam.y, chestPos.z - cam.z);
        pose.mulPose(Axis.YP.rotationDegrees(t * 70.0f));
        Matrix4f mat = pose.last().pose();

        beginAdditiveEffect();
        try {
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            appendBeamColumn(buf, mat, height, baseWidth * 0.5f, topWidth * 0.5f,
                    255, 216, 77, outerAlpha, 255, 140, 26, 0.0f);
            appendBeamColumn(buf, mat, height, baseWidth * 0.22f, topWidth * 0.22f,
                    255, 255, 224, coreAlpha, 255, 243, 176, 0.06f);
            tess.end();
        } finally {
            endAdditiveEffect();
            pose.popPose();
        }
    }

    private static void appendBeamColumn(
            BufferBuilder buf, Matrix4f mat, float height, float baseR, float topR,
            int botRed, int botGrn, int botBlu, float botAlpha,
            int topRed, int topGrn, int topBlu, float topAlpha) {
        int sides = 10;
        int bA = Mth.clamp(Math.round(botAlpha * 255.0f), 0, 255);
        int tA = Mth.clamp(Math.round(topAlpha * 255.0f), 0, 255);

        for (int i = 0; i < sides; i++) {
            float a0 = (float) (2.0 * Math.PI * i / sides);
            float a1 = (float) (2.0 * Math.PI * (i + 1) / sides);
            float c0 = Mth.cos(a0);
            float s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1);
            float s1 = Mth.sin(a1);

            buf.vertex(mat, c0 * baseR, 0.0f, s0 * baseR).color(botRed, botGrn, botBlu, bA).endVertex();
            buf.vertex(mat, c1 * baseR, 0.0f, s1 * baseR).color(botRed, botGrn, botBlu, bA).endVertex();
            buf.vertex(mat, c1 * topR, height, s1 * topR).color(topRed, topGrn, topBlu, tA).endVertex();
            buf.vertex(mat, c0 * topR, height, s0 * topR).color(topRed, topGrn, topBlu, tA).endVertex();
        }
    }

    private static void renderClimaxSnapFlash(PoseStack pose, Vec3 cam, Quaternionf camRot, float t) {
        float frac = Mth.clamp((t - ACT1_END) / (CLIMAX_SNAP_END - ACT1_END), 0.0f, 1.0f);
        float fade = (1.0f - frac) * (1.0f - frac);
        if (fade <= 0.01f) {
            return;
        }

        double flashY = tokenWorldY(ACT1_END) + 0.14;
        float flashR = Mth.lerp(easeOutCubic(frac), 1.4f, 3.6f);

        pose.pushPose();
        pose.translate(chestPos.x - cam.x, flashY - cam.y, chestPos.z - cam.z);
        pose.mulPose(camRot);
        Matrix4f mat = pose.last().pose();

        beginAdditiveEffect();
        try {
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            int coreA = Math.round(fade * 255.0f);
            int rays = 12;
            for (int i = 0; i < rays; i++) {
                float a = frac * 1.4f + (float) (2.0 * Math.PI * i / rays);
                float spread = (i % 2 == 0) ? 0.18f : 0.10f;
                float len = (i % 2 == 0) ? flashR : flashR * 0.72f;
                buf.vertex(mat, 0.0f, 0.0f, 0.0f).color(255, 255, 224, coreA).endVertex();
                buf.vertex(mat, Mth.cos(a - spread) * len, Mth.sin(a - spread) * len, 0.0f).color(255, 216, 77, 0).endVertex();
                buf.vertex(mat, Mth.cos(a + spread) * len, Mth.sin(a + spread) * len, 0.0f).color(255, 216, 77, 0).endVertex();
            }
            tess.end();
        } finally {
            endAdditiveEffect();
            pose.popPose();
        }
    }

    private static void renderTokenSunburstAndAura(
            PoseStack pose, Vec3 cam, Quaternionf camRot, double worldY, float scale, float t, float buildUp) {
        float pulse = 0.94f + (0.14f + 0.14f * buildUp) * Mth.sin(t * (14.0f + 12.0f * buildUp));
        float climaxSurge = Mth.clamp((buildUp - 0.65f) / 0.35f, 0.0f, 1.0f);
        float haloRadius = 0.42f * scale * pulse * (1.0f + 0.28f * buildUp + 0.22f * climaxSurge);
        int centerAlpha = Math.round(Mth.clamp(
                0.32f + 0.28f * buildUp + 0.12f * climaxSurge, 0.0f, 1.0f) * 255.0f);

        pose.pushPose();
        pose.translate(chestPos.x - cam.x, worldY - cam.y, chestPos.z - cam.z);
        pose.mulPose(camRot);
        pose.translate(0.0f, 0.0f, -0.10f);
        Matrix4f mat = pose.last().pose();

        beginAdditiveEffect();
        try {
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();

            // 1. Soft radial glow disc
            buf.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
            buf.vertex(mat, 0.0f, 0.0f, 0.0f).color(255, 255, 224, centerAlpha).endVertex();
            int sides = 16;
            for (int i = 0; i <= sides; i++) {
                float a = (float) (2.0 * Math.PI * i / sides);
                buf.vertex(mat, Mth.cos(a) * haloRadius, Mth.sin(a) * haloRadius, 0.0f).color(255, 216, 77, 0).endVertex();
            }
            tess.end();

            // 2. Rotating 3D golden sunburst rays (billboarded to camera)
            float rayBaseLen = scale * (0.68f + 0.85f * buildUp + 0.65f * climaxSurge) * pulse;
            float rayRot = t * (1.4f + 2.8f * buildUp);
            int rayCoreA = Math.round(Mth.clamp(0.42f + 0.45f * buildUp + 0.13f * climaxSurge, 0.0f, 1.0f) * 255.0f);
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            int rayCount = 16;
            for (int i = 0; i < rayCount; i++) {
                float a = rayRot + (float) (2.0 * Math.PI * i / rayCount);
                boolean major = (i % 2 == 0);
                float spread = major ? 0.11f : 0.065f;
                float len = major ? rayBaseLen : rayBaseLen * 0.68f;
                buf.vertex(mat, 0.0f, 0.0f, 0.0f).color(255, 255, 224, rayCoreA).endVertex();
                buf.vertex(mat, Mth.cos(a - spread) * len, Mth.sin(a - spread) * len, 0.0f).color(255, 196, 56, 0).endVertex();
                buf.vertex(mat, Mth.cos(a + spread) * len, Mth.sin(a + spread) * len, 0.0f).color(255, 196, 56, 0).endVertex();
            }
            tess.end();

            // 3. Glowing golden aura frame (octagonal ring behind token)
            float frameOuter = 0.62f * scale * (1.0f + 0.35f * buildUp + 0.25f * climaxSurge);
            float frameThick = 0.07f + 0.05f * buildUp;
            float frameInner = Math.max(0.10f, frameOuter - frameThick);
            float frameRot = -t * (1.1f + 1.8f * buildUp);
            int frameA = Math.round(Mth.clamp(0.35f + 0.48f * buildUp + 0.17f * climaxSurge, 0.0f, 1.0f) * 255.0f);
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            int frameSegs = 8;
            for (int i = 0; i < frameSegs; i++) {
                float a0 = frameRot + (float) (2.0 * Math.PI * i / frameSegs);
                float a1 = frameRot + (float) (2.0 * Math.PI * (i + 1) / frameSegs);
                float c0 = Mth.cos(a0);
                float s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1);
                float s1 = Mth.sin(a1);

                buf.vertex(mat, c0 * frameInner, s0 * frameInner, 0.0f).color(255, 216, 77, frameA).endVertex();
                buf.vertex(mat, c0 * frameOuter, s0 * frameOuter, 0.0f).color(255, 255, 224, frameA).endVertex();
                buf.vertex(mat, c1 * frameOuter, s1 * frameOuter, 0.0f).color(255, 255, 224, frameA).endVertex();
                buf.vertex(mat, c1 * frameInner, s1 * frameInner, 0.0f).color(255, 216, 77, frameA).endVertex();
            }
            tess.end();
        } finally {
            endAdditiveEffect();
            pose.popPose();
        }
    }

    private static void beginAdditiveEffect() {
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
    }

    private static void endAdditiveEffect() {
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void renderClimaxBurst(
            GuiGraphics guiGraphics, int screenW, int screenH, int cx, float anchorY, float t) {
        float burstT = Mth.clamp((t - ACT1_END) / (CLIMAX_BURST_END - ACT1_END), 0.0f, 1.0f);
        float flashAlpha = (burstT < 0.14f)
                ? (burstT / 0.14f)
                : Math.max(0.0f, 1.0f - (burstT - 0.14f) / 0.86f);

        if (flashAlpha > 0.01f) {
            guiGraphics.fillGradient(0, 0, screenW, screenH,
                    withAlpha(0xFFFF9E1B, flashAlpha * 0.15f),
                    withAlpha(0xFFFFD95A, flashAlpha * 0.28f));
        }

        // Radial golden rays from upper-center medallion origin
        float rayFade = Math.max(0.0f, 1.0f - burstT);
        if (rayFade > 0.01f) {
            float rayLen = 190.0f * (0.45f + 0.75f * easeOutCubic(burstT));
            float rot = t * 0.45f;
            int rayCount = 14;
            int coreA = Math.round(rayFade * 115.0f);

            guiGraphics.flush();
            PoseStack pose = guiGraphics.pose();
            pose.pushPose();
            pose.translate(cx, anchorY, 220.0f);
            Matrix4f mat = pose.last().pose();

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            try {
                Tesselator tess = Tesselator.getInstance();
                BufferBuilder buf = tess.getBuilder();
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 0; i < rayCount; i++) {
                    float a = rot + (float) (2.0 * Math.PI * i / rayCount);
                    float spread = (i % 2 == 0) ? 0.095f : 0.055f;
                    float len = (i % 2 == 0) ? rayLen : rayLen * 0.72f;
                    buf.vertex(mat, 0.0f, 0.0f, 0.0f).color(255, 243, 176, coreA).endVertex();
                    buf.vertex(mat, Mth.cos(a - spread) * len, Mth.sin(a - spread) * len, 0.0f).color(244, 197, 66, 0).endVertex();
                    buf.vertex(mat, Mth.cos(a + spread) * len, Mth.sin(a + spread) * len, 0.0f).color(244, 197, 66, 0).endVertex();
                }
                tess.end();
            } finally {
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                pose.popPose();
            }
        }

        // 2D angular golden shards bursting outward
        PoseStack pose = guiGraphics.pose();
        float easedBurst = easeOutCubic(burstT);
        float shardFade = Math.max(0.0f, 1.0f - burstT * 0.92f);
        if (shardFade > 0.02f) {
            for (BurstShard shard : burstShards) {
                float dist = shard.speed * easedBurst;
                float sx = cx + Mth.cos(shard.angleRad) * dist;
                float sy = anchorY + Mth.sin(shard.angleRad) * dist;
                int half = Math.max(1, Math.round(shard.size * 0.5f));

                pose.pushPose();
                pose.translate(sx, sy, 230.0f);
                pose.mulPose(Axis.ZP.rotation(shard.angleRad + burstT * shard.spinSpeed));
                guiGraphics.fill(-half, -half, half, half, withAlpha(shard.color, shardFade));
                pose.popPose();
            }
        }
    }

    private static void renderWatermark(
            GuiGraphics guiGraphics, Font font, int screenW, int cx, float anchorY, float t, float exitAlpha) {
        if (t >= WATERMARK_END) {
            return;
        }
        float alpha;
        if (t < ACT1_END + 0.20f) {
            alpha = (t - ACT1_END) / 0.20f;
        } else if (t < WATERMARK_FADE_START) {
            alpha = 1.0f;
        } else {
            float fade = (t - WATERMARK_FADE_START) / (WATERMARK_END - WATERMARK_FADE_START);
            alpha = 1.0f - fade * fade * (3.0f - 2.0f * fade);
        }
        float finalAlpha = Mth.clamp(alpha, 0.0f, 1.0f) * 0.24f * exitAlpha;
        if (finalAlpha <= 0.02f) {
            return;
        }

        Component title = Component.translatable("gui.piratetoken.banner.title").withStyle(ChatFormatting.BOLD);
        int textW = Math.max(1, font.width(title));
        float scale = Math.min(2.45f, (screenW - 24.0f) / textW);

        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(cx, anchorY - 4.0f, 235.0f);
        pose.scale(scale, scale, 1.0f);
        guiGraphics.drawString(font, title, -textW / 2, -4, withAlpha(COL_GOLD_MID, finalAlpha), false);
        pose.popPose();
    }

    private static void renderMedallion(
            GuiGraphics guiGraphics, int cx, float anchorY, float t, float exitAlpha, float exitScale) {
        float popFrac = Mth.clamp((t - ACT1_END) / 0.38f, 0.0f, 1.0f);
        float popScale = easeOutBack(popFrac);
        float medAlpha = Mth.clamp((t - ACT1_END) / 0.14f, 0.0f, 1.0f) * exitAlpha;
        float finalScale = popScale * exitScale;

        if (medAlpha <= 0.01f || finalScale <= 0.01f) {
            return;
        }

        // Subtle golden aura disc behind medallion
        guiGraphics.flush();
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(cx, anchorY, 245.0f);
        pose.scale(finalScale, finalScale, 1.0f);
        Matrix4f mat = pose.last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        try {
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
            int auraA = Math.round(medAlpha * 95.0f);
            buf.vertex(mat, 0.0f, 0.0f, 0.0f).color(255, 243, 176, auraA).endVertex();
            int sides = 16;
            float r = 30.0f;
            for (int i = 0; i <= sides; i++) {
                float a = (float) (2.0 * Math.PI * i / sides);
                buf.vertex(mat, Mth.cos(a) * r, Mth.sin(a) * r, 0.0f).color(244, 197, 66, 0).endVertex();
            }
            tess.end();
        } finally {
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }

        // Medallion texture (64x64 scaled to 40x40)
        pose.translate(0.0f, 0.0f, 5.0f);
        guiGraphics.setColor(1.0f, 1.0f, 1.0f, medAlpha);
        guiGraphics.blit(MEDALLION_TEX, -20, -20, 40, 40, 0.0f, 0.0f, 64, 64, 64, 64);
        guiGraphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        pose.popPose();
    }

    private static void renderWingedBanner(
            GuiGraphics guiGraphics, Font font, int screenW, int cx, float centerY, float t, float exitAlpha, float exitScale) {
        float bannerStart = ACT1_END + 0.09f;
        float openFrac = easeOutCubic(Mth.clamp((t - bannerStart) / 0.36f, 0.0f, 1.0f));
        float bannerAlpha = Mth.clamp((t - bannerStart) / 0.16f, 0.0f, 1.0f) * exitAlpha;
        if (bannerAlpha <= 0.02f || openFrac <= 0.01f) {
            return;
        }

        float scaleX = Mth.lerp(openFrac, 0.35f, 1.0f) * exitScale;
        float scaleY = exitScale;

        int fullBannerW = Math.min(248, Math.max(140, screenW - 60));
        float halfW = fullBannerW * 0.5f;
        float halfH = 16.0f;
        float wingTip = 16.0f;

        guiGraphics.flush();
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(cx, centerY, 260.0f);
        pose.scale(scaleX, scaleY, 1.0f);
        Matrix4f mat = pose.last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        try {
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

            int bgA = Math.round(bannerAlpha * 238.0f);
            int goldA = Math.round(bannerAlpha * 255.0f);

            // Dark timber winged backing (#2B1A0E = 43, 26, 14)
            addQuad(buf, mat, -halfW, -halfH, halfW, halfH, 43, 26, 14, bgA);
            addTri(buf, mat, -halfW, -halfH, -halfW - wingTip, 0.0f, -halfW, halfH, 43, 26, 14, bgA);
            addTri(buf, mat, halfW, -halfH, halfW + wingTip, 0.0f, halfW, halfH, 43, 26, 14, bgA);

            // Outer dark-gold border (#B87A14 = 184, 122, 20)
            addQuad(buf, mat, -halfW, -halfH - 1.5f, halfW, -halfH + 0.5f, 184, 122, 20, goldA);
            addQuad(buf, mat, -halfW, halfH - 0.5f, halfW, halfH + 1.5f, 184, 122, 20, goldA);

            // Mid golden horizontal trim (#F4C542 = 244, 197, 66)
            addQuad(buf, mat, -halfW + 2.0f, -halfH + 0.5f, halfW - 2.0f, -halfH + 2.0f, 244, 197, 66, goldA);
            addQuad(buf, mat, -halfW + 2.0f, halfH - 2.0f, halfW - 2.0f, halfH - 0.5f, 184, 122, 20, goldA);

            // Left & right angled chevron wing brackets
            float bracketThick = 4.5f;
            // Left bracket outer shadow (#B87A14)
            addWingEdge(buf, mat, -halfW - wingTip - 2.5f, 0.0f, -halfW + 2.0f, -halfH - 1.5f, bracketThick, 184, 122, 20, goldA);
            addWingEdge(buf, mat, -halfW - wingTip - 2.5f, 0.0f, -halfW + 2.0f, halfH + 1.5f, bracketThick, 184, 122, 20, goldA);
            // Left bracket gold body (#F4C542)
            addWingEdge(buf, mat, -halfW - wingTip - 1.0f, 0.0f, -halfW + 2.0f, -halfH, 3.0f, 244, 197, 66, goldA);
            addWingEdge(buf, mat, -halfW - wingTip - 1.0f, 0.0f, -halfW + 2.0f, halfH, 3.0f, 244, 197, 66, goldA);
            // Left bracket bright highlight (#FFF3B0 = 255, 243, 176)
            addWingEdge(buf, mat, -halfW - wingTip, 0.0f, -halfW + 2.0f, -halfH + 0.5f, 1.3f, 255, 243, 176, goldA);

            // Right bracket outer shadow (#B87A14)
            addWingEdge(buf, mat, halfW + wingTip + 2.5f, 0.0f, halfW - 2.0f, -halfH - 1.5f, bracketThick, 184, 122, 20, goldA);
            addWingEdge(buf, mat, halfW + wingTip + 2.5f, 0.0f, halfW - 2.0f, halfH + 1.5f, bracketThick, 184, 122, 20, goldA);
            // Right bracket gold body (#F4C542)
            addWingEdge(buf, mat, halfW + wingTip + 1.0f, 0.0f, halfW - 2.0f, -halfH, 3.0f, 244, 197, 66, goldA);
            addWingEdge(buf, mat, halfW + wingTip + 1.0f, 0.0f, halfW - 2.0f, halfH, 3.0f, 244, 197, 66, goldA);
            // Right bracket bright highlight (#FFF3B0)
            addWingEdge(buf, mat, halfW + wingTip, 0.0f, halfW - 2.0f, -halfH + 0.5f, 1.3f, 255, 243, 176, goldA);

            // Bright tip diamonds
            addDiamond(buf, mat, -halfW - wingTip - 3.5f, 0.0f, 3.2f, 255, 243, 176, goldA);
            addDiamond(buf, mat, halfW + wingTip + 3.5f, 0.0f, 3.2f, 255, 243, 176, goldA);

            tess.end();
        } finally {
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }

        // Diagonal golden shimmer sweep clipped cleanly inside banner bounds
        float shimmerStart = ACT1_END + 0.50f;
        if (t >= shimmerStart && t <= shimmerStart + 1.0f) {
            float sweep = t - shimmerStart;
            float shimmerLocalX = Mth.lerp(sweep, -halfW - 28.0f, halfW + 28.0f);
            int scMinX = Math.round(cx - (halfW - 2.0f) * scaleX);
            int scMaxX = Math.round(cx + (halfW - 2.0f) * scaleX);
            int scMinY = Math.round(centerY - (halfH - 2.0f) * scaleY);
            int scMaxY = Math.round(centerY + (halfH - 2.0f) * scaleY);
            if (scMaxX > scMinX && scMaxY > scMinY) {
                guiGraphics.enableScissor(scMinX, scMinY, scMaxX, scMaxY);
                pose.pushPose();
                pose.translate(shimmerLocalX, 0.0f, 2.0f);
                pose.mulPose(Axis.ZP.rotationDegrees(24.0f));
                guiGraphics.fill(-10, -24, 10, 24, withAlpha(COL_GOLD_BRIGHT, 0.28f * bannerAlpha));
                pose.popPose();
                guiGraphics.disableScissor();
            }
        }

        // Crisp banner typography: "YOU FOUND" above bold "PIRATE SHOP ACCESS"
        if (bannerAlpha > 0.04f) {
            Component youFound = Component.translatable("gui.piratetoken.banner_you_found");
            int subW = font.width(youFound);
            float subScale = 0.85f;
            pose.pushPose();
            pose.translate(0.0f, -11.0f, 4.0f);
            pose.scale(subScale, subScale, 1.0f);
            guiGraphics.drawString(font, youFound, -subW / 2, 0, withAlpha(COL_GOLD_BRIGHT, bannerAlpha), true);
            pose.popPose();

            Component title = Component.translatable("gui.piratetoken.banner.title").withStyle(ChatFormatting.BOLD);
            int titleW = Math.max(1, font.width(title));
            float titleScale = Math.min(1.0f, (fullBannerW - 20.0f) / titleW);
            pose.pushPose();
            pose.translate(0.0f, 0.5f, 4.0f);
            pose.scale(titleScale, titleScale, 1.0f);
            guiGraphics.drawString(font, title, -titleW / 2, 0, withAlpha(COL_GOLD_MID, bannerAlpha), true);
            pose.popPose();
        }

        pose.popPose();
    }

    private static void addQuad(
            BufferBuilder buf, Matrix4f mat,
            float x0, float y0, float x1, float y1,
            int r, int g, int b, int a) {
        buf.vertex(mat, x0, y0, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x0, y1, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, 0.0f).color(r, g, b, a).endVertex();

        buf.vertex(mat, x0, y0, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y0, 0.0f).color(r, g, b, a).endVertex();
    }

    private static void addTri(
            BufferBuilder buf, Matrix4f mat,
            float x0, float y0, float x1, float y1, float x2, float y2,
            int r, int g, int b, int a) {
        buf.vertex(mat, x0, y0, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x2, y2, 0.0f).color(r, g, b, a).endVertex();
    }

    private static void addWingEdge(
            BufferBuilder buf, Matrix4f mat,
            float x0, float y0, float x1, float y1, float halfThick,
            int r, int g, int b, int a) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 0.001f) {
            return;
        }
        float nx = (-dy / len) * (halfThick * 0.5f);
        float ny = (dx / len) * (halfThick * 0.5f);

        buf.vertex(mat, x0 - nx, y0 - ny, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x0 + nx, y0 + ny, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1 + nx, y1 + ny, 0.0f).color(r, g, b, a).endVertex();

        buf.vertex(mat, x0 - nx, y0 - ny, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1 + nx, y1 + ny, 0.0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1 - nx, y1 - ny, 0.0f).color(r, g, b, a).endVertex();
    }

    private static void addDiamond(
            BufferBuilder buf, Matrix4f mat,
            float cx, float cy, float radius,
            int r, int g, int b, int a) {
        addTri(buf, mat, cx, cy - radius, cx - radius, cy, cx + radius, cy, r, g, b, a);
        addTri(buf, mat, cx - radius, cy, cx, cy + radius, cx + radius, cy, r, g, b, a);
    }

    private static List<BurstShard> createBurstShards(long seed) {
        Random rng = new Random(seed);
        int[] palette = {0xFFFFE066, 0xFFF4C542, 0xFFFF9E1B, 0xFFFFF3B0};
        List<BurstShard> list = new ArrayList<>(30);
        for (int i = 0; i < 30; i++) {
            float baseAngle = (float) ((Math.PI * 2.0 * i) / 30.0);
            float jitter = (rng.nextFloat() - 0.5f) * 0.22f;
            float speed = 55.0f + rng.nextFloat() * 120.0f;
            float size = 3.0f + rng.nextFloat() * 4.5f;
            float spin = (rng.nextFloat() - 0.5f) * 8.0f;
            int color = palette[rng.nextInt(palette.length)];
            list.add(new BurstShard(baseAngle + jitter, speed, size, spin, color));
        }
        return list;
    }

    private static int withAlpha(int argb, float alpha) {
        int a = Mth.clamp(Math.round(alpha * ((argb >>> 24) & 0xFF)), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static float easeOutCubic(float x) {
        float inv = 1.0f - Mth.clamp(x, 0.0f, 1.0f);
        return 1.0f - inv * inv * inv;
    }

    private static float easeOutBack(float x) {
        return easeOutBackCustom(x, 1.70158f);
    }

    private static float easeOutBackCustom(float x, float c1) {
        float t = Mth.clamp(x, 0.0f, 1.0f) - 1.0f;
        float c3 = c1 + 1.0f;
        return 1.0f + c3 * t * t * t + c1 * t * t;
    }
}
