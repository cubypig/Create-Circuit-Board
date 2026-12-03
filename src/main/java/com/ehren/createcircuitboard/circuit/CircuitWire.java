package com.ehren.createcircuitboard.circuit;

/**
 * A traced wire connecting two nodes on the circuit board grid (by node id).
 * Direction matters: signal flows from the source node's output into the
 * target node's input (relevant for logic gates and driving SEND nodes).
 */
public final class CircuitWire {
    private final int fromNodeId;
    private final int toNodeId;
    private final int fromPort;

    public CircuitWire(int fromNodeId, int toNodeId) {
        this(fromNodeId, toNodeId, 0);
    }

    public CircuitWire(int fromNodeId, int toNodeId, int fromPort) {
        this.fromNodeId = fromNodeId;
        this.toNodeId = toNodeId;
        this.fromPort = fromPort;
    }

    public int getFromNodeId() {
        return fromNodeId;
    }

    public int getToNodeId() {
        return toNodeId;
    }

    public int getFromPort() {
        return fromPort;
    }

    /** Whether this wire is the exact (directional) connection from nodeIdA to nodeIdB. */
    public boolean connects(int nodeIdA, int nodeIdB) {
        return fromNodeId == nodeIdA && toNodeId == nodeIdB;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CircuitWire other)) return false;
        return fromNodeId == other.fromNodeId && toNodeId == other.toNodeId && fromPort == other.fromPort;
    }

    @Override
    public int hashCode() {
        return (fromNodeId * 31 + toNodeId) * 31 + fromPort;
    }
}
