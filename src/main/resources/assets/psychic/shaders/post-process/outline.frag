#version 330 core
// Enhanced with smooth radial halo, animated sheen, and RusherHack-style fill patterns, rainbow gradient & outline fade.

in vec2 v_TexCoord;
in vec2 v_OneTexel;

uniform sampler2D u_Texture;

layout (std140) uniform PostData {
    vec2 u_Size;
    float u_Time;
};

layout (std140) uniform OutlineData {
    int width;
    float fillOpacity;
    int shapeMode;
    float glowMultiplier;
    float sheenIntensity;
    float sheenSpeed;
    int fillPattern;
    float patternScale;
    int rainbowGradient;
    float rainbowSpeed;
    float rainbowScale;
    float outlineFade;
} u_Outline;

out vec4 color;

vec3 hsv2rgb(vec3 c) {
    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
}

vec3 applyRainbow(vec3 baseRgb) {
    if (u_Outline.rainbowGradient == 0) return baseRgb;
    float hue = fract((v_TexCoord.x * 0.75 + v_TexCoord.y * 0.5) * u_Outline.rainbowScale + u_Time * u_Outline.rainbowSpeed);
    return hsv2rgb(vec3(hue, 0.85, 1.0));
}

float computeFillPattern() {
    if (u_Outline.fillPattern == 0) return 1.0;

    vec2 px = v_TexCoord * u_Size;
    float spacing = max(u_Outline.patternScale, 2.0);

    if (u_Outline.fillPattern == 1) {
        // Dots (halftone)
        vec2 cell = mod(px, spacing) - 0.5 * spacing;
        float dotMask = 1.0 - smoothstep(spacing * 0.22, spacing * 0.34, length(cell));
        return mix(0.10, 1.0, dotMask);
    } else if (u_Outline.fillPattern == 2) {
        // Diagonal scanlines
        float diag = mod(px.x + px.y, spacing);
        float lineMask = 1.0 - smoothstep(spacing * 0.16, spacing * 0.28, abs(diag - spacing * 0.5));
        return mix(0.10, 1.0, lineMask);
    } else {
        // Grid
        vec2 g = abs(mod(px, spacing) - 0.5 * spacing);
        float gridMask = 1.0 - smoothstep(0.55, 1.35, min(g.x, g.y));
        return mix(0.10, 1.0, gridMask);
    }
}

void main() {
    vec4 center = texture(u_Texture, v_TexCoord);

    float sheen = 0.0;
    if (u_Outline.sheenIntensity > 0.001) {
        float phase = fract(dot(v_TexCoord, vec2(0.65, -0.55)) - u_Time * u_Outline.sheenSpeed);
        sheen = (1.0 - smoothstep(0.0, 0.09, abs(phase - 0.5))) * u_Outline.sheenIntensity;
    }

    if (center.a != 0.0) {
        if (u_Outline.shapeMode == 0 || u_Outline.fillOpacity <= 0.001) discard;
        vec3 baseRgb = applyRainbow(center.rgb);
        vec3 fillRgb = mix(baseRgb, vec3(1.0), sheen * 0.55);
        float pattern = computeFillPattern();
        center = vec4(fillRgb, center.a * u_Outline.fillOpacity * pattern);
    } else {
        if (u_Outline.shapeMode == 1) discard;

        float maxRadius = float(u_Outline.width);
        float minDistSq = maxRadius * maxRadius;
        float dist = minDistSq * 4.0;
        float haloAccum = 0.0;
        float weightSum = 0.0;

        for (int x = -u_Outline.width; x <= u_Outline.width; x++) {
            for (int y = -u_Outline.width; y <= u_Outline.width; y++) {
                float rSq = float(x * x + y * y);
                if (rSq > minDistSq) continue;

                vec4 offset = texture(u_Texture, v_TexCoord + v_OneTexel * vec2(x, y));
                float w = exp(-rSq / max(minDistSq * 0.5, 1.0));
                weightSum += w;

                if (offset.a != 0.0) {
                    haloAccum += w * offset.a;
                    float ndist = max(rSq - 1.0, 0.0);
                    if (ndist < dist) {
                        dist = ndist;
                        center = offset;
                    }
                }
            }
        }

        if (dist > minDistSq) {
            center.a = 0.0;
        } else {
            float crispEdge = max(1.0 - (dist / max(minDistSq, 1.0)), 0.0);
            float softHalo = weightSum > 0.0 ? (haloAccum / weightSum) : 0.0;
            float softFactor = crispEdge * 0.72 + softHalo * 0.58;
            float edgeFactor = mix(1.0, softFactor, clamp(u_Outline.outlineFade, 0.0, 1.0));
            float glow = clamp(edgeFactor * u_Outline.glowMultiplier, 0.0, 1.0);
            vec3 baseRgb = applyRainbow(center.rgb);
            center.rgb = mix(baseRgb, vec3(1.0), sheen);
            center.a = glow;
        }
    }

    color = center;
}
