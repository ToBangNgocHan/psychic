#version 330 core
// Adapted from Anubis Client (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.

in vec2 v_TexCoord;

uniform sampler2D u_Texture;

layout (std140) uniform ColorGradingData {
    float vibrance;
    float contrast;
    float exposure;
    float warmth;
    float vignette;
} u_Grade;

out vec4 color;

void main() {
    vec3 rgb = texture(u_Texture, v_TexCoord).rgb * u_Grade.exposure;
    rgb *= vec3(1.0 + 0.08 * u_Grade.warmth, 1.0 + 0.02 * u_Grade.warmth, 1.0 - 0.08 * u_Grade.warmth);

    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    float saturation = max(rgb.r, max(rgb.g, rgb.b)) - min(rgb.r, min(rgb.g, rgb.b));
    rgb = mix(vec3(luma), rgb, 1.0 + u_Grade.vibrance * (1.0 - saturation));

    rgb = (rgb - 0.5) * u_Grade.contrast + 0.5;

    vec2 fromCenter = (v_TexCoord - 0.5) * vec2(1.25, 1.0);
    rgb *= 1.0 - u_Grade.vignette * smoothstep(0.35, 0.95, length(fromCenter) * 1.35);

    color = vec4(clamp(rgb, 0.0, 1.0), 1.0);
}
