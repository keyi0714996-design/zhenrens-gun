package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.ClientRenderHandler;
import com.atsuishio.superbwarfare.client.overlay.CrossHairOverlay;
import com.atsuishio.superbwarfare.config.server.MiscConfig;
import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.junran.gunworkshop.*;
import dev.junran.gunworkshop.client.PointingMotion.*;
import dev.junran.gunworkshop.mixin.ReportedView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.client.event.*;
import net.minecraftforge.common.MinecraftForge;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.util.*;
import static dev.junran.gunworkshop.WorkshopOptions.*;

/** Local view and HUD share one sample, regardless of hand count or HUD visibility. */
public final class PointingReticle extends SimpleJsonResourceReloadListener {
    private static final Gson JSON=new Gson();
    private static final Map<ResourceLocation,Profile> profiles=new HashMap<>();
    private static final EnumMap<GunHandling,Profile> families=new EnumMap<>(GunHandling.class);
    private static final Profile DEFAULT=new Profile(100,100,100,100,10,6);
    private static final PointingMotion motion=new PointingMotion();
    private static Offset offset=Offset.ZERO;
    private static final Matrix4f worldToClip=new Matrix4f();
    private static boolean projected;
    // Normalised screen coordinates; never manufacture a centre sample on a missing render pass.
    private record RingPoint(UUID gun,int slot,int tick,net.minecraft.client.CameraType view,long time,
                             boolean contact,boolean loading,double aimX,double aimY,double x,double y) {
        // Keep the shot axis live. Only the small contact displacement caused by the animated
        // barrel is noisy against a near wall. During a reload the camera clip also moves.
        static RingPoint track(RingPoint prev,UUID gun,int slot,int tick,net.minecraft.client.CameraType view,
                               boolean contact,boolean loading,double aimX,double aimY,double x,double y){
            long now=System.nanoTime();
            boolean reload=loading&&prev!=null&&prev.loading;
            if(view.isFirstPerson()&&prev!=null&&prev.contact==contact&&(contact||loading)
                    &&prev.matches(gun,slot,tick,view,reload?20:2)
                    &&now-prev.time<(reload?1_000_000_000L:100_000_000L)){
                double dx=x-prev.x-(reload?0:aimX-prev.aimX);
                double dy=y-prev.y-(reload?0:aimY-prev.aimY);
                // Do not drag the ring across a change of target, wall edge or sight.
                double limit=reload?.12:.05;
                if(dx*dx+dy*dy<limit*limit){
                    double step=-Math.expm1(-(now-prev.time)/(reload?45_000_000.:29_000_000.));
                    // After a stalled frame the reload camera may skip a whole keyframe.
                    // Bound that visual step only while the gun is still reloading.
                    if(reload){
                        double span=Math.hypot(dx*16/9,dy);
                        if(span*step>.012)step=.012/span;
                    }
                    x-=(1-step)*dx;
                    y-=(1-step)*dy;
                }
            }
            return new RingPoint(gun,slot,tick,view,now,contact,loading,aimX,aimY,x,y);
        }
        boolean usable(UUID key,int heldSlot,int now,net.minecraft.client.CameraType camera){
            return matches(key,heldSlot,now,camera,2);
        }
        boolean matches(UUID key,int heldSlot,int now,net.minecraft.client.CameraType camera,int age){
            return slot==heldSlot&&view==camera&&tick<=now&&now-tick<=age&&Objects.equals(gun,key);
        }
    }
    private static final RingPoint[] rings=new RingPoint[2];
    private static Layer breath;
    private static LocalPlayer owner;
    private static UUID id;
    private static int slot;
    private static int pairedTick=-1;
    private static Object world;
    private static long last;
    private static float yaw,pitch;
    private static Profile active;
    private static ReturnMode activeMode;
    private static boolean activeDirectional;
    private static final double DEGREES_PER_TURN=.15;
    private PointingReticle(){super(JSON,"workshop_pointing");}

