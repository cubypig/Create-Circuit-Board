package com.ehren.createcircuitboard.circuit.client;

import com.ehren.createcircuitboard.compat.SimulatedCompat;
import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import com.ehren.createcircuitboard.circuit.network.CircuitSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Client-side per-port signal strength for rendering wires and sensor outputs. */
final class CircuitClientSignals {
    private CircuitClientSignals() {
    }

    static int sourceSignal(BlockPos boardPos, CircuitSyncPayload.NodeData node, int port) {
        CircuitNodeKind kind = node.kindEnum();
        if (!kind.isSimulatedSensor()) {
            return node.signal();
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return 0;
        }
        int directionIndex = kind == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || kind == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR ? node.auxA() : 0;
        return SimulatedCompat.readSensor(minecraft.level, boardPos, kind, port,
                node.configValue(), node.auxA(), node.auxB(), directionIndex);
    }

    static int maxSourceSignal(BlockPos boardPos, CircuitSyncPayload.NodeData node) {
        int ports = sensorPortCount(node.kindEnum());
        if (ports == 0) {
            return sourceSignal(boardPos, node, 0);
        }
        int max = 0;
        for (int port = 0; port < ports; port++) {
            max = Math.max(max, sourceSignal(boardPos, node, port));
        }
        return max;
    }

    static int sensorPortCount(CircuitNodeKind kind) {
        if (kind == CircuitNodeKind.SIMULATED_VELOCITY_SENSOR
                || kind == CircuitNodeKind.SIMULATED_ANGULAR_VELOCITY_SENSOR) {
            return 2;
        }
        if (kind == CircuitNodeKind.SIMULATED_GIMBAL_SENSOR) {
            return 4;
        }
        return 0;
    }
}
