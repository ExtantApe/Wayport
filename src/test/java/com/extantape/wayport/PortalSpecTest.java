package com.extantape.wayport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PortalSpecTest {
    private static PortalSpec at(int facing) {
        return new PortalSpec("1", "world", 10.5, 64, 20.5, facing);
    }

    @Test
    void thePortalFacesTheAdminWhoPlacedIt() {
        // Yaw 0 looks south, so the portal's front looks north; yaw 90 looks west, so it faces east.
        assertEquals(2, PortalSpec.facingTowardsViewer(0f));
        assertEquals(3, PortalSpec.facingTowardsViewer(90f));
        assertEquals(0, PortalSpec.facingTowardsViewer(180f));
        assertEquals(1, PortalSpec.facingTowardsViewer(-90f));
        assertEquals(1, PortalSpec.facingTowardsViewer(270f));
        assertEquals(2, PortalSpec.facingTowardsViewer(-30f)); // near north-south rounds to the nearest quarter
    }

    @Test
    void theWalkInSpaceFollowsTheFacing() {
        PortalSpec ns = at(0); // plane runs along x
        assertTrue(ns.contains(10.5, 64, 20.5));
        assertTrue(ns.contains(11.4, 64, 20.5));
        assertFalse(ns.contains(11.6, 64, 20.5));
        assertTrue(ns.contains(10.5, 64, 21.2));
        assertFalse(ns.contains(10.5, 64, 21.4));
        PortalSpec ew = at(3); // plane runs along z
        assertTrue(ew.contains(10.5, 64, 21.4));
        assertFalse(ew.contains(10.5, 64, 21.6));
        assertFalse(ew.contains(11.4, 64, 20.5));
    }

    @Test
    void aroundTheFootAndHeadMatters() {
        PortalSpec p = at(0);
        assertTrue(p.contains(10.5, 64, 20.5));
        assertTrue(p.contains(10.5, 66.5, 20.5));
        assertFalse(p.contains(10.5, 67.5, 20.5));
        assertFalse(p.contains(10.5, 62, 20.5));
    }

    @Test
    void portalsSurviveBeingSavedAndRead() throws Exception {
        List<PortalSpec> in = List.of(new PortalSpec("1", "world", 10.5, 64, 20.5, 2), new PortalSpec("7", "world_nether", -3.5, 80, 0.5, 1));
        int[] skipped = {0};
        assertEquals(in, PortalSpec.read(PortalSpec.write(in), skipped));
        assertEquals(0, skipped[0]);
        assertEquals(List.of(), PortalSpec.read(PortalSpec.write(List.of()), skipped));
    }

    @Test
    void entriesThatCantBeReadAreSkippedAndCounted() throws Exception {
        String text = """
                portals:
                - {id: "1", world: w, x: 1.5, y: 64.0, z: 2.5, facing: 0}
                - {id: "2", world: w, x: nope, y: 64.0, z: 2.5, facing: 0}
                - {id: "3", world: w, x: 1.5, y: 64.0, z: 2.5, facing: 9}
                - {id: "1", world: w, x: 5.5, y: 64.0, z: 2.5, facing: 1}
                - {world: w, x: 1.5, y: 64.0, z: 2.5, facing: 1}
                """;
        int[] skipped = {0};
        List<PortalSpec> out = PortalSpec.read(text, skipped);
        assertEquals(1, out.size());
        assertEquals(4, skipped[0]);
    }

    @Test
    void idsCountUpAndSkipHandEditedOnes() {
        assertEquals("1", PortalSpec.nextId(List.of()));
        assertEquals("8", PortalSpec.nextId(List.of(at(0), new PortalSpec("7", "w", 0, 0, 0, 0), new PortalSpec("front", "w", 0, 0, 0, 0))));
    }
}
