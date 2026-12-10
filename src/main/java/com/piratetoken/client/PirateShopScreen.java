package com.piratetoken.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.piratetoken.PirateTokenMod;
import com.piratetoken.config.PirateTokenClientConfig;
import com.piratetoken.config.PirateTokenCommonConfig.SelectionMode;
import com.piratetoken.config.PoolEntry;
import com.piratetoken.network.C2SClaimRewardPacket;
import com.piratetoken.network.ModNetworking;
import com.piratetoken.network.S2COpenPirateShopPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Pirate Treasure Shop screen with an opening golden reveal sequence and a virtualized,
 * searchable item grid backed by dark timber and riveted gold styling.
 */
public class PirateShopScreen extends Screen {
    private static final ResourceLocation MEDALLION_TEX =
            ResourceLocation.fromNamespaceAndPath(PirateTokenMod.MOD_ID, "textures/gui/pirate_medallion.png");

    private static final int COLS = 9;
    private static final int SLOT_SIZE = 20;
    private static final int SCROLLBAR_W = 8;
    private static final int PANEL_W = 224;

    // Dark timber + hammered gold palette
    private static final int COL_OUTLINE = 0xFF140B05;
    private static final int COL_PANEL_BG = 0xF22B1A0E;
    private static final int COL_PANEL_INNER = 0xFF1E1108;
    private static final int COL_SLOT_BG = 0xFF4A2E19;
    private static final int COL_SLOT_HOVER = 0xFF633E22;
    private static final int COL_GOLD_LIGHT = 0xFFF4C542;
    private static final int COL_GOLD_DARK = 0xFFB87A14;
    private static final int COL_ACTIVE_HIGHLIGHT = 0xFFFFE066;
    private static final int COL_TEXT_CREAM = 0xFFFFF3D1;
    private static final int COL_TEXT_MUTED = 0xFFC7AE85;

    private record ShopEntry(
            ResourceLocation id,
            ItemStack displayStack,
            String lowerName,
            String lowerId,
            String lowerMod,
            int minCount,
            int maxCount
    ) {
    }

    private record BurstShard(
            float angleRad,
            float speed,
            float size,
            float spinSpeed,
            int color
    ) {
    }

    private final S2COpenPirateShopPacket packet;
    private final List<ShopEntry> allEntries;
    private final List<ShopEntry> filteredEntries = new ArrayList<>();
    private final List<ShopEntry> selected = new ArrayList<>();
    private final List<BurstShard> burstShards = new ArrayList<>();

    private final boolean introEnabled;
    private final float introDurationMs;
    private final long introStartMs;
    private boolean introFinished;

    private String searchQuery = "";
    private int scrollRow = 0;
    private boolean draggingScrollbar = false;

    private int visibleRows = 5;
    private int panelLeft;
    private int panelTop;
    private int panelHeight;
    private int gridLeft;
    private int gridTop;
    private int scrollbarLeft;
    private int trayTop;

    private EditBox searchBox;
    private PirateButton claimButton;
    private PirateButton clearButton;
    private PirateButton cancelButton;

