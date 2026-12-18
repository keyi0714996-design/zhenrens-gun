package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.junran.gunworkshop.ThrowGesture;
import dev.junran.gunworkshop.WorkshopOptions;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** A short, fading cue. Contact with the ground ends the stroke without a decal. */
public final class ThrowGuide {
    private ThrowGuide(){}
    private static final double REBOUND_LENGTH=1.5;
    public record Path(List<Vec3> points,Vec3 bounce,Vec3 landing){}
    public static int range(){
        return WorkshopOptions.WORLD.isLoaded()&&WorkshopOptions.ALLOW_THROW_PATH.get()
                &&WorkshopOptions.SHOW_THROW_PATH.get()?Math.min(WorkshopOptions.THROW_PATH_BLOCKS.get(),
                WorkshopOptions.THROW_PREVIEW_LENGTH.get()):0;
    }
    public static Path preview(Player player,float partial){
        var mc=Minecraft.getInstance();
        if(!mc.options.getCameraType().isFirstPerson()||player!=mc.player||mc.getCameraEntity()!=player)return null;
        int limit=range();
        if(limit==0)return null;
        var motion=ThrowView.sample(player);
        if(motion==null||motion.release()>=0)return null;
        var choice=motion.choice();
        var point=player.getPosition(partial).add(0,ThrowGesture.originHeight(player,choice),0);
        // Interpolate the visual charge on the same clock as the palm. The server
        // still consumes discrete levels. Do not filter world-space contacts.
        var step=ThrowGesture.motionVector(player,choice).scale(ThrowView.previewLevel(player,motion,partial)/choice.level());
        var path=new ArrayList<Vec3>();path.add(point);
        Vec3 bounce=null,landing=null;
        double left=limit;
        for(int tick=0;tick<96&&left>.001;tick++){
            // SBW BounceProjectile, air only. Stop at fluid boundaries and unknown terrain.
            step=step.add(0,-.05f,0).scale(.98);
            double length=step.length();
            if(length<1e-6)continue;
            var end=point.add(step.scale(Math.min(1,left/length)));
            if(!player.level().hasChunkAt(net.minecraft.core.BlockPos.containing(end)))break;
            var hit=player.level().clip(new ClipContext(point,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,player));
            end=hit.getLocation();
            left-=point.distanceTo(end);path.add(end);point=end;
            if(hit.getType()==HitResult.Type.MISS)continue;
            if(!player.level().getFluidState(hit.getBlockPos()).isEmpty())break;
            var face=hit.getDirection();
            if(face==Direction.UP){landing=point;break;}
            if(bounce!=null||face==Direction.DOWN||left<.003)break;
            bounce=point;
            step=face.getAxis()==Direction.Axis.X?step.multiply(-.6,.8,.8):step.multiply(.8,.8,-.6);
            point=point.relative(face,.002);left=Math.min(left,REBOUND_LENGTH)-.002;
        }
        return new Path(path,bounce,landing);
    }
    static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||!mc.options.getCameraType().isFirstPerson()||mc.getCameraEntity()!=p
                ||e.getCamera()!=mc.gameRenderer.getMainCamera()||mc.options.hideGui||mc.screen!=null||range()==0
                ||p.isSpectator()||!p.isAlive()||!ThrowGesture.using(p)&&!ThrowView.caught(p))return;
        float pt=mc.getFrameTime();
        var hand=ThrowView.guideOrigin(p,pt);
        if(hand==null||hand.visibility()<=0||hand.position().z>=-.05f)return;
        var path=preview(p,pt);
        if(path==null||path.points.size()<2)return;
        var cam=e.getCamera();
        var buffers=mc.renderBuffers().bufferSource();var layer=RenderType.debugQuads();
        var ink=new Ink(buffers.getBuffer(layer),cam.getPosition(),new Vec3(cam.getLookVector()),
                new Vec3(cam.getLeftVector()).reverse(),new Vec3(cam.getUpVector()),
                Math.max(.05,Math.abs(e.getProjectionMatrix().m11()))*270,hand.visibility());
        int end=path.points.size()-1,turn=path.bounce==null?-1:path.points.indexOf(path.bounce);
        int contact=turn<0?end:turn;
        // Vanilla's hand lens is independent of the player's world FOV.
        var at=hand.position();
        double lens=mc.gameRenderer.getProjectionMatrix(70).m11()*270/-at.z;
        ink.fromHand(path.points,contact,ink.right.scale(at.x*lens).add(ink.up.scale(at.y*lens)),
                turn<0,turn<0&&path.landing==null);
        if(turn>=0){
            ink.rebound(path.points,turn,end);
            ink.bounce(path.bounce.subtract(ink.eye));
        }
        buffers.endBatch(layer);
    }
    // Camera-relative vertices, sized in 540p units. The world depth test still
    // clips the far side of the ribbon against visible terrain.
    private record Ink(VertexConsumer out,Vec3 eye,Vec3 front,Vec3 right,Vec3 up,double focus,float visibility){
        static final int RIM=0x20252b,CORE=0xffffff;
        void point(Vec3 p,int color,int alpha){
            out.vertex((float)p.x,(float)p.y,(float)p.z).color(color>>16,color>>8&255,color&255,Math.round(alpha*visibility)).endVertex();
        }
        void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,int opacity){
            point(a,color,opacity);point(b,color,opacity);point(c,color,opacity);point(d,color,opacity);
        }
        void stroke(Vec3 a,Vec3 b,double half,int color,int opacity){
            var side=a.cross(b).normalize().scale(half/focus);
            var u=side.scale(a.dot(front));var v=side.scale(b.dot(front));
            quad(a.add(u),b.add(v),b.subtract(v),a.subtract(u),color,opacity);
        }
        Vec3 screen(Vec3 p){
            return p.scale(focus/p.dot(front)).subtract(front.scale(focus));
        }
        // The eye-origin path projects to a vertical line when viewed head-on.
        // Rebase only the incoming stroke to the animated hand. Carry the sampled
        // height above the chord through the bend and pin the last vertex exactly.
        void fromHand(List<Vec3> path,int end,Vec3 origin,boolean fade,boolean truncated){
            var first=path.get(0).subtract(eye);var last=path.get(end).subtract(eye);
            double z=last.dot(front);
            if(z<.12||first.dot(front)>=z)return;
            var target=screen(last);
            double span=origin.distanceTo(target);
            double bend=Math.min(50,span*.165);
            double length=0,offset=0;
            for(int i=1;i<=end;i++)length+=path.get(i-1).distanceTo(path.get(i));
            // A distant point may project onto the same pixel as a nearby cut.
            // Only shorten an unfinished stroke. Never move a real contact.
            double missing=truncated?Math.max(0,1-length/6):0;
            double reach=1-missing*missing;
            for(int i=1;i<end;i++){
                Vec3 v=path.get(i).subtract(eye);
                double t=(v.dot(front)-first.dot(front))/(z-first.dot(front));
                offset=Math.max(offset,v.subtract(first.lerp(last,t)).y);
            }
            double lift=bend+Math.min(100,offset*focus/z);
            // Limit curvature as the hand crosses the centre, preventing a folded
            // ribbon when both endpoints are nearly on the same vertical.
            double lateral=Math.abs(target.subtract(origin).dot(right));
            Vec3 axis=up.scale(Math.min(Math.min(span*.45,lift),lateral*.65));
            int count=net.minecraft.util.Mth.clamp((int)(span/5),24,100);
            Vec3 previous=null,edge=null;
            for(int i=0;i<=count;i++){
                double fraction=(double)i/count,t=fraction*reach;
                double depth=Math.min(.38,z*.45)*(1-fraction)+z*fraction;
                var pos=origin.lerp(target,t).add(axis.scale(4*t*(1-t)));
                var center=i==count&&!truncated?last:front.add(pos.scale(1/focus)).scale(depth);
                var tangent=target.subtract(origin).add(axis.scale(4-8*t));
                var normal=front.cross(tangent).normalize().scale(depth/focus);
                if(i>0)strip(previous,center,edge,normal,(i-1d)/count,fraction,true,false,fade);
                edge=normal;previous=center;
            }
        }
        // Use projected arc length so a short return is legible at either FOV.
        // Keep the phase anchored at the wall across all physics samples.
        void rebound(List<Vec3> path,int begin,int end){
            Vec3 next=path.get(begin).subtract(eye);
            var last=path.get(end).subtract(eye);
            double span=last.dot(front)>.12&&next.dot(front)>.12?screen(last).distanceTo(screen(next)):32;
            double period=net.minecraft.util.Mth.clamp(span*.35,3.5,10);
            double gap=net.minecraft.util.Mth.clamp(span*.22,2.25,5);
            double dash=.59*period;
            double pixels=0;
            for(int i=begin;i<end;i++){
                Vec3 start=next;
                next=path.get(i+1).subtract(eye);
                Vec3 stop=next;
                double za=start.dot(front),zb=stop.dot(front);
                if(Math.max(za,zb)<.12)continue;
                if(za<.12){start=start.lerp(stop,(.12-za)/(zb-za));za=.12;}
                if(zb<.12){stop=stop.lerp(start,(.12-zb)/(za-zb));zb=.12;}
                double len=screen(stop).distanceTo(screen(start));
                if(len<1e-5)continue;
                double from=Math.max(0,gap-pixels);
                for(double d=from;d<len&&pixels+d<2048;){
                    double phase=(pixels+d-gap)%period;
                    if(phase>=dash){d+=period-phase+.00001;continue;}
                    double finish=Math.min(len,d+dash-phase);
                    double x=d/len,y=finish/len;
                    var a=start.lerp(stop,x*za/((1-x)*zb+x*za));
                    var b=start.lerp(stop,y*za/((1-y)*zb+y*za));
                    double tail=(i-begin+(x+y)*.5)/(end-begin);
                    int alpha=(int)(225*(1-.68*tail*tail));
                    stroke(a,b,1.65,RIM,alpha/2);
                    stroke(a.scale(.9998),b.scale(.9998),1.04,CORE,alpha);
                    d=finish+.00001;
                }
                pixels+=len;
            }
        }
        // Share the edges between successive sections. Fade across the width
        // instead of stacking translucent strokes that double-blend at the joins.
        void strip(Vec3 a,Vec3 b,Vec3 u,Vec3 v,double t,double f,boolean hand,boolean after,boolean clipped){
            double w=after?.68:hand?1.0+11*(1-t):1.25;
            double h=after?.68:hand?1.0+11*(1-f):1.25;
            double fade=after?1-t:clipped?net.minecraft.util.Mth.clamp((1-t)*3.3,0,1):1;
            double tail=after?1-f:clipped?net.minecraft.util.Mth.clamp((1-f)*3.3,0,1):1;
            int alpha=(int)(fade*(after?132:hand?72+96*t*t:162));
            int beta=(int)(tail*(after?132:hand?72+96*f*f:162));
            double rim=after?.58:.84;
            Vec3 left=a.subtract(u.scale(w+rim)),next=b.subtract(v.scale(h+rim));
            int l=0,r=0;
            for(int band=-1;band<=1;band++){
                Vec3 x=a.add(u.scale(band<0?rim-w:band==0?w-rim:w+rim));
                Vec3 y=b.add(v.scale(band<0?rim-h:band==0?h-rim:h+rim));
                int m=band==1?0:alpha,n=band==1?0:beta;
                point(left,CORE,l);point(next,CORE,r);point(y,CORE,n);point(x,CORE,m);
                left=x;next=y;l=m;r=n;
            }
        }
        void bounce(Vec3 p){
            if(p.dot(front)<.32)return;
            // Short depth bias against the hit face.
            var center=p.scale(.994);double scale=center.dot(front)/focus;
            var x=right.scale(scale);var y=up.scale(scale);
            var corners=new Vec3[]{center.add(y.scale(4)),center.add(x.scale(4)),
                    center.subtract(y.scale(4)),center.subtract(x.scale(4))};
            for(int k=0;k<4;k++){
                var a=corners[k];var b=corners[(k+1)%4];
                quad(a,b,center,center,CORE,235);
                stroke(a,b,.68,RIM,194);
            }
        }
    }
}
