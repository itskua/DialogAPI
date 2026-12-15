#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

layout(std140) uniform Projection {
    mat4 ProjMat;
};

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out vec2 texCoord0;
layout(location = 1) out vec4 vertexColor;
layout(location = 2) noperspective out float oathHiddenFooter;

float isDummyFooterCorner(vec2 pos, mat4 proj) {
    if (proj[0][0] <= 0.0 || abs(proj[2][3]) > 0.001) return 0.0;
    float halfWidth = 1.0 / proj[0][0];
    float height = 2.0 / abs(proj[1][1]);
    if (abs(pos.x - halfWidth) > 2.5) return 0.0;
    if (pos.y < height - 34.0 || pos.y > height + 1.0) return 0.0;
    return 1.0;
}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord0 = UV0;
    vertexColor = Color;
    oathHiddenFooter = isDummyFooterCorner((ModelViewMat * vec4(Position, 1.0)).xy, ProjMat);
}
