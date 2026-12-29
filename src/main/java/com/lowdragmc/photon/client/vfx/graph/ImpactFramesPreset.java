package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.fx.MaskedEntities;
import com.lowdragmc.photon.client.fx.timeline.PostProcessClip;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.IVFXReaction;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;

/**
 * A blow as drawn fights show it: for half a second the screen is ink on paper, with speed lines, blots, and whoever is near the blow as a white or
 * black figure. Then the picture is back, and what the blow has thrown up with it.
 */
final class ImpactFramesPreset extends SpellPreset {
    private static final String TOWARDS = "towards", PLACE = "place", SPARKS = "sparks", DUST = "dust";
    /** Seconds the pictures take: sixteen of them, thirty a second. */
    private static final float PICTURES = 16 / 30f;
    /** Blocks from the blow to whoever becomes a figure, and to whoever still sees all this. */
    private static final float NEAR = 1.6f, SEEN = 24;

    private ImpactFramesPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        new ImpactFramesPreset(graph).blow();
        graph.arrange();
    }

    private static IVFXReaction pictures() {
        var reaction = with(flares("impact_frames", PICTURES, SEEN, 1), "Progress", 0, 0, 1, 1).setFades(false).setHidesHand(true);
        var clip = reaction.getClip();
        clip.params().put("Seed", new PostProcessClip.ParamOverride(PostProcessClip.ParamKind.FLOAT, new ArrayList<>(List.of(new RandomConstant(0, 100)))));
        clip.maskCulling(true).maskGroup("impact").entities().setWho(MaskedEntities.Who.Near).setRange(NEAR);
        return reaction;
    }

    private void blow() {
        var blow = graph.system().named("blow").capacity(4).world();
        with(blow.spawn(SpawnPeriodicBlock.class), "count", 1, "first", number("first", 0.3f, 1), "period", number("every", 2.6f, 1));
        lives(blow, PICTURES);
        stands(blow, place(PLACE, new Vector3f(0, 0.8f, 0)));
        // it stays where it is, but the pictures are drawn along the way it goes
        flies(blow, times(unit(place(TOWARDS, new Vector3f(1, 0.1f, 0))), 0.01f));
        blow.tells(TriggerBlock.BIRTH, "OnBlow", pictures(), sounds("entity.player.attack.strong", 1, 0.7f, 0.8f), sounds("entity.generic.explode", 0.35f, 1.5f, 1.7f));
        blow.tells(TriggerBlock.DEATH, "OnBack", shakes(1.6f, 0.35f, SEEN), sounds("entity.player.attack.crit", 1, 0.7f, 0.8f));
        blow.trigger(TriggerBlock.DEATH, flash()).input("count", 1);
        blow.trigger(TriggerBlock.DEATH, sparks()).input("count", 26);
        blow.trigger(TriggerBlock.DEATH, dust()).input("count", 14);
    }

    private VFXSystemBuilder flash() {
        var flash = answer("flash", 4).inherit("position", "velocity");
        lives(flash, 0.28f);
        for (var look : new String[]{"flare_star", "flare_burst", "shock_ring"}) {
            boolean ring = look.endsWith("ring");
            var output = quad(flash, picture(look), GLOWS);
            if (ring) with(output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", unit(get("velocity")));
            large(output, ring ? lerp(0.4f, 2.6f, lived()) : look.endsWith("star") ? 1.1f : 1.6f);
            tint(output, SPARKS, new HDRColor(1, 0.82f, 0.5f, 1, 2));
            waxes(output, "alpha", 0, 1, 0.3f, ring ? 0.5f : 0.7f, 1, 0);
        }
        return flash;
    }

    private VFXSystemBuilder sparks() {
        var sparks = answer("sparks", 128).inherit("position");
        thrown(sparks, 0.75f, 2.5f, 8);
        tint(sprays(sparks, 0.18f, 0.55f, 0.03f), SPARKS, new HDRColor(1, 0.82f, 0.5f, 1, 2));
        return sparks;
    }

    private VFXSystemBuilder dust() {
        var dust = answer("dust", 64).inherit("position");
        thrown(dust, 0.9f, 0.6f, 3);
        lives(dust, 0.4f, 0.9f);
        dust.update(DragBlock.class).input("drag", 4f);
        turned(dust, new Vector3f(), new Vector3f(0, 0, 360));
        var output = quad(dust, soft(picture("smoke_puff"), 0.4f), COVERS);
        large(output, lerp(0.25f, 0.8f, lived()));
        tint(output, DUST, new HDRColor(0.8f, 0.78f, 0.75f, 0.35f, 1));
        waxes(output, "alpha", 0, 1, 0.4f, 0.6f, 1, 0);
        return dust;
    }

    /** Most of it the way the blow goes. */
    private void thrown(VFXSystemBuilder system, float wide, float slowest, float fastest) {
        system.inherit("velocity");
        var way = unit(sum(unit(get("velocity")), times(random(new Vector3f(-1), new Vector3f(1)), wide)));
        change(system.starter(), "velocity", Composition.OVERWRITE, times(way, random(slowest, fastest)));
    }
}
