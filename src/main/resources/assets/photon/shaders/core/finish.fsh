#version 150

// How effects are shown: what is brighter than white fitted into what a screen can show, then their glow, then the picture
// behind them. Colours up to white stay as they are.

// premultiplied effects, or a whole picture, whose alpha says nothing
uniform sampler2D LightSampler;
uniform sampler2D GlowSampler;
uniform sampler2D BehindSampler;
uniform float GlowStrength;
// how fast a colour brighter than white turns white
uniform float WhiteHeat;
uniform float Over;

out vec4 fragColor;

vec3 fitted(vec3 light) {
    float brightest = max(light.r, max(light.g, light.b));
    if (brightest <= 1.0) return light;
    float heat = max(WhiteHeat * (brightest - 1.0), 1e-3);
    return (1.0 - exp(-heat / brightest * light)) / (1.0 - exp(-heat));
}

// -0.5 to 0.5, different for neighbouring pixels
float noise() {
    return fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
}

void main() {
    // from the pixel, not a varying: the viewport may be a part of the picture
    ivec2 texel = ivec2(gl_FragCoord.xy);
    vec4 light = texelFetch(LightSampler, texel, 0);
    if (any(isnan(light))) light = vec4(0.0);
    float covered = Over > 0.5 ? clamp(light.a, 0.0, 1.0) : 1.0;
    vec3 behind = Over > 0.5 ? texelFetch(BehindSampler, texel, 0).rgb * (1.0 - covered) : vec3(0.0);
    // effects may take light away
    vec3 color = fitted(clamp(light.rgb, 0.0, 6.5e4)) + min(light.rgb, 0.0);
    if (GlowStrength > 0.0) {
        vec3 glow = 1.0 - exp(-GlowStrength * texture(GlowSampler, gl_FragCoord.xy / vec2(textureSize(LightSampler, 0))).rgb);
        color += glow * (1.0 - color);
        // steps of an 8 bit frame show in what fades this slowly
        color += min(glow * 255.0, 1.0) * noise() / 255.0;
    }
    // what is added to the picture behind, rather than covering it, fills up what that leaves until white
    fragColor = vec4(behind + color - behind * max(color - covered, 0.0), 1.0);
}