    public static void register(IEventBus bus){
        bus.addListener((RegisterClientReloadListenersEvent e)->e.registerReloadListener(new PointingReticle()));
        MinecraftForge.EVENT_BUS.addListener(PointingReticle::frame);
        MinecraftForge.EVENT_BUS.addListener(PointingReticle::captureWorld);
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->clear());
    }
    public static void breathingLayer(Layer next){breath=next;}
    public static Offset offset(){return offset;}
    public static Profile profile(ItemStack s){
        var override=profiles.get(BuiltInRegistries.ITEM.getKey(s.getItem()));
        return override!=null?override:families.getOrDefault(GunHandling.worldFamily(s),DEFAULT);
    }
    public static Profile template(GunHandling family){return families.getOrDefault(family,DEFAULT);}
    public static Offset limits(ItemStack s){
        var item=PointingTuning.get(PointingTuning.item(s));
        var family=PointingTuning.get(PointingTuning.family(GunHandling.worldFamily(s)));
        var base=profile(s);
        return new Offset(item.horizontal()>0?item.horizontal():family.horizontal()>0?family.horizontal():base.horizontal(),
                item.vertical()>0?item.vertical():family.vertical()>0?family.vertical():base.vertical());
    }
    @Override protected void apply(Map<ResourceLocation,JsonElement> data,ResourceManager rm,ProfilerFiller profiler){
        profiles.clear();families.clear();clear();
        data.forEach((key,el)->{
            try{
                var profile=Objects.requireNonNull(JSON.fromJson(el,Profile.class));
                if(key.getNamespace().equals("junran_gun_workshop")&&key.getPath().startsWith("templates/"))
                    families.put(GunHandling.valueOf(key.getPath().substring(10).toUpperCase(Locale.ROOT)),profile);
                else profiles.put(key,profile);
            }catch(RuntimeException ex){com.mojang.logging.LogUtils.getLogger().warn("Ignoring invalid workshop pointing profile {}",key,ex);}
        });
    }
    private static void clear(){
        last=0;world=null;owner=null;id=null;active=null;offset=Offset.ZERO;pairedTick=-1;
        projected=false;Arrays.fill(rings,null);ModelSocket.clear();
    }
    private static Stance stance(LocalPlayer p){
        return WorkshopProne.prone(p)?Stance.PRONE:p.isCrouching()?Stance.CROUCH:Stance.STAND;
    }
    private static boolean ordinary(ItemStack s){
        if(!GunItem.isOperable(s))return false;
        var gun=GunData.from(s);
        return !gun.meleeOnly()&&CrossHairOverlay.CROSSHAIR_GUN_DEFAULT.equals(gun.get(GunProp.CROSSHAIR))
                &&!ReticleArt.custom(s);
    }
    private static boolean allowed(Minecraft m,LocalPlayer p){
        return p!=null&&m.level!=null&&p==m.getCameraEntity()&&p.isAlive()&&!p.isSpectator()&&!p.isPassenger()
                &&m.screen==null&&!m.isPaused()&&!ClientEventHandler.isEditing
                &&(POINTING.get()||MuzzleOrigin.Rule.POINTING.enabled(m.level));
    }
    public static double turnScale(double x,double y,double elapsed){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(!allowed(mc,p)||elapsed<=0)return 1;
        return turnScale(p,ActiveGun.stackOf(p),x,y,elapsed);
    }
    private static double turnScale(LocalPlayer p,ItemStack s,double x,double y,double elapsed){
        if(!GunItem.isOperable(s)||GunData.from(s).meleeOnly())return 1;
        int turn=PointingTuning.get(PointingTuning.item(s)).turn();
        if(CrematorPack.isGun(s))return 1; // Its own limiter runs in the mouse hook.
        double distance=DEGREES_PER_TURN*Math.hypot(x,y);
        double cap=240*profile(s).turn()*.01*stance(p).turn*TURN.get()*.01*(turn*.01)*Math.min(.1,elapsed);
        return distance>cap?cap/distance:1;
    }
    // Input can precede the first rendered frame of a new item. Bind both paths to the same session.
    private static void bind(LocalPlayer p,ItemStack stack,ReturnMode mode,boolean directional,float lean){
        var key=GunData.from(stack).getUuid();
        var template=profile(stack);
        if(owner==p&&world==p.level()&&slot==p.getInventory().selected&&active==template&&activeMode==mode
                &&Objects.equals(id,key)&&activeDirectional==directional)return;
        owner=p;world=p.level();slot=p.getInventory().selected;active=template;id=key;activeMode=mode;
        activeDirectional=directional;last=0;pairedTick=-1;Arrays.fill(rings,null);
        motion.reset(p.onGround(),net.minecraft.util.Mth.clamp(p.xxa,-1,1),lean);
        offset=Offset.ZERO;
    }
    /** Called once per vanilla mouse turn, after sensitivity and inversion but before LocalPlayer.turn. */
    public static Offset mouseTurn(double x,double y,double elapsed){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(!allowed(mc,p)||!mc.isWindowActive()||elapsed<=0)return new Offset(x,y);
        var stack=ActiveGun.stackOf(p);
        double k=turnScale(p,stack,x,y,elapsed);
        x*=k;y*=k;
        if(RETURN_MODE.get()!=ReturnMode.HOLD||ClientEventHandler.zoom
                ||!MuzzleOrigin.Rule.POINTING.enabled(mc.level)||!ordinary(stack))return new Offset(x,y);
        bind(p,stack,ReturnMode.HOLD,true,TacticalPeek.sample(p,1));
        var camera=motion.splitTurn(x*DEGREES_PER_TURN,y*DEGREES_PER_TURN,limits(stack),CAMERA_SHARE.get()*.01);
        return new Offset(camera.x()/DEGREES_PER_TURN,camera.y()/DEGREES_PER_TURN);
    }
    private static void frame(ViewportEvent.ComputeCameraAngles event){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(event.getCamera()!=mc.gameRenderer.getMainCamera()||CrematorPlume.shadow())return;
        projected=false;
        if(!allowed(mc,p)){clear();return;}
        var stack=ActiveGun.stackOf(p);
        if(!ordinary(stack)){clear();return;}
        float partial=(float)event.getPartialTick();
        float y=dev.junran.projectiles.client.ProneTurn.view(p,p.getYRot(),partial,false);
        float x=dev.junran.projectiles.client.ProneTurn.view(p,p.getXRot(),partial,true);
        float lean=TacticalPeek.sample(p,partial);
        double side=net.minecraft.util.Mth.clamp(p.xxa,-1,1);
        var mode=RETURN_MODE.get();
        boolean hold=mode==ReturnMode.HOLD;
        boolean directional=MuzzleOrigin.Rule.POINTING.enabled(mc.level);
        bind(p,stack,mode,directional,lean);
        long now=System.nanoTime();
        // A stall is not a weapon change. Bound the integration step, including the prone layer.
        double dt=last==0?0:Math.min(.05,(now-last)*1e-9);
        if(!directional){
            offset=Offset.ZERO;
        }else if(!hold&&dt<=0){
            yaw=y;pitch=x;last=now;
            return;
        }else{
            double speed=net.minecraft.util.Mth.clamp(Math.hypot(p.getX()-p.xo,p.getZ()-p.zo)*4,0,1.6);
            double rise=net.minecraft.util.Mth.clamp((p.getY()-p.yo)*3,-1,1);
            var bounds=hold?limits(stack):Offset.ZERO;
            // Hip spread controls the extra movement/idle layer. Turn lag and retained aim are independent.
            double zoomWeight=net.minecraft.util.Mth.clamp(ClientEventHandler.zoomTime,0,1);
            // The motion layer already applies the ADS reduction. Keep the fully aimed result identical.
            double environment=MuzzleOrigin.Rule.HIP_SPREAD.enabled(mc.level)?1:.15/(1-.85*zoomWeight);
            offset=motion.step(active,stance(p),dt,Mth.wrapDegrees(y-yaw),x-pitch,speed,side,rise,p.onGround(),lean,
                    zoomWeight,FOLLOW.get()*.01,MOTION.get()*.01*environment,
                    IDLE.get()*.01*environment*dev.junran.projectiles.client.SharedStamina.sway(p),breath,
                    hold,bounds.x(),bounds.y(),ClientEventHandler.zoom);
            double ground=dev.junran.projectiles.client.ProneTurn.aimWeight(p,(float)event.getPartialTick());
            offset=motion.groundTurn(offset,ground,dt,Mth.wrapDegrees(y-yaw),x-pitch,
                    active.follow()*.01*FOLLOW.get()*.01,zoomWeight,hold);
        }
        double dx=dev.junran.projectiles.client.FastRunView.sway(p,partial,false);
        double dy=dev.junran.projectiles.client.FastRunView.sway(p,partial,true);
        if(directional&&(dx!=0||dy!=0))offset=new Offset(offset.x()+dx,offset.y()+dy);
        yaw=y;pitch=x;last=now;
        // Paired fire has its own input channel, including bursts timed on the server.
        if(pairedTick!=p.tickCount&&directional&&DualPistols.paired(p)){
            pairedTick=p.tickCount;
            send(p.getMainHandItem(),false);
            send(p.getOffhandItem(),true);
        }
    }
    private static void captureWorld(RenderLevelStageEvent event){
        // Forge 47 has unwound the camera pose by AFTER_LEVEL. Match SpearCable’s projection.
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY||owner==null||CrematorPlume.shadow()
                ||event.getCamera()!=Minecraft.getInstance().gameRenderer.getMainCamera())return;
        worldToClip.set(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
        projected=true;
    }
    private static Vec3 nativeDirection(Vec3 look,boolean paired){
        if(paired)return look;
        // Match SBW's default while the server config is not available on this client.
        try{if(!MiscConfig.REALISTIC_SHOOT_MODE.get())return look;}
        catch(RuntimeException unavailable){return look;}
        var raw=ClientRenderHandler.freshMuzzleDirection();
        if(raw==null)return look;
        // GunItem.resolveShootDirection uses the receiver's look vector, which can be
        // one movement update behind the camera. Match SBW 0.8.10's 60-degree cutoff.
        var direction=new Vec3(raw.x,raw.y,raw.z).normalize();
        return direction.dot(look)>=.5?direction:look;
    }
    private record Sample(MuzzleOrigin.Drift packet,Vec3 direction){}
    private static Sample sample(ItemStack stack,boolean off){
        boolean directional=MuzzleOrigin.Rule.POINTING.enabled(owner.level());
        // SBW may submit the previous rendered frame before the next vanilla rotation packet.
        // Keep the direction the player just saw, not the same offset on an older camera.
        var reported=(ReportedView)owner;
        float baseYaw=reported.workshop$reportedYaw();
        var view=Vec3.directionFromRotation(reported.workshop$reportedPitch(),baseYaw);
        var nativeAim=nativeDirection(view,DualPistols.paired(owner));
        if(!directional)return new Sample(null,nativeAim);
        var drift=new MuzzleOrigin.Drift(GunData.from(stack).getUuid(),off,(float)offset.x(),(float)offset.y());
        var rendered=drift.direction(Vec3.directionFromRotation(pitch,yaw).normalize(),yaw);
        var forward=nativeAim.normalize();
        var packet=drift.relativeTo(rendered,forward,baseYaw);
        return new Sample(packet,packet.applied(forward,view,baseYaw));
    }
    private static void send(ItemStack stack,boolean off){
        if(!ordinary(stack))return;
        var packet=sample(stack,off).packet();
        if(packet!=null&&packet.valid())dev.junran.forge.PacketDistributor.sendToServer(packet);
    }
    public static void beforeShot(){
        var mc=Minecraft.getInstance();
        if(owner==null||owner!=mc.player||world!=mc.level||!MuzzleOrigin.Rule.POINTING.enabled(mc.level)
                ||!allowed(mc,owner)||slot!=owner.getInventory().selected)return;
        var stack=ActiveGun.stackOf(owner);
        if(!ordinary(stack)||!Objects.equals(id,GunData.from(stack).getUuid()))return;
        boolean off=stack==owner.getOffhandItem();
        // A long frame can expire the server's render sample while the player
        // still sees this frame. Send its validated transform alongside the input.
        var socket=displaySocket(mc,stack,off,false);
        if(socket!=null)dev.junran.forge.PacketDistributor.sendToServer(socket);
        send(stack,off);
    }
    public static boolean steersHands(){
        var mc=Minecraft.getInstance();
        if(owner==null||owner!=mc.player||world!=mc.level||!activeDirectional||!allowed(mc,owner)||CrematorPlume.shadow())return false;
        var s=ActiveGun.stackOf(owner);
        return ordinary(s)&&Objects.equals(id,GunData.from(s).getUuid());
    }
    // View space faces -Z. Apply once, outside both hand mirrors; match Drift.direction's tangent plane.
    public static void pose(PoseStack matrices){
        double x=Math.toRadians(offset.x()),y=Math.toRadians(offset.y());
        matrices.mulPose(Axis.YP.rotation((float)-x));
        matrices.mulPose(Axis.XP.rotation((float)-Math.atan(Math.tan(y)*Math.cos(x))));
    }
    private static MuzzleOrigin.Socket displaySocket(Minecraft mc,ItemStack stack,boolean off,boolean preview){
        if(!MuzzleOrigin.Rule.POINTING.enabled(mc.level)||!MuzzleOrigin.enabled(mc.level,ClientEventHandler.zoom)
                ||CrematorPack.isGun(stack)||WorkshopAbilities.raised(owner,stack)
                ||stack.is(SpearLoading.SINGLE_SHAFT)||dev.junran.projectiles.BowShaftRules.bocek(stack))return null;
        return preview?ModelSocket.preview(owner,stack,off):ModelSocket.latest(owner,stack,off);
    }
    private static Vec3 displayRay(Minecraft mc,ItemStack stack,boolean off,Vec3 direction){
        // An unsynchronised animation, a custom origin, or open sky has no known contact.
        var socket=displaySocket(mc,stack,off,true);
        if(socket==null)return direction;
        var camera=mc.gameRenderer.getMainCamera().getPosition();
        // The view sample has already incorporated this frame's mouse input. The
        // last movement packet still describes the previous pose until the next tick.
        var facing=Vec3.directionFromRotation(pitch,yaw);
        Vec3 eye=mc.options.getCameraType().isFirstPerson()?camera:
                owner.getEyePosition().add(TacticalPeek.displacement(yaw,TacticalPeek.sample(owner,1)));
        var start=socket.resolve(owner,eye,yaw,facing);
        var hit=mc.level.clip(new ClipContext(start,start.add(direction.scale(96)),ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,owner));
        if(hit.getType()==HitResult.Type.MISS)return direction;
        var relative=hit.getLocation().subtract(camera);
        return relative.dot(direction)>.01?relative:direction;
    }
    public static boolean held(GuiGraphics g,ItemStack s,int width,int height){
        var mc=Minecraft.getInstance();
        if(!POINTING.get()||!ordinary(s)||mc.player==null||mc.player.isPassenger()||mc.getCameraEntity()!=mc.player)return false;
        if(mc.options.hideGui||mc.options.getCameraType().isFirstPerson()&&ClientEventHandler.zoomTime>.8
                &&GunResource.compute(s).hideCrosshairWhenZoom)return true;
        var mode=RETICLE_MODE.get();
        if(mode==ReticleMode.HIDDEN)return true;
        // Never show an unsent offset when the world disables directional fire.
        if(!MuzzleOrigin.Rule.POINTING.enabled(mc.level))
            mode=ReticleMode.FIXED;
        var pose=g.pose();
        pose.pushPose();
        try{
            pose.translate(width*.5f,height*.5f,0);
            double unit=Math.max(.5,1/mc.getWindow().getGuiScale());
            pose.scale((float)unit,(float)unit,1);
            if(mode!=ReticleMode.DYNAMIC){
                cross(g,2,0x96000000);
                cross(g,1,0xff000000|CROSS_RGB.get());
            }
            if(mode!=ReticleMode.FIXED){
                if(owner!=mc.player||world!=mc.level)return true;
                boolean off=s==owner.getOffhandItem();
                int hand=off?1:0;
                var gun=GunData.from(s).getUuid();
                var view=mc.options.getCameraType();
                var point=rings[hand];
                if(projected){
                    var shot=sample(s,off).direction();
                    var dir=displayRay(mc,s,off,shot);
                    // displayRay returns the input vector when there is no wall contact.
                    var axis=worldToClip.transform(new Vector4f((float)shot.x,(float)shot.y,(float)shot.z,0));
                    var clip=dir==shot?axis:worldToClip.transform(new Vector4f((float)dir.x,(float)dir.y,(float)dir.z,0));
                    if(clip.isFinite()&&clip.w>0&&axis.isFinite()&&axis.w>0)
                        rings[hand]=point=RingPoint.track(point,gun,slot,owner.tickCount,view,dir!=shot,
                                GunData.from(s).reloading(),axis.x/axis.w,axis.y/axis.w,clip.x/clip.w,clip.y/clip.w);
                }
                if(point==null||!point.usable(gun,owner.getInventory().selected,owner.tickCount,view))return true;
                pose.translate(width*.5*point.x/unit,-height*.5*point.y/unit,0);
                ring(g,10,6,0x96000000);
                ring(g,9,7,0xff000000|RING_RGB.get());
            }
        }finally{pose.popPose();}
        return true;
    }
    private static void cross(GuiGraphics g,int half,int color){
        int near=13-half,far=18+half;
        g.fill(-far,-half,-near,half,color);g.fill(near,-half,far,half,color);
        g.fill(-half,-far,half,-near,color);g.fill(-half,near,half,far,color);
    }
    private static void ring(GuiGraphics g,int outer,int inner,int color){
        for(int y=-outer;y<outer;y++){
            double yy=(y+.5)*(y+.5);
            int r=(int)Math.round(Math.sqrt(outer*outer-yy));
            int hole=(int)Math.round(Math.sqrt(Math.max(0,inner*inner-yy)));
            if(hole==0)g.fill(-r,y,r,y+1,color);
            else {g.fill(-r,y,-hole,y+1,color);g.fill(hole,y,r,y+1,color);}
        }
    }
}
