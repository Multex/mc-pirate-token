package com.piratetoken.client;

import com.piratetoken.PirateTokenMod;
import com.piratetoken.config.PirateTokenClientConfig;
import com.piratetoken.config.PirateTokenCommonConfig.SelectionMode;
import com.piratetoken.config.PoolEntry;
import com.piratetoken.network.C2SClaimRewardPacket;
import com.piratetoken.network.ModNetworking;
import com.piratetoken.network.S2COpenPirateShopPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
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
import java.util.Set;

/**
 * Pirate Treasure Shop screen with a virtualized, searchable item grid
 * backed by dark timber and riveted gold styling.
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

    private final S2COpenPirateShopPacket packet;
    private final List<ShopEntry> allEntries;
    private final List<ShopEntry> filteredEntries = new ArrayList<>();
    private final List<ShopEntry> selected = new ArrayList<>();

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
        this.setInitialFocus(this.searchBox);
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
        if (this.searchBox != null) {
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
        renderShopPanel(guiGraphics, mouseX, mouseY, partialTick);
    }

    private void renderShopPanel(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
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

        ShopEntry tooltipTarget = hoveredEntry != null ? hoveredEntry : hoveredTrayEntry;
        if (tooltipTarget != null) {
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
        int maxScroll = getMaxScrollRow();
        if (maxScroll > 0) {
            int step = delta > 0 ? -1 : 1;
            this.scrollRow = Mth.clamp(this.scrollRow + step, 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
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
