package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.entity.projectile.*;
import dev.junran.gunworkshop.ThrowGesture.Choice;
import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import dev.junran.forge.*;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;
import static dev.junran.gunworkshop.ThrowGesture.*;

/** A catch is a temporary attachment, never a conversion to an inventory stack. */
public final class LiveThrow {
    private LiveThrow(){}
    public static final int TAKE=0,RETURN=1,DROP=2;
    public record Control(int entity,int action,int level) implements CustomPacketPayload {
        static final Type<Control> ID=new Type<>(Control.class,new ResourceLocation("junran_gun_workshop:catch_item"));
        public Type<Control> type(){return ID;}
        static final StreamCodec<Control> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Control::entity,ByteBufCodecs.VAR_INT,Control::action,ByteBufCodecs.VAR_INT,Control::level,Control::new);
    }
    private record Held(FastThrowableProjectile item,InteractionHand hand,ItemStack main,ItemStack off,int slot,int start){}
    private static final Map<ServerPlayer,Held> held=new HashMap<>();
    static boolean busy(ServerPlayer p){return held.containsKey(p);}
    static boolean attached(FastThrowableProjectile b){for(var h:held.values())if(h.item==b)return true;return false;}
    private static InteractionHand free(Player p){
        if(!p.isAlive()||p.isSpectator()||p.isUsingItem()||p.isPassenger()||p.isSleeping()||p.containerMenu!=p.inventoryMenu||FastRun.climbing(p)||FastRun.sliding(p))return null;
        var h=hand(p);
        if(h!=null)return ready(p)?h:null;
        if(p.getMainHandItem().isEmpty()&&(p.getOffhandItem().isEmpty()||BallisticShields.isShield(p.getOffhandItem())))return InteractionHand.MAIN_HAND;
        return p.getOffhandItem().isEmpty()&&BallisticShields.isShield(p.getMainHandItem())?InteractionHand.OFF_HAND:null;
    }
    static boolean live(FastThrowableProjectile b){
        if(!b.isAlive()||b.getExploded()||type(b.getItem())!=b.getClass())return false;
        if(b instanceof DecoyGrenadeEntity d)return !d.getActivated();
        if(b instanceof M18SmokeGrenadeEntity smoke&&!b.level().isClientSide){
            var tag=new CompoundTag();smoke.addAdditionalSaveData(tag);return tag.getInt("Fuse")>0;
        }
        return true;
    }
    public static FastThrowableProjectile target(Player p){
        if(free(p)==null)return null;
        var eye=p.getEyePosition();var end=eye.add(p.getLookAngle().scale(Math.min(3,p.getEntityReach())));
        var level=p.level();end=level.clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
        double best=eye.distanceToSqr(end);FastThrowableProjectile chosen=null;
        for(var b:level.getEntitiesOfClass(FastThrowableProjectile.class,new AABB(eye,end).inflate(.22))){
            if(!live(b)||!level.isClientSide&&attached(b))continue;
            var center=b.getBoundingBox().getCenter();var hit=b.getBoundingBox().inflate(.18).clip(eye,end);
            if(hit.isEmpty()||eye.distanceToSqr(hit.get())>=best)continue;
            if(level.clip(new ClipContext(eye,center,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS)continue;
            best=eye.distanceToSqr(hit.get());chosen=b;
        }
        return chosen;
    }
    private static boolean valid(ServerPlayer p,Held h){
        return p.level()==h.item.level()&&p.getInventory().selected==h.slot&&p.getMainHandItem()==h.main&&p.getOffhandItem()==h.off&&free(p)==h.hand&&live(h.item);
    }
    private static void follow(ServerPlayer p,Held h){
        var b=h.item;var eye=p.getEyePosition();var anchor=eye.add(p.getLookAngle().scale(.48)).add(0,-.23,0);
        var trace=p.level().clip(new ClipContext(eye,anchor,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        b.setPos(trace.getType()==HitResult.Type.MISS?anchor:eye.lerp(trace.getLocation(),.8));
        b.setDeltaMovement(Vec3.ZERO);b.setOnGround(false);
    }
    private static void finish(ServerPlayer p,boolean send,int level){
        var h=held.remove(p);if(h==null)return;
        var b=h.item;boolean launch=send&&valid(p,h);var choice=charged(new Choice(THROW,level),p.tickCount-h.start);
        if(b.isAlive()&&b.level()==p.level()){
            if(launch){
                follow(p,h);b.setOwner(p);apply(p,b,choice);
                p.level().playSound(null,p,com.atsuishio.superbwarfare.init.ModSounds.GRENADE_THROW.get(),p.getSoundSource(),1,1);
            }
            b.hurtMarked=true;
        }
        update(p,h.hand==InteractionHand.OFF_HAND,choice,launch,launch?0:-1);
    }
    private static void control(ServerPlayer p,Control c){
        if(c.level<1||c.level>10)return;
        var old=held.get(p);
        if(old!=null){
            if(old.item.getId()==c.entity&&(c.action==RETURN||c.action==DROP))finish(p,c.action==RETURN,c.level);
            return;
        }
        if(c.action!=TAKE||ShieldBash.busy(p))return;
        var b=target(p);if(b==null||b.getId()!=c.entity)return;
        var h=new Held(b,free(p),p.getMainHandItem(),p.getOffhandItem(),p.getInventory().selected,p.tickCount);
        if(b instanceof DecoyGrenadeEntity decoy)decoy.setSettled(false);
        held.put(p,h);follow(p,h);b.hurtMarked=true;
        update(p,h.hand==InteractionHand.OFF_HAND,new Choice(THROW,c.level),false,b.getId());
    }
    static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(Control.ID,Control.CODEC,(m,c)->{if(c.player() instanceof ServerPlayer p)control(p,m);}));
        var events=MinecraftForge.EVENT_BUS;
        events.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(e.player instanceof ServerPlayer p))return;
            var h=held.get(p);if(h==null)return;
            if(!valid(p,h)){finish(p,false,1);return;}
            follow(p,h);
        });
        events.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)held.remove(p);});
        events.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{if(e.getEntity() instanceof ServerPlayer p)finish(p,false,1);});
        events.addListener((net.minecraftforge.event.entity.living.LivingDeathEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p)finish(p,false,1);
        });
        events.addListener((PlayerEvent.StartTracking e)->{
            if(e.getEntity() instanceof ServerPlayer watcher&&e.getTarget() instanceof ServerPlayer p){
                var h=held.get(p);if(h!=null)PacketDistributor.sendToPlayer(watcher,new View(p.getId(),h.hand==InteractionHand.OFF_HAND,new Choice(THROW,10),false,h.item.getId()));
            }
        });
    }
}
