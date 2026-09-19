package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitBlueprint;
import com.ehren.createcircuitboard.circuit.network.LoadCircuitPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Browser for the saved circuits in the player's {@code circuits} folder, opened from the circuit
 * board screen in either save or load mode.
 *
 * <p>Kept as its own screen rather than another overlay on {@link CircuitBoardScreen} so the name
 * box, the scrolling list and the buttons can all be ordinary vanilla widgets, instead of having to
 * be hand-drawn and depth-cleared around the board's node layer.
 */
public class CircuitFileScreen extends Screen {
    public enum Mode {
        SAVE,
        LOAD
    }

    private static final int LIST_TOP = 60;
    private static final int LIST_BOTTOM_MARGIN = 70;
    private static final int ENTRY_HEIGHT = 16;
    private static final int ROW_WIDTH = 240;
    private static final int COLOR_OK = 0xA0A0A0;
    private static final int COLOR_WARN = 0xFFAA00;
    private static final int COLOR_ERROR = 0xFF5555;

    private final CircuitBoardScreen parent;
    private final Mode mode;

    private CircuitList list;
    private EditBox nameBox;
    private Button confirmButton;

    private String selectedName;
    /** Contents of the selected file in load mode, read once on selection; null if unreadable. */
    private CircuitBlueprint selectedBlueprint;
    /** Set once the player has clicked Load on a board that already has a circuit on it. */
    private boolean awaitingReplaceConfirm;

    private Component status = CommonComponents.EMPTY;
    private int statusColor = COLOR_OK;

    public CircuitFileScreen(CircuitBoardScreen parent, Mode mode) {
        super(Component.translatable(mode == Mode.SAVE
                ? "gui.createcircuitboard.circuit_board.save_title"
                : "gui.createcircuitboard.circuit_board.load_title"));
        this.parent = parent;
        this.mode = mode;
    }

    @Override
    protected void init() {
        int listBottom = Math.max(LIST_TOP + ENTRY_HEIGHT, height - LIST_BOTTOM_MARGIN);
        list = new CircuitList(width, listBottom - LIST_TOP);
        addRenderableWidget(list);

        if (mode == Mode.SAVE) {
            nameBox = new EditBox(font, width / 2 - ROW_WIDTH / 2, 32, ROW_WIDTH, 20,
                    Component.translatable("gui.createcircuitboard.circuit_board.save_name"));
            nameBox.setMaxLength(CircuitStorage.MAX_NAME_LENGTH);
            nameBox.setResponder(value -> refreshState());
            addRenderableWidget(nameBox);
            setInitialFocus(nameBox);
        }

        confirmButton = Button.builder(confirmLabel(), button -> onConfirm())
                .bounds(width / 2 - ROW_WIDTH / 2, height - 52, ROW_WIDTH / 2 - 4, 20).build();
        addRenderableWidget(confirmButton);

        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(width / 2 + 4, height - 52, ROW_WIDTH / 2 - 4, 20).build());

