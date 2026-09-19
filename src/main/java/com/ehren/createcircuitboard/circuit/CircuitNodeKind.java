package com.ehren.createcircuitboard.circuit;

/**
 * The kind of component a node on a circuit board grid represents.
 * SEND/RECEIVE mirror a real Create Redstone Link (frequency-based, two item slots).
 * The gate kinds are pure logic components: they take their input from incoming wires
 * and drive their computed value out along outgoing wires.
 */
public enum CircuitNodeKind {
    SEND(true, false, 0),
    RECEIVE(true, false, 0),
    AND_GATE(false, true, 2),
    OR_GATE(false, true, 2),
    NOT_GATE(false, true, 1),
    XOR_GATE(false, true, 2),
    ADD_GATE(false, true, 2),
    SUB_GATE(false, true, 2),
    CONSTANT_GATE(false, true, 0),
    DELAY_GATE(false, true, 1),
    CLOCK_GATE(false, true, 0),
    TOGGLE_GATE(false, true, 1),
    THRESHOLD_GATE(false, true, 1),
    MIN_GATE(false, true, 2),
    MAX_GATE(false, true, 2),
    AVERAGE_GATE(false, true, 2),
    RAMP_GATE(false, true, 1),
    INVERT_GATE(false, true, 1),
    MEMORY_GATE(false, true, 2),
    SEQUENCER_GATE(false, true, 1),
    DRIVE_BY_SABLE(false, true, 0);

    private final boolean redstoneLink;
    private final boolean gate;
    private final int minInputs;

    CircuitNodeKind(boolean redstoneLink, boolean gate, int minInputs) {
        this.redstoneLink = redstoneLink;
        this.gate = gate;
        this.minInputs = minInputs;
    }

    /** Whether this node participates in Create's real redstone-link network (has a frequency). */
    public boolean isRedstoneLink() {
        return redstoneLink;
    }

    public boolean isSend() {
        return this == SEND;
    }

    public boolean isReceive() {
        return this == RECEIVE;
    }

    public boolean isGate() {
        return gate;
    }

    /** Whether this node has a player-configurable numeric value (emitted strength, delay ticks, threshold, etc). */
    public boolean isConfigurable() {
        return this == CONSTANT_GATE || this == DELAY_GATE || this == CLOCK_GATE
                || this == THRESHOLD_GATE || this == RAMP_GATE || this == SEQUENCER_GATE
                || this == DRIVE_BY_SABLE;
    }

    /** Minimum number of incoming wires this gate expects (informational, used by the UI). */
    public int getMinInputs() {
        return minInputs;
    }

    /** Sensible starting config value when a node of this kind is first placed. */
    public int defaultConfigValue() {
        return switch (this) {
            case CLOCK_GATE -> 10;
            case RAMP_GATE -> 1;
            case SEQUENCER_GATE -> 4;
            case THRESHOLD_GATE -> 8;
            case DRIVE_BY_SABLE -> 1;
            default -> 0;
        };
    }

    /**
     * Forces a config value into the range this kind accepts. Non-configurable kinds always
     * collapse to their default, so a value can never linger on a node that ignores it.
     */
    public int clampConfigValue(int value) {
        if (!isConfigurable()) {
            return defaultConfigValue();
        }
        return switch (this) {
            case CONSTANT_GATE, THRESHOLD_GATE -> Math.max(0, Math.min(15, value));
            case SEQUENCER_GATE -> Math.max(2, Math.min(8, value));
            case RAMP_GATE -> Math.max(1, value);
            case DRIVE_BY_SABLE -> Math.max(1, Math.min(100, value));
            default -> Math.max(0, value);
        };
    }

    public boolean isAvailable() {
        return this != DRIVE_BY_SABLE
                || com.ehren.createcircuitboard.compat.DriveBySableCompat.isLoaded();
    }

    public static CircuitNodeKind byId(int id) {
        CircuitNodeKind[] values = values();
        if (id < 0 || id >= values.length) {
            return SEND;
        }
        return values[id];
    }
}
