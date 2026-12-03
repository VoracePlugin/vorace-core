#version 150

#moj_import <minecraft:fog.glsl>

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
in vec2 texCoord1;
in float voraceFantome;
in float voraceEclair;

out vec4 fragColor;

void main() {
    // Vorace : corps fantôme du joueur dans le monde, effacé (voir le .vsh)
    if (voraceFantome > 0.5) {
        discard;
    }
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    if (color.a < 0.1) {
        discard;
    }
    // Vorace : éclair d'un coup qui touche (voir le .vsh) : presque blanc, le relief encore lisible
    if (voraceEclair > 0.5) {
        color.rgb = mix(color.rgb, vec3(1.0), 0.82);
    }
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
