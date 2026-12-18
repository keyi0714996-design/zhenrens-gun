package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.CrematorJet;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Routes all detail levels through the same time-ordered plume. Photon is optional surface smoke. */
public final class CrematorPlume {
    private record Sample(CrematorJet.Wave wave,CrematorEquipment.Ports ports,CrematorJet.FlowTime flow) {}
    private static ClientLevel level;
    private static final HashMap<Integer,Sample> previous=new HashMap<>();
    public static void accept(CrematorJet.Wave wave){
        var w=Minecraft.getInstance().level;
        if(w!=level){previous.clear();level=w;}
        if(w==null)return;
        var ports=CrematorEquipment.ports(w.getEntity(wave.actor()),wave.origin(),wave.direction());
        for(var lip:new Vec3[]{ports.top(),ports.bottom()}){
            if(w.clip(new ClipContext(wave.origin(),lip,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,net.minecraft.world.phys.shapes.CollisionContext.empty())).getType()==HitResult.Type.BLOCK){
                ports=CrematorEquipment.ports(null,wave.origin(),wave.direction());break;
            }
        }
        var old=previous.get(wave.actor());
        if(old!=null && (wave.tick()<old.wave.tick() || wave.tick()==old.wave.tick()&&!wave.first()))return;
        var flow=old==null||wave.first()?new CrematorJet.FlowTime(wave.tick(),wave.continuous()):old.flow;
        previous.put(wave.actor(),new Sample(wave,ports,flow));
        var span=old!=null && !wave.first() && wave.tick()==old.wave.tick()+1 && wave.origin().distanceToSqr(old.wave.origin())<9 ?new JetSpan(w,old.wave,old.ports,wave,ports):null;
        var contact=CrematorJet.tracePath(w,wave.origin(),wave.direction());
        CrematorFeedback.accept(w,wave);
        CrematorStream.accept(w,wave,ports,span,contact.distance(),flow);
        ReviewedCremator.emit(w,wave,contact,flow);
        if(net.neoforged.fml.ModList.get().isLoaded("photon") && dev.junran.gunworkshop.WorkshopOptions.PHOTON_CREMATOR.get() && (wave.first()||Math.floorMod(wave.tick(),4)==0))PhotonCremator.emit(w,wave,ports,flow,contact);
    }
    public static void close(int actor,long last){
        var w=Minecraft.getInstance().level;
        var p=previous.get(actor);if(p!=null&&p.wave.tick()==last){p.flow.close(last);previous.remove(actor);}
        CrematorStream.close(w,actor,last);CrematorFeedback.close(w,actor,last);
    }
    static boolean shaderPack(){return net.neoforged.fml.ModList.get().isLoaded("iris") && Iris.active();}
    static boolean shadow(){return net.neoforged.fml.ModList.get().isLoaded("iris") && Iris.shadow();}
    private static final class Iris {
        static boolean active(){return net.irisshaders.iris.api.v0.IrisApi.getInstance().isShaderPackInUse();}
        static boolean shadow(){return net.irisshaders.iris.api.v0.IrisApi.getInstance().isRenderingShadowPass();}
    }
    public static void render(RenderLevelStageEvent e){
        if(shadow())return;
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY){ReviewedCremator.camera(e);return;}
        boolean composite=shaderPack();
        if(e.getStage()!=(composite?RenderLevelStageEvent.Stage.AFTER_LEVEL:RenderLevelStageEvent.Stage.AFTER_PARTICLES))return;
        ReviewedCremator.camera(e);
        var mc=Minecraft.getInstance();
        if(level!=mc.level){previous.clear();level=mc.level;}
        if(level==null)return;
        previous.values().removeIf(s->level.getGameTime()-s.wave.tick()>60);
        ReviewedCremator.scene(true);
        try{
            CrematorStream.draw(e,level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false),mc.renderBuffers().bufferSource());
            ReviewedCremator.world(e);
        }finally{ReviewedCremator.scene(false);}
    }
}