    public PirateShopScreen(S2COpenPirateShopPacket packet) {
        super(Component.translatable("gui.piratetoken.shop.title"));
        this.packet = packet;
        this.allEntries = buildCatalog(packet);
        this.filteredEntries.addAll(this.allEntries);

        boolean playAnim = PirateTokenClientConfig.ANIMATION_ENABLED.get()
                && !PirateTokenClientConfig.SKIP_TO_SHOP_DIRECTLY.get();
        this.introEnabled = playAnim;
        this.introFinished = !playAnim;
        this.introDurationMs = 1650.0f * PirateTokenClientConfig.DURATION_MULTIPLIER.get().floatValue();
        this.introStartMs = Util.getMillis();

        if (playAnim) {
            initBurstShards();
            playUiSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.35f, 0.55f);
        }
    }

    private void initBurstShards() {
        Random rng = new Random(packet.sessionId().getMostSignificantBits());
        int[] palette = {0xFFFFE066, 0xFFF4C542, 0xFFFF9E1B, 0xFFFFF4B8};
        for (int i = 0; i < 28; i++) {
            float baseAngle = (float) ((Math.PI * 2.0 * i) / 28.0);
            float jitter = (rng.nextFloat() - 0.5f) * 0.22f;
            float speed = 55.0f + rng.nextFloat() * 115.0f;
            float size = 3.0f + rng.nextFloat() * 4.5f;
            float spin = (rng.nextFloat() - 0.5f) * 8.0f;
            int color = palette[rng.nextInt(palette.length)];
            burstShards.add(new BurstShard(baseAngle + jitter, speed, size, spin, color));
        }
    }

    private static List<ShopEntry> buildCatalog(S2COpenPirateShopPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        FeatureFlagSet enabledFeatures = (mc.player != null && mc.player.connection != null)
                ? mc.player.connection.enabledFeatures()
                : null;

        List<ShopEntry> result = new ArrayList<>();
        if (packet.selectionMode() == SelectionMode.ALL_ITEMS) {
            Set<ResourceLocation> blocklist = new HashSet<>(packet.blocklist());
            for (Map.Entry<net.minecraft.resources.ResourceKey<Item>, Item> entry : ForgeRegistries.ITEMS.getEntries()) {
                ResourceLocation id = entry.getKey().location();
                Item item = entry.getValue();
                if (item == Items.AIR || blocklist.contains(id)) {
                    continue;
                }
                if (packet.blockSpawnEggs() && item instanceof SpawnEggItem) {
                    continue;
                }
                if (enabledFeatures != null && !item.isEnabled(enabledFeatures)) {
                    continue;
                }
                ItemStack probe = new ItemStack(item);
                int count = Math.max(1, Math.min(packet.allItemsDefaultCount(), probe.getMaxStackSize()));
                ItemStack stack = new ItemStack(item, count);
                result.add(makeEntry(id, stack, count, count));
            }
            result.sort(Comparator
                    .comparing((ShopEntry e) -> !"minecraft".equals(e.id().getNamespace()))
                    .thenComparing(ShopEntry::lowerId));
        } else {
            for (PoolEntry poolEntry : packet.poolEntries()) {
                Item item = ForgeRegistries.ITEMS.getValue(poolEntry.itemId());
                if (item == null || item == Items.AIR) {
                    continue;
                }
                if (enabledFeatures != null && !item.isEnabled(enabledFeatures)) {
                    continue;
                }
                ItemStack probe = new ItemStack(item);
                int previewCount = Math.max(1, Math.min(poolEntry.minCount(), probe.getMaxStackSize()));
                ItemStack stack = new ItemStack(item, previewCount);
                result.add(makeEntry(poolEntry.itemId(), stack, poolEntry.minCount(), poolEntry.maxCount()));
            }
        }
        return result;
    }

    private static ShopEntry makeEntry(ResourceLocation id, ItemStack stack, int minCount, int maxCount) {
        String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
        String idStr = id.toString().toLowerCase(Locale.ROOT);
        String modTag = "@" + id.getNamespace().toLowerCase(Locale.ROOT);
        return new ShopEntry(id, stack, name, idStr, modTag, minCount, maxCount);
    }

    @Override
    protected void init() {
        super.init();
        this.visibleRows = (this.height >= 248) ? 5 : 4;
        this.scrollRow = Mth.clamp(this.scrollRow, 0, getMaxScrollRow());
        int gridH = this.visibleRows * SLOT_SIZE;
        this.panelHeight = 10 + 26 + 6 + 18 + 6 + gridH + 6 + 24 + 6 + 20 + 10;
        this.panelLeft = (this.width - PANEL_W) / 2;
        this.panelTop = Math.max(4, (this.height - this.panelHeight) / 2);

        this.gridLeft = this.panelLeft + 14;
        int searchTop = this.panelTop + 42;
        this.gridTop = searchTop + 24;
        this.scrollbarLeft = this.gridLeft + COLS * SLOT_SIZE + 4;
        this.trayTop = this.gridTop + gridH + 6;
        int footerTop = this.trayTop + 30;

        this.searchBox = new EditBox(this.font, this.gridLeft, searchTop, PANEL_W - 28, 18,
                Component.translatable("gui.piratetoken.search_hint"));
        this.searchBox.setMaxLength(100);
        this.searchBox.setHint(Component.translatable("gui.piratetoken.search_hint").withStyle(ChatFormatting.DARK_GRAY));
        this.searchBox.setValue(this.searchQuery);
        this.searchBox.setResponder(this::onSearchChanged);
        this.addRenderableWidget(this.searchBox);

        boolean multiPick = this.packet.picksAllowed() > 1;
        if (multiPick) {
            this.clearButton = new PirateButton(
                    this.panelLeft + PANEL_W - 14 - 46, this.trayTop + 2, 46, 20,
                    Component.translatable("gui.piratetoken.clear"),
                    btn -> clearSelection(),
                    false
            );
            this.addRenderableWidget(this.clearButton);
        } else {
            this.clearButton = null;
        }

        this.claimButton = new PirateButton(
                this.gridLeft, footerTop, 114, 20,
                Component.translatable("gui.piratetoken.claim"),
                btn -> claimSelected(),
                true
        );
        this.cancelButton = new PirateButton(
                this.panelLeft + PANEL_W - 14 - 74, footerTop, 74, 20,
                Component.translatable("gui.piratetoken.cancel"),
                btn -> this.onClose(),
                false
        );
        this.addRenderableWidget(this.claimButton);
        this.addRenderableWidget(this.cancelButton);

        updateButtonsState();
        setShopWidgetsVisible(this.introFinished);
        if (this.introFinished) {
            this.setInitialFocus(this.searchBox);
        }
    }

    private void setShopWidgetsVisible(boolean visible) {
        if (this.searchBox != null) {
            this.searchBox.setVisible(visible);
        }
        if (this.clearButton != null) {
            this.clearButton.visible = visible;
        }
        if (this.claimButton != null) {
            this.claimButton.visible = visible;
        }
        if (this.cancelButton != null) {
            this.cancelButton.visible = visible;
        }
    }

    private void finishIntro() {
        if (this.introFinished) {
            return;
        }
        this.introFinished = true;
        setShopWidgetsVisible(true);
        if (this.searchBox != null) {
            this.setFocused(this.searchBox);
        }
    }

    private void onSearchChanged(String query) {
        this.searchQuery = query;
        this.filteredEntries.clear();
        String trimmed = query.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            this.filteredEntries.addAll(this.allEntries);
        } else {
            String[] terms = trimmed.split("\\s+");
            for (ShopEntry entry : this.allEntries) {
                if (matchesAllTerms(entry, terms)) {
                    this.filteredEntries.add(entry);
                }
            }
        }
        this.scrollRow = 0;
    }

    private static boolean matchesAllTerms(ShopEntry entry, String[] terms) {
        for (String term : terms) {
            if (term.isEmpty()) {
                continue;
            }
            if (term.startsWith("@")) {
                if (!entry.lowerMod().startsWith(term)) {
                    return false;
                }
            } else if (!entry.lowerName().contains(term) && !entry.lowerId().contains(term)) {
                return false;
            }
        }
        return true;
    }

    private void clearSelection() {
        this.selected.clear();
        updateButtonsState();
    }

    private void claimSelected() {
        if (this.selected.isEmpty() || this.selected.size() > this.packet.picksAllowed()) {
            return;
        }
        List<ResourceLocation> ids = new ArrayList<>(this.selected.size());
        for (ShopEntry entry : this.selected) {
            ids.add(entry.id());
        }
        playUiSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.25f, 0.7f);
        ModNetworking.sendToServer(new C2SClaimRewardPacket(this.packet.sessionId(), ids));
        this.onClose();
    }

    private void updateButtonsState() {
        if (this.claimButton != null) {
            this.claimButton.active = !this.selected.isEmpty() && this.selected.size() <= this.packet.picksAllowed();
        }
        if (this.clearButton != null) {
            this.clearButton.active = !this.selected.isEmpty();
        }
    }

    private int getTotalRows() {
        return (this.filteredEntries.size() + COLS - 1) / COLS;
    }

    private int getMaxScrollRow() {
        return Math.max(0, getTotalRows() - this.visibleRows);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.searchBox != null && this.introFinished) {
            this.searchBox.tick();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics);

        float progress = 1.0f;
        if (!this.introFinished) {
            progress = Mth.clamp((Util.getMillis() - this.introStartMs) / Math.max(1.0f, this.introDurationMs), 0.0f, 1.0f);
            if (progress >= 1.0f) {
                finishIntro();
            }
        }

        if (this.introFinished) {
            renderShopPanel(guiGraphics, mouseX, mouseY, partialTick, 1.0f);
        } else {
            if (progress >= 0.85f) {
                float shopAlpha = (progress - 0.85f) / 0.15f;
                setShopWidgetsVisible(true);
                renderShopPanel(guiGraphics, mouseX, mouseY, partialTick, shopAlpha);
            }
            float introAlpha = (progress >= 0.85f) ? 1.0f - ((progress - 0.85f) / 0.15f) : 1.0f;
            renderIntroAnimation(guiGraphics, progress, introAlpha);
        }
    }

    private void renderIntroAnimation(GuiGraphics guiGraphics, float t, float overlayAlpha) {
        int cx = this.width / 2;
        int cy = this.height / 2;

        // 0.00 - 0.28: Golden flash & bursting 2D angular shard particles
        if (t <= 0.34f) {
            float flashNorm = t / 0.34f;
            float flashAlpha = (t < 0.08f)
                    ? (t / 0.08f)
                    : Math.max(0.0f, 1.0f - (t - 0.08f) / 0.24f);
            int goldGlow = withAlpha(0xFFFFD95A, flashAlpha * 0.42f * overlayAlpha);
            int amberEdge = withAlpha(0xFFFF9E1B, flashAlpha * 0.22f * overlayAlpha);
            guiGraphics.fillGradient(0, 0, this.width, this.height, amberEdge, goldGlow);

            PoseStack pose = guiGraphics.pose();
            for (BurstShard shard : this.burstShards) {
                float dist = shard.speed * easeOutCubic(flashNorm);
                float sx = cx + Mth.cos(shard.angleRad) * dist;
                float sy = cy + Mth.sin(shard.angleRad) * dist;
                float shardFade = Math.max(0.0f, 1.0f - flashNorm * 0.85f) * overlayAlpha;
                int half = Math.max(1, Math.round(shard.size * 0.5f));

                pose.pushPose();
                pose.translate(sx, sy, 200);
                pose.mulPose(Axis.ZP.rotation(shard.angleRad + flashNorm * shard.spinSpeed));
                guiGraphics.fill(-half, -half, half, half, withAlpha(shard.color, shardFade));
                pose.popPose();
            }
        }

        // 0.15 - 0.85 (crossfading out in 0.85 - 1.00): Medallion spring pop + sliding pirate banner
        if (t >= 0.12f) {
            float popProgress = Mth.clamp((t - 0.12f) / 0.40f, 0.0f, 1.0f);
            float scale = easeOutBack(popProgress);
            float elemAlpha = Mth.clamp((t - 0.12f) / 0.12f, 0.0f, 1.0f) * overlayAlpha;

            if (elemAlpha > 0.01f && scale > 0.01f) {
                PoseStack pose = guiGraphics.pose();
                pose.pushPose();
                pose.translate(cx, cy - 34.0f, 250.0f);
                pose.scale(scale, scale, 1.0f);
                guiGraphics.setColor(1.0f, 1.0f, 1.0f, elemAlpha);
                guiGraphics.blit(MEDALLION_TEX, -32, -32, 0, 0, 64, 64, 64, 64);
                guiGraphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
                pose.popPose();
            }

            float bannerProgress = Mth.clamp((t - 0.22f) / 0.34f, 0.0f, 1.0f);
            if (bannerProgress > 0.01f && overlayAlpha > 0.01f) {
                float slide = easeOutCubic(bannerProgress);
                int bannerW = Math.min(264, this.width - 24);
                int bannerH = 40;
                int targetX = cx - bannerW / 2;
                int startX = cx - bannerW / 2 - 48;
                int bx = Math.round(Mth.lerp(slide, startX, targetX));
                int by = cy + 12;

                float bannerAlpha = slide * overlayAlpha;
                drawBeveledBox(guiGraphics, bx, by, bannerW, bannerH,
                        withAlpha(0xFF3B2313, bannerAlpha * 0.96f),
                        withAlpha(COL_GOLD_LIGHT, bannerAlpha),
                        withAlpha(COL_GOLD_DARK, bannerAlpha),
                        withAlpha(COL_OUTLINE, bannerAlpha));

                // Diagonal gold shimmer sweep across the banner
                if (t >= 0.42f && t <= 0.85f) {
                    float sweep = (t - 0.42f) / 0.43f;
                    int shimmerX = bx + Math.round(Mth.lerp(sweep, -36.0f, bannerW + 36.0f));
                    guiGraphics.enableScissor(bx + 2, by + 2, bx + bannerW - 2, by + bannerH - 2);
                    PoseStack pose = guiGraphics.pose();
                    pose.pushPose();
                    pose.translate(shimmerX, by + bannerH / 2.0f, 260.0f);
                    pose.mulPose(Axis.ZP.rotationDegrees(24.0f));
                    guiGraphics.fill(-10, -bannerH, 10, bannerH, withAlpha(0xFFFFF4B8, 0.28f * bannerAlpha));
                    pose.popPose();
                    guiGraphics.disableScissor();
                }

                if (bannerAlpha > 0.04f) {
                    Component title = Component.translatable("gui.piratetoken.banner.title");
                    Component sub = Component.translatable("gui.piratetoken.banner.subtitle");
                    guiGraphics.drawCenteredString(this.font, title, bx + bannerW / 2, by + 8,
                            withAlpha(COL_ACTIVE_HIGHLIGHT, bannerAlpha));
                    guiGraphics.drawCenteredString(this.font, sub, bx + bannerW / 2, by + 22,
                            withAlpha(COL_TEXT_CREAM, bannerAlpha));
                }
            }
        }

        if (overlayAlpha > 0.04f) {
            Component skipHint = Component.translatable("gui.piratetoken.skip_hint");
            guiGraphics.drawCenteredString(this.font, skipHint, cx, this.height - 18,
                    withAlpha(COL_TEXT_MUTED, 0.75f * overlayAlpha));
        }
    }

    private void renderShopPanel(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, float alpha) {
        drawBeveledBox(guiGraphics, this.panelLeft, this.panelTop, PANEL_W, this.panelHeight,
                COL_PANEL_BG, COL_GOLD_LIGHT, COL_GOLD_DARK, COL_OUTLINE);

        // Inner recessed border around header
        guiGraphics.fill(this.panelLeft + 6, this.panelTop + 6,
                this.panelLeft + PANEL_W - 6, this.panelTop + 34, COL_PANEL_INNER);
        guiGraphics.blit(MEDALLION_TEX, this.panelLeft + 10, this.panelTop + 10, 20, 20, 0.0f, 0.0f, 64, 64, 64, 64);

        guiGraphics.drawString(this.font, this.title, this.panelLeft + 34, this.panelTop + 10, COL_ACTIVE_HIGHLIGHT, true);

        Component counter = Component.translatable("gui.piratetoken.selected_count",
                this.selected.size(), this.packet.picksAllowed());
        int counterW = this.font.width(counter);
        guiGraphics.drawString(this.font, counter, this.panelLeft + PANEL_W - 12 - counterW,
                this.panelTop + 22, COL_TEXT_CREAM, false);

        // Render vanilla widgets (searchBox, Claim, Clear, Cancel)
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        // Grid frame
        int gridW = COLS * SLOT_SIZE;
        int gridH = this.visibleRows * SLOT_SIZE;
        drawBeveledBox(guiGraphics, this.gridLeft - 2, this.gridTop - 2, gridW + 4, gridH + 4,
                COL_PANEL_INNER, COL_GOLD_DARK, COL_GOLD_LIGHT, COL_OUTLINE);

        ShopEntry hoveredEntry = null;
        if (this.filteredEntries.isEmpty()) {
            Component emptyText = Component.translatable("gui.piratetoken.empty_search");
            guiGraphics.drawCenteredString(this.font, emptyText, this.gridLeft + gridW / 2,
                    this.gridTop + gridH / 2 - 4, COL_TEXT_MUTED);
        } else {
            int startIndex = this.scrollRow * COLS;
            int maxVisible = this.visibleRows * COLS;
            for (int i = 0; i < maxVisible; i++) {
                int idx = startIndex + i;
                int col = i % COLS;
                int row = i / COLS;
                int sx = this.gridLeft + col * SLOT_SIZE;
                int sy = this.gridTop + row * SLOT_SIZE;

                if (idx >= this.filteredEntries.size()) {
                    guiGraphics.fill(sx + 1, sy + 1, sx + SLOT_SIZE - 1, sy + SLOT_SIZE - 1, 0x662B1A0E);
                    continue;
                }

                ShopEntry entry = this.filteredEntries.get(idx);
                boolean isHovered = mouseX >= sx && mouseX < sx + SLOT_SIZE && mouseY >= sy && mouseY < sy + SLOT_SIZE;
                int pickedCount = countSelected(entry);

                int slotBg = isHovered ? COL_SLOT_HOVER : COL_SLOT_BG;
                guiGraphics.fill(sx + 1, sy + 1, sx + SLOT_SIZE - 1, sy + SLOT_SIZE - 1, slotBg);
                if (pickedCount > 0) {
                    guiGraphics.renderOutline(sx, sy, SLOT_SIZE, SLOT_SIZE, COL_ACTIVE_HIGHLIGHT);
                } else if (isHovered) {
                    guiGraphics.renderOutline(sx, sy, SLOT_SIZE, SLOT_SIZE, COL_GOLD_LIGHT);
                }

                guiGraphics.renderItem(entry.displayStack(), sx + 2, sy + 2);
                String countBadge = formatSlotCount(entry);
                if (countBadge != null) {
                    guiGraphics.renderItemDecorations(this.font, entry.displayStack(), sx + 2, sy + 2, countBadge);
                }

                if (pickedCount > 1) {
                    String selBadge = "x" + pickedCount;
                    guiGraphics.pose().pushPose();
                    guiGraphics.pose().translate(0, 0, 260);
                    guiGraphics.drawString(this.font, selBadge, sx + 2, sy + 2, COL_ACTIVE_HIGHLIGHT, true);
                    guiGraphics.pose().popPose();
                }

                if (isHovered) {
                    hoveredEntry = entry;
                }
            }
        }

        renderScrollbar(guiGraphics, gridH);
        ShopEntry hoveredTrayEntry = renderSelectionTray(guiGraphics, mouseX, mouseY);

        if (alpha < 0.99f) {
            guiGraphics.fill(this.panelLeft, this.panelTop,
                    this.panelLeft + PANEL_W, this.panelTop + this.panelHeight,
                    withAlpha(COL_PANEL_BG, 1.0f - alpha));
        }

        ShopEntry tooltipTarget = hoveredEntry != null ? hoveredEntry : hoveredTrayEntry;
        if (this.introFinished && tooltipTarget != null) {
            renderEntryTooltip(guiGraphics, tooltipTarget, mouseX, mouseY);
        }
    }

    private String formatSlotCount(ShopEntry entry) {
        if (this.packet.selectionMode() == SelectionMode.CONFIGURED_POOL) {
            if (entry.minCount() != entry.maxCount()) {
                return entry.minCount() + "-" + entry.maxCount();
            }
            return entry.minCount() > 1 ? String.valueOf(entry.minCount()) : "";
        }
        return null;
    }

    private int countSelected(ShopEntry entry) {
        int count = 0;
        for (ShopEntry s : this.selected) {
            if (s.id().equals(entry.id())) {
                count++;
            }
        }
        return count;
    }

    private void renderScrollbar(GuiGraphics guiGraphics, int gridH) {
        int trackTop = this.gridTop;
        guiGraphics.fill(this.scrollbarLeft, trackTop, this.scrollbarLeft + SCROLLBAR_W, trackTop + gridH, COL_PANEL_INNER);
        guiGraphics.renderOutline(this.scrollbarLeft, trackTop, SCROLLBAR_W, gridH, COL_GOLD_DARK);

        int maxScroll = getMaxScrollRow();
        if (maxScroll <= 0) {
            guiGraphics.fill(this.scrollbarLeft + 1, trackTop + 1,
                    this.scrollbarLeft + SCROLLBAR_W - 1, trackTop + gridH - 1, 0xFF5A391E);
            return;
        }
        int totalRows = getTotalRows();
        int thumbH = Math.max(14, Math.round((float) this.visibleRows / totalRows * (gridH - 2)));
        int travel = (gridH - 2) - thumbH;
        int thumbY = trackTop + 1 + Math.round((float) this.scrollRow / maxScroll * travel);
        guiGraphics.fill(this.scrollbarLeft + 1, thumbY, this.scrollbarLeft + SCROLLBAR_W - 1, thumbY + thumbH, COL_GOLD_LIGHT);
        guiGraphics.fill(this.scrollbarLeft + 2, thumbY + 1, this.scrollbarLeft + SCROLLBAR_W - 1, thumbY + thumbH, COL_GOLD_DARK);
    }

    private ShopEntry renderSelectionTray(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int trayW = (this.clearButton != null) ? (PANEL_W - 28 - 50) : (PANEL_W - 28);
        drawBeveledBox(guiGraphics, this.gridLeft, this.trayTop, trayW, 24,
                COL_PANEL_INNER, COL_GOLD_DARK, COL_GOLD_LIGHT, COL_OUTLINE);

        if (this.selected.isEmpty()) {
            Component prompt = Component.translatable("gui.piratetoken.select_prompt");
            String fitted = this.font.plainSubstrByWidth(prompt.getString(), trayW - 10);
            guiGraphics.drawString(this.font, fitted, this.gridLeft + 5, this.trayTop + 8, COL_TEXT_MUTED, false);
            return null;
        }

        if (this.packet.picksAllowed() == 1) {
            ShopEntry picked = this.selected.get(0);
            guiGraphics.renderItem(picked.displayStack(), this.gridLeft + 4, this.trayTop + 4);
            String label = this.font.plainSubstrByWidth(picked.displayStack().getHoverName().getString(), trayW - 28);
            guiGraphics.drawString(this.font, label, this.gridLeft + 24, this.trayTop + 8, COL_TEXT_CREAM, false);
            return (mouseX >= this.gridLeft + 4 && mouseX < this.gridLeft + 20
                    && mouseY >= this.trayTop + 4 && mouseY < this.trayTop + 20) ? picked : null;
        }

        ShopEntry hoveredChip = null;
        int maxChips = Math.min(this.selected.size(), (trayW - 8) / 18);
        for (int i = 0; i < maxChips; i++) {
            ShopEntry entry = this.selected.get(i);
            int cx = this.gridLeft + 4 + i * 18;
            int cy = this.trayTop + 4;
            boolean hovered = mouseX >= cx && mouseX < cx + 16 && mouseY >= cy && mouseY < cy + 16;
            guiGraphics.fill(cx, cy, cx + 16, cy + 16, hovered ? COL_SLOT_HOVER : COL_SLOT_BG);
            guiGraphics.renderItem(entry.displayStack(), cx, cy);
            if (hovered) {
                guiGraphics.renderOutline(cx, cy, 16, 16, COL_ACTIVE_HIGHLIGHT);
                hoveredChip = entry;
            }
        }
        if (this.selected.size() > maxChips) {
            String extra = "+" + (this.selected.size() - maxChips);
            guiGraphics.drawString(this.font, extra, this.gridLeft + 4 + maxChips * 18, this.trayTop + 8,
                    COL_ACTIVE_HIGHLIGHT, false);
        }
        return hoveredChip;
    }

    private void renderEntryTooltip(GuiGraphics guiGraphics, ShopEntry entry, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(this.minecraft, entry.displayStack()));
        if (this.packet.selectionMode() == SelectionMode.CONFIGURED_POOL) {
            Component poolLine = (entry.minCount() == entry.maxCount())
                    ? Component.translatable("gui.piratetoken.pool_exact", entry.minCount())
                    : Component.translatable("gui.piratetoken.pool_range", entry.minCount(), entry.maxCount());
            lines.add(poolLine.copy().withStyle(ChatFormatting.GOLD));
        }
        guiGraphics.renderTooltip(this.font, lines, entry.displayStack().getTooltipImage(), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!this.introFinished) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                finishIntro();
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int gridW = COLS * SLOT_SIZE;
            int gridH = this.visibleRows * SLOT_SIZE;

            if (mouseX >= this.gridLeft && mouseX < this.gridLeft + gridW
                    && mouseY >= this.gridTop && mouseY < this.gridTop + gridH) {
                int col = (int) ((mouseX - this.gridLeft) / SLOT_SIZE);
                int row = (int) ((mouseY - this.gridTop) / SLOT_SIZE);
                int idx = (this.scrollRow + row) * COLS + col;
                if (idx >= 0 && idx < this.filteredEntries.size()) {
                    handleGridPick(this.filteredEntries.get(idx));
                    return true;
                }
            }

            if (this.packet.picksAllowed() > 1 && !this.selected.isEmpty()) {
                int trayW = PANEL_W - 28 - 50;
                int maxChips = Math.min(this.selected.size(), (trayW - 8) / 18);
                for (int i = 0; i < maxChips; i++) {
                    int cx = this.gridLeft + 4 + i * 18;
                    int cy = this.trayTop + 4;
                    if (mouseX >= cx && mouseX < cx + 16 && mouseY >= cy && mouseY < cy + 16) {
                        this.selected.remove(i);
                        playUiSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.9f, 0.45f);
                        updateButtonsState();
                        return true;
                    }
                }
            }

            if (mouseX >= this.scrollbarLeft && mouseX < this.scrollbarLeft + SCROLLBAR_W
                    && mouseY >= this.gridTop && mouseY < this.gridTop + gridH) {
                this.draggingScrollbar = true;
                updateScrollFromMouse(mouseY, gridH);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void handleGridPick(ShopEntry entry) {
        if (this.packet.picksAllowed() <= 1) {
            this.selected.clear();
            this.selected.add(entry);
        } else if (this.selected.size() < this.packet.picksAllowed()) {
            this.selected.add(entry);
        }
        playUiSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.15f, 0.5f);
        updateButtonsState();
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.draggingScrollbar && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            updateScrollFromMouse(mouseY, this.visibleRows * SLOT_SIZE);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            this.draggingScrollbar = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateScrollFromMouse(double mouseY, int gridH) {
        int maxScroll = getMaxScrollRow();
        if (maxScroll <= 0) {
            this.scrollRow = 0;
            return;
        }
        float frac = (float) ((mouseY - this.gridTop) / Math.max(1, gridH));
        this.scrollRow = Mth.clamp(Math.round(frac * maxScroll), 0, maxScroll);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!this.introFinished) {
            return true;
        }
        int maxScroll = getMaxScrollRow();
        if (maxScroll > 0) {
            int step = delta > 0 ? -1 : 1;
            this.scrollRow = Mth.clamp(this.scrollRow + step, 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!this.introFinished) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.onClose();
                return true;
            }
            if (keyCode != GLFW.GLFW_KEY_LEFT_SHIFT && keyCode != GLFW.GLFW_KEY_RIGHT_SHIFT
                    && keyCode != GLFW.GLFW_KEY_LEFT_CONTROL && keyCode != GLFW.GLFW_KEY_RIGHT_CONTROL
                    && keyCode != GLFW.GLFW_KEY_LEFT_ALT && keyCode != GLFW.GLFW_KEY_RIGHT_ALT) {
                finishIntro();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static void playUiSound(net.minecraft.sounds.SoundEvent sound, float pitch, float baseScale) {
        float vol = PirateTokenClientConfig.SOUND_VOLUME.get().floatValue() * baseScale;
        if (vol > 0.0f) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, vol));
        }
    }

    private static void drawBeveledBox(
            GuiGraphics guiGraphics, int x, int y, int w, int h,
            int fill, int lightBorder, int darkBorder, int outerOutline) {
        guiGraphics.fill(x, y, x + w, y + h, fill);
        guiGraphics.hLine(x + 1, x + w - 2, y + 1, lightBorder);
        guiGraphics.vLine(x + 1, y + 1, y + h - 2, lightBorder);
        guiGraphics.hLine(x + 1, x + w - 2, y + h - 2, darkBorder);
        guiGraphics.vLine(x + w - 2, y + 1, y + h - 2, darkBorder);
        guiGraphics.renderOutline(x, y, w, h, outerOutline);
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
        float t = Mth.clamp(x, 0.0f, 1.0f) - 1.0f;
        float c1 = 1.70158f;
        float c3 = c1 + 1.0f;
        return 1.0f + c3 * t * t * t + c1 * t * t;
    }

    /** Thematic timber-and-gold button preserving vanilla focus, narration, and keyboard support. */
    private final class PirateButton extends Button {
        private final boolean primary;

        PirateButton(int x, int y, int width, int height, Component message, OnPress onPress, boolean primary) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
            this.primary = primary;
        }

        @Override
        protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();

            int bg;
            int topBorder;
            int botBorder;
            int textColor;

            if (!this.active) {
                bg = 0xFF23160D;
                topBorder = 0xFF5A4024;
                botBorder = 0xFF3A2815;
                textColor = 0xFF7A664D;
            } else if (this.isHoveredOrFocused()) {
                bg = this.primary ? 0xFF7B4D18 : 0xFF5B381E;
                topBorder = COL_ACTIVE_HIGHLIGHT;
                botBorder = COL_GOLD_DARK;
                textColor = 0xFFFFFFFF;
            } else {
                bg = this.primary ? 0xFF5F3A14 : 0xFF422816;
                topBorder = COL_GOLD_LIGHT;
                botBorder = COL_GOLD_DARK;
                textColor = COL_TEXT_CREAM;
            }

            drawBeveledBox(guiGraphics, x, y, w, h, bg, topBorder, botBorder, COL_OUTLINE);
            if (this.isFocused() && this.active) {
                guiGraphics.renderOutline(x - 1, y - 1, w + 2, h + 2, COL_ACTIVE_HIGHLIGHT);
            }
            this.renderString(guiGraphics, PirateShopScreen.this.font, textColor);
        }
    }
}
