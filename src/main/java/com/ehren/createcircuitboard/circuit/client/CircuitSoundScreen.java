package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.network.UploadCircuitSoundPayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Path;
import java.util.List;

/**
 * Browser for {@code .ogg} files in the player's {@code circuits/sounds} folder. Opened by
 * right-clicking a sound node, in the same style as the saved-circuit browser.
 */
public class CircuitSoundScreen extends Screen {
    private static final int LIST_TOP = 40;
    private static final int LIST_BOTTOM_MARGIN = 70;
    private static final int ENTRY_HEIGHT = 16;
    private static final int ROW_WIDTH = 240;
    private static final int COLOR_OK = 0xA0A0A0;
    private static final int COLOR_ERROR = 0xFF5555;

    private final CircuitBoardScreen parent;
    private final int nodeId;

    private SoundList list;
    private Button confirmButton;

    private String selectedName;
    private byte[] selectedData;
    private CircuitSoundFiles.Problem selectedProblem;

    private Component status = CommonComponents.EMPTY;
    private int statusColor = COLOR_OK;
    private boolean windowActive = true;

    public CircuitSoundScreen(CircuitBoardScreen parent, int nodeId) {
        super(Component.translatable("gui.createcircuitboard.sound.select_title"));
        this.parent = parent;
        this.nodeId = nodeId;
    }

    @Override
    protected void init() {
        int listBottom = Math.max(LIST_TOP + ENTRY_HEIGHT, height - LIST_BOTTOM_MARGIN);
        list = new SoundList(width, listBottom - LIST_TOP);
        addRenderableWidget(list);

        int rowX = width / 2 - ROW_WIDTH / 2;
        int buttonWidth = (ROW_WIDTH - 8) / 3;
        addRenderableWidget(Button.builder(Component.translatable("gui.createcircuitboard.sound.open_folder"),
                        button -> openSoundsFolder())
                .bounds(rowX, height - 52, buttonWidth, 20).build());

        confirmButton = Button.builder(Component.translatable("gui.createcircuitboard.sound.use"), button -> onConfirm())
                .bounds(rowX + buttonWidth + 4, height - 52, buttonWidth, 20).build();
        addRenderableWidget(confirmButton);

        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(rowX + (buttonWidth + 4) * 2, height - 52, buttonWidth, 20).build());

        reloadNames();
        refreshState();
    }

    @Override
    public void tick() {
        super.tick();
        boolean active = minecraft != null && minecraft.isWindowActive();
        if (active && !windowActive) {
            reloadNames();
        }
        windowActive = active;
    }

    private void openSoundsFolder() {
        Path folder = CircuitSoundFiles.folder();
        if (folder == null) {
            setStatus(Component.translatable("gui.createcircuitboard.sound.unreadable"), COLOR_ERROR);
            return;
        }
        Util.getPlatform().openFile(folder.toFile());
        reloadNames();
    }

    private void reloadNames() {
        if (list == null) {
            return;
        }
        String keep = selectedName;
        list.setNames(CircuitSoundFiles.listNames());
        if (keep == null) {
            return;
        }
        for (SoundEntry entry : list.children()) {
            if (keep.equals(entry.name)) {
                list.setSelected(entry);
                return;
            }
        }
        onSelectionChanged(null);
    }

    private void onSelectionChanged(String name) {
        selectedName = name;
        selectedData = null;
        selectedProblem = null;
        if (name != null) {
            CircuitSoundFiles.Loaded loaded = CircuitSoundFiles.read(name);
            selectedProblem = loaded.problem();
            if (loaded.ok()) {
                selectedData = loaded.data();
            }
        }
        refreshState();
    }

    private void refreshState() {
        if (confirmButton == null) {
            return;
        }
        if (selectedName == null) {
            confirmButton.active = false;
            setStatus(Component.translatable(list.children().isEmpty()
                    ? "gui.createcircuitboard.sound.no_sounds"
                    : "gui.createcircuitboard.sound.select_prompt"), COLOR_OK);
            return;
        }
        if (selectedData == null) {
            confirmButton.active = false;
            setStatus(statusFor(selectedProblem), COLOR_ERROR);
            return;
        }
        confirmButton.active = true;
        setStatus(Component.translatable("gui.createcircuitboard.sound.ready", selectedName), COLOR_OK);
    }

    private void onConfirm() {
        if (selectedName == null) {
            return;
        }
        CircuitSoundFiles.Loaded loaded = CircuitSoundFiles.read(selectedName);
        if (!loaded.ok()) {
            selectedData = null;
            refreshState();
            return;
        }
        PacketDistributor.sendToServer(new UploadCircuitSoundPayload(parent.getBoardPos(), nodeId, loaded.data()));
        onClose();
    }

    private static Component statusFor(CircuitSoundFiles.Problem problem) {
        if (problem == CircuitSoundFiles.Problem.TOO_LARGE) {
            return Component.translatable("gui.createcircuitboard.sound.too_large");
        }
        if (problem == CircuitSoundFiles.Problem.INVALID) {
            return Component.translatable("gui.createcircuitboard.sound.invalid");
        }
        return Component.translatable("gui.createcircuitboard.sound.unreadable");
    }

    private void setStatus(Component text, int color) {
        status = text;
        statusColor = color;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xEE151515);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 14, 0xFFFFFF);
        Component oggOnly = Component.translatable("gui.createcircuitboard.sound.ogg_only");
        int statusY = height - 64;
        int statusWidth = font.width(status);
        int warningWidth = font.width(oggOnly);
        int gap = 10;
        int rowLeft = Math.max(8, width / 2 - (statusWidth + gap + warningWidth) / 2);
        graphics.drawString(font, status, rowLeft, statusY, statusColor);
        graphics.drawString(font, oggOnly, rowLeft + statusWidth + gap, statusY, 0xFFAA00);
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
    }

    @Override
    protected void renderMenuBackground(GuiGraphics graphics, int x, int y, int renderWidth, int renderHeight) {
        graphics.fill(x, y, x + renderWidth, y + renderHeight, 0xEE151515);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private class SoundList extends ObjectSelectionList<SoundEntry> {
        SoundList(int listWidth, int listHeight) {
            super(Minecraft.getInstance(), listWidth, listHeight, LIST_TOP, ENTRY_HEIGHT);
        }

        void setNames(List<String> names) {
            clearEntries();
            for (String name : names) {
                addEntry(new SoundEntry(name));
            }
        }

        @Override
        public int getRowWidth() {
            return ROW_WIDTH;
        }

        @Override
        public void setSelected(SoundEntry entry) {
            super.setSelected(entry);
            onSelectionChanged(entry == null ? null : entry.name);
        }
    }

    private class SoundEntry extends ObjectSelectionList.Entry<SoundEntry> {
        private final String name;

        SoundEntry(String name) {
            this.name = name;
        }

        @Override
        public Component getNarration() {
            return Component.literal(name);
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int entryWidth, int entryHeight,
                           int mouseX, int mouseY, boolean hovering, float partialTick) {
            boolean selected = list.getSelected() == this;
            graphics.drawString(font, name, left + 4, top + (entryHeight - font.lineHeight) / 2,
                    selected ? 0xFFFF55 : 0xFFFFFF);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            list.setSelected(this);
            return true;
        }
    }
}
