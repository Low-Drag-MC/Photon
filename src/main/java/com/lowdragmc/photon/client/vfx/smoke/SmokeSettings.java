package com.lowdragmc.photon.client.vfx.smoke;

import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import org.joml.Vector3f;

/** The options of a {@link SmokeOutputContext}. Lengths in blocks, times in seconds, in the space of the particles. */
public record SmokeSettings(Box box, Gas gas, Detail detail, Look look) {

    /**
     * @param center from the effect
     * @param cells  along its longest edge
     * @param walls  whether the gas stays in it
     * @param blocks whether those of the world are in its way
     * @param bodies whether colliders of the effect and entities are, and push it about
     */
    public record Box(Vector3f size, Vector3f center, int cells, boolean walls, boolean blocks, boolean bodies) {
        /** The farthest corner from the effect. */
        public float reach() {
            return size.length() / 2 + center.length();
        }
    }

    /**
     * @param dissipation the share of the smoke that vanishes in a second, as a rate; {@code cooling} the same of its heat
     * @param buoyancy    how fast one unit of heat speeds it up, upwards
     * @param weight      the same of one unit of density, downwards
     * @param expansion   how much more room it takes for each unit of heat it is given
     * @param wind        speeds all of it up
     */
    public record Gas(float dissipation, float cooling, float drag, float buoyancy, float weight, float expansion, Vector3f wind) {
    }

    /**
     * @param vorticity      how much of the small swirls the grid loses is given back
     * @param turbulenceSize of one swirl
     * @param rounds         of the pressure's
     */
    public record Detail(float vorticity, float turbulence, float turbulenceSize, float turbulenceSpeed, int rounds) {
    }

    /**
     * @param thickness how much light a block of smoke of density one swallows
     * @param shadow    how dark it gets where no light comes through
     * @param hot       how it glows at {@code hotAt} and above, already times its intensity; {@code cool} where it begins to
     * @param fireLight how brightly what glows lights the smoke around it
     * @param stride    cells between two looks at it
     */
    public record Look(float thickness, float shadow, Vector3f hot, Vector3f cool, float hotAt, float fireLight, float stride) {
        public boolean glows() {
            return hot.lengthSquared() + cool.lengthSquared() > 0;
        }
    }
}
