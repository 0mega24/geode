#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform Blur {
    vec4 Place;
    vec4 Other;
    float Reach;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

bool isIn(vec4 place) {
    return all(greaterThanEqual(texCoord, place.xy)) && all(lessThan(texCoord, place.zw));
}

// The larger picture again: a round of eight points, so no edge of a small pixel stays.
void main() {
    if (!isIn(Place) && !isIn(Other)) discard;
    vec2 corner = 0.5 / InSize * Reach;
    vec2 other = vec2(corner.x, -corner.y);

    vec4 sum = texture(InSampler, texCoord - corner);
    sum += texture(InSampler, texCoord + corner);
    sum += texture(InSampler, texCoord - other);
    sum += texture(InSampler, texCoord + other);
    sum *= 2.0;
    sum += texture(InSampler, texCoord + vec2(corner.x * 2.0, 0.0));
    sum += texture(InSampler, texCoord - vec2(corner.x * 2.0, 0.0));
    sum += texture(InSampler, texCoord + vec2(0.0, corner.y * 2.0));
    sum += texture(InSampler, texCoord - vec2(0.0, corner.y * 2.0));
    fragColor = sum / 12.0;
}
