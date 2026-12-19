package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.junran.forge.PacketDistributor;
import dev.junran.gunworkshop.BallisticTrace;
import dev.junran.gunworkshop.BlockHoles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import java.util.*;
import static dev.junran.gunworkshop.BallisticTrace.*;

public final class FlightViewer extends Screen {
    private static final int HISTORY=24, TRAIL_TICKS=200;
    private record Trail(BallisticTrace trace,long received){}
    private static final List<Trail> shots=new ArrayList<>();
    private static int selected,contact;
    private static boolean visible=true,pinned;
    private static List<Sample> contacts=List.of();
    private final Screen parent;
    private Button record,show,mode,clear,older,newer,prev,next;
    private int left,span,top;

    static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(FlightViewer::draw);
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e)->reset());
        bus.addListener((LevelEvent.Unload e)->{if(e.getLevel().isClientSide())reset();});
    }
    private static void reset(){shots.clear();select(0);visible=true;pinned=false;}
    private static BallisticTrace shot(){return shots.isEmpty()?null:shots.get(selected).trace();}
    private static void select(int index){
        selected=Math.max(0,Math.min(index,shots.size()-1));contact=0;
        contacts=shots.isEmpty()?List.of():shot().points().stream().filter(p->p.contact()!=null).toList();
    }
    public static void receive(BallisticTrace t){
        var mc=Minecraft.getInstance();
        if(mc.level==null||!mc.level.dimension().location().equals(t.dimension()))return;
        shots.add(new Trail(t,mc.level.getGameTime()));
        if(shots.size()>HISTORY){
            shots.remove(pinned&&selected==0?1:0);
            if(selected>0)selected--;
        }
        if(!pinned||shots.size()==1)select(shots.size()-1);
        if(mc.screen instanceof FlightViewer viewer)viewer.refresh();
    }
    FlightViewer(Screen parent){super(Component.translatable("junran.link.recorder"));this.parent=parent;}
    private static Component tr(String key,Object... args){return Component.translatable("junran.flight."+key,args);}
    private static String fmt(double x){return String.format(Locale.ROOT,"%.2f",x);}
    private static Component toggle(String key,boolean on){return tr(key,Component.translatable(on?"options.on":"options.off"));}
    private static boolean recording(){return (LinkProvider.holeFlags()&32)!=0;}
    private Button button(int x,int y,int w,Component name,Runnable action){
        return addRenderableWidget(Button.builder(name,b->{action.run();refresh();}).bounds(x,y,w,20).build());
    }
    protected void init(){
        span=Math.min(width-16,372);left=(width-span)/2;top=Math.max(2,(height-212)/2);
        int half=span/2;
        record=button(left,top+16,half-2,Component.empty(),()->PacketDistributor.sendToServer(new BlockHoles.Request(recording()?2:3)));
        show=button(left+half+2,top+16,half-2,Component.empty(),()->visible=!visible);
        older=button(left,top+42,26,Component.literal("‹"),()->{pinned=true;select(selected-1);});
        newer=button(left+span-26,top+42,26,Component.literal("›"),()->{pinned=true;select(selected+1);});
        prev=button(left,top+95,26,Component.literal("‹"),()->contact--);
        next=button(left+span-26,top+95,26,Component.literal("›"),()->contact++);
        int third=span/3;
        clear=button(left,top+190,third-2,tr("clear"),()->{shots.clear();select(0);pinned=false;});
        mode=button(left+third+1,top+190,third-2,Component.empty(),()->{
            pinned=!pinned;if(!pinned)select(shots.size()-1);
        });
        button(left+2*third+2,top+190,span-2*third-2,Component.translatable("gui.back"),this::onClose);
        refresh();
    }
    public void tick(){refresh();}
    private void refresh(){
        record.active=LinkProvider.canEditImpact();
        mode.setMessage(tr(pinned?"pinned":"trails"));
        record.setMessage(toggle("record",recording()));show.setMessage(toggle("show",visible));
        clear.active=!shots.isEmpty();older.active=selected>0;newer.active=selected+1<shots.size();
        prev.active=contact>0;next.active=contact+1<contacts.size();
    }
    public void onClose(){minecraft.setScreen(parent);}
    public boolean isPauseScreen(){return false;}
    private void row(GuiGraphics g,int y,Component text,int color,int pad){
        g.drawCenteredString(font,font.plainSubstrByWidth(text.getString(),span-pad),width/2,top+y,color);
    }
    private static int color(Kind k){
        return switch(k){case BOUNCE->0xffad45;case PASS->0x4ae7c4;case ENTITY->0xff7272;case BLOCK->0xebeff6;};
    }
    public void render(GuiGraphics g,int x,int y,float pt){
        super.render(g,x,y,pt);
        row(g,2,title,0xffffff,0);
        var s=shot();
        if(s==null){
            row(g,79,tr(recording()?"waiting":"start"),0xffffff,0);
            row(g,122,tr("limit",HISTORY),0xb1bfd1,0);
            return;
        }
        var end=s.points().get(s.points().size()-1);
        row(g,48,tr("shot",selected+1,shots.size(),fmt(s.distance()),end.tick()),0x99dfff,58);
        row(g,67,Component.literal(s.gun().isEmpty()?"—":s.gun()),0xffffff,0);
        row(g,80,Component.literal(s.ammo().isEmpty()?"—":s.ammo()),0xb1bfd1,0);
        var sample=contacts.isEmpty()?end:contacts.get(contact);
        var c=sample.contact();
        if(c==null)row(g,101,tr("noHit"),0xb1bfd1,58);
        else{
            row(g,101,tr("hit",contact+1,contacts.size(),tr(c.kind().name()),sample.tick()),color(c.kind()),58);
            String angle=c.angle()<0?"":"  ·  "+fmt(c.angle())+"°";
            row(g,120,Component.literal(c.target()+angle),0xffffff,0);
            String speed=fmt(c.speed()),damage=fmt(c.damage());
            if(c.redirected()){speed+=" → "+fmt(c.afterSpeed());damage+=" → "+fmt(c.afterDamage());}
            row(g,134,tr("speed",speed,damage),0xffffff,0);
        }
        var v=sample.position();
        row(g,149,Component.literal("X "+fmt(v.x)+"    Y "+fmt(v.y)+"    Z "+fmt(v.z)),0xb1bfd1,0);
        var impact=c==null?null:c.impact();
        if(impact!=null){
            var text=tr(impact.limit()>0?"limitAngle":"noBounce",tr(c.material().name()),fmt(impact.limit()));
            row(g,162,text.copy().append("  ·  ").append(tr("resistance",fmt(impact.resistance()))),0xb1bfd1,0);
        }else if(c!=null&&c.material()!=null)row(g,162,tr(c.material().name()),0xb1bfd1,0);
        if(impact!=null&&!s.truncated())row(g,176,tr("budget",fmt(impact.power()),(int)impact.radiusPercent(),fmt(impact.before()),fmt(impact.after())),0x8be3cf,0);
        else row(g,176,s.truncated()?tr("cut"):tr("note"),s.truncated()?0xffad45:0xb1bfd1,0);
    }

    private static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES||!visible||shots.isEmpty()||CrematorPlume.shadow())return;
        var mc=Minecraft.getInstance();var s=shot();
        if(mc.level==null||mc.options.hideGui||mc.gameRenderer.getMainCamera()!=e.getCamera()
                ||!mc.level.dimension().location().equals(s.dimension()))return;
        var cam=e.getCamera();var buffers=mc.renderBuffers().bufferSource();var layer=RenderType.debugQuads();
        long now=mc.level.getGameTime();
        if(!pinned&&now-shots.get(shots.size()-1).received()>=TRAIL_TICKS)return;
        var buffer=buffers.getBuffer(layer);
        var forward=new Vec3(cam.getLookVector());var left=new Vec3(cam.getLeftVector());var up=new Vec3(cam.getUpVector());
        double focus=Math.max(.05,Math.abs(e.getProjectionMatrix().m11()))*270;
        for(var trail:shots){
            boolean chosen=trail.trace()==s;
            if(pinned&&!chosen)continue;
            long remaining=TRAIL_TICKS-(now-trail.received());
            if(!pinned&&remaining<=0)continue;
            int alpha=pinned?230:(int)((chosen?230:175)*Math.min(1.,remaining/80.));
            drawPath(trail.trace(),cam.getPosition(),new Ink(buffer,e.getPoseStack().last().pose(),forward,left,up,focus,alpha),chosen);
        }
        buffers.endBatch(layer);
    }
    private static void drawPath(BallisticTrace s,Vec3 eye,Ink ink,boolean chosen){
        Vec3 prev=null;int tint=0x72ceff;
        for(var sample:s.points()){
            Vec3 here=sample.position().subtract(eye);
            if(prev!=null)ink.stroke(prev,here,tint);
            var c=sample.contact();
            if(c!=null){
                if(c.redirected())tint=color(c.kind());
                ink.mark(here,color(c.kind()),chosen&&!contacts.isEmpty()&&sample==contacts.get(contact)?5:3);
            }else if(prev==null||sample==s.points().get(s.points().size()-1))ink.mark(here,tint,2);
            prev=here;
        }
    }
    private record Ink(VertexConsumer out,org.joml.Matrix4f view,Vec3 forward,Vec3 left,Vec3 up,double focus,int alpha){
        void point(Vec3 p,int rgb){
            out.vertex(view,(float)p.x,(float)p.y,(float)p.z).color(rgb>>16,rgb>>8&255,rgb&255,alpha).endVertex();
        }
        void stroke(Vec3 a,Vec3 b,int rgb){
            double x=a.dot(forward),y=b.dot(forward);
            if(Math.max(x,y)<.1)return;
            if(x<.1){a=a.lerp(b,(.1-x)/(y-x));x=.1;}
            if(y<.1){b=b.lerp(a,(.1-y)/(x-y));y=.1;}
            Vec3 cross=a.cross(b);
            if(cross.lengthSqr()<1.e-12){mark(x<y?a:b,rgb,1.2);return;}
            Vec3 side=cross.scale(1.1/(focus*cross.length()));
            Vec3 u=side.scale(x),v=side.scale(y);
            point(a.add(u),rgb);point(b.add(v),rgb);point(b.subtract(v),rgb);point(a.subtract(u),rgb);
        }
        void mark(Vec3 p,int rgb,double size){
            double z=p.dot(forward);if(z<.1)return;
            p=p.scale(1-Math.min(.002,.008/z));
            var x=left.scale(size*z/focus);var y=up.scale(size*z/focus);
            point(p.add(y),rgb);point(p.subtract(x),rgb);point(p.subtract(y),rgb);point(p.add(x),rgb);
        }
    }
}
