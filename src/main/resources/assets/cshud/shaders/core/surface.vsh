#version 330

#moj_import <minecraft:light.glsl>
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:sample_lightmap.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec4 vertexColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;
out vec3 place;
out vec3 facing;
out vec3 toEye;
flat out vec3 light0;
flat out vec3 light1;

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
