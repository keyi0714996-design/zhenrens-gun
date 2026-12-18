package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.Ammo;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import io.netty.buffer.ByteBuf;

import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import dev.junran.forge.CustomData;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

public final class WorkshopAbilities {
    private WorkshopAbilities(){}
    private static final String PHYSICAL="JunranPhysicalAmmo", POSE="WorkshopRaised46";
    public static boolean physical(Player p){return p.getPersistentData().getBoolean(PHYSICAL);}
    public record Supply(boolean physical) implements CustomPacketPayload {
        static final Type<Supply> ID=new Type<>(Supply.class,new ResourceLocation("junran_gun_workshop:physical_ammo"));
        static final StreamCodec<Supply> CODEC=ByteBufCodecs.BOOL.map(Supply::new,Supply::physical);
        public Type<Supply> type(){return ID;}
    }
    public record Gesture(int slot,ResourceLocation item,boolean toss) implements CustomPacketPayload {
        static final Type<Gesture> ID=new Type<>(Gesture.class,new ResourceLocation("junran_gun_workshop:gesture"));
        static final StreamCodec<Gesture> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Gesture::slot,
                ByteBufCodecs.LOCATION,Gesture::item,ByteBufCodecs.BOOL,Gesture::toss,Gesture::new);
        public Type<Gesture> type(){return ID;}
    }
    public static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{
            var reg=e.registrar("1");
            reg.playBidirectional(Supply.ID,Supply.CODEC,(msg,ctx)->{
                var player=ctx.player();
                player.getPersistentData().putBoolean(PHYSICAL,msg.physical);
                if(player instanceof ServerPlayer sp){
                    if(sp.getMainHandItem().getItem() instanceof GunItem)GunData.from(sp.getMainHandItem()).cachedBackupAmmo=-1;
                    sync(sp);
                }
            });
            reg.playToServer(SceneClick.ID,SceneClick.CODEC,(msg,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p) || p.getInventory().selected!=msg.slot || !p.isAlive() || p.isSpectator()
                        || p.isPassenger() || p.containerMenu!=p.inventoryMenu || p.hasEffect(com.atsuishio.superbwarfare.init.ModMobEffects.SHOCK.get()))return;
                var stack=p.getMainHandItem();
                if(!displayOnly(p,stack) || started(stack)!=msg.start || !RevolverCylinder.available(p) || p.getCooldowns().isOnCooldown(stack.getItem()))return;
                var gun=GunData.from(stack);
                if(!RevolverCylinder.sceneClick(p,gun))return;
                WorkshopShot.record(stack,p.level().getGameTime());
                for(var sound:gun.item.resolveFire1PSounds(gun,stack))p.playNotifySound(sound.getSound(),net.minecraft.sounds.SoundSource.PLAYERS,sound.getVolume(),sound.getPitch());
                gun.item.playFireSounds(gun,p,false);
                p.hurt(p.damageSources().generic(),gun.get(com.atsuishio.superbwarfare.data.gun.GunProp.DAMAGE).floatValue());
                p.inventoryMenu.broadcastChanges();
            });
            reg.playToServer(Side.ID,Side.CODEC,(msg,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p) || !raised(p,p.getMainHandItem()) || msg.slot!=p.getInventory().selected)return;
                var stack=p.getMainHandItem();
                CustomData.update(stack,t->{var a=t.getCompound(POSE);
                    if(a.getLong("Start")!=msg.start || a.getBoolean("Side")==msg.on)return;
                    a.putBoolean("Side",msg.on);a.putLong("Changed",p.level().getGameTime());});
                p.inventoryMenu.broadcastChanges();
            });
            reg.playToServer(Gesture.ID,Gesture.CODEC,(msg,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p) || p.isSpectator() || !p.isAlive()
                        || p.containerMenu!=p.inventoryMenu || p.getInventory().selected!=msg.slot)return;
                var stack=p.getMainHandItem();
                if(!(stack.getItem() instanceof GunItem) || !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(msg.item))return;
                if(msg.toss){
                    // SBW's onDroppedByPlayer removes the gun and spawns its own ordinary item.
                    // Commit the inventory removal only after this physical entity joins the level.
                    if(SealedMagazine.releaseAt(stack)>0)return;
                    var drop=SpentGun.toss(p,stack.copyWithCount(1),SpentGun.handSign(p,false));
                    drop.setDeltaMovement(p.getDeltaMovement().scale(.55).add(p.getLookAngle().scale(.48)).add(0,.11,0));
                    if(p.level().addFreshEntity(drop)){
                        stack.shrink(1);p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
                    }
                }else if(stack.is(RoundLoading.REVOLVERS) && !GunData.from(stack).reloading() && !AmmoStrip.moving(p)){
                    if(raised(p,stack))lower(p);else{
                        lower(p);CowboyDraw.stop(p);
                        var pose=new net.minecraft.nbt.CompoundTag();
                        pose.putLong("Start",p.level().getGameTime());pose.putUUID("Owner",p.getUUID());pose.putInt("Slot",p.getInventory().selected);
                        raisedGuns.put(p,stack);CustomData.update(stack,t->t.put(POSE,pose));
                    }
                    p.inventoryMenu.broadcastChanges();
                }
            });
        });
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.START)return;
            if(!(e.player instanceof ServerPlayer p))return;
            var stack=p.getMainHandItem();var active=raisedGuns.get(p);
            if(active!=null && (active!=stack || !p.isAlive() || p.isSpectator() || p.isPassenger() || p.containerMenu!=p.inventoryMenu
                    || p.getInventory().selected!=pose(active).getInt("Slot") || GunData.from(active).reloading() || AmmoStrip.moving(p)))lower(p);
            if(stack!=raisedGuns.get(p) && pose(stack).contains("Start"))clearPose(stack);
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)lower(p);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.Clone e)->e.getEntity().getPersistentData().putBoolean(PHYSICAL,physical(e.getOriginal())));
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
    }
    private static void sync(ServerPlayer p){PacketDistributor.sendToPlayer(p,new Supply(physical(p)));}
    private static final java.util.Map<ServerPlayer,ItemStack> raisedGuns=new java.util.WeakHashMap<>();
    public record SceneClick(int slot,long start) implements CustomPacketPayload {
        static final Type<SceneClick> ID=new Type<>(SceneClick.class,new ResourceLocation("junran_gun_workshop:scene_click"));
        static final StreamCodec<SceneClick> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,SceneClick::slot,ByteBufCodecs.VAR_LONG,SceneClick::start,SceneClick::new);
        public Type<SceneClick> type(){return ID;}
    }
    public record Side(int slot,long start,boolean on) implements CustomPacketPayload {
        static final Type<Side> ID=new Type<>(Side.class,new ResourceLocation("junran_gun_workshop:raised_display"));
        static final StreamCodec<Side> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Side::slot,ByteBufCodecs.VAR_LONG,Side::start,ByteBufCodecs.BOOL,Side::on,Side::new);
        public Type<Side> type(){return ID;}
    }
    private static net.minecraft.nbt.CompoundTag pose(ItemStack stack){return dev.junran.forge.CustomData.read(stack).getUnsafe().getCompound(POSE);}
    private static void clearPose(ItemStack stack){CustomData.update(stack,t->t.remove(POSE));}
    private static void lower(ServerPlayer p){var old=raisedGuns.remove(p);if(old!=null)clearPose(old);}
    public static long started(ItemStack stack){return pose(stack).getLong("Start");}
    public static boolean raised(LivingEntity actor,ItemStack stack){
        if(!(actor instanceof Player p) || !stack.is(RoundLoading.REVOLVERS) || p instanceof ServerPlayer sp && raisedGuns.get(sp)!=stack)return false;
        var a=pose(stack);return a.hasUUID("Owner") && a.getUUID("Owner").equals(p.getUUID()) && (p.level().isClientSide() && !(p instanceof net.minecraft.server.level.ServerPlayer) || a.getInt("Slot")==p.getInventory().selected);
    }
    public static boolean displayOnly(LivingEntity actor,ItemStack stack){return raised(actor,stack) && pose(stack).getBoolean("Side");}
    public static float flourish(LivingEntity actor,ItemStack stack,float partial){
        if(!raised(actor,stack))return 0;
        return ease((actor.level().getGameTime()-started(stack)+partial)/6f);
    }
    public static float sideBlend(LivingEntity actor,ItemStack stack,float partial){
        var a=pose(stack);if(!a.contains("Changed"))return 0;
        float t=ease((actor.level().getGameTime()-a.getLong("Changed")+partial)/4f);return a.getBoolean("Side")?t:1-t;
    }
    private static float ease(float v){float t=net.minecraft.util.Mth.clamp(v,0f,1f);return t*t*(3-2*t);}
    public static com.atsuishio.superbwarfare.data.gun.ShootParameters sky(com.atsuishio.superbwarfare.data.gun.ShootParameters shot){
        if(!(shot.shooter instanceof ServerPlayer p) || !raised(p,shot.data.stack))return shot;
        var dir=net.minecraft.world.phys.Vec3.directionFromRotation(-86,p.getYRot());
        // Start at eye height and let normal collision handle ceilings.
        return shot.copy(shot.ammoSupplier,p,shot.level,p.getEyePosition(),dir,shot.data,shot.spread,false,null,null,shot.power,shot.mounted);
    }
    public static int loose(Player p,Ammo type,int limit,boolean consume){
        if(type==null || limit<=0)return 0;
        var item=type.getItem();
        var inv=p.getInventory();
        int total=0;
        for(int order=-2;order<inv.items.size() && total<limit;order++){
            if(order==inv.selected)continue;
            var stack=order==-2?p.getOffhandItem():order==-1?p.getMainHandItem():inv.getItem(order);
            if(!stack.is(item))continue;
            int take=Math.min(limit-total,stack.getCount());
            if(consume)stack.shrink(take);
            total+=take;
        }
        if(consume && total>0)inv.setChanged();
        return total;
    }
}
