package dev.junran.projectiles;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;

/** The first physical dart survives switching ammunition, reconnecting, and saving the world. */
public final class FieldLine {
    static final String PENDING="junran_pending_field_line";
    public static final ResourceLocation ARROW=ResourceLocation.parse("junran_hd2:s11_tether_ammo");
    public static final ResourceLocation REEL=ResourceLocation.parse("junran_hd2:s11_reel");
    public record Start() implements CustomPacketPayload {
        static final Type<Start> ID=new Type<>(WorkshopProjectiles.id("place_anchor"));
        public Type<Start> type(){return ID;}
    }
    public record Control(int action) implements CustomPacketPayload {
        public static final int PRESS=0, RELEASE=1, JUMP=2;
        static final Type<Control> ID=new Type<>(WorkshopProjectiles.id("reel_control"));
        public Type<Control> type(){return ID;}
    }
    public record Ride() implements CustomPacketPayload {
        static final Type<Ride> ID=new Type<>(WorkshopProjectiles.id("ride_line"));
        public Type<Ride> type(){return ID;}
    }
    public static void register(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(RopeVault::tick);
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e)->{
            if(e.getEntity() instanceof ServerPlayer p) maintain(p);
        });
        bus.addListener((RegisterPayloadHandlersEvent e)->{
            var registrar=e.registrar("1");
            registrar.playToServer(Start.ID,StreamCodec.unit(new Start()),(msg,ctx)->{
                if(ctx.player() instanceof ServerPlayer p) toggle(p);
            });
            registrar.playToServer(Control.ID,StreamCodec.composite(ByteBufCodecs.VAR_INT,Control::action,Control::new),(msg,ctx)->{
                if(ctx.player() instanceof ServerPlayer p) control(p,msg.action());
            });
            registrar.playToServer(Ride.ID,StreamCodec.unit(new Ride()),(msg,ctx)->{
                if(ctx.player() instanceof ServerPlayer p && !p.isPassenger() && p.isAlive() && !p.isSpectator()) {
                    var line=nearest(p);
                    if(line!=null) CableRider.mount(p,line);
                }
            });
        });
    }
    private static final ResourceLocation S11=ResourceLocation.parse("junran_hd2:s11");
    private static final String MODE="JunranFieldMode", ACTIVE="JunranGrapple";
    static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
    }
    static void update(ItemStack stack,java.util.function.Consumer<CompoundTag> change){
        CustomData.update(DataComponents.CUSTOM_DATA,stack,change);
    }
    public static boolean equipped(ItemStack stack) {
        if(BowShaftRules.bocek(stack))return BowAmmoTypes.style(dev.junran.gunworkshop.RevolverCylinder.model(GunData.from(stack).selectedAmmoConsumer()))==5;
        return !stack.isEmpty() && stack.is(BuiltInRegistries.ITEM.get(S11)) && REEL.equals(GunData.from(stack).attachment.id(AttachmentType.LOWER_RAIL));
    }
    public static boolean blackSelected(ItemStack stack) {
        return equipped(stack) && (BowShaftRules.bocek(stack)||GunData.from(stack).selectedAmmoConsumer().isAmmoItem(new ItemStack(BuiltInRegistries.ITEM.get(ARROW))));
    }
    static UUID session(ItemStack stack){var n=data(stack);return n.hasUUID(MODE)?n.getUUID(MODE):null;}
    public static boolean lineMode(ItemStack stack){return session(stack)!=null;}
    public static boolean latched(ItemStack stack){return data(stack).hasUUID(ACTIVE);}
    private static WorkshopSpear active(ServerPlayer p){
        var stack=dev.junran.gunworkshop.GunHandling.heldStack(p);var n=data(stack);
        if(n.hasUUID(ACTIVE) && p.serverLevel().getEntity(n.getUUID(ACTIVE)) instanceof WorkshopSpear s && s.controls(p,stack))return s;
        return null;
    }
    private static void maintain(ServerPlayer p){
        var stack=dev.junran.gunworkshop.GunHandling.heldStack(p);
        if(BowShaftRules.bocek(stack)){
            if(latched(stack)&&active(p)==null)update(stack,n->n.remove(ACTIVE));
            return;
        }
        if(stack.isEmpty()||!stack.is(BuiltInRegistries.ITEM.get(S11)))return;
        var attachment=GunData.from(stack).attachment;
        // Older profiles stored the reel's ID in Grip, including optional tuning fields.
        var old=attachment.getTagIfCompound(AttachmentType.GRIP);
        if((old!=null && REEL.toString().equals(old.getString("Id")) || REEL.equals(attachment.id(AttachmentType.GRIP)))
                && !attachment.has(AttachmentType.LOWER_RAIL)){
            if(old!=null)attachment.setTag(AttachmentType.LOWER_RAIL,old.copy());
            else if(!attachment.set(AttachmentType.LOWER_RAIL,REEL))return;
            attachment.clear(AttachmentType.GRIP);
        }
        if(latched(stack) && active(p)==null)update(stack,n->n.remove(ACTIVE));
    }
    static void say(Player p,String text){p.displayClientMessage(Component.translatable("message.junran_gun_workshop."+text),true);}
    public static void toggle(ServerPlayer p){
        var stack=dev.junran.gunworkshop.GunHandling.heldStack(p);
        if(!p.isAlive() || p.isSpectator() || !equipped(stack))return;
        boolean entering=!lineMode(stack);
        var previous=active(p);if(previous!=null)previous.detach();
        update(stack,n->{if(entering)n.putUUID(MODE,UUID.randomUUID());else n.remove(MODE);
            n.remove(PENDING);n.remove(ACTIVE);});
        say(p,entering?"mode_line":"mode_grapple");
    }
    // The release packet can precede a delayed native shot. The next physical press rearms the reel.
    private static final java.util.Map<Player,UUID> released=new java.util.WeakHashMap<>();
    public static void control(ServerPlayer p,int action){
        if(action==Control.JUMP && p.isAlive() && !p.isSpectator() && p.getVehicle() instanceof CableRider rider){
            rider.jump(p);return;
        }
        var stack=dev.junran.gunworkshop.GunHandling.heldStack(p);
        if(!p.isAlive() || p.isSpectator() || !equipped(stack) || lineMode(stack))return;
        var s=active(p);
        if(action==Control.PRESS)released.remove(p);
        else if(action==Control.RELEASE){
            released.put(p,WorkshopSpear.reelIdentity(GunData.from(stack),true));
            if(s!=null)s.detach();
        } else if(action==Control.JUMP && s!=null)s.vault(p);
    }
    static boolean beginGrapple(Player p,ItemStack stack,WorkshopSpear s,UUID reel){
        if(reel.equals(released.get(p)))return false;
        if(p instanceof ServerPlayer sp){var previous=active(sp);if(previous!=null)previous.detach();}
        update(stack,n->n.putUUID(ACTIVE,s.getUUID()));return true;
    }
    static void forgetGrapple(ItemStack stack,UUID arrow){
        var n=data(stack);
        if(n.hasUUID(ACTIVE) && n.getUUID(ACTIVE).equals(arrow))update(stack,t->t.remove(ACTIVE));
    }
    static void remember(ItemStack stack,WorkshopSpear first){
        update(stack,n->n.putUUID(PENDING,first.getUUID()));
    }
    public static WorkshopSpear pending(Player p){
        var stack=dev.junran.gunworkshop.GunHandling.heldStack(p);var n=data(stack);
        if(!n.hasUUID(PENDING) || !(p.level() instanceof ServerLevel w))return null;
        return w.getEntity(n.getUUID(PENDING)) instanceof WorkshopSpear s && s.isAlive() && s.startAnchor()
            && s.expires()>w.getGameTime() && s.getOwner()==p?s:null;
    }
    static boolean clearSpan(Level world,Vec3 a,Vec3 b,net.minecraft.world.entity.Entity source) {
        Vec3 last=a;
        for(int i=1;i<=12;i++){
            Vec3 next=point(a,b,i/12.0);
            if(world.clip(new ClipContext(last,next,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,source)).getType()!=HitResult.Type.MISS)return false;
            last=next;
        }
        return true;
    }
    public static Vec3 point(Vec3 a,Vec3 b,double t) {
        double sag=Math.min(.7,a.distanceTo(b)*.024);
        return a.lerp(b,t).add(0,-4*sag*t*(1-t),0);
    }
    static double closest(Vec3 a,Vec3 b,Vec3 position){
        double lo=0,hi=1;
        for(int i=0;i<16;i++){double t=(2*lo+hi)/3,u=(lo+2*hi)/3;
            if(point(a,b,t).distanceToSqr(position)<point(a,b,u).distanceToSqr(position))hi=u;else lo=t;}
        return (lo+hi)*.5;
    }
    public static WorkshopSpear nearest(Player p) {
        var box=p.getBoundingBox().inflate(49);
        WorkshopSpear selected=null;double best=1.6*1.6;
        for(var s:p.level().getEntitiesOfClass(WorkshopSpear.class,box,WorkshopSpear::hasLine)){
            Vec3 a=s.tail(),b=s.lineEnd(),eye=p.getEyePosition();
            var near=point(a,b,closest(a,b,eye));
            double distance=near.distanceToSqr(eye);
            if(distance<best && p.level().clip(new ClipContext(eye,near,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS) {
                best=distance;selected=s;
            }
        }
        return selected;
    }
}
