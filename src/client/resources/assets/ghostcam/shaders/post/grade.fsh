#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

// No vec3: up to 26.2 Minecraft leaves a gap after it, which is not in the block.
layout(std140) uniform GradeConfig {
    float Saturation;
    float Contrast;
    float Vignette;
    vec4 Shadows;
    vec4 Lights;
};

layout(location = 0) out vec4 fragColor;

void main() {
    vec3 color = texture(InSampler, texCoord).rgb;
    float luma = dot(color, vec3(0.3, 0.59, 0.11));
    color = mix(vec3(luma), color, Saturation);
    // Dark parts take one tint and bright parts the other.
    color *= mix(Shadows.rgb, Lights.rgb, smoothstep(0.0, 0.8, luma));
    color = mix(color, color * color * (3.0 - 2.0 * color), Contrast);
    vec2 away = texCoord - 0.5;
    color *= 1.0 - Vignette * smoothstep(0.25, 0.75, length(away));
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
