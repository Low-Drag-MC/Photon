package com.lowdragmc.photon.client.vfx.graph.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** A part of the canvas no panel lies on, in its pixels. */
record FreeRoom(float left, float top, float right, float bottom) {
    private static final float LEAST_WIDTH = 100, LEAST_HEIGHT = 60;

    float width() {
        return right - left;
    }

    float height() {
        return bottom - top;
    }

    private boolean meets(FreeRoom other) {
        return left < other.right && other.left < right && top < other.bottom && other.top < bottom;
    }

    private boolean isIn(FreeRoom other) {
        return left >= other.left && right <= other.right && top >= other.top && bottom <= other.bottom;
    }

    /** All that cannot be made any larger. */
    static List<FreeRoom> around(List<FreeRoom> panels, float width, float height) {
        var xs = new TreeSet<>(List.of(0f, width));
        var ys = new TreeSet<>(List.of(0f, height));
        for (var panel : panels) {
            xs.add(Math.clamp(panel.left, 0, width));
            xs.add(Math.clamp(panel.right, 0, width));
            ys.add(Math.clamp(panel.top, 0, height));
            ys.add(Math.clamp(panel.bottom, 0, height));
        }
        var free = new ArrayList<FreeRoom>();
        for (float left : xs) {
            for (float right : xs.tailSet(left + LEAST_WIDTH)) {
                for (float top : ys) {
                    for (float bottom : ys.tailSet(top + LEAST_HEIGHT)) {
                        var room = new FreeRoom(left, top, right, bottom);
                        if (panels.stream().noneMatch(room::meets)) free.add(room);
                    }
                }
            }
        }
        return free.stream().filter(room -> free.stream().noneMatch(other -> other != room && room.isIn(other))).toList();
    }
}
