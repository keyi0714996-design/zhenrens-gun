package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.event.GunEventHandler;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** A reload chooses its disposition once, after SBW accepts it. Each hand owns its own clock. */
public final class MagazineReload {
    private MagazineReload(){}
    public static final float RELEASE=.103f;
    public static final float PAIR_SEAT=.68f;
    private static final String STAMP="WorkshopReloadStarted", DISABLED="WorkshopSingleTacticalDisabled";
    public static long stamp(ItemStack s){return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe().getLong(STAMP);}
    public static boolean enabled(net.minecraft.world.entity.player.Player p){return p!=null&&!p.getPersistentData().getBoolean(DISABLED);}
    public record Setting(boolean on) implements CustomPacketPayload{
        static final Type<Setting> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:tactical_reload_setting"));
        public Type<Setting> type(){return ID;}
    }
    static void sync(ServerPlayer p){PacketDistributor.sendToPlayer(p,new Setting(enabled(p)));}
    private static final String STYLE="WorkshopMagazineReload", GONE="WorkshopMagazineReleased";
    private static final int STORE=1, DROP=2, PHYSICAL=4;
    // Scoped to a synchronous server-side native reload request, not to a player's next action.
    private static ItemStack requested;
    static boolean requested(ItemStack stack){return requested==stack;}
    public static void start(ServerPlayer p,GunData g,boolean quick){
        var old=requested;requested=quick?g.stack:null;
        try{GunEventHandler.INSTANCE.tryStartReload(p,g,true);}finally{requested=old;}
    }
    public record Request(int slot, InteractionHand hand, ResourceLocation gun, boolean held) implements CustomPacketPayload {
        static final Type<Request> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:magazine_reload"));public Type<Request> type(){return ID;}
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playBidirectional(Setting.ID,net.minecraft.network.codec.ByteBufCodecs.BOOL.map(Setting::new,Setting::on),(m,c)->{
            c.player().getPersistentData().putBoolean(DISABLED,!m.on());if(c.player() instanceof ServerPlayer sp)sync(sp);
        }));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone e)->e.getEntity().getPersistentData().putBoolean(DISABLED,!enabled(e.getOriginal())));
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(Request.ID,
        StreamCodec.<RegistryFriendlyByteBuf,Request>of((b,m)->{b.writeByte(m.slot);b.writeEnum(m.hand);b.writeResourceLocation(m.gun);b.writeBoolean(m.held);},b->new Request(b.readUnsignedByte(),b.readEnum(InteractionHand.class),b.readResourceLocation(),b.readBoolean())),(m,c)->{
            if(!(c.player() instanceof ServerPlayer p)||!p.isAlive()||p.isSpectator()||p.isPassenger()||DualPistols.paired(p)||p.containerMenu!=p.inventoryMenu||p.getInventory().selected!=m.slot||p.hasEffect(com.atsuishio.superbwarfare.init.ModMobEffects.SHOCK))return;
            var st=p.getItemInHand(m.hand);if(st!=ShieldReloadPose.gun(p)||!(st.getItem() instanceof GunItem)||!BuiltInRegistries.ITEM.getKey(st.getItem()).equals(m.gun))return;
            var g=GunData.from(st);if(!BoxMagazine.supports(g)||g.reloading()||g.reload.reloadStarter.shouldStart()||g.reload.time()!=0||g.bolt.actionTimer.get()!=0)return;
            boolean quick=m.held&&enabled(p);
            if(quick&&BoxMagazine.uses(p,g)&&!BoxMagazine.hasSpare(p,g))BoxMagazine.noSpare(p,st);else start(p,g,quick);
        }));}
    private static int mode(ItemStack s){return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe().getInt(STYLE);}
    public static boolean active(ItemStack s){return mode(s)!=0;}
    public static boolean quick(ItemStack s){return (mode(s)&DROP)!=0;}
    static boolean physical(ItemStack s){return (mode(s)&PHYSICAL)!=0;}
    static void lock(ServerPlayer p,GunData g){
        boolean quick=requested(g.stack)||DualPistols.paired(p);int style=(quick?DROP:STORE)|(BoxMagazine.enabled(p)?PHYSICAL:0);
        CustomData.update(DataComponents.CUSTOM_DATA,g.stack,t->{t.putInt(STYLE,style);t.putLong(STAMP,p.level().getGameTime());t.remove(GONE);t.remove(ReloadMotion.KEY);t.remove("WorkshopThrowBox");});
    }
    public static void clear(ItemStack s){if(active(s))CustomData.update(DataComponents.CUSTOM_DATA,s,t->{t.remove(STYLE);t.remove(STAMP);t.remove(GONE);t.remove(ReloadMotion.KEY);});}
    static void idle(GunData g){if(active(g.stack)&&!g.reloading()&&!g.reload.reloadStarter.shouldStart()&&g.reload.time()==0)clear(g.stack);}
    public static void duration(ServerPlayer p,GunData g){
        if(ShieldReloadPose.hand(p)!=null && ShieldReloadPose.gun(p)==g.stack){
            int base=g.reload.time();
            if(base>=4)g.reload.setTime(Math.round(base*1.50f*(quick(g.stack)?.70f:1f)));
            return;
        }
        if(!quick(g.stack))return;
        if(!DualPistols.paired(p)){ReloadMotion.start(p,g);return;}
        int base=g.reload.time();if(base>=4)g.reload.setTime(base-Math.max(1,Math.round(base*.30f)));
    }
    public static void release(ServerPlayer p,GunData g){
        if(!quick(g.stack)||g.stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe().getBoolean(GONE))return;
        var clock=ReloadMotion.read(g.stack);
        if(clock!=null?clock.age(g.reload.currentProgress())<clock.release():g.reload.currentProgress()<RELEASE)return;
        var h=g.stack==p.getMainHandItem()?InteractionHand.MAIN_HAND:g.stack==p.getOffhandItem()?InteractionHand.OFF_HAND:null;if(h==null)return;
        CustomData.update(DataComponents.CUSTOM_DATA,g.stack,t->t.putBoolean(GONE,true));
        if(physical(g.stack))BoxMagazine.release(p,g);
        else PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new MagazinePacking.View(p.getId(),h==InteractionHand.MAIN_HAND?3:4,BoxMagazine.forGun(g),ItemStack.EMPTY));
    }
}
