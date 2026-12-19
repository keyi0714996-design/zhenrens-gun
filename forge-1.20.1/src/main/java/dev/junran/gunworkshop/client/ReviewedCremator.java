package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.*;
import dev.junran.gunworkshop.*;
import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import static java.lang.Math.*;

/** Model-space pilot/metal, world-space travelling flame. No client-side damage or block edits. */
public final class ReviewedCremator extends RenderType {
    private ReviewedCremator(){super("unused",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
    static RenderType material(String name){
        return create(name,DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,32768,false,false,
            CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
            .setTextureState(new TextureStateShard(CrematorPack.id("textures/fx/"+name+".png"),!name.equals("review_pilot"),false))
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
            .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }
    // 1.20.1 ShaderInstance.apply restores the JSON blend state after RenderType setup.
    // Flame sheets, straight-alpha smoke and premultiplied volume share code, not blend factors.
    private static final ShaderInstance[] shaders=new ShaderInstance[3];
    private static final int GLOW_PASS=0,SMOKE_PASS=1,VOLUME_PASS=2;
    static void reload(net.minecraftforge.client.event.RegisterShadersEvent event) throws IOException {
        String[] names={"review_fire","review_fire_smoke","review_fire_volume"};
        for(int i=0;i<names.length;i++){
            final int pass=i;
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CrematorPack.id(names[i]),DefaultVertexFormat.NEW_ENTITY),s->shaders[pass]=s);
        }
    }
    static void flowClock(double tick){for(var fireShader:shaders)if(fireShader!=null){var u=fireShader.getUniform("FlowClock");if(u!=null)u.set((float)(tick%32768));}}
    // Reciprocal transmission: dst + src * (1-dst). Multiple hot sheets can reach
    // white, while dim orange curls still brighten the wall behind them.
    private static final TransparencyStateShard EMISSION=new TransparencyStateShard("cremator_emission",()->{
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                GlStateManager.SourceFactor.ZERO,GlStateManager.DestFactor.ONE);
    },()->{RenderSystem.disableBlend();RenderSystem.defaultBlendFunc();});
    static RenderType fireMaterial(String name,boolean smoke){
        return create(name+(smoke?"_smoke":"_emission"),DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,32768,false,false,
            CompositeState.builder().setShaderState(new ShaderStateShard(()->shaders[smoke?SMOKE_PASS:GLOW_PASS]))
            .setTextureState(new TextureStateShard(CrematorPack.id("textures/fx/"+name+".png"),true,false))
            .setTransparencyState(smoke?TRANSLUCENT_TRANSPARENCY:EMISSION).setCullState(NO_CULL)
            .setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    }
    private static final TransparencyStateShard VOLUME_OVER=new TransparencyStateShard("cremator_transmission",()->{
        RenderSystem.enableBlend();RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ZERO,GlStateManager.DestFactor.ONE);
    },()->{RenderSystem.disableBlend();RenderSystem.defaultBlendFunc();});
    static final RenderType VOLUME=create("cremator_flow_volume",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,131072,false,false,
        CompositeState.builder().setShaderState(new ShaderStateShard(()->shaders[VOLUME_PASS])).setTextureState(MultiTextureStateShard.builder()
            .add(CrematorPack.id("textures/fx/review_core.png"),true,false).add(CrematorPack.id("textures/fx/review_curl.png"),true,false)
            .add(CrematorPack.id("textures/fx/review_flow_noise.png"),true,false).build())
            .setTransparencyState(VOLUME_OVER).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    private static final RenderType PILOT=material("review_pilot"),CORE=fireMaterial("review_core",false),
        RIM=fireMaterial("review_rim",true),CURL=fireMaterial("review_curl",false);
    static final RenderType LIGHT=fireMaterial("review_light",false);
    private static final float[][] seeds=new float[1024][9];
    private static final float[] metal;
    static {
        var rng=new Random(8061);for(var row:seeds)for(int i=0;i<row.length;i++)row[i]=rng.nextFloat();
        try(var in=new DataInputStream(Objects.requireNonNull(ReviewedCremator.class.getResourceAsStream("/dev/junran/gunworkshop/cremator-rim.bin")))){
            metal=new float[Math.multiplyExact(in.readInt(),5)];for(int i=0;i<metal.length;i++)metal[i]=in.readFloat();
        }catch(IOException failure){throw new UncheckedIOException(failure);}
    }
    private record Packet(CrematorJet.Wave wave,BlockHitResult hit,double limit,List<Glow> wall,List<Glow> floor,CrematorJet.FlowTime flow){
        double arrival(){return flow.arrival(wave.tick(),limit);}
    }
    private record Touch(CrematorJet.BodyCurl hit,long tick){}
    private static final Deque<Touch> touches=new ArrayDeque<>();
    private static long receivedBodies,drawnBodies;
    public static long[] bodyDiagnostics(){return new long[]{receivedBodies,drawnBodies};}
    private static void level(ClientLevel w){if(level!=w){waves.clear();touches.clear();last.clear();level=w;}}
    public static void body(CrematorJet.BodyCurl h){var w=Minecraft.getInstance().level;if(w==null)return;level(w);
        if(w.getEntity(h.target())==null)return;if(touches.size()>=160)touches.removeFirst();touches.addLast(new Touch(h,w.getGameTime()));receivedBodies++;}
    private record Glow(Vec3 origin,Vec3 u,Vec3 v,float u0,float u1,float v0,float v1){}
    private static final ArrayDeque<Packet> waves=new ArrayDeque<>();
    private static final Map<Integer,Long> last=new HashMap<>();
    private static ClientLevel level;
    private static long pilotFrames,splitFrames,mergedFrames,litContacts;
    public static long[] diagnostics(){return new long[]{pilotFrames,splitFrames,mergedFrames,litContacts};}
    private static final Vec3 Y=new Vec3(0,1,0), X=new Vec3(1,0,0);
    static final PoseStack.Pose SCENE_POSE=new PoseStack().last();
    private static final Matrix4f worldInverse=new Matrix4f(),sceneCamera=new Matrix4f();
    static void camera(RenderLevelStageEvent e){
        sceneCamera.set(e.getProjectionMatrix()).mul(e.getPoseStack().last().pose()).invert(worldInverse);
    }
    static void scene(boolean on){
        for(var fireShader:shaders)if(fireShader!=null){
            var mode=fireShader.getUniform("ScenePass");if(mode!=null)mode.set(on?1:0);
            if(on){var camera=fireShader.getUniform("SceneCamera");if(camera!=null)camera.set(sceneCamera);}
        }
    }
    private static com.mojang.blaze3d.pipeline.TextureTarget terrain;
    static void captureTerrain(){
        var mc=Minecraft.getInstance();var src=mc.getMainRenderTarget();
        int draw=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING),
            read=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
        try{
            if(terrain==null)terrain=new com.mojang.blaze3d.pipeline.TextureTarget(src.width,src.height,true,Minecraft.ON_OSX);
            else if(terrain.width!=src.width||terrain.height!=src.height)terrain.resize(src.width,src.height,Minecraft.ON_OSX);
            if(src.isStencilEnabled()&&!terrain.isStencilEnabled())terrain.enableStencil();
            terrain.copyDepthFrom(src);
        }finally{
            org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER,draw);
            org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER,read);
        }
    }
    static void handScene(boolean on){
        scene(on);
        for(var fireShader:shaders)if(fireShader!=null&&terrain!=null){
            if(on)fireShader.setSampler("TerrainDepth",terrain.getDepthTextureId());
            var mode=fireShader.getUniform("HandTerrain");if(mode!=null)mode.set(on?1:0);
        }
    }
    static Vec3 project(Matrix4f matrix,boolean first){
        if(!first)return dev.junran.projectiles.client.SpearCable.worldPoint(matrix);
        return fromHandClip(handClip(matrix));
    }
    /** Iris compresses clip-space Z for the hand (including its hose), not XY. Preserve
     * the world fitting's eye-space distance and project it with the current hand lens.
     * Copying terrain NDC depth here projects a rear fitting almost onto the near plane. */
    static Vector3f handLocal(Matrix4f model,Vec3 world){
        var cam=Minecraft.getInstance().gameRenderer.getMainCamera();var offset=world.subtract(cam.getPosition());
        var clip=sceneCamera.transform(new org.joml.Vector4f((float)offset.x,(float)offset.y,(float)offset.z,1));
        var lens=RenderSystem.getProjectionMatrix();var handDepth=lens.transform(new org.joml.Vector4f(0,0,-clip.w,1));
        clip.z=handDepth.z;
        new Matrix4f(lens).mul(RenderSystem.getModelViewMatrix()).mul(model).invert().transform(clip);
        if(!clip.isFinite()||Math.abs(clip.w)<.00001f)return null;
        return new Vector3f(clip.x,clip.y,clip.z).div(clip.w);
    }
    record HandClip(float x,float y,float depth){}
    static HandClip handClip(Matrix4f matrix){
        var clip=new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(matrix)
            .transform(new org.joml.Vector4f(0,0,0,1));
        if(!Float.isFinite(clip.w)||clip.w<=.001f)return null;
        return new HandClip(clip.x/clip.w,clip.y/clip.w,clip.w);
    }
    static Vec3 fromHandClip(HandClip clip){
        if(clip==null)return null;
        // Hands have an independent projection/depth range. Keep their screen XY,
        // but intersect a world ray at the gun's view-space distance instead of
        // interpreting item depth as terrain depth.
        var a=worldInverse.transformProject(new Vector3f(clip.x,clip.y,-.5f));
        var b=worldInverse.transformProject(new Vector3f(clip.x,clip.y,.65f));
        var ray=b.sub(a).normalize();var cam=Minecraft.getInstance().gameRenderer.getMainCamera();
        float along=ray.dot(cam.getLookVector());if(!Float.isFinite(along)||along<.1f)return null;
        float start=a.dot(cam.getLookVector());
        return cam.getPosition().add(new Vec3(a.fma((clip.depth-start)/along,ray)));
    }
    private static float sat(double x){return (float)net.minecraft.util.Mth.clamp(x,0,1);}
    private static float smooth(double x){float v=sat(x);return v*v*(3-2*v);}
    static void vertex(VertexConsumer out,PoseStack.Pose p,Vector3f v,float u,float w,int r,int g,int b,float a){
        out.vertex(p.pose(),v.x,v.y,v.z).color(r,g,b,(int)(sat(a)*255)).uv(u,w)
            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(p.normal(),0,1,0).endVertex();
    }
    private static void tile(VertexConsumer out,PoseStack.Pose p,Vector3f center,Vector3f x,Vector3f y,
                             int tile,int cols,int rows,float opacity){
        if(opacity<.002f)return;
        int j=floorMod(tile,cols*rows);float u=(j%cols+.003f)/cols,U=(j%cols+.997f)/cols;
        float v=(j/cols+.003f)/rows,V=(j/cols+.997f)/rows;
        var pt=new Vector3f();
        vertex(out,p,pt.set(center).sub(x).sub(y),u,V,255,255,255,opacity);
        vertex(out,p,pt.set(center).add(x).sub(y),U,V,255,255,255,opacity);
        vertex(out,p,pt.set(center).add(x).add(y),U,v,255,255,255,opacity);
        vertex(out,p,pt.set(center).sub(x).add(y),u,v,255,255,255,opacity);
    }

    static void held(PoseStack pose,MultiBufferSource buffers,Vector3f top,Vector3f bottom,Vector3f behind,
                     Vector3f pilot,LivingEntity owner,float partial){
        Vector3f mid=new Vector3f(top).lerp(bottom,.5f),up=new Vector3f(top).sub(bottom);
        float span=up.length();if(!(span>.001f))return;
        up.div(span);var fwd=new Vector3f(mid).sub(behind).normalize();var side=new Vector3f(fwd).cross(up).normalize();
        double time=(owner.level().getGameTime()%60000+partial)/20;
        double age=level==owner.level()?owner.level().getGameTime()+partial-last.getOrDefault(owner.getId(),-100L):100;
        float fire=age>=0 && age<4?smooth((4-age)/.7):0;
        var p=pose.last();var shade=buffers.getBuffer(LIGHT);Vector3f m=new Vector3f();
        // Geometry from the actual heat guard, plugs and rims. Offset very slightly
        // toward the eye to keep the overlay above the very same metal faces.
        var inverse=new Matrix4f(RenderSystem.getModelViewMatrix()).mul(p.pose()).invert();
        var right=inverse.transformDirection(new Vector3f(1,0,0)).normalize();
        var vertical=inverse.transformDirection(new Vector3f(0,1,0)).normalize();
        var toward=inverse.transformDirection(new Vector3f(0,0,1)).normalize().mul(span*.0035f);
        for(int j=0;j<metal.length;j+=15){
            if(max(metal[j+4]+metal[j+3]*fire,max(metal[j+9]+metal[j+8]*fire,metal[j+14]+metal[j+13]*fire))<.035)continue;
            for(int corner=0;corner<4;corner++){
                int i=j+5*min(corner,2);
                m.set(mid).fma(span*metal[i],side).fma(span*metal[i+1],up).fma(span*metal[i+2],fwd).add(toward);
                vertex(shade,p,m,.5f,.5f,255,161,61,.19f*metal[i+4]+fire*.44f*metal[i+3]);
            }
        }
        // An item pass uses a different projection from the world. Resolve the
        // camera-facing sprite basis in that actual pass, but move births in gun space.
        var out=buffers.getBuffer(PILOT);int end=(int)floor(time*100);
        float fit=span/.083f*.60f;pilotFrames++;
        for(int j=end-20;j<=end;j++){
            float a=(float)(time-j*.01);var h=seeds[floorMod(j+owner.getId(),seeds.length)];
            int frame=(int)floor(a*40)+(int)(h[0]*2);if(frame<0||frame>7)continue;
            float co=(float)cos(h[3]*PI*.5),si=(float)sin(h[3]*PI*.5),speed=.08f+.04f*h[4];
            var pos=new Vector3f(pilot).fma(fit*((h[5]-.5f)*.008f+a*(h[6]-.5f)*speed*1.4f),side)
                .fma(fit*((h[7]-.5f)*.0044f+a*(.48f+(h[7]-.5f)*.22f)-.75f*a*a),up)
                .fma(fit*(.002f+a*(.21f+h[8]*speed)),fwd);
            tile(out,p,pos,new Vector3f(right).mul(co).fma(si,vertical).mul(fit*(.008f+.007f*h[1])),
                new Vector3f(vertical).mul(co).fma(-si,right).mul(fit*(.008f+.007f*h[2])),frame,15,1,1);
        }
        if(fire>0){
            var bore=buffers.getBuffer(CORE);
            for(int k=0;k<2;k++)tile(bore,p,new Vector3f(k==0?top:bottom).fma(span*.013f,fwd),
                new Vector3f(side).mul(span*.27f),new Vector3f(up).mul(span*.27f),(int)(time*24)+13*k,6,6,fire);
        }
    }
    private static BlockHitResult trace(ClientLevel w,Vec3 a,Vec3 b){
        return w.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,(net.minecraft.world.entity.Entity)null));
    }
    // Cut the soft light footprint into actual faces. Gaps, slabs at another
    // height and faces hidden around corners must not receive a square of light.
    private static List<Glow> surface(ClientLevel w,BlockHitResult h,float radius){
        if(h.getType()!=HitResult.Type.BLOCK||!w.getFluidState(h.getBlockPos()).isEmpty())return List.of();
        Vec3 n=Vec3.atLowerCornerOf(h.getDirection().getNormal()),u=abs(n.y)>.9?X:n.cross(Y),v=n.cross(u);
        Vec3 at=h.getLocation();double u0=at.dot(u),v0=at.dot(v);
        var patches=new ArrayList<Glow>();
        for(int x=(int)floor(u0-radius);x<u0+radius;x++)for(int y=(int)floor(v0-radius);y<v0+radius;y++){
            double l=max(x,u0-radius),r=min(x+1,u0+radius),b=max(y,v0-radius),t=min(y+1,v0+radius);
            Vec3 center=at.add(u.scale((l+r)*.5-u0)).add(v.scale((b+t)*.5-v0));
            var hit=trace(w,center.add(n.scale(.05)),center.subtract(n.scale(.05)));
            if(hit.getType()!=HitResult.Type.BLOCK || hit.getDirection()!=h.getDirection() || hit.getLocation().distanceToSqr(center)>.0001)continue;
            // Limit to the collision AABB of the face, including partial blocks.
            var shape=w.getBlockState(hit.getBlockPos()).getCollisionShape(w,hit.getBlockPos());
            for(var box:shape.toAabbs()){
                var aabb=box.move(hit.getBlockPos());var s=new Vec3(aabb.minX,aabb.minY,aabb.minZ);var e=new Vec3(aabb.maxX,aabb.maxY,aabb.maxZ);
                if(abs(max(s.dot(n),e.dot(n))-at.dot(n))>.009)continue;
                double L=max(l,min(s.dot(u),e.dot(u))),R=min(r,max(s.dot(u),e.dot(u)));
                double B=max(b,min(s.dot(v),e.dot(v))),T=min(t,max(s.dot(v),e.dot(v)));
                if(L>=R||B>=T)continue;
                patches.add(new Glow(at.add(n.scale(.004)).add(u.scale(L-u0)).add(v.scale(B-v0)),
                    u.scale(R-L),v.scale(T-B),sat(.5+(L-u0)/(2*radius)),sat(.5+(R-u0)/(2*radius)),
                    sat(.5+(B-v0)/(2*radius)),sat(.5+(T-v0)/(2*radius))));
            }
        }return patches;
    }
    static void emit(ClientLevel w,CrematorJet.Wave wave,CrematorJet.Contact contact,CrematorJet.FlowTime flow){
        level(w);
        var hit=contact.hit();double limit=contact.distance();
        var below=wave.origin().add(wave.direction().scale(min(3,limit*.5)));
        var floor=trace(w,below,below.add(0,-3.2,0));
        if(waves.size()>=512)waves.removeFirst();
        boolean full=wave.first() || Math.floorMod(wave.tick(),3)==0;
        var packet=new Packet(wave,hit,limit,full?surface(w,hit,3.15f):List.of(),full?surface(w,floor,2.8f):List.of(),flow);
        waves.addLast(packet);
        last.put(wave.actor(),wave.tick());
    }
    private static void patches(VertexConsumer out,PoseStack.Pose p,List<Glow> patches,Vec3 eye,float strength){
        for(var g:patches){
            Vec3 a=g.origin.subtract(eye),b=a.add(g.u),d=a.add(g.v),c=b.add(g.v);
            vertex(out,p,a.toVector3f(),g.u0,g.v0,255,141,51,strength);
            vertex(out,p,b.toVector3f(),g.u1,g.v0,255,141,51,strength);
            vertex(out,p,c.toVector3f(),g.u1,g.v1,255,141,51,strength);
            vertex(out,p,d.toVector3f(),g.u0,g.v1,255,141,51,strength);
        }
    }
    private static void hotContact(VertexConsumer out,PoseStack.Pose pose,Packet p,Vec3 eye,Vec3 left,Vec3 up,double age){
        if(p.wall.isEmpty() || age<=0 || age>=11)return;
        var n=Vec3.atLowerCornerOf(p.hit.getDirection().getNormal());
        curl(out,pose,p.hit.getLocation(),n,eye,left,up,age,p.wave.tick(),p.wave.actor(),p.wave.continuous()?1:.83);
    }
    private static void curl(VertexConsumer out,PoseStack.Pose pose,Vec3 at,Vec3 n,Vec3 eye,Vec3 left,Vec3 up,double age,long tick,int owner,double scale){
        var a=n.cross(Y);a=a.lengthSqr()<.1?X:a.normalize();
        var b=a.cross(n).normalize();
        // Replay the hot curl from the review's impact pass. Two staggered lobes
        // spread from the actual contact before the cooler Photon cloud lifts.
        for(int j=0;j<2;j++){
            var h=seeds[floorMod((int)(tick%1024)*3+owner+j*71,1024)];
            double t=(age-j*1.55)/9;if(t<=0||t>=1)continue;
            float light=smooth(t/.09)*smooth((1-t)/.58)*(j==0?.93f:.70f);
            double radius=(.30+.52*smooth(t/.48))*(.80+.32*h[1])*scale;
            var c=at.add(n.scale((.19+.19*t)*scale)).add(a.scale((h[0]-.5)*(.24+1.65*t)*scale))
                .add(b.scale((.05+(.54+.64*h[2])*t)*scale)).subtract(eye);
            double r=(h[3]-.5)*1.8+t*(h[4]-.5),co=cos(r),si=sin(r);
            var va=left.scale(co*radius).add(up.scale(si*radius));
            var vb=up.scale(co*radius*.89).subtract(left.scale(si*radius*.89));
            int frame=(int)(9+h[5]*10+t*34),col=frame%8,row=frame/8;
            for(int k=0;k<4;k++){
                int sx=k==1||k==2?1:-1,sy=k>=2?1:-1;var d=c.add(va.scale(sx)).add(vb.scale(sy));
                double gap=d.add(eye).subtract(at).dot(n);
                if(gap<.012)d=d.add(n.scale(.012-gap));
                vertex(out,pose,d.toVector3f(),(col+(sx>0?.997f:.003f))/8,(row+(sy>0?.003f:.997f))/8,255,255,255,light);
            }
        }
    }
    public static void world(RenderLevelStageEvent e){

        var mc=Minecraft.getInstance();level(mc.level);if(level==null)return;
        boolean photon=false;
        if(waves.isEmpty() && touches.isEmpty()){return;}
        double now=level.getGameTime()+e.getPartialTick();
        var eye=e.getCamera().getPosition();var pose=SCENE_POSE;var buffers=mc.renderBuffers().bufferSource();
        waves.removeIf(p->(now>p.arrival()+16 || now+8<p.wave.tick()));
        last.values().removeIf(t->now-t>64);
        var walls=new HashSet<Integer>();var floors=new HashSet<Integer>();
        var light=buffers.getBuffer(LIGHT);
        for(var it=waves.descendingIterator();it.hasNext();){
            var p=it.next();var w=p.wave;double age=now-w.tick(),contact=now-p.arrival();
            if(age<0||eye.distanceToSqr(w.origin())>96*96)continue;
            if(contact>0 && contact<12 && !p.wall.isEmpty() && walls.add(w.actor())){
                patches(light,pose,p.wall,eye,.82f*smooth(contact/1.5)*smooth((12-contact)/8));litContacts++;
            }
            if(age>1 && age<7 && !p.floor.isEmpty() && floors.add(w.actor()))patches(light,pose,p.floor,eye,.19f*smooth((7-age)/3));
        }
        buffers.endBatch(LIGHT);
        var curl=buffers.getBuffer(CURL);
        var left=new Vec3(e.getCamera().getLeftVector());var up=new Vec3(e.getCamera().getUpVector());
        for(var p:waves)if(eye.distanceToSqr(p.wave.origin())<96*96){
            hotContact(curl,pose,p,eye,left,up,now-p.arrival());
        }
        touches.removeIf(t->now-t.tick>=11 || now<t.tick-1);
        float sub=e.getPartialTick();
        for(var t:touches){var h=t.hit;var target=level.getEntity(h.target());double age=now-t.tick;
            if(target==null||age<=0||target.distanceToSqr(eye)>96*96)continue;
            curl(curl,pose,target.getPosition(sub).add(h.offset()),h.normal(),eye,left,up,age,t.tick,h.target(),h.scale());drawnBodies++;}
        buffers.endBatch(CURL);
    }
    static RenderType ribbonMaterial(int pass){return pass==0?RIM:CORE;}
    static void section(double d){if(d<.6)splitFrames++;else if(d>1)mergedFrames++;}
}
