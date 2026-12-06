package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.joml.Vector2f;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * @author KilaBash
 * @date 2023/5/29
 * @implNote ECBCurves
 */
@EqualsAndHashCode
public class ECBCurves implements INBTSerializable<ListTag> {
    @Getter
    private final List<ExplicitCubicBezierCurve2> segments = new ArrayList<>();

    public ECBCurves() {
        segments.add(new ExplicitCubicBezierCurve2(new Vector2f(0, 0.5f), new Vector2f(1f / 3f, 0.5f), new Vector2f(2f / 3f, 0.5f), new Vector2f(1, 0.5f)));
    }

    public ECBCurves(float... data) {
        for (int i = 0; i < data.length; i+=8) {
            segments.add(new ExplicitCubicBezierCurve2(new Vector2f(data[i], data[i + 1]), new Vector2f(data[i + 2], data[i + 3]), new Vector2f(data[i + 4], data[i + 5]), new Vector2f(data[i + 6], data[i + 7])));
        }
    }

    public float getCurveY(float x) {
        if (segments.isEmpty()) return 0.5f; // what a new curve holds; a payload may carry no segment
        var value = segments.getFirst().p0.y;
        var found = x < segments.getFirst().p0.x;
        if (!found) {
            for (var curve : segments) {
                if (x >= curve.p0.x && x <= curve.p1.x) {
                    var dx = curve.p1.x - curve.p0.x;
                    // zero-width segment (vertical jump): step to the later point instead of dividing by 0
                    value = dx <= 0 ? curve.p1.y : curve.getY((x - curve.p0.x) / dx);
                    found = true;
                    break;
                }
            }
        }
        if (!found) {
            value = segments.getLast().p1.y;
        }
        return value;
    }

    /** {@link #getCurveY(float)} with {@code x} wrapped around the first and last key. */
    public float getCurveY(float x, @Nullable CurveWrap pre, @Nullable CurveWrap post) {
        return getCurveY(wrapX(x, pre, post));
    }

    /** A null mode (an unknown name read back) clamps, as the default does. */
    public float wrapX(float x, @Nullable CurveWrap pre, @Nullable CurveWrap post) {
        if (segments.isEmpty()) return x;
        float first = segments.getFirst().p0.x;
        float last = segments.getLast().p1.x;
        if (x < first) return (pre == null ? CurveWrap.Clamp : pre).wrap(x, first, last);
        if (x > last) return (post == null ? CurveWrap.Clamp : post).wrap(x, first, last);
        return x;
    }

    @Override
    public ListTag serializeNBT(@Nonnull HolderLookup.Provider provider) {
        var list = new ListTag();
        for (var curve : segments) {
            list.add(curve.serializeNBT(provider));
        }
        return list;
    }

    @Override
    public void deserializeNBT(@Nonnull HolderLookup.Provider provider, ListTag list) {
        segments.clear();
        for (Tag tag : list) {
            if (tag instanceof ListTag curve) {
                segments.add(new ExplicitCubicBezierCurve2(curve));
            }
        }
    }

    public ECBCurves copy() {
        var curves = new ECBCurves();
        curves.segments.clear();
        for (var segment : this.segments) {
            curves.segments.add(segment.copy());
        }
        return curves;
    }
}
