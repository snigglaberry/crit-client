#version 330

uniform sampler2D InSampler;
layout(std140) uniform SaturationSettings {
    vec4 Settings;
};

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 color = texture(InSampler, texCoord);
    float luminance = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
    fragColor = vec4(clamp(mix(vec3(luminance), color.rgb, Settings.x), 0.0, 1.0), color.a);
}
