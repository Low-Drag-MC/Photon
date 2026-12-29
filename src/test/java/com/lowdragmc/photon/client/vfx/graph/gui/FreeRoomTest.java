package com.lowdragmc.photon.client.vfx.graph.gui;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FreeRoomTest {
    @Test
    void allOfItWithoutPanels() {
        assertEquals(List.of(new FreeRoom(0, 0, 800, 400)), FreeRoom.around(List.of(), 800, 400));
    }

    @Test
    void besideAndBelowAPanelInACorner() {
        var rooms = FreeRoom.around(List.of(new FreeRoom(500, 0, 800, 250)), 800, 400);
        assertEquals(2, rooms.size());
        assertTrue(rooms.contains(new FreeRoom(0, 0, 500, 400)));
        assertTrue(rooms.contains(new FreeRoom(0, 250, 800, 400)));
    }

    @Test
    void aroundOneThatFloats() {
        var rooms = FreeRoom.around(List.of(new FreeRoom(300, 150, 500, 250)), 800, 400);
        assertEquals(4, rooms.size());
        assertTrue(rooms.contains(new FreeRoom(0, 0, 800, 150)));
        assertTrue(rooms.contains(new FreeRoom(500, 0, 800, 400)));
    }

    @Test
    void nothingTooSmallForACard() {
        assertEquals(List.of(), FreeRoom.around(List.of(new FreeRoom(0, 0, 720, 400)), 800, 400));
        assertEquals(List.of(), FreeRoom.around(List.of(new FreeRoom(-50, -50, 900, 900)), 800, 400));
    }

    @Test
    void neverUnderAPanel() {
        var random = new Random(7);
        for (int i = 0; i < 200; i++) {
            var panels = random.ints(4).mapToObj(ignored -> {
                float x = random.nextInt(900) - 50, y = random.nextInt(500) - 50;
                return new FreeRoom(x, y, x + 20 + random.nextInt(300), y + 20 + random.nextInt(200));
            }).toList();
            for (var room : FreeRoom.around(panels, 800, 400)) {
                assertTrue(room.left() >= 0 && room.top() >= 0 && room.right() <= 800 && room.bottom() <= 400);
                for (var panel : panels) {
                    boolean apart = room.right() <= panel.left() || panel.right() <= room.left() || room.bottom() <= panel.top() || panel.bottom() <= room.top();
                    assertTrue(apart, () -> room + " and " + panel);
                }
            }
        }
    }
}
