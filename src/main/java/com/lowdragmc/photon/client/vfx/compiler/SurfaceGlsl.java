package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.photon.client.vfx.grid.GridShape;

/**
 * The end of an output kernel that joins the cells of a flat grid to a sheet.
 *
 * <p>⚠️ MIRRORS the SURFACE_INSTANCE branch of {@code particle.glsl} and {@code SurfaceRenderer}.</p>
 */
public final class SurfaceGlsl {
    static final int INSTANCE_WORDS = 3;
    /** Of each cell: place and light, color, texture coordinates. */
    public static final int POINT_TEXELS = 3;
    /** Where the kernel has them. */
    public static final int TEXELS = 7;

    static final String DECLARATIONS = "layout(std430, binding = " + TEXELS + ") writeonly buffer PV_Texels { vec4 pv_texels[]; };\n";

    private SurfaceGlsl() {
    }

    static String expansion(GridShape grid) {
        var sheet = grid.sheet();
        int across = grid.count(sheet.across()), down = grid.count(sheet.down());
        boolean ground = sheet.down() == 2 && sheet.across() == 0;
        // they face the way their third axis goes, upright ones with the top of a texture at their top
        String uv = ground ? "pv_part.xz" : sheet.across() == 0 ? "vec2(pv_part.x, 1.0 - pv_part.y)" : "1.0 - pv_part.zy";
        return """
                    ivec3 pv_cell = pv_cellAt(pv_slot);
                    vec3 pv_part = (vec3(pv_cell) + 0.5) / vec3(PV_CELLS);
                    pv_texels[pv_slot * 3u] = vec4(pv_center, float(pv_light));
                    pv_texels[pv_slot * 3u + 1u] = p_color;
                    pv_texels[pv_slot * 3u + 2u] = vec4(@uv, 0.0, 0.0);
                    ivec2 pv_place = ivec2(pv_cell[@A], pv_cell[@D]);
                    if (pv_place.x < @across - 1 && pv_place.y < @down - 1) {
                        int i = (pv_place.x + pv_place.y * (@across - 1)) * 3;
                        pv_instances[i] = pv_slot;
                        pv_instances[i + 1] = @acrossu;
                        pv_instances[i + 2] = uint(@rows);
                    }
                """.replace("@uv", uv).replace("@A", "" + sheet.across()).replace("@D", "" + sheet.down())
                .replace("@across", "" + across).replace("@down", "" + down).replace("@rows", "" + (ground ? down : -down));
    }

    static int quads(GridShape grid) {
        var sheet = grid.sheet();
        return (grid.count(sheet.across()) - 1) * (grid.count(sheet.down()) - 1);
    }
}
