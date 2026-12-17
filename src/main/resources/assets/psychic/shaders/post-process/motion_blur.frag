#version 330 core
// Adapted from Anubis Client (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.

in vec2 v_TexCoord;

uniform sampler2D u_Texture;

layout (std140) uniform MotionBlurData {
    float retention;
    float seed;
} u_Blur;

out vec4 color;

void main() {
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy + u_Blur.seed, vec2(0.06711056, 0.00583715))));
    vec3 history = texture(u_Texture, v_TexCoord).rgb + (noise - 0.5) / (255.0 * max(u_Blur.retention, 0.01));
    color = vec4(clamp(history, 0.0, 1.0), u_Blur.retention);
}
