package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.init.ModKeyMappings;
import com.atsuishio.superbwarfare.config.server.MiscConfig;
import dev.junran.gunworkshop.BallisticShields;
import dev.junran.gunworkshop.LiveThrow;
import dev.junran.gunworkshop.WorkshopOptions;
import com.atsuishio.superbwarfare.entity.projectile.FastThrowableProjectile;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import dev.junran.gunworkshop.ThrowGesture.Choice;
import dev.junran.projectiles.client.*;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.client.event.*;
import net.minecraftforge.common.MinecraftForge;
import dev.junran.forge.PacketDistributor;
import org.joml.*;
import static dev.junran.gunworkshop.ThrowGesture.*;

public final class ThrowView {
    private ThrowView(){}
    private static int hintUntil,pendingUntil,sent;
    private static final WeakHashMap<LivingEntity,Motion> motions=new WeakHashMap<>();
    // The last item can leave the inventory before the world model is visible.
    // Keep only the visual stack for that gesture, never an inventory slot.
    private static final WeakHashMap<LivingEntity,ItemStack> visuals=new WeakHashMap<>();
    // Sample on the actor's clock so drawing the two hands and the world in one frame
    // cannot advance the blend three times. A new scroll starts at the current value.
    private record Intensity(float since,float from,float to){
        float at(float now){return Mth.lerp(ease((now-since)/3f),from,to);}
    }
    private static final WeakHashMap<LivingEntity,Intensity> strengths=new WeakHashMap<>();
    private static void remember(LivingEntity actor,Motion next){
        var old=motions.put(actor,next);
        float target=(next.choice().level()-1)/9f;
        var value=strengths.get(actor);
        boolean same=old!=null&&old.hand()==next.hand()&&old.start()==next.start()&&old.release()<0;
        if(!same){
            visuals.remove(actor);
            if(next.carried()==0&&next.release()<0&&next.choice().mode()==TOSS)
                visuals.put(actor,actor.getItemInHand(next.hand()).copyWithCount(1));
        }
        if(same&&value!=null&&value.to==target)return;
        float now=actor.tickCount+Minecraft.getInstance().getFrameTime();
        float from=target;
        if(same&&value!=null){
            float age=old.age(actor,now-actor.tickCount)-(old.carried()>0?8:0);
            from=java.lang.Math.min(value.at(now),(1+.5f*age)/9f);
        }
        strengths.put(actor,new Intensity(now,from,target));
    }
    private static boolean preferThrow,wasDown,waitUp,left;
    private static int initialLevel(){return WorkshopOptions.MANUAL_THROW.get()?2:10;}
    private static LocalPlayer owner;
    private static boolean pair(LivingEntity p){var h=hand(p);return h!=null&&BallisticShields.isShield(p.getItemInHand(other(h)));}
    public static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST,(net.minecraftforge.event.TickEvent.ClientTickEvent e)->{if(e.phase==net.minecraftforge.event.TickEvent.Phase.START)keys(Minecraft.getInstance());});
        // Close the view on the local use edge. The server acknowledgement may arrive
        // several frames later and accounts for the cost, not another animation.
        bus.addListener(EventPriority.LOWEST,(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Stop e)->{
            if(!(e.getEntity() instanceof LocalPlayer player)||!using(player))return;
            var motion=motions.get(player);
            if(motion!=null&&motion.carried()==0&&motion.release()<0&&motion.hand()==player.getUsedItemHand())
                motions.put(player,new Motion(motion.hand(),charged(motion.choice(),player.getTicksUsingItem()),player.tickCount,0,motion.start()));
        });
        bus.addListener(EventPriority.HIGHEST,(InputEvent.MouseScrollingEvent e)->{
            var mc=Minecraft.getInstance();var p=mc.player;
            if(mc.screen!=null||p==null||(!using(p)&&!caught(p))||e.getScrollDelta()==0)return;
            e.setCanceled(true);
            var hold=sample(p);
            if(hold==null||hold.release()>=0||hold.carried()>0&&sent==hold.carried())return;
            int ticks=hold.carried()>0?p.tickCount-hold.start():p.getTicksUsingItem();
            int next=adjustLevel(hold.choice().level(),ticks,e.getScrollDelta()>0?1:-1);
            if(next==hold.choice().level())return;
            var choice=new Choice(hold.choice().mode(),next);
            remember(p,new Motion(hold.hand(),choice,-1,hold.carried(),hold.start()));
            if(hold.carried()==0)PacketDistributor.sendToServer(choice);
        });
        bus.addListener(EventPriority.HIGHEST,ThrowView::first);
        bus.addListener(ThrowView::hud);
        bus.addListener(ThrowView::crosshair);
        bus.addListener(ThrowView::meter);
        bus.addListener(ThrowGuide::render);
    }
    private static void keys(Minecraft mc){
        var p=mc.player;
        if(owner!=p){owner=p;left=preferThrow=wasDown=waitUp=false;hintUntil=pendingUntil=sent=0;motions.clear();strengths.clear();visuals.clear();}
        boolean r=ModKeyMappings.RELOAD.isDown();boolean pressed=r&&!wasDown;wasDown=r;
        if(p==null)return;
        motions.keySet().removeIf(actor->actor.isRemoved()||actor.level()!=p.level());
        visuals.keySet().removeIf(actor->{
            var m=motions.get(actor);
            return m==null||!actor.isAlive()||(m.release()>=0?actor.tickCount-m.release()>=3:
                    actor.tickCount-m.start()>4&&!using(actor));
        });
        if(!using(p))left=false;
        var hold=motions.get(p);
        if(hold!=null&&hold.carried()>0){
            if(sent!=hold.carried()&&(!mc.options.keyUse.isDown()||mc.screen!=null||ParkourBridge.active(p))){
                sent=hold.carried();
                PacketDistributor.sendToServer(new LiveThrow.Control(sent,mc.screen!=null||ParkourBridge.active(p)?LiveThrow.DROP:LiveThrow.RETURN,hold.choice().level()));
            }
            return;
        }
        if(!mc.options.keyUse.isDown()&&!mc.options.keyAttack.isDown())waitUp=false;
        if(mc.screen!=null||mc.gameMode==null||p.isSpectator()||!pair(p))return;
        if(pressed&&!using(p)){
            if(BallisticShields.isShield(p.getUseItem()))mc.gameMode.releaseUsingItem(p);
            preferThrow=!preferThrow;hintUntil=p.tickCount+22;
            waitUp=mc.options.keyUse.isDown()||mc.options.keyAttack.isDown();
        }
    }
    public static boolean leftHeld(Minecraft mc){return left&&mc.player!=null&&using(mc.player);}
    public static boolean capturesAttack(Minecraft mc){
        var p=mc.player;
        return p!=null&&!p.isSpectator()&&!p.isPassenger()&&mc.screen==null&&(caught(p)||hand(p)!=null&&(waitUp||preferThrow||!pair(p)));
    }
    public static boolean use(Minecraft mc,boolean attack){
        var p=mc.player;
        if(p==null||p.isSpectator()||p.isPassenger()||mc.screen!=null||mc.gameMode==null)return false;
        if(caught(p)||waitUp||p.tickCount<pendingUntil)return true;
        if(!attack&&!p.isUsingItem()&&!waitUp&&!ParkourBridge.active(p)){
            var b=LiveThrow.target(p);
            if(b!=null){
                pendingUntil=p.tickCount+6;
                PacketDistributor.sendToServer(new LiveThrow.Control(b.getId(),LiveThrow.TAKE,initialLevel()));return true;
            }
        }
        var h=hand(p);if(h==null)return false;
        boolean guard=pair(p)&&!preferThrow;
        if(guard&&attack)return false;
        if(p.isUsingItem()||mc.gameMode.isDestroying()||ParkourBridge.active(p))return true;
        if(guard){
            if(BallisticShields.canRaise(p,other(h)))mc.gameMode.useItem(p,other(h));
            return true;
        }
        if(!ready(p))return true;
        int mode=attack||fixed(p.getItemInHand(h))?THROW:TOSS;
        mc.gameMode.useItem(p,h);
        if(using(p)){left=attack;send(p,mode);}
        return true;
    }
    private static void send(LocalPlayer p,int mode){
        var c=new Choice(mode,initialLevel());
        int start=p.tickCount-p.getTicksUsingItem();
        remember(p,new Motion(p.getUsedItemHand(),c,-1,0,start));
        PacketDistributor.sendToServer(c);
    }
    public static void sync(LivingEntity p,boolean off,Choice choice,boolean released,int carried){
        if(p instanceof LocalPlayer lp){
            if(released){
                SharedStamina.thrown(lp,choice.mode(),choice.level());
                var before=motions.get(p);
                if(before!=null&&before.carried()==0&&(before.release()>=0||using(p)))return;
            }
            if(!released&&carried==0)return;
            pendingUntil=sent=0;
            if(carried<0&&caught(p))waitUp=true;
        }
        if(carried<0){motions.remove(p);strengths.remove(p);return;}
        var h=off?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        var prior=motions.get(p);
        int start=prior!=null&&prior.hand()==h&&prior.release()<0&&prior.carried()==0?prior.start():p.tickCount-(released?12:0);
        remember(p,new Motion(h,choice,released?p.tickCount:-1,carried,start));
    }
    public static boolean caught(LivingEntity p){var m=motions.get(p);return m!=null&&m.carried()>0;}
    public static boolean attached(Entity e){
        if(!(e instanceof FastThrowableProjectile))return false;
        for(var entry:motions.entrySet())if(entry.getValue().carried()==e.getId()&&entry.getKey().isAlive()&&entry.getKey().level()==e.level())return true;
        return false;
    }
    public static Motion sample(LivingEntity p){
        var m=motions.get(p);
        if(m!=null&&m.carried()>0)return p.isAlive()?current(m,p.tickCount-m.start()):null;
        if(using(p))return current(m!=null&&m.release()<0?m:new Motion(p.getUsedItemHand(),new Choice(THROW,10),-1,0,p.tickCount),p.getTicksUsingItem());
        return m!=null&&m.recovering(p)&&!ParkourBridge.active(p)?m:null;
    }
    private static Motion current(Motion m,int ticks){
        var c=charged(m.choice(),ticks);
        return c.level()==m.choice().level()?m:new Motion(m.hand(),c,m.release(),m.carried(),m.start());
    }
    public static boolean active(LivingEntity p){return sample(p)!=null;}
    static float previewLevel(LivingEntity p,Motion motion,float pt){
        var strength=strengths.get(p);
        if(strength==null||strength.to()<1||motion.choice().level()==10)return motion.choice().level();
        float age=motion.age(p,pt)-(motion.carried()>0?8:0);
        float ceiling=1+9*strength.at(p.tickCount+pt);
        return Mth.clamp(java.lang.Math.min(ceiling,2+.5f*age),1,10);
    }
    private static void hud(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||p.tickCount>=hintUntil||mc.options.hideGui||mc.screen!=null||active(p)||!pair(p))return;
        var g=e.getGuiGraphics();
        g.drawCenteredString(mc.font,"["+ModKeyMappings.RELOAD.getTranslatedKeyMessage().getString()+"] "+(preferThrow?"投掷":"举盾"),g.guiWidth()/2,g.guiHeight()-71,0xffeeeeee);
    }
    private static void crosshair(RenderGuiOverlayEvent.Pre e){
        if(!VanillaGuiOverlay.CROSSHAIR.id().equals(e.getOverlay().id()))return;
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||mc.getCameraEntity()!=p||p.isSpectator()||!p.isAlive()||p.isPassenger()
                ||mc.screen!=null||mc.options.hideGui)return;
        if(!using(p)&&!caught(p)){
            // Empty centre at rest. Leave the ordinary HUD alone for shields and other items.
            if(!p.isUsingItem()&&ready(p)&&(!pair(p)||preferThrow))e.setCanceled(true);
            return;
        }
        e.setCanceled(true);
        var motion=sample(p);
        if(motion==null||motion.release()>=0||MiscConfig.HIDE_COMBAT_HUD.get())return;
        var g=e.getGuiGraphics();
        var pose=g.pose();pose.pushPose();
        try{
            // Design in 720p screen units. Rotate both axes to keep the quad winding.
            float unit=java.lang.Math.max(g.guiHeight()/720f,.8f/(float)mc.getWindow().getGuiScale());
            if(motion.choice().mode()==TOSS)unit=-unit;
            pose.translate(g.guiWidth()*.5f,g.guiHeight()*.5f,0);
            pose.scale(unit,unit,1);
            var mat=pose.last().pose();
            var out=g.bufferSource().getBuffer(RenderType.gui());
            float y=-Mth.sqrt(26*26-18*18);
            for(int x=-16;x<=18;x+=2){
                float next=-Mth.sqrt(26*26-x*x);
                stroke(out,mat,x-2,y,x,next);
                y=next;
            }
            stroke(out,mat,-4,2,0,-2);
            stroke(out,mat,0,-2,4,2);
        }finally{pose.popPose();}
    }
    // Fade the two edges of each segment rather than snapping thin curves to GUI pixels.
    private static void stroke(VertexConsumer out,Matrix4f m,float x,float y,float u,float v){
        for(int i=-1;i<=1;i++){
            float a=i-.5f,b=i+.5f;
            int top=i<0?0x00ffffff:0xfaffffff,bottom=i>0?0x00ffffff:0xfaffffff;
            out.vertex(m,x,y+a,0).color(top).endVertex();
            out.vertex(m,x,y+b,0).color(bottom).endVertex();
            out.vertex(m,u,v+b,0).color(bottom).endVertex();
            out.vertex(m,u,v+a,0).color(top).endVertex();
        }
    }
    private static final ResourceLocation TRACK=new ResourceLocation("hud/experience_bar_background");
    private static final ResourceLocation FILL=new ResourceLocation("hud/experience_bar_progress");
    private static void meter(RenderGuiOverlayEvent.Pre e){
        if(!e.getOverlay().id().equals(VanillaGuiOverlay.EXPERIENCE_BAR.id()))return;
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||p.isSpectator()||mc.options.hideGui||!using(p)&&!caught(p))return;
        e.setCanceled(true);
        var g=e.getGuiGraphics();int x=g.guiWidth()/2-91,y=g.guiHeight()-29;
        // Same atlas sprites and clipping as Gui.renderExperienceBar, including resource packs.
        var active=sample(p);if(active==null)return;
        int width=java.lang.Math.min(182,(int)(183*previewLevel(p,active,mc.getFrameTime())/10));
        var old=RenderSystem.getShaderColor().clone();
        RenderSystem.enableBlend();
        try{
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1);
            g.blit(new ResourceLocation("textures/gui/icons.png"),x,y,0,64,182,5);
            RenderSystem.setShaderColor(1,.54f,.16f,1);
            g.blit(new ResourceLocation("textures/gui/icons.png"),x,y,0,69,width,5);
            // Shader color is clamped to 1. Add red through the same sprite to retain the pixel shading.
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ZERO,GlStateManager.DestFactor.ONE);
            RenderSystem.setShaderColor(.80f,0,0,1);
            g.blit(new ResourceLocation("textures/gui/icons.png"),x,y,0,69,width,5);
        }finally{
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(old[0],old[1],old[2],old[3]);
            RenderSystem.disableBlend();
        }
    }
    private record Frame(HumanoidArm side,float weight,float ready,float swing,float grip,float pull,float reach,float age,float turn,float power){}
    private static float ease(float t){return (float)Mth.smoothstep(Mth.clamp(t,0,1));}
    private static Frame frame(LivingEntity p,Motion m,float pt){
        float time=m.release()<0?0:p.tickCount-m.release()+pt;
        boolean held=m.release()<0;
        float age=held?m.age(p,pt):java.lang.Math.max(0,m.release()-m.start())+time;
        boolean lowArc=m.choice().mode()==TOSS;
        float weight=ease(age/2.6f)*(1-ease((time-(lowArc?4.4f:3.7f))/(lowArc?2.6f:3.3f)));
        boolean help=m.carried()==0&&!fixed(p.getItemInHand(m.hand()));
        float pull=ease((age-3.6f)/3.6f);
        // A contact beat, a separate lateral beat and only then the raised silhouette.
        float reach=m.choice().mode()==THROW&&!BallisticShields.isShield(p.getItemInHand(other(m.hand())))
                ?ease((age-6.5f)/4)*(1-ease(time/3.4f)):0;
        float ready=ease(((held?age:age-time)-6.25f)/5);
        var strength=strengths.get(p);
        float power=(m.choice().level()-1)/9f;
        if(held&&strength!=null)power=java.lang.Math.min(strength.at(p.tickCount+pt),(1+.5f*(age-(m.carried()>0?8:0)))/9f);
        if(lowArc){
            ready=ease(((held?age:age-time)-5.75f)/4.5f);
            if(!held)ready=Mth.lerp(ease(time/1.3f),ready,1);
        }
        return new Frame(ShieldCarry.arm(p,m.hand()),weight,ready,lowArc?ease((time-.1f)/4.5f):ease(time/3.9f),
                help?weight*(1-ease((age-9.3f)/5.2f))*(1-ease(time/3f)):0,pull,reach,age,ease(time/3.05f),power);
    }
    public static boolean owns(LivingEntity p,HumanoidArm side){
        var m=sample(p);return m!=null&&side==ShieldCarry.arm(p,m.hand());
    }
    // Model coordinates are left / down / back. Both elbows solve against the animated
    // shoulder line, with the hands trailing the chest during the release.
    public static void pose(LivingEntity p,PlayerModel<?> model,PlayerArmRig rig,float pt){
        var m=sample(p);if(m==null)return;
        var f=frame(p,m,pt);
        int s=f.side==HumanoidArm.RIGHT?-1:1;
        boolean high=m.choice().mode()==THROW;
        var gait=TacticalBody.crawlArms(p,pt)?TacticalBody.begin(p,model,pt):null;
        float low=gait==null?0:gait.low();
        float ground=(float)Mth.smoothstep(low);
        float view=p.getViewXRot(pt)*Mth.DEG_TO_RAD;
        if(gait!=null)model.head.xRot=Mth.clamp(view,-.4f,.2f)-low*Mth.HALF_PI;
        float pitch=Mth.clamp(view,-.75f,.75f),yaw=Mth.clamp(model.head.yRot,-.68f,.68f);
        float size=.45f+.55f*f.power;
        float arc=4*f.swing*(1-f.swing)*size;
        float twist=Mth.lerp(f.turn,(high?.52f:.24f)*f.ready,high?-.42f:-.23f)*size;
        model.body.yRot=Mth.lerp(f.weight,model.body.yRot,(-s*twist+.33f*yaw)*(1-.77f*ground));
        model.body.zRot+=s*f.weight*size*(.072f*f.ready-.15f*f.turn)*(1-.65f*ground);
        model.body.xRot+=f.weight*size*((high?-.065f:.068f)*f.ready+.15f*f.turn)*(1-ground);
        model.jacket.copyFrom(model.body);
        var torso=new Quaternionf().rotationZYX(model.body.zRot,model.body.yRot,model.body.xRot);
        var start=new Vector3f(2.35f*s,3.1f,-7.8f);
        var wind=high?new Vector3f(6*s,-1,-3).lerp(new Vector3f(8*s,-4.3f,2.55f),f.power)
                :new Vector3f(5.8f*s,9.85f,-3).lerp(new Vector3f(6.7f*s,11.65f,2.3f),f.power);
        var end=high?new Vector3f(3*s,2,-8).lerp(new Vector3f(1.75f*s,3.7f,-11.3f),f.power)
                :new Vector3f(4.8f*s,-1.3f,-8).lerp(new Vector3f(4.1f*s,-5.75f,-8.4f),f.power);
        var palm=start.lerp(wind,f.ready).lerp(end,f.swing);
        palm.add(s*arc*1.8f,(high?-5.5f:2.55f)*arc,(high?-3.25f:-6.55f)*arc);
        var support=new Vector3f(-s*6,10,-3.7f).lerp(new Vector3f(-s*(1.8f+3.85f*f.pull),1.1f-f.pull,-7.85f),f.grip)
                .lerp(new Vector3f(-s*4.4f,1.4f,-8.5f-3.6f*f.power),f.reach);
        var look=new Quaternionf().rotateY(.58f*yaw).rotateX(.58f*pitch);
        for(boolean leftSide:new boolean[]{false,true}){
            int sign=leftSide?1:-1;
            var skin=leftSide?model.leftArm:model.rightArm;
            var base=new Vector3f(skin.x,skin.y,skin.z);
            var root=new Vector3f(sign*java.lang.Math.abs(skin.x),skin.y-model.body.y,0).rotate(torso)
                    .add(model.body.x,model.body.y,model.body.z);
            var idle=new Vector3f(0,9.95f,0).rotate(new Quaternionf().rotationZYX(skin.zRot,skin.yRot,skin.xRot)).add(base);
            var target=(sign==s?palm:support).rotate(look).add(model.body.x,model.body.y,model.body.z);
            var pole=new Vector3f(sign*.85f,.88f,.42f);
            if(sign==s&&high)pole.lerp(new Vector3f(sign, .1f, .86f),f.ready*(1-f.swing));
            var wrist=idle.lerp(target,f.weight);
            var shoulder=base.lerp(root,f.weight);
            if(gait!=null){
                // Start and finish on the same moving contacts as TacticalBody.plain.
                // In the prone frame -Y is forward, +Z is up. Never blend from the
                // vanilla swimming stroke, even on the last recovery frame.
                float lateral=.92f*sign*gait.cross()+.68f*gait.left()-.85f*gait.pivot();
                boolean busy=!p.getItemInHand(p.getMainArm()==(leftSide?HumanoidArm.LEFT:HumanoidArm.RIGHT)
                        ?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND).isEmpty();
                var rest=busy?new Vector3f(sign*5.7f+.6f*lateral,-6.05f-.78f*sign*gait.shift(),-.45f+.35f*sign*gait.step())
                        :new Vector3f(sign*5.4f+lateral,-5.4f-1.75f*sign*gait.shift(),-2.2f+java.lang.Math.max(0,sign*gait.step()));
                var contact=new Vector3f(sign*2.25f,-6.2f,-1.0f);
                if(sign==s){
                    var set=high?new Vector3f(sign*(6.1f+1.6f*f.power),-3+3*f.power,2.5f+2.4f*f.power)
                            :new Vector3f(sign*(6.3f+1.1f*f.power),-2+4.5f*f.power,-1.25f);
                    contact.lerp(set,f.ready).lerp(new Vector3f(sign*5.1f,-6.2f-1.65f*f.power,
                            (high?.5f:1.7f)+1.8f*f.power-1.6f*pitch),f.swing);
                    contact.add(sign*1.45f*arc,high?0:-2.2f*arc,(high?2.25f:-.65f)*arc);
                }else{
                    contact.x+=sign*3.35f*f.pull;
                    contact.lerp(new Vector3f(sign*5.9f,-5.65f,-2.05f),1-f.grip);
                }
                wrist.lerp(rest.lerp(contact,f.weight),ground);
                shoulder.lerp(new Vector3f(sign*5.5f,2,0).lerp(root,f.weight),ground);
                pole.lerp(new Vector3f(sign,.35f,sign==s?.12f:-.21f),ground);
            }
            rig.carry(leftSide,shoulder,wrist,pole,model);
            skin.setPos(base.x,base.y,base.z);
        }
        model.leftSleeve.copyFrom(model.leftArm);model.rightSleeve.copyFrom(model.rightArm);
        if(gait!=null)TacticalBody.groundCarry(model,rig,gait);
        ShieldCarry.followThrow(p,rig,other(m.hand()));
    }
    private static ItemStack stack(LivingEntity p,Motion m){
        if(m.release()>=0&&m.carried()==0&&p.tickCount-m.release()<3&&visuals.containsKey(p))return visuals.get(p);
        if(m.carried()<=0)return p.getItemInHand(m.hand());
        return p.level().getEntity(m.carried()) instanceof FastThrowableProjectile b?b.getItem():ItemStack.EMPTY;
    }
    private static Vector3f palm(net.minecraft.client.model.ArmedModel arms,HumanoidArm side){
        if(arms instanceof PlayerArmRig.Holder holder&&holder.workshop$arms()!=null){
            var joint=holder.workshop$arms().joint(side==HumanoidArm.LEFT);
            if(joint!=null)return new Vector3f(joint.palm()).div(16);
        }
        var hand=new PoseStack();arms.translateToHand(side,hand);
        return hand.last().pose().transformPosition(new Vector3f(0,.62f,0));
    }
    public static void world(LivingEntity p,net.minecraft.client.model.ArmedModel arms,PoseStack pose,MultiBufferSource buffers,int light,float pt){
        var m=sample(p);if(m==null||m.release()>=0&&!upswing(p,m,pt))return;
        var f=frame(p,m,pt);
        int s=f.side==HumanoidArm.RIGHT?1:-1;
        var turn=new Quaternionf();
        if(p instanceof net.minecraft.world.entity.player.Player actor&&arms instanceof PlayerModel<?> model&&TacticalBody.crawlArms(actor,pt))
            turn.rotationZYX(model.body.zRot,model.body.yRot,model.body.xRot).rotateX(-Mth.HALF_PI*actor.getSwimAmount(pt));
        var grip=palm(arms,f.side).add(new Vector3f(s*.064f,-.076f,-.073f).rotate(turn));
        var orientation=new Quaternionf(turn).rotateZ(s*(.22f+.25f*f.ready)).rotateX(Mth.PI-.21f);
        Vector3f helper=null;
        if(m.release()<0&&m.carried()==0&&f.age<17.5f){
            var shield=ShieldCarry.frame(p);
            helper=(shield!=null&&shield.arm()!=f.side?new Vector3f(shield.palm()).div(16):
                    palm(arms,f.side.getOpposite())).add(new Vector3f(-s*.105f,-.073f,-.075f).rotate(turn));
        }
        if(helper!=null)helper.add(-s*.12f*ease((f.age-9.5f)/5),.56f*ease((f.age-11)/6.5f),0);
        ThrowParts.draw(stack(p,m),pose,buffers,light,grip,orientation,s,helper,f.pull);
    }
    private static boolean upswing(LivingEntity actor,Motion m,float pt){
        if(m.choice().mode()!=TOSS||m.release()<0||m.carried()!=0||actor.tickCount-m.release()+pt>=2.48f)return false;
        // The entity takes over as soon as the renderer has a visible world sample.
        for(var entity:actor.level().getEntitiesOfClass(FastThrowableProjectile.class,actor.getBoundingBox().inflate(3),
                b->b.tickCount<4&&b.getOwner()==actor))if(entity.tickCount>0)return false;
        return true;
    }
    private record InHand(Vector3f palm,Vector3f forearm,Vector3f center,Vector3f up,boolean next){}
    private static InHand inHand(LocalPlayer p,Motion m,Frame f,float ground,float equip){
        var mc=Minecraft.getInstance();
        int s=f.side==HumanoidArm.RIGHT?1:-1;
        boolean high=m.choice().mode()==THROW;
        float aspect=(float)mc.getWindow().getWidth()/java.lang.Math.max(1,mc.getWindow().getHeight());
        float edge=Mth.clamp(.47f*aspect-.155f,.16f,.51f);
        float size=.45f+.55f*f.power;
        var travel=high?new Vector3f(s*edge*(.66f+.34f*f.power),-.125f+.103f*f.power,-.805f+.091f*f.power)
                :new Vector3f(s*edge*(.62f+.19f*f.power),-.351f-.085f*f.power,-.827f+.038f*f.power);
        travel.add(-s*.035f*ground,ground*(high?-.043f:.06f),-.04f*ground);
        var hand=new Vector3f(s*.138f,-.206f,-.731f).lerp(travel,f.ready);
        hand.lerp(high?new Vector3f(s*(.172f-.086f*f.power),-.135f-.075f*f.power,-.82f-.11f*f.power)
                :new Vector3f(s*(.23f-.045f*f.power),.127f+.188f*f.power,-.825f-.085f*f.power),f.swing);
        if(high)hand.y+=.115f*4*f.swing*(1-f.swing)*size*(1-.5f*ground);
        else{
            float arc=4*f.swing*(1-f.swing)*size;
            hand.z-=.215f*arc;
            hand.y-=.146f*arc;
            hand.x-=s*.088f*arc;
        }
        // Keep the near face visible at rest too, including narrow windows and left-handed skins.
        boolean next=m.release()>=0&&hand(p)==m.hand()&&f.weight<.2f;
        var low=new Vector3f(s*edge*.87f,-.248f,-.73f);
        low.y-=equip*.46f;
        if(m.release()>=0)low.y-=hand(p)==m.hand()?.46f*ease(f.weight/.20f):.46f;
        hand.lerp(low,1-f.weight);
        var forearm=new Vector3f(s*.46f,-.38f,.93f);
        if(high)forearm.lerp(new Vector3f(s*.27f,-.65f,.82f),f.ready*(1-f.swing));
        else forearm.lerp(new Vector3f(s*.28f,-.20f,.94f),f.ready*(1-f.swing))
                .lerp(new Vector3f(s*.30f,-.92f,.48f),f.swing);
        forearm.normalize();
        var up=new Vector3f(-s*.45f,1,0);
        up.fma(-up.dot(forearm),forearm).normalize();
        var center=new Vector3f(hand).fma(.104f,up).add(-s*.067f,.006f,-.008f);
        return new InHand(hand,forearm,center,up,next);
    }
    // The world pass precedes the hand pass. Sample the same actor clock rather than
    // caching last frame's screen position (noticeable at low FPS and on hand changes).
    record GuideOrigin(Vector3f position,float visibility){}
    static GuideOrigin guideOrigin(LocalPlayer p,float pt){
        var m=sample(p);
        if(m==null||m.release()>=0||ParkourBridge.active(p))return null;
        var f=frame(p,m,pt);
        var grip=inHand(p,m,f,ProneTurn.aimWeight(p,pt),0);
        var pose=new PoseStack();
        ProneTurn.hands(p,pt,pose);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(.1f*(ProneTurn.view(p,p.getViewXRot(pt),pt,true)-Mth.lerp(pt,p.xBobO,p.xBob))));
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(.1f*(ProneTurn.view(p,p.getViewYRot(pt),pt,false)-Mth.lerp(pt,p.yBobO,p.yBob))));
        return new GuideOrigin(pose.last().pose().transformPosition(grip.center),ease((f.ready-.18f)/.66f));
    }
    private static void first(RenderHandEvent e){
        var mc=Minecraft.getInstance();var p=mc.player;if(p==null||ParkourBridge.active(p))return;
        var m=sample(p);
        boolean rest=m==null;
        if(rest){
            var h=hand(p);
            if(h==null||e.getHand()!=h||p.isUsingItem()||!ready(p)||p.isSpectator()||
                    !ItemStack.isSameItem(e.getItemStack(),p.getItemInHand(h)))return;
            m=new Motion(h,new Choice(THROW,initialLevel()),-1,0,p.tickCount);
        }
        e.setCanceled(true);if(!rest&&e.getHand()!=InteractionHand.MAIN_HAND)return;
        // Some hand renderers reissue the event with a different partial tick.
        // Use the same render clock as the world guide throughout the windup.
        float pt=mc.getFrameTime();
        var f=rest?new Frame(ShieldCarry.arm(p,m.hand()),0,0,0,0,0,0,0,0,0):frame(p,m,pt);
        var pose=e.getPoseStack();var buffers=e.getMultiBufferSource();int light=e.getPackedLight();
        int s=f.side==HumanoidArm.RIGHT?1:-1;
        float ground=ProneTurn.aimWeight(p,pt),size=.45f+.55f*f.power;
        var grip=inHand(p,m,f,ground,rest?e.getEquipProgress():0);
        var hand=grip.palm;var forearm=grip.forearm;boolean next=grip.next;
        var shield=p.getItemInHand(other(m.hand()));boolean guarded=BallisticShields.isShield(shield);
        var assist=guarded?new Vector3f(-s*.34f,-.33f,-.57f):new Vector3f(-s*.39f,-.68f,-.44f);
        assist.lerp(new Vector3f(-s*(.092f+.19f*f.pull),-.107f+.043f*f.pull,-.664f),f.grip);
        assist.lerp(new Vector3f(-s*.295f,-.055f,-.886f),f.reach*size*(1-ground));
        // Briefly carry the original item through the low part of the upswing.
        // Only the game entity is shown once it clears the palm.
        boolean rising=upswing(p,m,pt);
        if(m.release()<0||next||rising){
            var center=grip.center;
            var orientation=new Quaternionf().rotationTo(new Vector3f(0,1,0),grip.up);
            var helper=next||m.carried()==0&&f.age<15?new Vector3f(assist).add(s*.118f,.079f,.071f):null;
            if(helper!=null&&!next){
                // Keep the small part on a separate downward arc until it exits the frame.
                float drop=ease((f.age-10)/5);
                helper.lerp(new Vector3f(-s*(.161f+.057f*drop),.012f-.57f*drop,-.573f),ease((f.age-8)/2));
            }
            ThrowParts.draw(stack(p,m),pose,buffers,light,center,orientation,s,helper,next?0:f.pull);
        }
        for(var side:HumanoidArm.values()){
            int sign=side==HumanoidArm.LEFT?-1:1;boolean holder=side==f.side;
            if(!holder&&(rest||!guarded&&f.grip==0&&f.reach==0))continue;
            var palm=holder?hand:assist;
            pose.pushPose();
            try{
                pose.translate(palm.x,palm.y,palm.z);
                if(!holder&&guarded){
                    pose.pushPose();pose.translate(sign*(.035+.105*f.grip),-.04,.025);
                    pose.mulPose(new Quaternionf().rotationY(-sign*(1.10f+.18f*f.grip)).rotateZ(sign*.10f));
                    BallisticShieldView.drawFromGrip(p,shield,pose,buffers,light);pose.popPose();
                }
                if(!p.isInvisible()){
                    var direction=holder?forearm:new Vector3f(sign*.46f,-.66f+.21f*f.reach,.77f).normalize();
                    pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0,-1,0),direction));
                    float offset=p.getModelName().equals("slim")?5.5f:6f;
                    pose.scale(.76f,1,.76f);pose.translate(sign*offset/16,-10.35f/16,0);
                    ShieldFirstPerson.skin(p,side,pose,buffers,light);
                }
            }finally{pose.popPose();}
        }
    }
}
