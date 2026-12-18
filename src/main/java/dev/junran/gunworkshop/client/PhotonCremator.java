package dev.junran.gunworkshop.client;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.collision.*;
import com.lowdragmc.photon.client.fx.*;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Dot;
import com.lowdragmc.photon.client.gameobject.emitter.particle.*;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import dev.junran.gunworkshop.CrematorJet;
import dev.junran.gunworkshop.CrematorPack;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2i;
import org.joml.Vector3f;
import static java.lang.Math.*;

/** Optional Photon 2 integration. Only the pilot stays attached to the gun. */
public final class PhotonCremator {
    private PhotonCremator(){}
    private record Playback(FXRuntime fx,List<IFXObject> layers,long until){}
    private static final List<Playback> active=new ArrayList<>();
    private static ClientLevel world;
    private static final ParticleConfig[][] profiles=new ParticleConfig[2][2];
    private static long shots,hits,spawned;
    public static long[] diagnostics(){return new long[]{shots,spawned,hits};}
    public static void tick(){
        var w=Minecraft.getInstance().level;
        boolean enabled=w!=null && dev.junran.gunworkshop.WorkshopOptions.PHOTON_CREMATOR.get();
        for(var it=active.iterator();it.hasNext();){
            var p=it.next();if(w!=world || w==null || !enabled || w.getGameTime()>p.until){p.fx.destroy(true);it.remove();continue;}
            if(!Minecraft.getInstance().isPaused())for(var e:p.layers)((Nozzle)e).tick();
        }
        world=w;
    }
    static void emit(ClientLevel level,CrematorJet.Wave wave,CrematorEquipment.Ports ports,CrematorJet.FlowTime flow,CrematorJet.Contact contact){
        if(world!=level)tick();
        var socket=ports.middle();
        if(active.size()>=48 || Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(socket)>96*96)return;
        boolean sparse=Minecraft.getInstance().options.particles().get()==ParticleStatus.MINIMAL;
        List<IFXObject> layers=new ArrayList<>();
        for(int i=0;i<(sparse?1:2);i++){
            int mode=wave.continuous()?1:0;
            if(profiles[mode][i]==null)profiles[mode][i]=profile(i!=0,mode!=0);
            for(int port=0;port<2;port++)layers.add(new Nozzle(profiles[mode][i],ports,port,wave,i!=0,flow,(float)contact.distance()));
        }
        var fx=new FXRuntime(new FXData(layers));
        for(var o:layers)o.transform().position(new Vector3f(((Nozzle)o).start));
        // Host this effect locally: the pack's Particle Core cannot tick Photon's null-level
        // vanilla wrapper and its HDR depth copy is incompatible with the pack's scene target.
        // Photon owns spawn, world-space integration, collision, UV animation and expiry.
        for(var o:fx.objects.values()){o.setEffect(()->level);o.reset();o.setLevel(level);}
        active.add(new Playback(fx,layers,level.getGameTime()+(long)ceil(contact.distance()/CrematorJet.STEP)+20));shots++;
    }
    private static final net.minecraft.client.renderer.RenderType[] sheets={
        ReviewedCremator.fireMaterial("review_billow",true),ReviewedCremator.fireMaterial("review_ash",true),
        ReviewedCremator.fireMaterial("review_billow",false),ReviewedCremator.fireMaterial("review_ash",false)};
    public static void draw(net.neoforged.neoforge.client.event.RenderLevelStageEvent e){
        if(active.isEmpty())return;
        var mc=Minecraft.getInstance();if(mc.level!=world)return;
        var cam=e.getCamera();var eye=cam.getPosition();float pt=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        var pose=ReviewedCremator.SCENE_POSE;var buffers=mc.renderBuffers().bufferSource();
        for(int i=0;i<sheets.length;i++){
            var out=buffers.getBuffer(sheets[i]);
            for(var play:active)for(var layer:play.layers){
                boolean smoke=i<2;
                var emitter=(Nozzle)layer;if(emitter.small!=((i&1)==1))continue;
                for(var queue:emitter.getParticles().values())for(var particle:queue){
                    // This layer is the lingering surface effect. In-flight density is
                    // owned by the continuous stream, not separate delayed emitters.
                    if(!(particle instanceof Flake f)||f.isRemoved()||f.contact==null)continue;
                    var pos=f.getWorldPos(pt);var size=f.getRealSize(pt);var uv=f.getRealUVs(pt);var rgba=f.getRealColor(pt);
                    float cool=f.contact==null?0f:clamp((f.getAge()+pt-f.atContact)/8.5f,0f,1f);
                    float intensity=rgba.w*(smoke?(.55f+.45f*cool):(.35f-.28f*cool*cool));
                    var right=new Vector3f(1,0,0).rotate(cam.rotation()).mul(size.x*(.65f/.70f));
                    var up=new Vector3f(0,1,0).rotate(cam.rotation()).mul(size.y*(.65f/.70f));
                    var from=pos.sub((float)eye.x,(float)eye.y,(float)eye.z,new Vector3f());
                    for(int k=0;k<4;k++){
                        float x=k==1||k==2?1:-1,y=k>=2?1:-1;
                        var d=new Vector3f(from).fma(x,right).fma(y,up);
                        if(f.contact!=null){var n=f.normal;float limit=n.dot(d)-n.dot(f.contact.x-(float)eye.x,f.contact.y-(float)eye.y,f.contact.z-(float)eye.z);
                            if(limit<.015f)d.fma(.015f-limit,n);}
                        out.addVertex(pose,d.x,d.y,d.z).setColor(smoke?0f:1f,1f,1f,Math.clamp(intensity,0,1)).setUv(x<0?uv.x:uv.z,y<0?uv.w:uv.y)
                                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                                .setLight(net.minecraft.client.renderer.LightTexture.FULL_BRIGHT).setNormal(pose,0,1,0);
                    }
                }
            }
            buffers.endBatch(sheets[i]);
        }
    }
    private static ParticleConfig profile(boolean small,boolean continuous){
        var c=new ParticleConfig();c.setDuration(continuous?4:2);c.setLooping(false);c.setMaxParticles(36);
        c.setStartSpeed(NumberFunction.constant(0));c.setStartLifetime(NumberFunction.constant(108));
        c.setStartSize(new NumberFunction3(.12,.12,.12));c.setSimulationSpace(ParticleConfig.Space.World);
        c.shape.setShape(new Dot());c.emission.setEmissionRate(NumberFunction.constant(small?1:3));
        c.renderer.setShade(false);c.renderer.setUseGPUInstance(false);
        var mat=new TextureMaterial(CrematorPack.id("textures/fx/"+(small?"review_ash":"review_billow")+".png"));
        mat.setHdr(new HDRColor(1,1,1,1,small?1.65f:1.16f));mat.setHdrMode(TextureMaterial.HDRMode.MULTIPLICATIVE);
        mat.setDiscardThreshold(.002f);
        var slot=new MaterialSetting(mat).setCull(false).setDepthMask(false).setDepthTest(true);
        if(small)slot.setBlend(BlendMode.Preset.ADDITIVE.create());
        c.renderer.getMaterials().clear();c.renderer.getMaterials().add(slot);
        int tiles=8;c.uvAnimation.setEnable(true);c.uvAnimation.setTiles(new Vector2i(tiles,tiles));
        c.uvAnimation.setStartFrame(new RandomConstant(0,4));
        c.uvAnimation.setFrameOverTime(new Curve(0,tiles*tiles,0,tiles*tiles,"age","frame",
                new ECBCurves(0,0,.33f,.33f,.67f,.67f,1,1)));
        c.physics.setEnable(true);c.physics.setHasCollision(true);c.physics.setBounceChance(NumberFunction.constant(0));
        c.physics.collision.setBlocks(true);c.physics.collision.setColliders(false);
        c.physics.collision.setFluids(true);c.physics.collision.setEntities(false);
        c.physics.collision.setShape(CollisionSetting.Shape.Box);c.physics.collision.setRadiusScale(.55f);
        return c;
    }
    private static final class Nozzle extends ParticleEmitter {
        final Vector3f start;final boolean small;final float visualRange;int serial;
        final CrematorJet.Wave wave;final CrematorEquipment.Ports ports;final int port;
        Vec3 path(double d){return d>visualRange?CrematorJet.point(wave.origin(),wave.direction(),d):JetSpan.point(wave.origin(),wave.direction(),ports,visualRange,d,port);}
        final CrematorJet.FlowTime flow;
        Nozzle(ParticleConfig c,CrematorEquipment.Ports ports,int port,CrematorJet.Wave wave,boolean small,CrematorJet.FlowTime flow,float range){
            super(c);this.ports=ports;this.port=port;this.wave=wave;this.start=(port==0?ports.top():ports.bottom()).toVector3f();this.small=small;this.flow=flow;this.visualRange=max(.001f,range);
            addCollisionListener((e,p,hit)->{
                if(hit.type()!=CollisionEvent.Type.IMPACT || !(p instanceof Flake f))return;
                if(hit.kind()==Contact.FLUID){f.setRemoved(true);return;}
                if(f.normal!=null)return;
                f.normal=new Vector3f(hit.normal());f.contact=hit.position();f.atContact=f.getAge();hits++;
                var along=new Vector3f(0,1,0);along.fma(-along.dot(f.normal),f.normal);
                if(along.lengthSquared()<.05f)along.set(1,0,0);
                along.normalize();var lateral=new Vector3f(f.normal).cross(along);
                f.tangent=along.mul(f.side).fma(f.scatter*1.15f,lateral).normalize();
            });
        }
        @Override protected TileParticle createNewParticle(){return new Flake(this,config);}
    }
    private static final class Flake extends TileParticle {
        final Nozzle nozzle;final float side,scatter,scale;
        Vector3f normal,tangent,contact;float atContact;
        final float phase; final long born;
        Flake(Nozzle e,ParticleConfig c){
            super(e,c);nozzle=e;born=Minecraft.getInstance().level.getGameTime();side=(e.serial++&1)==0?1:-1;scatter=randomSource.nextFloat()-.5f;phase=randomSource.nextFloat();
            scale=(e.small?.48f:.72f)*(.76f+.48f*randomSource.nextFloat());
            setInternalVelocity(e.wave.direction().scale(CrematorJet.STEP).toVector3f());spawned++;
        }
        @Override public void updateTick(float dt){
            var here=getWorldPos();
            float age=getAge(),distance=(float)(age*CrematorJet.STEP+nozzle.flow.shift(born+age)-nozzle.flow.shift(born)),opacity=.9f;
            float step=(float)(CrematorJet.STEP+nozzle.flow.shift(born+age+1)-nozzle.flow.shift(born+age));
            float f=min(1f,distance/nozzle.visualRange);
            float width=scale*(.11f+(float)CrematorJet.advance(distance)*.085f+2.25f*f*f);
            if(normal==null){
                opacity*=clamp((f-.12f)/.52f,0f,1f);
                if(distance>nozzle.visualRange+step+1){setRemoved(true);return;}
                double next=min(nozzle.visualRange+.16,distance+step*(age==0?.35+.65*phase:1));
                setInternalVelocity(nozzle.path(next).toVector3f().sub(here).mul(1/max(.001f,dt)));
            }else{
                float t=(age-atContact)/8.5f;if(t>=1){setRemoved(true);return;}
                // Slide across the exposed face; then peel away and roll back on the same side.
                float along=(float)cos(t*PI)*.34f,away=.019f+(float)sin(t*PI)*.105f;
                setInternalVelocity(new Vector3f(tangent).mul(along).fma(away,normal));
                opacity*=1-t*t;width=max(.58f,width)*(.94f+.19f*t);
            }
            super.updateTick(dt);
            setSize(new Vector3f(width,nozzle.small?width*1.35f:width,width));
            setColor(new org.joml.Vector4f(1,1,1,opacity));
        }
    }
}
