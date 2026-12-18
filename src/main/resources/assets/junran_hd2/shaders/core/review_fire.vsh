#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 ModelViewMat, ProjMat;
uniform mat4 SceneCamera;
uniform int ScenePass;
out vec4 layer;
out vec2 uv;
out vec4 worldClip;
void main(){
    gl_Position=ScenePass!=0?SceneCamera*vec4(Position,1.):ProjMat*ModelViewMat*vec4(Position,1.);
    worldClip=gl_Position;
    layer=Color;
    uv=UV0;
}
