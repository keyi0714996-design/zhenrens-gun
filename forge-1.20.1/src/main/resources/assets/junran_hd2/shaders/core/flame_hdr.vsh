#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec4 vertexColor;
out vec2 texCoord;
out vec3 viewNormal;
out vec3 viewPosition;
out vec3 viewDirection;
void main() {
    vec4 pos=ModelViewMat*vec4(Position,1.0);
    gl_Position=ProjMat*pos;
    viewPosition=pos.xyz;
    viewDirection=ProjMat[3][3]>0.5?vec3(0.0,0.0,1.0):-pos.xyz;
    viewNormal=mat3(ModelViewMat)*Normal;
    vertexColor=Color;
    texCoord=UV0;
}
