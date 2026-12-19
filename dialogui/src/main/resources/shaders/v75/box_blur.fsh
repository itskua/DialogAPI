#version 330

#moj_import <minecraft:globals.glsl>

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform BlurConfig {
    vec2 BlurDir;
    float Radius;
};

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 oneTexel = 1.0 / InSize;
    vec2 stepDir = oneTexel * BlurDir;
    vec4 sum = texture(InSampler, texCoord) * 0.40
             + texture(InSampler, texCoord + stepDir * 1.5) * 0.30
             + texture(InSampler, texCoord - stepDir * 1.5) * 0.30;
    fragColor = sum;
}
