package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;

/**
 * Shared visual styling for circuit nodes and wires, so anything that draws a board
 * (the live GUI and the Ponder tutorial diagrams) stays consistent automatically.
 */
public final class CircuitNodeStyle {
    /** Panel background used behind a board grid. */
    public static final int BACKGROUND = 0xEE151515;
    /** Faint grid line color. */
    public static final int GRID_LINE = 0x22FFFFFF;
    /** Wire carrying a signal. */
    public static final int WIRE_POWERED = 0xFF993333;
    /** Wire with no signal. */
    public static final int WIRE_UNPOWERED = 0xFF551A1A;

    private CircuitNodeStyle() {
    }

    public static int colorForKind(CircuitNodeKind kind) {
        return switch (kind) {
            case SEND -> 0xFF33AA33;
            case RECEIVE -> 0xFF3355DD;
            case AND_GATE -> 0xFFAA8800;
            case OR_GATE -> 0xFFAA5500;
            case NOT_GATE -> 0xFFAA2200;
            case XOR_GATE -> 0xFFAA00AA;
            case ADD_GATE -> 0xFF008888;
            case SUB_GATE -> 0xFF880088;
            case CONSTANT_GATE -> 0xFF888800;
            case DELAY_GATE -> 0xFF555555;
            case CLOCK_GATE -> 0xFF3388AA;
            case TOGGLE_GATE -> 0xFFAA6600;
            case THRESHOLD_GATE -> 0xFF669900;
            case MIN_GATE -> 0xFF4444BB;
            case MAX_GATE -> 0xFFBB4444;
            case AVERAGE_GATE -> 0xFF7744BB;
            case RAMP_GATE -> 0xFF00AA88;
            case INVERT_GATE -> 0xFF993355;
            case MEMORY_GATE -> 0xFF775533;
            case SEQUENCER_GATE -> 0xFFCC8800;
            case DRIVE_BY_SABLE -> 0xFF2C9DA8;
        };
    }

    public static String labelForKind(CircuitNodeKind kind) {
        return switch (kind) {
            case SEND -> "S";
            case RECEIVE -> "R";
            case AND_GATE -> "AND";
            case OR_GATE -> "OR";
            case NOT_GATE -> "NOT";
            case XOR_GATE -> "XOR";
            case ADD_GATE -> "ADD";
            case SUB_GATE -> "SUB";
            case CONSTANT_GATE -> "CONST";
            case DELAY_GATE -> "DELAY";
            case CLOCK_GATE -> "CLOCK";
            case TOGGLE_GATE -> "TOGGLE";
            case THRESHOLD_GATE -> "THRESH";
            case MIN_GATE -> "MIN";
            case MAX_GATE -> "MAX";
            case AVERAGE_GATE -> "AVG";
            case RAMP_GATE -> "RAMP";
            case INVERT_GATE -> "INV";
            case MEMORY_GATE -> "MEM";
            case SEQUENCER_GATE -> "SEQ";
            case DRIVE_BY_SABLE -> "DBS";
        };
    }
}
