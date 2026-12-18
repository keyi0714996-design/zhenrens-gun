package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.*;
import dev.junran.gunworkshop.CrematorJet;
import dev.junran.gunworkshop.CrematorPack;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import static java.lang.Math.*;

/** A continuous emitting interval with two inlet boundaries, transported into the world.
 * The surface has a closed circumference even looking straight into a turn. */
final class CrematorStream {
    private static final class Sample {
        final CrematorJet.Wave w; final CrematorEquipment.Ports ports; final double limit;
        JetSpan toNext; boolean closed;
        final CrematorJet.FlowTime flow;
        Sample(CrematorJet.Wave w,CrematorEquipment.Ports ports,double limit,CrematorJet.FlowTime flow){this.w=w;this.ports=ports;this.limit=limit;this.flow=flow;}
    }
    private static ClientLevel world;
    private static final Map<Integer,Deque<Sample>> tracks=new HashMap<>();
    static void accept(ClientLevel level,CrematorJet.Wave w,CrematorEquipment.Ports ports,JetSpan span,double limit,CrematorJet.FlowTime flow){
        if(level!=world){tracks.clear();world=level;}
        var track=tracks.computeIfAbsent(w.actor(),k->new ArrayDeque<>());var old=track.peekLast();
        if(old!=null){if(w.tick()<old.w.tick() || w.tick()==old.w.tick()&&!w.first())return;
            if(!old.closed && !w.first() && old.w.tick()+1==w.tick())old.toNext=span;}
        track.addLast(new Sample(w,ports,limit,flow));
        while(track.size()>(int)(CrematorJet.FLIGHT/CrematorJet.STEP)+8)track.removeFirst();
    }
    static void close(ClientLevel level,int actor,long last){
        if(level!=world)return;var track=tracks.get(actor);if(track==null)return;
        var s=track.peekLast();if(s!=null&&s.w.tick()<=last)s.closed=true;
    }
    record Knot(Vec3 position,double distance){}
    // The item is drawn after the world. Submit the local connected strip once,
    // using the current hand pose and the opaque scene depth captured in the world pass.
    private record Birth(double clock,CrematorEquipment.Ports ports,Vec3 aim){}
    private record Inlet(int port,List<Knot> knots){}
    private static final ArrayDeque<Birth> births=new ArrayDeque<>();
    private static final ArrayList<Inlet> inlets=new ArrayList<>();
    private static int localId=-1;
    private static double drawClock;
    private static Birth born(double clock,Birth current){
        var after=current;
        for(var it=births.descendingIterator();it.hasNext();){
            var before=it.next();if(before.clock>=after.clock)continue;
            if(before.clock<=clock){double t=net.minecraft.util.Mth.clamp((clock-before.clock)/(after.clock-before.clock),0,1);
                var a=before.ports;var b=after.ports;
                return new Birth(clock,new CrematorEquipment.Ports(a.top().lerp(b.top(),t),a.bottom().lerp(b.bottom(),t),a.inside().lerp(b.inside(),t)),CrematorJet.direction(before.aim,after.aim,t));}
            after=before;
        }
        return after;
    }
    private static Vec3 transported(Birth current,double d,int port){
        var b=born(current.clock-d/CrematorJet.STEP,current);
        var straight=JetSpan.nozzle(current.ports,current.aim,d,port);
        return straight.lerp(JetSpan.nozzle(b.ports,b.aim,d,port),JetSpan.ease(1.35,6.5,d));
    }
    static void hand(LivingEntity owner,CrematorEquipment.Ports actual){
        var mc=Minecraft.getInstance();
        if(owner!=mc.player||owner!=mc.getCameraEntity()||mc.level!=world||!mc.options.getCameraType().isFirstPerson()||CrematorEquipment.inEditor())return;
        var cam=mc.gameRenderer.getMainCamera();var eye=cam.getPosition();var left=new Vec3(cam.getLeftVector());
        var live=new Birth(drawClock,actual,new Vec3(cam.getLookVector()));
        if(!births.isEmpty()&&(drawClock<births.getLast().clock||drawClock-births.getLast().clock>2||
            actual.middle().distanceToSqr(births.getLast().ports.middle())>16))births.clear();
        if(!births.isEmpty()&&births.getLast().clock==drawClock)births.removeLast();
        while(!births.isEmpty()&&(drawClock-births.getFirst().clock>12||births.size()>=192))births.removeFirst();
        if(owner.getId()==localId&&!inlets.isEmpty()){
            var src=mc.renderBuffers().bufferSource();
            // The gun mesh may still be buffered: complete it before the translucent inlet.
            src.endBatch();
            ReviewedCremator.handScene(true);
            try{
                var volume=new FlameVolume(eye,live.aim,left,new Vec3(cam.getUpVector()),drawClock);
                var styled=new ArrayList<Inlet>();
                for(var inlet:inlets){
                    var line=new ArrayList<Knot>();Vec3 previous=null;
                    for(var k:inlet.knots){
                        double d=k.distance;
                        Vec3 pt=d>=12?k.position:transported(live,d,inlet.port).lerp(k.position,JetSpan.ease(5,12,d));
                        if(d<3 && (previous==null?blocked(owner.getEyePosition(),pt):blocked(previous,pt)))break;
                        line.add(new Knot(pt,d));previous=pt;
                    }
                    if(line.size()>1){styled.add(new Inlet(inlet.port,line));if(inlet.port==0)volume.add(line);}
                }
                volume.draw(src);
                for(int pass=0;pass<2;pass++){
                    var mat=ReviewedCremator.ribbonMaterial(pass);var out=src.getBuffer(mat);
                    for(var inlet:styled)flush(inlet.knots,out,ReviewedCremator.SCENE_POSE,eye,left,drawClock,inlet.port,pass);
                    src.endBatch(mat);
                }
            }finally{ReviewedCremator.handScene(false);inlets.clear();}
        }
        births.addLast(live);
    }
    private static final int SIDES=16;
    private record Ring(Vec3[] vertices,float[] depth,float distance,float strength,Vec3 center,Vec3 tangent){}
    private static boolean blocked(Vec3 a,Vec3 b){
        return world.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,
            (net.minecraft.world.entity.Entity)null)).getType()!=HitResult.Type.MISS;
    }
    private static void surfaceVertex(VertexConsumer out,PoseStack.Pose pose,Vec3 p,float d,float angle,int pass,float depth,float strength){
        ReviewedCremator.vertex(out,pose,p.toVector3f(),d,angle,170,(int)(255*net.minecraft.util.Mth.clamp(depth,0f,1f)),pass==0?0:255,strength);
    }
    private static void v(VertexConsumer out,PoseStack.Pose pose,Ring ring,int k,int pass){
        int i=k%SIDES;surfaceVertex(out,pose,ring.vertices[i],ring.distance,k/(float)SIDES,pass,ring.depth[i],ring.strength);
    }
    private static void cap(VertexConsumer out,PoseStack.Pose pose,Ring ring,boolean tip,int pass){
        float facing=(float)max(0,ring.tangent.dot(ring.center.normalize())*(tip?-1:1));
        if(facing<.12)return;
        for(int k=0;k<SIDES;k++){
            surfaceVertex(out,pose,ring.center,ring.distance,(k+.5f)/SIDES,pass,facing,ring.strength);
            v(out,pose,ring,k,pass);v(out,pose,ring,k+1,pass);
            surfaceVertex(out,pose,ring.center,ring.distance,(k+.5f)/SIDES,pass,facing,ring.strength);
        }
    }
    private static void finish(List<Knot> line,List<List<Knot>> runs){if(line.size()>1)runs.add(List.copyOf(line));line.clear();}
    private static void flush(List<Knot> knots,VertexConsumer out,PoseStack.Pose pose,Vec3 eye,Vec3 left,double now,int port,int pass){
        int n=knots.size();if(n<2)return;
        Ring prev=null;Vec3 previousSide=null;
        for(int j=0;j<n;j++){
            var k=knots.get(j);var center=k.position.subtract(eye);double d=k.distance,spread=JetSpan.ease(3.9,10.8,d);
            if(d>13.5)break;
            var tangent=knots.get(min(j+1,n-1)).position.subtract(knots.get(max(0,j-1)).position).normalize();
            if(tangent.lengthSqr()<.5)continue;
            var ref=previousSide==null?(abs(tangent.y)<.85?new Vec3(0,1,0):left):previousSide;
            var side=ref.subtract(tangent.scale(ref.dot(tangent)));
            if(side.lengthSqr()<.0001)side=tangent.cross(abs(tangent.z)<.85?new Vec3(0,0,1):new Vec3(1,0,0));
            previousSide=side=side.normalize();var up=tangent.cross(side).normalize();
            double adv=d-CrematorJet.STEP*now,turn=adv*.63+now*.055;
            double inlet=JetSpan.ease(.10,1.50,d)*(1-JetSpan.ease(4.4,7.0,d));
            double radius=(.050+.020*JetSpan.ease(.4,3,d)+.045*JetSpan.ease(3.4,7.1,d)+.08*spread)
                *(pass==0?1.72+1.03*inlet:1.04+.13*inlet);
            var body=new Vec3[SIDES];var thickness=new float[SIDES];
            var view=center.normalize().scale(-1);
            // A nearly axial view still looks through a full optical chord. Dotting
            // the raw sightline with the radial normal made the inlet disappear in FP.
            var crossView=view.subtract(tangent.scale(view.dot(tangent)));double radialLength=crossView.length();
            var toEye=radialLength>1e-6?crossView.scale(1/radialLength):side;
            for(int h=0;h<SIDES;h++){
                double a=h*2*PI/SIDES;
                double folds=.25*sin(2*a+turn)+.14*sin(3*a-adv*.91+now*.10)+.14*cos(adv*1.31);
                double tongue=.5+.5*sin(3*a-adv*2.5+.66*sin(adv*1.1+a));
                double r=radius*(1+spread*folds+inlet*(pass==0?.53:.16)*(tongue-.32));
                var radial=side.scale(cos(a)).add(up.scale(sin(a)));
                body[h]=center.add(radial.scale(r));
                thickness[h]=(float)max(0,toEye.dot(radial));
            }
            float alpha=(float)((1-JetSpan.ease(5.0,13.2,d))*(port==1?1-JetSpan.ease(.60,1.35,d):1));
            var ring=new Ring(body,thickness,(float)d,alpha,center,tangent);
            if(prev==null)cap(out,pose,ring,false,pass);
            else for(int h=0;h<SIDES;h++){
                if(prev.depth[h]+prev.depth[(h+1)%SIDES]+ring.depth[h]+ring.depth[(h+1)%SIDES]<.001)continue;
                v(out,pose,prev,h,pass);v(out,pose,prev,h+1,pass);v(out,pose,ring,h+1,pass);v(out,pose,ring,h,pass);
            }
            prev=ring;if(pass==0)ReviewedCremator.section(d);
        }
        if(prev!=null)cap(out,pose,prev,true,pass);
    }
    static void draw(RenderLevelStageEvent e,double now,MultiBufferSource.BufferSource buffers){
        var mc=Minecraft.getInstance();
        drawClock=now;inlets.clear();localId=-1;
        if(mc.level!=world){tracks.clear();births.clear();world=mc.level;return;}
        if(!mc.options.getCameraType().isFirstPerson()||mc.getCameraEntity()!=mc.player||mc.player==null||!CrematorPack.isGun(mc.player.getMainHandItem()))births.clear();
        ReviewedCremator.flowClock(now);
        Vec3 eye=e.getCamera().getPosition(),left=new Vec3(e.getCamera().getLeftVector());var pose=ReviewedCremator.SCENE_POSE;
        var all=new ArrayList<List<List<Knot>>>();all.add(new ArrayList<>());all.add(new ArrayList<>());
        for(var it=tracks.values().iterator();it.hasNext();){
            var track=it.next();track.removeIf(s->now-s.w.tick()>(s.toNext==null?s.limit:s.toNext.max)/CrematorJet.STEP+3 || s.w.tick()>now+8);
            if(track.isEmpty()){it.remove();continue;}
            var newest=track.getLast();var owner=world.getEntity(newest.w.actor());
            boolean running=!newest.closed&&now-newest.w.tick()<=(newest.w.continuous()?7:3) && owner instanceof LivingEntity living &&
                CrematorPack.isGun(living.getMainHandItem()) && owner.position().distanceToSqr(newest.w.origin())<8;
            var tip=running?CrematorEquipment.livePorts(owner,newest.w.origin(),newest.w.direction()):null;
            boolean local=running&&!CrematorPlume.shaderPack()&&owner==mc.player&&owner==mc.getCameraEntity()&&mc.options.getCameraType().isFirstPerson()
                &&!births.isEmpty()&&now-births.getLast().clock<=2&&!(mc.screen!=null&&CrematorEquipment.inEditor());
            if(local)localId=owner.getId();
            for(int port=0;port<2;port++){
                var spans=new ArrayList<List<Knot>>();var line=new ArrayList<Knot>();Sample newer=null;boolean attached=running,hasVisible=false;
                for(var reverse=track.descendingIterator();reverse.hasNext();){
                    var s=reverse.next();var w=s.w;double age=now-w.tick(),h=age*CrematorJet.STEP+s.flow.shift(now);
                    boolean join=newer!=null && s.toNext!=null && newer.w.tick()==w.tick()+1 && !newer.w.first();
                    if(!join)finish(line,attached&&local?spans:all.get(port));
                    if(newer!=null&&!join)attached=false;
                    newer=s;
                    if(age<=0 || w.origin().distanceToSqr(eye)>96*96)continue;
                    boolean live=attached&&!hasVisible;hasVisible=true;
                    double lo=live?0:max(0,h-CrematorJet.STEP),hi=min(h,s.toNext==null?s.limit:s.toNext.max);
                    if(s.limit<=1.35)hi=min(hi,s.limit);if(port==1)hi=min(hi,1.35);
                    if(hi<=lo){finish(line,attached&&local?spans:all.get(port));continue;}
                    int count=max((int)ceil((hi-lo)/.16),s.toNext==null?2:s.toNext.subdivisions());
                    for(int j=0;j<=count;j++){
                        double d=j==count?hi:lo+(hi-lo)*j/count;
                        Vec3 p;
                        if(s.toNext!=null)p=s.toNext.at((h-d)/CrematorJet.STEP,d,port);
                        else p=JetSpan.point(w.origin(),w.direction(),s.ports,s.limit,d,port);
                        if(p!=null && attached && !local && d<4.2){
                            double end=min(4.2,max(.02,s.limit));
                            p=JetSpan.nozzle(tip,w.direction(),d,port).lerp(p,JetSpan.ease(min(1.35,end*.28),end,d));
                        }
                        if(p==null){finish(line,attached&&local?spans:all.get(port));continue;}
                        if(!line.isEmpty()){
                            var before=line.get(line.size()-1).position;double gap=before.distanceToSqr(p);
                            if(gap<1e-12)continue;
                            if((live||gap>.20)&&blocked(before,p))finish(line,attached&&local?spans:all.get(port));
                        }
                        line.add(new Knot(p,d));
                    }
                    if(hi<h-.000001)finish(line,attached&&local?spans:all.get(port));
                }
                finish(line,attached&&local?spans:all.get(port));
                for(var span:spans)inlets.add(new Inlet(port,span));
            }
        }
        if(!inlets.isEmpty())ReviewedCremator.captureTerrain();
        var cam=e.getCamera();var volume=new FlameVolume(eye,new Vec3(cam.getLookVector()),left,new Vec3(cam.getUpVector()),now);
        for(var line:all.get(0))volume.add(line);
        volume.draw(buffers);
        for(int pass=0;pass<2;pass++){
            var mat=ReviewedCremator.ribbonMaterial(pass);var out=buffers.getBuffer(mat);
            for(int port=0;port<2;port++)for(var line:all.get(port))flush(line,out,pose,eye,left,now,port,pass);
            buffers.endBatch(mat);
        }
    }
}
