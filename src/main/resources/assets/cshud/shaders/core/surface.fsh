#version 330
#extension GL_ARB_separate_shader_objects : require

// The game's two lights, its lightmap, overlay and fog, but computed for every point with the relief, the roughness, the
// metal and the crevices of CS2's materials, where the game only knows a colour. Never brighter than the light there.

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;
uniform sampler2D DetailSampler;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec4 lightMapColor;
layout(location = 4) in vec4 overlayColor;
layout(location = 5) in vec2 texCoord0;
layout(location = 6) in vec3 place;
layout(location = 7) in vec3 facing;
layout(location = 8) in vec3 toEye;
layout(location = 9) flat in vec3 light0;
layout(location = 10) flat in vec3 light1;

layout(location = 0) out vec4 fragColor;

// a shiny spot of one light (GGX, with a cheap approximation of the rest)
float shine(vec3 n, vec3 v, vec3 l, float rough) {
    float lit = max(dot(n, l), 0.0);
    vec3 h = normalize(v + l);
    float a2 = rough * rough * rough * rough;
    float nh = max(dot(n, h), 0.0), lh = max(dot(l, h), 0.1);
    float d = nh * nh * (a2 - 1.0) + 1.0;
    return lit * min(a2 / (d * d * lh * lh * (rough * 4.0 + 2.0)), 4.0);
}

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    vec4 detail = texture(DetailSampler, texCoord0);
    float cloth = clamp((color.a - 0.75) * 4.0, 0.0, 1.0);
    float metal = clamp((0.75 - color.a) * 4.0, 0.0, 1.0);
    float rough = clamp(detail.b, 0.12, 1.0);
    float open = detail.a;
    vec3 v = normalize(toEye);

    // the directions in which the picture runs over the surface
    vec3 dx = dFdx(place), dy = dFdy(place);
    vec2 ux = dFdx(texCoord0), uy = dFdy(texCoord0);
    vec3 flatNormal = cross(dx, dy);
    if (dot(flatNormal, v) < 0.0) flatNormal = -flatNormal;
    vec3 n = normalize(facing);
    if (dot(n, flatNormal) < 0.0) n = -n;
    vec3 a = cross(dy, n), b = cross(n, dx);
    float turned = dot(dx, a) < 0.0 ? -1.0 : 1.0;
    vec3 t = (a * ux.x + b * uy.x) * turned, s = (a * ux.y + b * uy.y) * turned;
    float size = max(dot(t, t), dot(s, s));
    if (size > 0.0) {
        vec3 relief = vec3(detail.rg * 2.0 - 1.0, 0.0);
        relief.z = sqrt(max(1.0 - dot(relief.xy, relief.xy), 0.04));
        n = normalize((t * relief.x - s * relief.y) * inversesqrt(size) + n * relief.z);
    }

    // the game's light, but it goes on getting brighter where the game's is already at its most
    float sum = (max(dot(n, light0), 0.0) + max(dot(n, light1), 0.0)) * 0.6 + 0.4;
    float shade = (1.0 - exp(-1.35 * sum)) * 1.2;
    shade = min(shade, 1.0) * mix(1.0, open, 0.8);

    vec3 albedo = color.rgb * color.rgb;
    float nv = clamp(dot(n, v), 0.0, 1.0);
    vec3 result = albedo * (shade * shade) * (1.0 - 0.85 * metal);

    // cloth and other rough things hardly mirror anything: more would only make their colours grey
    vec3 base = mix(vec3(0.04) * (1.0 - 0.75 * cloth) * (1.2 - rough), albedo, metal);
    vec3 edge = base + (max(vec3(1.0 - rough), base) - base) * pow(1.0 - nv, 5.0) * (1.0 - 0.7 * cloth);
    float up = reflect(-v, n).y;
    float around = mix(0.12, 0.75, smoothstep(-0.2 - 0.8 * rough, 0.3 + 0.7 * rough, up));
    result += (edge * around * (1.0 - 0.5 * rough) + base * (shine(n, v, light0, rough) + shine(n, v, light1, rough)) * 0.6) * open;
    // the fibres of cloth catch the light at the edge
    result += (albedo * 0.9 + 0.006) * cloth * pow(1.0 - nv, 3.0) * around * open * 0.6;

    color = vec4(sqrt(clamp(result, 0.0, 1.0)), 1.0) * vertexColor * ColorModulator;
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
