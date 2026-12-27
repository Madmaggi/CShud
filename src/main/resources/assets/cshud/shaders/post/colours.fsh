#version 330
#extension GL_ARB_separate_shader_objects : require

// Looks every colour up in a table of 32 steps each of red (left to right), green (downwards) and blue (one square after the other).
uniform sampler2D InSampler;
uniform sampler2D TableSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

vec3 look(vec3 colour, float square) {
    return texture(TableSampler, vec2((square * 32.0 + colour.r * 31.0 + 0.5) / 1024.0, (colour.g * 31.0 + 0.5) / 32.0)).rgb;
}

void main() {
    vec3 colour = clamp(texture(InSampler, texCoord).rgb, 0.0, 1.0);
    float blue = colour.b * 31.0;
    float square = min(floor(blue), 30.0);
    fragColor = vec4(mix(look(colour, square), look(colour, square + 1.0), blue - square), 1.0);
}
