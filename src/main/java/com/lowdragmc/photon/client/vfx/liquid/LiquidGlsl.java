package com.lowdragmc.photon.client.vfx.liquid;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.box.VFXBox;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What the kernels in {@code shaders/compute/liquid} are put together with. */
public final class LiquidGlsl {
    public static final int GRID_BINDING = KernelInterface.VIEW_BINDING;
    public static final int NODES = KernelInterface.DRAW_ARGUMENTS;
    /** A momentum and a mass, or a velocity and how full it is. */
    static final int NODE_BYTES = 16;

    /** How the velocity changes around it, by axis, in a second. */
    public static final VFXAttribute CHANGE_X = own("liquidChangeX", "vec3(0.0)"), CHANGE_Y = own("liquidChangeY", "vec3(0.0)"),
            CHANGE_Z = own("liquidChangeZ", "vec3(0.0)");
    /** What of the material each particle has its own of. */
    public static final VFXAttribute TRAIT = VFXAttribute.of("liquidTrait", GlslType.FLOAT, "0.0");

    /** How far it is from the shape it would like to have: along the axes, and across them. */
    public static final VFXAttribute STRETCH = own("liquidStretch", "vec3(0.0)"), SHEAR = own("liquidShear", "vec3(0.0)");
    /** What of that it has got used to. */
    public static final VFXAttribute YIELD = VFXAttribute.of("liquidYield", GlslType.FLOAT, "0.0");

    /** Of a particle that left the box for good, in {@link VFXAttributes#DENSITY}. */
    public static final String GONE = "-2.0";
    /** The most a particle moves in a turn, in cells. */
    static final float FASTEST = 0.9f;
    /** How far sound gets in a turn, in cells: what the pressure can do without it blowing up. */
    static final float SOUND = 0.4f;

    /** How far being squeezed dies away in a turn, by the square of a cell. */
    static final float BULK = 0.1f;

    /** One turn. A {@code shift} is what positions kept along the world's axes are still off by. */
    static final Std140Layout GRID = VFXBox.layout()
            .add("ps_turnTime", GlslType.FLOAT)
            .add("ps_shift", GlslType.VEC3)
            // cells a turn for one block a second
            .add("ps_rate", GlslType.FLOAT)
            .add("ps_stiffness", GlslType.FLOAT)
            .add("ps_bulk", GlslType.FLOAT)
            .add("ps_friction", GlslType.FLOAT)
            .add("ps_cohesion", GlslType.FLOAT)
            .add("ps_mass", GlslType.FLOAT)
            // how much of the way to the colour of those around it a particle goes in a step
            .add("ps_mixing", GlslType.FLOAT)
            .add("ps_turn", GlslType.INT)
            .add("ps_turns", GlslType.INT)
            .add("ps_outside", GlslType.INT);

    private LiquidGlsl() {
    }

    private static VFXAttribute own(String name, String initial) {
        return new VFXAttribute(name, GlslType.VEC3, initial, Meaning.DIRECTION, null);
    }

    /** What its particles carry along for it, besides what others know of. */
    public static List<VFXAttribute> attributes(LiquidSettings.Material material) {
        var attributes = new ArrayList<>(List.of(CHANGE_X, CHANGE_Y, CHANGE_Z, TRAIT));
        if (material != LiquidSettings.Material.LIQUID) attributes.addAll(List.of(STRETCH, SHEAR));
        if (material == LiquidSettings.Material.SAND || material == LiquidSettings.Material.SNOW) attributes.add(YIELD);
        return attributes;
    }

    /** How fast what is around a particle is pulled apart and pushed together, in a second. */
    public static ShaderExpr stirring(ShaderCompileContext ctx, VFXScope vfx) {
        var x = vfx.read(CHANGE_X);
        var y = vfx.read(CHANGE_Y);
        var z = vfx.read(CHANGE_Z);
        var along = ctx.temp(GlslType.VEC3, "vec3(" + x + ".x, " + y + ".y, " + z + ".z)");
        var across = ctx.temp(GlslType.VEC3, "vec3(" + x + ".y + " + y + ".x, " + y + ".z + " + z + ".y, " + z + ".x + " + x + ".z)");
        return ctx.temp(GlslType.FLOAT, "sqrt(dot(" + along + ", " + along + ") + 0.5 * dot(" + across + ", " + across + "))");
    }

    /** Goes in front of the kernels. */
    static String head(LiquidSettings settings, CompiledVFX.ParticleSystem system) {
        var defines = new ArrayList<String>();
        // steps of whole numbers for one unit of mass, and finer ones for momenta, which are much less in a turn
        defines.add("PS_UNIT 1048576.0");
        defines.add("PS_FINE 8388608.0");
        defines.add("PS_FASTEST " + FASTEST);
        defines.add("PS_DENSEST 2.0");
        // cells full of it in one: so much a node can take, and so much is none that merely flows
        defines.add("PS_CROWD 16.0");
        defines.add("PS_CROWDED 4.0");
        defines.add("PS_GONE " + GONE);
        for (var outside : LiquidSettings.Outside.values()) defines.add("PS_" + outside + " " + outside.ordinal());
        for (var material : LiquidSettings.Material.values()) defines.add("PS_" + material + " " + material.ordinal());
        defines.add("PS_MATERIAL PS_" + settings.material());
        if (system.space() == VFXSpace.WORLD) defines.add("PS_OWN_AXES");
        defines.add("PS_CAPACITY " + system.capacity() + "u");
        defines.add("PS_STRIDE " + system.layout().stride() + "u");
        at(defines, system.layout(), "POSITION", VFXAttributes.POSITION);
        at(defines, system.layout(), "PREVIOUS", VFXAttributes.PREVIOUS_POSITION);
        at(defines, system.layout(), "VELOCITY", VFXAttributes.VELOCITY);
        at(defines, system.layout(), "DENSITY", VFXAttributes.DENSITY);
        at(defines, system.layout(), "PUSH", VFXAttributes.PUSH);
        at(defines, system.layout(), "CHANGE_X", CHANGE_X);
        at(defines, system.layout(), "CHANGE_Y", CHANGE_Y);
        at(defines, system.layout(), "CHANGE_Z", CHANGE_Z);
        at(defines, system.layout(), "TRAIT", TRAIT);
        at(defines, system.layout(), "COLOR", VFXAttributes.COLOR);
        at(defines, system.layout(), "STRETCH", STRETCH);
        at(defines, system.layout(), "SHEAR", SHEAR);
        at(defines, system.layout(), "YIELD", YIELD);
        var sb = new StringBuilder();
        var device = GpuDevice.get();
        if (device != null && device.limits().longAtomics()) {
            // half as many of the atomic additions that most of the time goes into
            sb.append("#extension GL_NV_gpu_shader5 : require\n#extension GL_NV_shader_atomic_int64 : require\n");
            defines.add("PS_PAIRS");
        }
        for (var define : defines) sb.append("#define ").append(define).append('\n');
        return sb + GRID.declare("PS_Grid", GRID_BINDING);
    }

    private static void at(List<String> defines, AttributeLayout layout, String name, VFXAttribute attribute) {
        if (layout.has(attribute)) defines.add(String.format(Locale.ROOT, "PS_AT_%s %d", name, layout.offset(attribute)));
    }
}
