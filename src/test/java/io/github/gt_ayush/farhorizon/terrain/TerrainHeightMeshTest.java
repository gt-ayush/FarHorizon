package io.github.gt_ayush.farhorizon.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class TerrainHeightMeshTest {
    private static final Identifier OVERWORLD = Identifier.parse("minecraft:overworld");

    @Test
    void createsOneCorrectlyOrderedQuadForEachAdjacentSampleCell() {
        TerrainHeightGrid grid = new TerrainHeightGrid(
                OVERWORLD, -10, 20, 2, 2, 8, List.of(64, 65, 66, 67));

        TerrainHeightMesh mesh = TerrainHeightMesh.fromGrid(grid);

        assertEquals(1, mesh.quads().size());
        assertEquals(
                new TerrainHeightMesh.Quad(
                        new TerrainHeightMesh.Vertex(-10, 64, 20),
                        new TerrainHeightMesh.Vertex(-10, 66, 28),
                        new TerrainHeightMesh.Vertex(-2, 67, 28),
                        new TerrainHeightMesh.Vertex(-2, 65, 20)),
                mesh.quads().getFirst());
    }

    @Test
    void createsBoundedMeshForSampleGridAndNoFacesForSingleSample() {
        TerrainHeightGrid grid = new TerrainHeightGrid(
                OVERWORLD, 0, 0, 8, 8, 16, java.util.Collections.nCopies(64, 70));
        TerrainHeightMesh mesh = TerrainHeightMesh.fromGrid(grid);
        TerrainHeightGrid singleSample = new TerrainHeightGrid(
                OVERWORLD, 0, 0, 1, 1, 1, List.of(70));

        assertEquals(49, mesh.quads().size());
        assertEquals(List.of(), TerrainHeightMesh.fromGrid(singleSample).quads());
    }
}
