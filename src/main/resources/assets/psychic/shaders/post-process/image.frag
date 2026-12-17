#version 330 core
// Enhanced Chams post-process shader supporting Image, RusherHack-style Glint, Fill, and Rainbow overlays.

in vec2 v_TexCoord;
in vec2 v_OneTexel;

uniform sampler2D u_Texture;
uniform sampler2D u_TextureI;

layout (std140) uniform PostData {
    vec2 u_Size;
    float u_Time;
};

layout (std140) uniform ImageData {
    vec4 u_Color;
    vec4 u_Params;     // x: mode (0=Image, 1=Glint, 2=Fill, 3=Rainbow), y: speed, z: scale, w: intensity
    vec4 u_GlintColor; // rgb: glint tint, a: overlay opacity
};

out vec4 color;

vec3 hsv2rgb(vec3 c) {
    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
}

float computeGlint(float speed, float scale) {
    float t = u_Time * speed;
    vec2 uv = v_TexCoord * scale;
    float wave1 = sin((uv.x * 3.4 + uv.y * 2.2) - t * 2.5) * 0.5 + 0.5;
    float wave2 = sin((uv.x * -2.4 + uv.y * 3.6) + t * 1.9) * 0.5 + 0.5;
    float combined = wave1 * 0.62 + wave2 * 0.38;
    return smoothstep(0.30, 0.96, pow(combined, 2.6));
}

void main() {
    vec4 mask = texture(u_Texture, v_TexCoord);
    if (mask.a == 0.0) discard;

    int mode = int(u_Params.x + 0.5);
    float speed = max(u_Params.y, 0.01);
    float scale = max(u_Params.z, 0.25);
    float intensity = clamp(u_Params.w, 0.0, 2.0);

    vec4 outColor;

    if (mode == 0) {
        // Image texture mode
        outColor = texture(u_TextureI, v_TexCoord) * u_Color;
    } else if (mode == 1) {
        // Pure Glint mode (enchantment shimmer)
        float glint = computeGlint(speed, scale);
        vec3 baseTint = mix(mask.rgb, u_GlintColor.rgb, 0.65);
        vec3 rgb = mix(baseTint * 0.55, mix(u_GlintColor.rgb, vec3(1.0), 0.55), clamp(glint * intensity, 0.0, 1.0));
        float alpha = clamp(u_Color.a * (0.42 + glint * 0.58), 0.0, 1.0);
        outColor = vec4(rgb, alpha);
    } else if (mode == 2) {
        // Solid / per-entity color fill overlay
        outColor = vec4(mask.rgb, u_Color.a * mask.a);
    } else {
        // Rainbow gradient chams
        float hue = fract((v_TexCoord.x * 0.7 + v_TexCoord.y * 0.5) * (scale * 0.25) + u_Time * speed * 0.25);
        outColor = vec4(hsv2rgb(vec3(hue, 0.85, 1.0)), u_Color.a * mask.a);
    }

    // Optional enchantment glint overlay on non-Glint modes
    if (mode != 1 && u_GlintColor.a > 0.001) {
        float glint = computeGlint(speed, scale);
        float overlay = clamp(glint * u_GlintColor.a * intensity, 0.0, 1.0);
        outColor.rgb = mix(outColor.rgb, mix(u_GlintColor.rgb, vec3(1.0), 0.35), overlay);
        outColor.a = clamp(max(outColor.a, overlay * 0.85), 0.0, 1.0);
    }

    color = outColor;
}
