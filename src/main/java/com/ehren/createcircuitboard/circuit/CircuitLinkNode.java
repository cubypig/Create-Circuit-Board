package com.ehren.createcircuitboard.circuit;

import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;

/**
 * Bridges a single {@link CircuitNode} on a circuit board grid into Create's
 * real redstone-link network, so it behaves exactly like an in-world Redstone Link:
 * SEND nodes transmit their signal, RECEIVE nodes listen for the network's power.
 */
public final class CircuitLinkNode implements IRedstoneLinkable {
    private final CircuitBoardBlockEntity board;
    private final int nodeId;

    public CircuitLinkNode(CircuitBoardBlockEntity board, int nodeId) {
        this.board = board;
        this.nodeId = nodeId;
    }

    private CircuitNode node() {
        return board.getNode(nodeId);
    }

    @Override
    public int getTransmittedStrength() {
        CircuitNode node = node();
        if (node == null || node.getKind() != CircuitNodeKind.SEND) {
            return 0;
        }
        return node.getSignal();
    }

    @Override
    public void setReceivedStrength(int networkPower) {
        CircuitNode node = node();
        if (node == null || node.getKind() != CircuitNodeKind.RECEIVE) {
            return;
        }
        board.onNodeReceivedStrength(nodeId, networkPower);
    }

    @Override
    public boolean isListening() {
        CircuitNode node = node();
        return node != null && node.getKind() == CircuitNodeKind.RECEIVE;
    }

    @Override
    public boolean isAlive() {
        return !board.isRemoved() && node() != null;
    }

    @Override
    public Couple<Frequency> getNetworkKey() {
        CircuitNode node = node();
        if (node == null) {
            return Couple.create(Frequency.EMPTY, Frequency.EMPTY);
        }
        return Couple.create(Frequency.of(node.getFrequencyFirst()), Frequency.of(node.getFrequencyLast()));
    }

    @Override
    public BlockPos getLocation() {
        return board.getBlockPos();
    }
}
