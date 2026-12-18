#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float LogRange;
uniform float Blue;
uniform float Phase;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
in vec4 vertexColor;
in vec2 texCoord;
in vec3 viewNormal;
in vec3 viewPosition;
in vec3 viewDirection;
out vec4 fragColor;
vec3 displayColor(vec3 x) {
    // Native Blender AgX view transform, baked as a trilinear 64-cube display LUT.
    vec3 q=clamp(log2(1.0+max(x,vec3(0.0)))/LogRange,0.0,1.0)*63.0;
    float b0=floor(q.b),b1=min(63.0,b0+1.0);
    vec2 uv0=(vec2(mod(b0,8.0),floor(b0/8.0))*64.0+q.rg+0.5)/512.0;
    vec2 uv1=(vec2(mod(b1,8.0),floor(b1/8.0))*64.0+q.rg+0.5)/512.0;
    return mix(texture(Sampler1,uv0).rgb,texture(Sampler1,uv1).rgb,fract(q.b));
}
void main() {
    vec4 t=texture(Sampler0,texCoord);
    vec3 emission=(exp2(t.rgb*LogRange)-1.0)*vertexColor.rgb;
    if(Blue>0.5) emission=dot(emission,vec3(0.2126,0.7152,0.0722))*vec3(0.03,0.32,1.0)/0.307442;
    float opacity=t.a*vertexColor.a*ColorModulator.a;
    if(Phase<1.5) {
        float facing=1.0-pow(clamp(abs(dot(normalize(viewNormal),normalize(viewDirection))),0.0,1.0),2.5);
        opacity*=(1.0-clamp(facing/0.90181827545,0.0,1.0))*0.710168004;
    }
    float fog=clamp((length(viewPosition)-FogStart)/max(FogEnd-FogStart,0.001),0.0,1.0);
    if(Phase>0.5&&Phase<1.5) {
        emission*=0.018;
        opacity*=1.0-fog;
    }
    if(opacity<0.0001) discard;
    vec3 color=displayColor(emission)*ColorModulator.rgb;
    if(Phase<0.5) color=mix(color,FogColor.rgb,fog*FogColor.a);
    fragColor=vec4(color,opacity);
}
