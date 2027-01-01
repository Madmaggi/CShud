#version 330
#extension GL_ARB_separate_shader_objects : require

// The game's two lights, its lightmap, overlay and fog, but computed for every point with the relief, the roughness, the
// metal and the crevices of CS2's materials, where the game only knows a colour. Never brighter than the light there, but
// for the moment in which a shot lights up the one who fires: that light comes in the colour of the corners, as 1 - light.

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

// What a mirror there would show: a room that is not there, for blades and barrels need something to mirror. Bright windows
// all around, a lamp above and a dark floor; it stands still in the world, so the light runs along a blade as one turns.
// The rougher the surface, the softer it gets, until only light from above is left.
vec3 room(vec3 r, float rough) {
    float blur = rough * rough;
    float soft = 0.04 + 0.9 * blur;
    float sharp = max(1.0 - 1.4 * blur, 0.0);
    float sky = mix(0.12 - 0.07 * sharp, 0.75 - 0.30 * sharp, smoothstep(-0.2 - 0.8 * rough, 0.3 + 0.7 * rough, r.y));
    float window = smoothstep(0.35 - soft, 0.35 + soft, cos(atan(r.z, r.x) * 5.0 + 0.6))
            * smoothstep(-0.20 - soft, -0.10 + soft, r.y) * (1.0 - smoothstep(0.55 - soft, 0.62 + soft, r.y));
    float lamp = smoothstep(0.80 - 0.5 * soft, 0.85 + 0.5 * soft, r.y);
    return sky * vec3(0.96, 1.0, 1.06) + (window * 2.0 * vec3(0.95, 1.0, 1.08) + lamp * 2.2 * vec3(1.06, 1.0, 0.92)) * sharp;
}

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    vec4 detail = texture(DetailSampler, texCoord0);
    vec3 fire = 1.0 - vertexColor.rgb;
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
    vec3 smoothed = n;
    float turned = dot(dx, a) < 0.0 ? -1.0 : 1.0;
    vec3 t = (a * ux.x + b * uy.x) * turned, s = (a * ux.y + b * uy.y) * turned;
    float size = max(dot(t, t), dot(s, s));
    if (size > 0.0) {
        vec3 relief = vec3(detail.rg * 2.0 - 1.0, 0.0);
        relief.z = sqrt(max(1.0 - dot(relief.xy, relief.xy), 0.04));
        n = normalize((t * relief.x - s * relief.y) * inversesqrt(size) + n * relief.z);
    }

    // what the pictures do not tell: a clear layer over wood and paint, smoother than what lies below it
    float coat = 0.0, coatRough = 0.3, plastic = 0.0;
    // brown parts: wood on a weapon that has some, skin on a picture that has some
    float most = max(color.r, 0.05);
    float brown = smoothstep(0.30, 0.50, (color.r - color.b) / most) * smoothstep(0.06, 0.16, (color.r - color.g) / most) * (1.0 - metal) * (1.0 - cloth);
#if defined(WEAPON) || defined(WOOD)
#ifdef WOOD
    coat = brown;
#endif
    plastic = (1.0 - metal) * (1.0 - cloth) * (1.0 - coat);
    rough *= 1.0 - 0.2 * metal;
#endif
#if defined(PAINT) || defined(PEARL)
    // coloured metal only gets smoother: a layer would make its colours pale
    float painted = 1.0 - smoothstep(0.50, 0.62, rough);
    coat = 0.3 * painted * (1.0 - metal);
    rough *= 1.0 - 0.35 * painted * metal;
#endif

    // the game's light, but it goes on getting brighter where the game's is already at its most
    vec3 around0 = vec3(0.0);
#if defined(SKIN) || defined(FACE)
    // light goes a little way through skin, red the farthest: no hard shadows, and a warm edge to them
    around0 = brown * vec3(0.45, 0.20, 0.12);
#endif
    vec3 sum = (max((dot(n, light0) + around0) / (1.0 + around0), 0.0) + max((dot(n, light1) + around0) / (1.0 + around0), 0.0)) * 0.6 + 0.4;
    vec3 shade = (1.0 - exp(-1.35 * sum)) * 1.2;
    shade = min(shade, 1.0) * mix(1.0, open, 0.8);

    vec3 albedo = color.rgb * color.rgb;
    float nv = clamp(dot(n, v), 0.0, 1.0);
#ifdef PEARL
    // true colours from the front, and turning a little with the angle, as on a thin layer of oxide
    float hue = 0.45 * (1.0 - nv) * metal;
    vec3 grey = vec3(0.57735);
    albedo = max(albedo * cos(hue) + cross(grey, albedo) * sin(hue) + grey * dot(grey, albedo) * (1.0 - cos(hue)), 0.0);
#endif
    vec3 result = albedo * (shade * shade) * (1.0 - 0.85 * metal);

    // cloth and other rough things hardly mirror anything: more would only make their colours grey
    vec3 base = mix(vec3(0.04) * (1.0 - 0.75 * cloth) * mix(1.2 - rough, 1.5, plastic), albedo, metal);
#ifdef GLASS
    // the coating of a lens: violet from the front, green from the side
    base = mix(vec3(0.05, 0.11, 0.09), vec3(0.09, 0.07, 0.17), nv);
    result = vec3(0.002, 0.002, 0.005);
#endif
    vec3 edge = base + (max(vec3(1.0 - rough), base) - base) * pow(1.0 - nv, 5.0) * (1.0 - 0.7 * cloth);
#ifdef FACE
    // lids are folded skin and move, but the directions in the model do not: no shine at the edges
    float fits = max(cloth, smoothstep(0.45, 0.85, dot(smoothed, flatNormal) / max(length(flatNormal), 1e-12)));
    base *= fits;
    edge = mix(base, edge, cloth);
#endif
    float up = reflect(-v, n).y;
    float around = mix(0.12, 0.75, smoothstep(-0.2 - 0.8 * rough, 0.3 + 0.7 * rough, up));
    // mirrors have some of the colour of the air there; the inventory has none
    float air = max(max(FogColor.r, FogColor.g), FogColor.b);
    vec3 tint = air > 0.02 ? mix(vec3(1.0), FogColor.rgb / air, 0.4) : vec3(1.0);
    result += (edge * tint * mix(vec3(around), room(reflect(-v, n), rough), 1.0 - cloth) * (1.0 - 0.5 * rough) + base * (shine(n, v, light0, rough) + shine(n, v, light1, rough)) * 0.6) * open;
    // the fibres of cloth catch the light at the edge
    result += (albedo * 0.9 + 0.006) * cloth * pow(1.0 - nv, 3.0) * around * open * 0.6;

    if (coat > 0.0) {
        // less at a flat angle than real varnish has: there it would hide the colours of a barrel or blade
        float mirrored = coat * (0.05 + 0.25 * pow(1.0 - clamp(dot(smoothed, v), 0.0, 1.0), 5.0));
        vec3 above = tint * room(reflect(-v, smoothed), coatRough) + (shine(smoothed, v, light0, coatRough) + shine(smoothed, v, light1, coatRough)) * 0.6;
        result = result * (1.0 - mirrored) + above * mirrored * open;
    }

    // very bright spots keep some of their colour instead of all turning white
    vec3 over = max(result - 0.6, 0.0);
    result = min(result, 0.6) + 0.4 * (1.0 - exp(-over * 2.5));

    color = vec4(sqrt(clamp(result, 0.0, 1.0)), vertexColor.a) * ColorModulator;
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
    color.rgb = min(sqrt(color.rgb * color.rgb + fire * (albedo * (1.0 - 0.6 * metal) * 1.5 + edge * 0.8) * open), 1.0);
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
