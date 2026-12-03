package com.ehren.createcircuitboard.circuit;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * A single redstone-link node placed on a circuit board's grid.
 * Mirrors Create's real redstone link: two item stacks (dye/item pair) define the frequency,
 * and the node is either a transmitter (SEND) or listener (RECEIVE) on that frequency.
 */
public final class CircuitNode {
    private final int id;
    private int gridX;
    private int gridY;
    private CircuitNodeKind kind;
    private ItemStack frequencyFirst;
    private ItemStack frequencyLast;
    /** Current computed/received value: transmitted power (SEND), received power (RECEIVE), or gate output (0/15). */
    private int signal;
    /** Configurable value used by CONSTANT_GATE (emitted strength), DELAY_GATE (delay ticks), CLOCK_GATE (half-period ticks),
     *  THRESHOLD_GATE (threshold), RAMP_GATE (max change per tick), or SEQUENCER_GATE (step count). */
    private int configValue;
    /** Rolling buffer of past input values for DELAY_GATE, one entry per tick, oldest first. */
    private final Deque<Integer> delayBuffer = new ArrayDeque<>();
    /** Internal per-tick bookkeeping: previous input signal, used by TOGGLE_GATE/SEQUENCER_GATE to detect rising edges. */
    private int auxA;
    /** Internal per-tick bookkeeping: current step index, used by SEQUENCER_GATE. */
    private int auxB;
    /** Optional player-set label shown above the node (e.g. "Left Aileron"), purely cosmetic. */
    private String label = "";

    public CircuitNode(int id, int gridX, int gridY, CircuitNodeKind kind) {
        this.id = id;
        this.gridX = gridX;
        this.gridY = gridY;
        this.kind = kind;
        this.frequencyFirst = ItemStack.EMPTY;
        this.frequencyLast = ItemStack.EMPTY;
        this.signal = 0;
        this.configValue = kind.defaultConfigValue();
        if (kind == CircuitNodeKind.SIMULATED_ALTITUDE_SENSOR) {
            this.auxA = 0;
            this.auxB = 100;
        } else if (kind == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || kind == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR
                || kind == CircuitNodeKind.SOUND) {
            this.auxA = 0;
        }
    }

    public int getId() {
        return id;
    }

    public int getGridX() {
        return gridX;
    }

    public int getGridY() {
        return gridY;
    }

    public void setGridPos(int gridX, int gridY) {
        this.gridX = gridX;
        this.gridY = gridY;
    }

    public CircuitNodeKind getKind() {
        return kind;
    }

    public void setKind(CircuitNodeKind kind) {
        this.kind = kind;
    }

    public ItemStack getFrequencyFirst() {
        return frequencyFirst;
    }

    public ItemStack getFrequencyLast() {
        return frequencyLast;
    }

    public void setFrequencySlot(boolean first, ItemStack stack) {
        ItemStack copy = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        if (first) {
            this.frequencyFirst = copy;
        } else {
            this.frequencyLast = copy;
        }
    }

    public int getSignal() {
        return signal;
    }

    public void setSignal(int signal) {
        this.signal = signal;
    }

    public int getConfigValue() {
        return configValue;
    }

    public void setConfigValue(int configValue) {
        this.configValue = configValue;
    }

    public Deque<Integer> getDelayBuffer() {
        return delayBuffer;
    }

    public int getAuxA() {
        return auxA;
    }

    public void setAuxA(int auxA) {
        this.auxA = auxA;
    }

    public int getAuxB() {
        return auxB;
    }

    public void setAuxB(int auxB) {
        this.auxB = auxB;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label == null ? "" : label;
    }
}
