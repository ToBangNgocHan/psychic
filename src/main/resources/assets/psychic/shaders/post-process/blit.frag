#version 330 core

in vec2 v_TexCoord;

uniform sampler2D u_Texture;

out vec4 color;

void main() {
    color = vec4(texture(u_Texture, v_TexCoord).rgb, 1.0);
}
