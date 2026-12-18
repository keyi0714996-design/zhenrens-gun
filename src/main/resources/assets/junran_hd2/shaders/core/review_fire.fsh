#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform float FlowClock;
uniform sampler2D TerrainDepth;
uniform int HandTerrain;
in vec4 worldClip;
in vec4 layer;
in vec2 uv;
out vec4 fragColor;
vec3 flameCell(float index,vec2 at){
    index=mod(index,36.);
    return texture(Sampler0,(vec2(mod(index,6.),floor(index/6.))+clamp(at,.005,.995))/6.).rgb;
}
// 32 periodic noise slices with a one-texel gutter, interpolated in material space.
vec3 flowNoise(vec3 p){
    p=mod(p,32.);vec3 cell=floor(p),f=fract(p);f=f*f*(3.-2.*f);
    vec2 xy=cell.xy+f.xy+1.5;float a=cell.z,b=mod(a+1.,32.);
    vec2 den=vec2(272.,136.);
    return mix(texture(Sampler2,(34.*vec2(mod(a,8.),floor(a/8.))+xy)/den).rgb,
               texture(Sampler2,(34.*vec2(mod(b,8.),floor(b/8.))+xy)/den).rgb,f.z);
}
void main(){
    if(HandTerrain!=0){
        vec3 ndc=worldClip.xyz/worldClip.w*.5+.5;
        if(ndc.z>texture(TerrainDepth,ndc.xy).r+.000002)discard;
    }
    if(layer.r>.42 && layer.r<.45){
        // Local coordinates in a cross section of the moving material. These
        // samples do not turn toward the camera or restart at a tick boundary.
        float d=uv.x,p=d-1.12*FlowClock;
        vec2 r=vec2(uv.y,layer.g*2.-1.);
        float spread=smoothstep(4.9,14.,d),width=.17+spread*(.37+.079*d);
        vec3 q=vec3(p*.89,r*width*1.65);
        vec3 warp=flowNoise(q*.75+vec3(2.,11.,7.))-.5;
        vec3 rolled=q+warp*1.55;
        vec3 n=flowNoise(rolled*1.56);vec3 finer=flowNoise(rolled*3.7+3.1);
        float noise=.72*n.r+.28*finer.g;
        float eddy=.69*p+.67*sin(.47*p)+2.1*warp.g;
        vec2 fold=mat2(cos(eddy),sin(eddy),-sin(eddy),cos(eddy))*r;
        vec2 st=clamp(.5+.42*fold+vec2(.24*sin(.92*p+2.2*warp.r),.13*cos(1.55*p))+warp.gb*.33,.004,.996);
        float frame=FlowClock*.78+4.8*warp.r+2.8*sin(.55*p);
        vec3 core=mix(flameCell(floor(frame),st),flameCell(floor(frame)+1.,st),fract(frame));
        float cf=FlowClock*.64+5.*sin(.51*p+.9),ci=mod(floor(cf),64.),cj=mod(ci+1.,64.);
        vec2 cuv=clamp(vec2(.49,.57)+.41*fold.yx+vec2(.19*cos(.97*p+r.x),.12*sin(.69*p+r.y))+warp.rg*.29,.002,.998);
        vec3 skirt=mix(texture(Sampler1,(vec2(mod(ci,8.),floor(ci/8.))+cuv)/8.).rgb,
                       texture(Sampler1,(vec2(mod(cj,8.),floor(cj/8.))+cuv)/8.).rgb,fract(cf));
        float rad=length(r),contour=rad+(noise-.50)*.94+warp.b*.42;
        float body=1.-smoothstep(.62,1.02,contour);
        float pocket=smoothstep(.27,.78,noise*.75+.37*core.r+.18*skirt.r-.10);
        float reaction=exp(-6.4*abs(contour-(.44+.28*n.b)));
        float detail=smoothstep(.17,.79,core.g*.56+skirt.r*.32+n.b*.45);
        // A hot interior, a thin reacting fold and almost empty gaps. Integrate
        // radiance over actual slice spacing; no solid polygon colour survives in empty gas.
        float inner=(1.-smoothstep(.08,.67,rad))*(.21+.72*detail);
        float mass=body*(inner+pocket*(.13+1.9*reaction+.73*detail));
        float heat=clamp(.25+.76*detail+.55*inner+.15*finer.r-.31*rad-.37*smoothstep(.12,.82,r.y),0.,1.);
        vec3 light=mix(vec3(1.,.18,.025),vec3(1.,.53,.13),smoothstep(.16,.54,heat));
        light=mix(light,vec3(1.,.985,.87),smoothstep(.43,.85,heat));
        // Thin, fast amber folds around the twin white inlets, visible looking
        // down the bore as well as across it. Their motion is material-space.
        float inlet=1.-smoothstep(4.25,7.0,d);
        vec2 rr=r+vec2(.0001,.0001);
        float rimWave=sin(3.*atan(rr.y,rr.x)-2.7*p+.75*sin(1.36*p));
        float tongue=smoothstep(.18,.83,.42+.27*rimWave+.42*(finer.r-.32));
        float sheath=exp(-8.*abs(rad-(.54+.16*rimWave)))*(.24+1.7*tongue);
        light=mix(light,mix(vec3(1.,.23,.018),vec3(1.,.70,.17),tongue),inlet*smoothstep(.20,.68,rad));
        float path=.14*mix(mass,.20*inner+1.85*sheath,inlet)*smoothstep(.45,1.35,d)
            *mix(1.,.46,smoothstep(22.,38.,d));
        float alpha=1.-exp(-2.1*path);
        // Front gas absorbs deeper emission; looking down the plume must not
        // sum every overlapping cross section into an all-white disk.
        fragColor=vec4(light*alpha,alpha);return;
    }
    if(layer.r>.60 && layer.r<.73){
        float d=uv.x,angle=uv.y*6.2831853,grow=smoothstep(3.8,13.6,d);
        // Label a parcel by its emission time: texture features travel OUT of the
        // bore and keep their identity when the player turns or releases.
        float p=d-1.12*FlowClock;
        float w=p*.92+.55*sin(angle*2.+p*.33)+.3*cos(angle-p*.71);
        vec2 at=vec2(.5+.26*sin(w),.51+.27*cos(angle+p*.43+.36*sin(w)));
        float phase=FlowClock*.82+p*.49+2.*cos(angle);
        vec3 art=mix(flameCell(floor(phase),at),flameCell(floor(phase)+1.,at),fract(phase));
        float density=smoothstep(.04,.86,layer.g);
        float lace=smoothstep(.075,.64,art.r+.18*sin(w*1.67+angle));
        vec3 lip=mix(vec3(.70,.34,.08),vec3(1.,.99,.90),layer.b);
        vec3 far=mix(vec3(.46,.12,.011),vec3(.94,.46,.10),layer.b)+art*vec3(.54,.48,.37);
        vec3 color=mix(lip,far,grow);
        float inlet=(1.-smoothstep(4.6,7.,d))*smoothstep(.10,.90,d);
        float moving=smoothstep(-.58,.84,sin(3.*angle-2.75*p+.75*sin(1.36*p))+.36*(art.g-.45));
        float opacity=mix(1.,mix(.13+.87*lace,.48+.52*lace,layer.b),grow)
            *mix(1.,mix(.23+.77*moving,.58+.42*moving,layer.b),inlet);
        if(layer.b<.5){
            fragColor=vec4(mix(mix(vec3(1.,.95,.80),vec3(1.,.29+.38*moving,.045),inlet),vec3(.95,.44,.08)+art*.28,grow),
                density*opacity*layer.a*mix(.66,.18,grow));
        }else fragColor=vec4(color*density*opacity*layer.a*mix(1.,.55,grow),0.);
        return;
    }
    vec4 sampleFire=texture(Sampler0,uv);
    if(layer.r<.5){
        fragColor=vec4(.26,.19,.145,sampleFire.a*layer.a);
    }else if(layer.g<.9){
        // Reflections on the real scene geometry brighten it without masking
        // its texture or introducing the vanilla emissive shader's alpha cutoff.
        fragColor=vec4(layer.rgb*sampleFire.a*layer.a,0.);
    }else{
        vec3 transmission=max(1.-sampleFire.rgb,vec3(.001));
        // Emissive source sheets have black/additive RGB and zero alpha. Ease
        // to black before the tile edge, without discarding the source flame.
        float cols=textureSize(Sampler0,0).x==1026?6.:8.;
        vec2 at=fract(uv*cols)*2.-1.;
        float roundEdge=1.-smoothstep(.60,.98,dot(at,at));
        fragColor=vec4(1.-pow(transmission,vec3(layer.a*roundEdge)),0.);
    }
}
