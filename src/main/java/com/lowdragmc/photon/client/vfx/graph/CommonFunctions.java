package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshPointNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.joml.Vector3f;

/** The functions that come with Photon. */
public final class CommonFunctions {
    private CommonFunctions() {
    }

    public static Map<String, Supplier<VFXFunctionGraph>> all() {
        var all = new LinkedHashMap<String, Supplier<VFXFunctionGraph>>();
        all.put("orbit", CommonFunctions::orbit);
        all.put("wobble", CommonFunctions::wobble);
        all.put("mesh_to_mesh", CommonFunctions::meshToMesh);
        return all;
    }

    private static VFXFunctionGraph orbit() {
        var function = new VFXFunctionBuilder();
        var place = function.code(1, 0, "radius:FLOAT height:FLOAT turns:FLOAT age:FLOAT luck:FLOAT", "position:VEC3 direction:VEC3", """
                float angle = 6.2831853 * (luck + age * turns);
                position = vec3(cos(angle) * radius, height, sin(angle) * radius);
                direction = vec3(-sin(angle), 0.0, cos(angle)) * (turns < 0.0 ? -1.0 : 1.0);""");
        function.input("Radius", TypeHandles.FLOAT, 1f, place, "radius");
        function.input("Height", TypeHandles.FLOAT, 0f, place, "height");
        function.input("Turns a Second", TypeHandles.FLOAT, 0.5f, place, "turns");
        function.wire(function.node(AgeNode.class, 0, 3), "age", place, "age");
        function.wire(function.node(RandomNode.class, 0, 4), "value", place, "luck");
        function.output("Position", RenderTypeGraphTypes.VEC3, place, "position");
        function.output("Direction", RenderTypeGraphTypes.VEC3, place, "direction");
        return function.graph();
    }

    private static VFXFunctionGraph wobble() {
        var function = new VFXFunctionBuilder();
        var moved = function.code(1, 0, "position:VEC3 amount:FLOAT speed:FLOAT age:FLOAT luck:VEC3", "value:VEC3", """
                vec3 beat = 6.2831853 * (luck + age * speed * vec3(1.0, 1.31, 0.77));
                value = position + amount * sin(beat);""");
        function.input("Position", RenderTypeGraphTypes.VEC3, new Vector3f(), moved, "position");
        function.input("Amount", TypeHandles.FLOAT, 0.2f, moved, "amount");
        function.input("Speed", TypeHandles.FLOAT, 1f, moved, "speed");
        function.wire(function.node(AgeNode.class, 0, 3), "age", moved, "age");
        function.wire(randomVector(function, 4), "value", moved, "luck");
        function.output("Moved", RenderTypeGraphTypes.VEC3, moved, "value");
        return function.graph();
    }

    /** From a place on one mesh to one on another, each particle on its own way. */
    private static VFXFunctionGraph meshToMesh() {
        var function = new VFXFunctionBuilder();
        var luck = randomVector(function, 2);
        var from = function.node(MeshPointNode.class, 1, 0);
        var to = function.node(MeshPointNode.class, 1, 3);
        var between = function.code(2.4f, 0, "a:VEC3 b:VEC3 normalA:VEC3 normalB:VEC3 share:FLOAT", "position:VEC3 normal:VEC3", """
                position = mix(a, b, clamp(share, 0.0, 1.0));
                normal = mix(normalA, normalB, clamp(share, 0.0, 1.0));
                normal /= max(length(normal), 1e-4);""");
        function.input("From", VFXTypes.MESH, MeshValue.defaultValue(), from, "mesh");
        function.input("To", VFXTypes.MESH, MeshValue.defaultValue(), to, "mesh");
        function.wire(luck, "value", from, "numbers");
        function.wire(luck, "value", to, "numbers");
        function.input("Share", TypeHandles.FLOAT, 0f, between, "share");
        function.wire(from, "position", between, "a");
        function.wire(to, "position", between, "b");
        function.wire(from, "normal", between, "normalA");
        function.wire(to, "normal", between, "normalB");
        function.output("Position", RenderTypeGraphTypes.VEC3, between, "position");
        function.output("Normal", RenderTypeGraphTypes.VEC3, between, "normal");
        return function.graph();
    }

    private static NodeModel randomVector(VFXFunctionBuilder function, int row) {
        var random = function.node(RandomNode.class, 0, row);
        VFXGraph.setOption(random, "type", "Vec3");
        return random;
    }
}
