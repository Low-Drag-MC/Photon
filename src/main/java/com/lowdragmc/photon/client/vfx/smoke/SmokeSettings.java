package com.lowdragmc.photon.client.vfx.smoke;

import com.lowdragmc.photon.client.vfx.box.BoxSettings;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import org.joml.Vector3f;

/** The options of a {@link SmokeOutputContext}. Lengths in blocks, times in seconds, in the space of the particles. */
public record SmokeSettings(BoxSettings box, Gas gas, Detail detail, Look look, Lights lights) {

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

    /**
     * How dynamic lights light it.
     *
     * @param strength   0 for not at all
     * @param shadows    how many of the strongest have to come through the smoke, and not only up to it
     * @param scattering how much brighter it is towards a light behind it than away from one, from 0 to 1
     * @param world      whether every place has the light that blocks and the sky give it there, instead of all what is at the effect
     */
    public record Lights(float strength, int shadows, float scattering, boolean world) {
        public static final int MOST_SHADOWS = 8;
    }
}
