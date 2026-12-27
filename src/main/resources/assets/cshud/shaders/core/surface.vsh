#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec4 lightMapColor;
layout(location = 4) out vec4 overlayColor;
layout(location = 5) out vec2 texCoord0;
layout(location = 6) out vec3 place;
layout(location = 7) out vec3 facing;
layout(location = 8) out vec3 toEye;
layout(location = 9) flat out vec3 light0;
layout(location = 10) flat out vec3 light1;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color;
    lightMapColor = sample_lightmap(Sampler2, UV2);
    overlayColor = texelFetch(Sampler1, UV1, 0);
    texCoord0 = UV0;

    place = Position;
    facing = Normal;
    // the inventory is drawn without perspective: all lines of sight are parallel there
    vec3 eye = ProjMat[2][3] == 0.0 ? vec3(0.0, 0.0, 1.0) : -(ModelViewMat * vec4(Position, 1.0)).xyz;
    toEye = transpose(mat3(ModelViewMat)) * eye;
    light0 = Light0_Direction;
    light1 = Light1_Direction;
}
