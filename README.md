# Create: Circuit Board

NeoForge 1.21.1 addon for Create. Adds a **Circuit Board** block: place it, right-click to
open its GUI, and lay out Create Redstone Link nodes (send/receive) plus basic logic gates
(AND/OR/NOT/XOR) on a scrollable, zoomable grid. Trace directional wires between nodes to
build compact wireless-redstone logic circuits that interoperate directly with Create's
Redstone Link network.

## Controls (in the circuit board GUI)

- Left-click empty grid: place a node of the currently selected kind
- Left-click an existing node: remove it
- Shift+left-click a node: cycle its kind (Send/Receive/AND/OR/NOT/XOR)
- Right-click a node, then right-click another: connect a directional wire between them
- Middle-click and drag: pan the camera
- Scroll wheel: zoom
- Drag an item from the hotbar onto a Send/Receive node's frequency slot: assign that
  item as the Redstone Link frequency key (matches Create's frequency semantics; the
  item itself is not consumed)

## Build

Requires Java 21. From this directory, run:

```text
gradlew.bat build
```

The finished jar is written to `build/libs/`.
