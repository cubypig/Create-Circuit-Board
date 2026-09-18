package com.ehren.createcircuitboard.ponder;

import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.instruction.FadeInOutInstruction;

/** Shows a {@link CircuitDiagramElement} for a duration, fading it in and out like Ponder's own overlays. */
public class CircuitDiagramInstruction extends FadeInOutInstruction {
    private final CircuitDiagramElement element;

    public CircuitDiagramInstruction(CircuitDiagramElement element, int duration) {
        super(duration);
        this.element = element;
    }

    @Override
    protected void show(PonderScene scene) {
        scene.addElement(element);
        element.setVisible(true);
    }

    @Override
    protected void hide(PonderScene scene) {
        element.setVisible(false);
    }

    @Override
    protected void applyFade(PonderScene scene, float fade) {
        element.setFade(fade);
    }
}
