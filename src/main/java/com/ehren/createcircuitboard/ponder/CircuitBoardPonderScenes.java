package com.ehren.createcircuitboard.ponder;

import com.ehren.createcircuitboard.circuit.CircuitNodeKind;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RedstoneLampBlock;

import java.util.List;

/** Ponder scenes explaining individual circuit board node kinds, one method per node. */
public final class CircuitBoardPonderScenes {
    private CircuitBoardPonderScenes() {
    }

    /** Demonstrates that an AND Gate node only outputs a signal once both of its inputs are active. */
    public static void andGate(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("and_gate", "The AND Gate Node");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(5);

        scene.world().showSection(util.select().layersFrom(1), Direction.DOWN);
        scene.idle(10);

        BlockPos leverA = util.grid().at(1, 1, 2);
        BlockPos leverB = util.grid().at(3, 1, 2);
        BlockPos lamp = util.grid().at(2, 1, 2);
        BlockPos board = util.grid().at(4, 1, 4);
        Selection leverASelection = util.select().position(leverA);
        Selection leverBSelection = util.select().position(leverB);

        // Miniature board diagram shown alongside the blocks, so the player sees how the same
        // behaviour is wired up inside the Circuit Board GUI. Indices: 0 = input A, 1 = input B,
        // 2 = the AND gate itself.
        CircuitDiagramElement diagram = new CircuitDiagramElement(
                List.of(
                        new CircuitDiagramElement.DiagramNode(CircuitNodeKind.RECEIVE, 0, 0, "A"),
                        new CircuitDiagramElement.DiagramNode(CircuitNodeKind.RECEIVE, 0, 2, "B"),
                        new CircuitDiagramElement.DiagramNode(CircuitNodeKind.AND_GATE, 2, 1)),
                List.of(
                        new CircuitDiagramElement.DiagramWire(0, 2),
                        new CircuitDiagramElement.DiagramWire(1, 2)));

        scene.overlay().showOutlineWithText(util.select().position(board), 80)
                .text("This behaviour comes from an AND Gate node placed inside a Circuit Board")
                .attachKeyFrame()
                .placeNearTarget();
        scene.idle(90);

        // Keep the diagram on screen for the rest of the demonstration.
        scene.addInstruction(new CircuitDiagramInstruction(diagram, 340));

        scene.overlay().showText(80)
                .text("An AND Gate node only turns on its output once every one of its inputs is powered")
                .attachKeyFrame()
                .pointAt(util.vector().topOf(lamp))
                .placeNearTarget();
        scene.idle(90);

        scene.world().toggleRedstonePower(leverASelection);
        scene.addInstruction(s -> diagram.setSignal(0, 15));
        scene.idle(15);
        scene.overlay().showText(60)
                .text("With only one input active, the gate's output stays off")
                .pointAt(util.vector().topOf(leverA))
                .placeNearTarget();
        scene.idle(70);

        scene.world().toggleRedstonePower(leverASelection);
        scene.world().toggleRedstonePower(leverBSelection);
        scene.addInstruction(s -> {
            diagram.setSignal(0, 0);
            diagram.setSignal(1, 15);
        });
        scene.idle(20);

        scene.world().toggleRedstonePower(leverASelection);
        scene.world().modifyBlock(lamp, state -> state.setValue(RedstoneLampBlock.LIT, true), true);
        scene.addInstruction(s -> {
            diagram.setSignal(0, 15);
            diagram.setSignal(2, 15);
        });
        scene.idle(15);
        scene.overlay().showText(80)
                .text("Once both inputs are powered at the same time, the AND Gate activates its output")
                .pointAt(util.vector().topOf(lamp))
                .placeNearTarget();
        scene.idle(90);

        scene.world().toggleRedstonePower(leverBSelection);
        scene.world().modifyBlock(lamp, state -> state.setValue(RedstoneLampBlock.LIT, false), true);
        scene.addInstruction(s -> {
            diagram.setSignal(1, 0);
            diagram.setSignal(2, 0);
        });
        scene.idle(20);
        scene.world().toggleRedstonePower(leverASelection);
        scene.addInstruction(s -> diagram.setSignal(0, 0));

        scene.markAsFinished();
    }
}

