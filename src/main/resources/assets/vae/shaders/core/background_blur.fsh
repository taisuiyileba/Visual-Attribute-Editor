#version 150

uniform sampler2D Scene;
uniform vec2 TexelStep;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    // Pair adjacent Gaussian taps through bilinear texture filtering.
    vec2 nearOffset = TexelStep * 1.384615;
    vec2 farOffset = TexelStep * 3.230769;
    vec3 color = texture(Scene, texCoord).rgb * 0.227027;
    color += (texture(Scene, texCoord + nearOffset).rgb + texture(Scene, texCoord - nearOffset).rgb) * 0.316216;
    color += (texture(Scene, texCoord + farOffset).rgb + texture(Scene, texCoord - farOffset).rgb) * 0.070270;
    fragColor = vec4(color, 1.0);
}
