package dev.junran.gunworkshop;

import java.util.*;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.atsuishio.superbwarfare.data.gun.GunData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import dev.junran.forge.*;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import dev.junran.forge.RegisterPayloadHandlersEvent;
import dev.junran.forge.PacketDistributor;

public final class MagazinePacking {
    private MagazinePacking(){}
    public static final int STEP=5;
    private static final Map<ServerPlayer,Job> jobs=new WeakHashMap<>();
    private static final class Job {
        final InteractionHand hand;final ItemStack mag,loose;final int slot;final long start;long seen;int earned,done;
        Job(ServerPlayer p,InteractionHand h){hand=h;mag=p.getItemInHand(h);loose=p.getItemInHand(other(h));slot=p.getInventory().selected;start=seen=p.level().getGameTime();}
    }
    public static InteractionHand other(InteractionHand h){return h==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;}
    public static InteractionHand magHand(Player p){if(p==null||!BoxMagazine.enabled(p)||!p.isAlive()||p.isSpectator())return null;
        for(var h:InteractionHand.values()){var m=p.getItemInHand(h);if(m.getItem() instanceof BoxMagazine && BoxMagazine.compatible(m,p.getItemInHand(other(h))))return h;}return null;}
    private static boolean valid(ServerPlayer p,Job j){return p.containerMenu==p.inventoryMenu&&p.getInventory().selected==j.slot&&magHand(p)==j.hand&&p.getItemInHand(j.hand)==j.mag&&p.getItemInHand(other(j.hand))==j.loose&&BoxMagazine.count(j.mag)<BoxMagazine.cap(j.mag);}
    private static void stop(ServerPlayer p){if(jobs.remove(p)!=null)send(p,0,ItemStack.EMPTY,ItemStack.EMPTY);}
    private static void commit(ServerPlayer p,Job j,long tick){if(j.done>=j.earned||tick-j.start<(long)(j.done+1)*STEP)return;
        if(!BoxMagazine.pack(j.mag,j.loose)){stop(p);return;}j.done++;p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
        var sound=BuiltInRegistries.SOUND_EVENT.get(new ResourceLocation("superbwarfare:hunting_rifle_bullet_in"));if(sound!=null)p.level().playSound(null,p.blockPosition(),sound,net.minecraft.sounds.SoundSource.PLAYERS,.48f,1.12f);
        if(!valid(p,j))stop(p);
    }
    // Client sends completed strokes, never a count to add to the inventory. Server time caps the rate.
    private static void pulse(ServerPlayer p,int n){if(n<0){stop(p);return;}var now=p.level().getGameTime();var j=jobs.get(p);
        if(n==0){if(j!=null||p.containerMenu!=p.inventoryMenu)return;var h=magHand(p);if(h==null)return;j=new Job(p,h);if(!valid(p,j))return;jobs.put(p,j);send(p,1,p.getMainHandItem(),p.getOffhandItem());return;}
        if(j==null||!valid(p,j)||n!=j.earned+1||n>(now-j.start)/STEP+2){stop(p);return;}j.seen=now;j.earned=n;commit(p,j,now);
    }
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(Class<T> cls,String n){return new CustomPacketPayload.Type<>(cls,new ResourceLocation("junran_gun_workshop:"+n));}
    public record Hold(int strokes) implements CustomPacketPayload {static final Type<Hold> ID=id(Hold.class,"held_pack");public Type<Hold> type(){return ID;}}
    public record Edit(boolean off,int from,int to) implements CustomPacketPayload {static final Type<Edit> ID=id(Edit.class,"magazine_edit");public Type<Edit> type(){return ID;}}
    public record View(int actor,int action,ItemStack main,ItemStack off) implements CustomPacketPayload {static final Type<View> ID=id(View.class,"magazine_view");public Type<View> type(){return ID;}}
    public record CreativeView(int slot,int capacity) implements CustomPacketPayload {static final Type<CreativeView> ID=id(CreativeView.class,"creative_magazine_view");public Type<CreativeView> type(){return ID;}}
    private static void send(ServerPlayer p,int action,ItemStack main,ItemStack off){PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new View(p.getId(),action,main.copy(),off.copy()));}
    public static void show(ServerPlayer p,ItemStack gun,ItemStack mag){send(p,2,gun,mag);}
    public static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{var r=e.registrar("1");
            r.playToServer(Hold.ID,ByteBufCodecs.VAR_INT.map(Hold::new,Hold::strokes),(m,c)->pulse((ServerPlayer)c.player(),m.strokes));
            r.playToClient(View.ID,StreamCodec.composite(ByteBufCodecs.VAR_INT,View::actor,ByteBufCodecs.VAR_INT,View::action,ByteBufCodecs.STACK,View::main,ByteBufCodecs.STACK,View::off,View::new),(m,c)->dev.junran.gunworkshop.client.MagazineHands.view(m));
            r.playToServer(CreativeView.ID,StreamCodec.composite(ByteBufCodecs.VAR_INT,CreativeView::slot,ByteBufCodecs.VAR_INT,CreativeView::capacity,CreativeView::new),(m,c)->{var p=(ServerPlayer)c.player();if(!p.isCreative()||p.isSpectator()||!BoxMagazine.enabled(p)||p.containerMenu!=p.inventoryMenu||m.slot<0||m.slot>=p.getInventory().getContainerSize())return;var gun=p.getInventory().getItem(m.slot);if(!(gun.getItem() instanceof GunItem))return;var g=GunData.from(gun);if(!BoxMagazine.supports(g))return;var shell=BoxMagazine.TYPES.get(BuiltInRegistries.ITEM.getKey(gun.getItem())+"/"+m.capacity);if(shell!=null)show(p,gun,shell.get().getDefaultInstance());});
            r.playToServer(Edit.ID,StreamCodec.<Edit>of((b,m)->{b.writeBoolean(m.off);b.writeInt(m.from);b.writeInt(m.to);},b->new Edit(b.readBoolean(),b.readInt(),b.readInt())),(m,c)->{var p=(ServerPlayer)c.player();if(!p.isAlive()||p.isSpectator()||p.containerMenu!=p.inventoryMenu||!BoxMagazine.enabled(p)||!BoxMagazine.fast(p)||jobs.containsKey(p))return;var mag=p.getItemInHand(m.off?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);if(!(mag.getItem() instanceof BoxMagazine))return;var list=BoxMagazine.rounds(mag);if(m.from<0||m.to<0||m.from>=list.size()||m.to>=list.size()||m.from==m.to)return;list.add(m.to,list.remove(m.from));BoxMagazine.store(mag,list);p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();});
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;if(!(e.player instanceof ServerPlayer p))return;var j=jobs.get(p);if(j==null)return;long now=p.level().getGameTime();if(!valid(p,j)||now-j.seen>STEP*3){stop(p);return;}commit(p,j,now);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)jobs.remove(p);});
    }
}
