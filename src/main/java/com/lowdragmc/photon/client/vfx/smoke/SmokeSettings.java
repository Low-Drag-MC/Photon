package com.lowdragmc.photon.client.vfx.smoke;

import com.lowdragmc.photon.client.vfx.box.BoxSettings;
import com.lowdragmc.photon.client.vfx.data.SharedInputs;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import org.joml.Vector3f;

/** What is set on a {@link SmokeOutputContext}. Lengths in blocks, times in seconds, in the space of the particles. */
public record SmokeSettings(BoxSettings box, Gas gas, Detail detail, Look look, Lights lights) {

    /**
     * What they are made from: the options, and the inputs effects can have a say in.
     *
     * @param box without its size and center, which are inputs
     */
    public record Source(BoxSettings box, VFXSpace windSpace, int rounds, float stride, int lampShadows, boolean world, SharedInputs inputs) {
        private static final float ANY = 1e6f;

        public SmokeSettings of(VFXInstance instance) {
            return new SmokeSettings(box.at(inputs.vector(instance, SmokeOutputContext.BOX_SIZE), inputs.vector(instance, SmokeOutputContext.BOX_CENTER)),
                    new Gas(least(instance, SmokeOutputContext.DISSIPATION, 0), least(instance, SmokeOutputContext.COOLING, 0), least(instance, SmokeOutputContext.DRAG, 0),
                            least(instance, SmokeOutputContext.BUOYANCY, -ANY), least(instance, SmokeOutputContext.WEIGHT, -ANY), least(instance, SmokeOutputContext.EXPANSION, 0),
                            inputs.vector(instance, SmokeOutputContext.WIND), windSpace),
                    new Detail(least(instance, SmokeOutputContext.VORTICITY, 0), least(instance, SmokeOutputContext.TURBULENCE, 0), least(instance, SmokeOutputContext.TURBULENCE_SIZE, 0.01f),
                            least(instance, SmokeOutputContext.TURBULENCE_SPEED, 0), rounds),
                    new Look(least(instance, SmokeOutputContext.THICKNESS, 0), inputs.number(instance, SmokeOutputContext.SHADOW, 0, 1), inputs.color(instance, SmokeOutputContext.HOT),
                            inputs.color(instance, SmokeOutputContext.COOL), least(instance, SmokeOutputContext.HOT_AT, 0.01f), least(instance, SmokeOutputContext.FIRE_LIGHT, 0), stride),
                    new Lights(least(instance, SmokeOutputContext.LAMPS, 0), lampShadows, inputs.number(instance, SmokeOutputContext.SCATTERING, 0, 0.95f), world));
        }

        private float least(VFXInstance instance, String input, float least) {
            return inputs.number(instance, input, least, ANY);
        }
    }

    /**
     * @param dissipation the share of the smoke that vanishes in a second, as a rate; {@code cooling} the same of its heat
     * @param buoyancy    how fast one unit of heat speeds it up, upwards
     * @param weight      the same of one unit of density, downwards
     * @param expansion   how much more room it takes for each unit of heat it is given
     * @param wind        speeds all of it up; {@code windSpace} says which way it counts
     */
    public record Gas(float dissipation, float cooling, float drag, float buoyancy, float weight, float expansion, Vector3f wind, VFXSpace windSpace) {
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
