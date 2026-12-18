#version 150
uniform sampler2D Sampler0;
in vec2 texCoord;
in vec4 vertexColor;
out vec4 fragColor;
void main(){
    vec2 size=vec2(textureSize(Sampler0,0));
    vec2 uv=gl_FragCoord.xy/size;
    float t=texCoord.x;
    float phase=vertexColor.r*6.2831853;
    float envelope=sin(3.14159*texCoord.y)*(1.0-smoothstep(.76,1.0,t));
    float wave=sin(t*39.0-5.0*phase+texCoord.y*4.0);
    vec2 offset=vec2(wave,cos(t*54.0-7.0*phase+texCoord.y*8.0));
    vec3 scene=texture(Sampler0,clamp(uv+offset*envelope*(.8+2.4*t)/size,.001,.999)).rgb;
    float streak=pow(max(0.0,wave),9.0)*(1.0-smoothstep(.02,.34,t))*0.10;
    fragColor=vec4(scene+vec3(.69,.77,.82)*streak,envelope*vertexColor.a);
}
