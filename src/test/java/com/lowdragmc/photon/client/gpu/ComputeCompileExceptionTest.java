package com.lowdragmc.photon.client.gpu;

import com.lowdragmc.photon.client.gpu.ComputeCompileException.Complaint;
import com.lowdragmc.photon.client.vfx.compiler.Problem;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Each vendor names the line of an error in its own way. */
class ComputeCompileExceptionTest {
    private static final UUID NODE = UUID.fromString("0a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9");

    @Test
    void readsEveryVendor() {
        assertEquals(new Complaint(234, "undefined variable \"c_27\""),
                ComputeCompileException.complaint("0(234) : error C1503: undefined variable \"c_27\"\n0(240) : error C0000: more"));
        assertEquals(new Complaint(12, "`foo' undeclared"), ComputeCompileException.complaint("0:12(9): error: `foo' undeclared"));
        assertEquals(new Complaint(7, "'foo' : undeclared identifier"),
                ComputeCompileException.complaint("ERROR: 0:7: 'foo' : undeclared identifier \nERROR: 1 compilation errors."));
        assertNull(ComputeCompileException.complaint("Internal error"));
    }

    @Test
    void passesOverWarnings() {
        assertEquals(new Complaint(9, "syntax error"),
                ComputeCompileException.complaint("0(3) : warning C7050: maybe\n0(9) : error C0000: syntax error"));
    }

    private static Problem refused(String function, int line) {
        var source = "#version 430\nfloat other(float a) {\n    return a;\n}\nvoid " + function + "(inout vec3 v) {\nfloat a = 1.0;\nif (a > 0.0) {\nv = b;\n}\n}\n\nvoid main() {\n}\n";
        return Problem.of(new ComputeCompileException("k", "0(" + line + ") : error C1503: undefined", source));
    }

    @Test
    void findsTheNodeWithTheCode() {
        assertEquals(NODE, refused("pv_custom_" + NODE.toString().replace("-", ""), 8).node());
        assertEquals(NODE, refused("kg_expr__" + NODE.toString().replace("-", "_"), 8).node(), "as KilaGraph names its own");
        assertNull(refused("pv_custom_" + NODE.toString().replace("-", ""), 13).node(), "below it");
        assertNull(refused("pv_custom_" + NODE.toString().replace("-", ""), 3).node(), "above it");
        assertNull(refused("something_else", 8).node());
    }
}