        list.setNames(CircuitStorage.listNames());
        refreshState();
    }

    private void onSelectionChanged(String name) {
        selectedName = name;
        selectedBlueprint = null;
        awaitingReplaceConfirm = false;
        if (name == null) {
            refreshState();
            return;
        }
        if (mode == Mode.SAVE) {
            nameBox.setValue(name);
        } else {
            selectedBlueprint = CircuitStorage.load(name);
        }
        refreshState();
    }

    /** Recomputes the confirm button's label/enabled state and the status line under the list. */
    private void refreshState() {
        if (confirmButton == null) {
            return;
        }
        if (mode == Mode.SAVE) {
            String name = nameBox.getValue().trim();
            boolean valid = CircuitStorage.isValidName(name);
            confirmButton.active = valid;
            if (name.isEmpty()) {
                setStatus(Component.translatable("gui.createcircuitboard.circuit_board.save_prompt"), COLOR_OK);
            } else if (!valid) {
                setStatus(Component.translatable("gui.createcircuitboard.circuit_board.invalid_name"), COLOR_ERROR);
            } else if (CircuitStorage.exists(name)) {
                setStatus(Component.translatable("gui.createcircuitboard.circuit_board.overwrite_warning", name), COLOR_WARN);
            } else {
                setStatus(Component.translatable("gui.createcircuitboard.circuit_board.save_node_count",
                        parent.getNodeCount()), COLOR_OK);
            }
            confirmButton.setMessage(confirmLabel());
            return;
        }

        if (selectedName == null) {
            confirmButton.active = false;
            setStatus(Component.translatable(list.children().isEmpty()
                    ? "gui.createcircuitboard.circuit_board.no_circuits"
                    : "gui.createcircuitboard.circuit_board.load_prompt"), COLOR_OK);
        } else if (selectedBlueprint == null) {
            confirmButton.active = false;
            setStatus(Component.translatable("gui.createcircuitboard.circuit_board.unreadable_circuit"), COLOR_ERROR);
        } else if (!fitsOnBoard(selectedBlueprint)) {
            confirmButton.active = false;
            setStatus(Component.translatable("gui.createcircuitboard.circuit_board.load_too_large_detail",
                    selectedBlueprint.nodeCount(), parent.getNodeCapacity()), COLOR_ERROR);
        } else if (awaitingReplaceConfirm) {
            confirmButton.active = true;
            setStatus(Component.translatable("gui.createcircuitboard.circuit_board.replace_warning",
                    parent.getNodeCount()), COLOR_WARN);
        } else {
            confirmButton.active = true;
            setStatus(Component.translatable("gui.createcircuitboard.circuit_board.load_node_count",
                    selectedBlueprint.nodeCount()), COLOR_OK);
        }
        confirmButton.setMessage(confirmLabel());
    }

    private boolean fitsOnBoard(CircuitBlueprint blueprint) {
        return parent.hasUnlimitedNodes() || blueprint.nodeCount() <= parent.getNodeCapacity();
    }

    private Component confirmLabel() {
        if (mode == Mode.SAVE) {
            return Component.translatable(nameBox != null && CircuitStorage.exists(nameBox.getValue().trim())
                    ? "gui.createcircuitboard.circuit_board.overwrite"
                    : "gui.createcircuitboard.circuit_board.save");
        }
        return Component.translatable(awaitingReplaceConfirm
                ? "gui.createcircuitboard.circuit_board.confirm_replace"
                : "gui.createcircuitboard.circuit_board.load");
    }

    private void onConfirm() {
        if (mode == Mode.SAVE) {
            String name = nameBox.getValue().trim();
            if (!CircuitStorage.isValidName(name)) {
                return;
            }
            if (!CircuitStorage.save(name, parent.captureBlueprint())) {
                setStatus(Component.translatable("gui.createcircuitboard.circuit_board.save_failed"), COLOR_ERROR);
                return;
            }
            onClose();
            return;
        }

        if (selectedBlueprint == null || !fitsOnBoard(selectedBlueprint)) {
            return;
        }
        // Loading wipes whatever is on the board, so make the player click through a warning first
        // whenever there is actually something to lose.
        if (parent.getNodeCount() > 0 && !awaitingReplaceConfirm) {
            awaitingReplaceConfirm = true;
            refreshState();
            return;
        }
        PacketDistributor.sendToServer(new LoadCircuitPayload(parent.getBoardPos(), selectedBlueprint));
        onClose();
    }

    private void setStatus(Component text, int color) {
        status = text;
        statusColor = color;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 14, 0xFFFFFF);
        graphics.drawCenteredString(font, status, width / 2, height - 64, statusColor);
    }

    @Override
    protected void renderBlurredBackground(float partialTick) {
        // Matches the circuit board screen, which skips the blur so the UI stays crisp.
    }

    @Override
    protected void renderMenuBackground(GuiGraphics graphics, int x, int y, int renderWidth, int renderHeight) {
        // Same flat dark backdrop as the circuit board screen, in place of the vanilla tiled one.
        // Overriding here rather than renderBackground keeps NeoForge's BackgroundRendered event firing.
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

    private class CircuitList extends ObjectSelectionList<CircuitEntry> {
        CircuitList(int listWidth, int listHeight) {
            super(Minecraft.getInstance(), listWidth, listHeight, LIST_TOP, ENTRY_HEIGHT);
        }

        void setNames(List<String> names) {
            clearEntries();
            for (String name : names) {
                addEntry(new CircuitEntry(name));
            }
        }

        @Override
        public int getRowWidth() {
            return ROW_WIDTH;
        }

        @Override
        public void setSelected(CircuitEntry entry) {
            super.setSelected(entry);
            onSelectionChanged(entry == null ? null : entry.name);
        }
    }

    private class CircuitEntry extends ObjectSelectionList.Entry<CircuitEntry> {
        private final String name;

        CircuitEntry(String name) {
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
