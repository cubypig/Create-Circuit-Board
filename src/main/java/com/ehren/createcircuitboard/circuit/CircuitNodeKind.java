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
    DRIVE_BY_SABLE(false, true, 0),
    SIMULATED_GIMBAL_SENSOR(false, true, 0),
    SIMULATED_VELOCITY_SENSOR(false, true, 0),
    SIMULATED_ALTITUDE_SENSOR(false, true, 0),
    SIMULATED_ANGULAR_VELOCITY_SENSOR(false, true, 0),
    /** Input-only. Plays an 8-bit tone, or an uploaded ogg, while its input is powered. */
    SOUND(false, false, 1);

    /** Stored note index for {@link #SOUND}: 0 = C3, {@link #SOUND_NOTE_CENTER} = C5, max = C7. */
    public static final int SOUND_NOTE_MIN = 0;
    public static final int SOUND_NOTE_MAX = 48;
    public static final int SOUND_NOTE_CENTER = 24;
    private static final int SOUND_MIDI_BASE = 48;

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

    public boolean isSimulatedSensor() {
        return this == SIMULATED_GIMBAL_SENSOR || this == SIMULATED_VELOCITY_SENSOR
                || this == SIMULATED_ANGULAR_VELOCITY_SENSOR || this == SIMULATED_ALTITUDE_SENSOR;
    }

    /** Whether this node has a player-configurable numeric value (emitted strength, delay ticks, threshold, etc). */
    public boolean isConfigurable() {
        return this == CONSTANT_GATE || this == DELAY_GATE || this == CLOCK_GATE
                || this == THRESHOLD_GATE || this == RAMP_GATE || this == SEQUENCER_GATE
                || this == DRIVE_BY_SABLE || this == SOUND || isSimulatedSensor();
    }

    public boolean isSound() {
        return this == SOUND;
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
            case SIMULATED_VELOCITY_SENSOR -> 50;
            case SIMULATED_ANGULAR_VELOCITY_SENSOR -> 256;
            case SIMULATED_GIMBAL_SENSOR -> 90;
            case SIMULATED_ALTITUDE_SENSOR -> 0;
            case SOUND -> SOUND_NOTE_CENTER;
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
            case SIMULATED_VELOCITY_SENSOR -> Math.max(1, Math.min(50, value));
            case SIMULATED_ANGULAR_VELOCITY_SENSOR -> Math.max(1, Math.min(256, value));
            case SIMULATED_GIMBAL_SENSOR -> Math.max(1, Math.min(90, value));
            case SIMULATED_ALTITUDE_SENSOR -> Math.max(0, Math.min(15, value));
            case SOUND -> Math.max(SOUND_NOTE_MIN, Math.min(SOUND_NOTE_MAX, value));
            default -> Math.max(0, value);
        };
    }

    public boolean isAvailable() {
        if (this == DRIVE_BY_SABLE) {
            return com.ehren.createcircuitboard.compat.DriveBySableCompat.isLoaded();
        }
        return switch (this) {
            case SIMULATED_GIMBAL_SENSOR, SIMULATED_VELOCITY_SENSOR, SIMULATED_ANGULAR_VELOCITY_SENSOR,
                    SIMULATED_ALTITUDE_SENSOR -> com.ehren.createcircuitboard.compat.SimulatedCompat.isLoaded()
                    && com.ehren.createcircuitboard.CircuitBoardConfigs.integratedSensors();
            default -> true;
        };
    }

    public static CircuitNodeKind byId(int id) {
        CircuitNodeKind[] values = values();
        if (id < 0 || id >= values.length) {
            return SEND;
        }
        return values[id];
    }

    public static int clampSoundNote(int note) {
        return Math.max(SOUND_NOTE_MIN, Math.min(SOUND_NOTE_MAX, note));
    }

    /** Playback pitch for built-in waves and pitched custom clips; 1.0 at {@link #SOUND_NOTE_CENTER} (C5). */
    public static float soundPitch(int note) {
        int clamped = clampSoundNote(note);
        return (float) Math.pow(2.0, (clamped - SOUND_NOTE_CENTER) / 12.0);
    }

    /** MIDI note number for UI labels (C3 through C7 across the configured range). */
    public static int soundMidiNote(int note) {
        return SOUND_MIDI_BASE + clampSoundNote(note);
    }
}
