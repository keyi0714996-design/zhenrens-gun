package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import java.util.Map;
import java.util.WeakHashMap;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** Temporary third-person pose. Neither item data nor dual-wield state stores this choice. */
public final class CompactCarry {
    private CompactCarry() {}
    private record Held(int slot, ItemStack stack, long visualClock) {}
    private static final Map<ServerPlayer,Held> held = new WeakHashMap<>();
    private static final Map<Player,Boolean> visible = new WeakHashMap<>();

    public record Toggle(int slot) implements CustomPacketPayload {
        static final Type<Toggle> ID = new Type<>(Toggle.class,new ResourceLocation("junran_gun_workshop:compact_carry"));
        public Type<Toggle> type(){return ID;}
    }
    private record View(int actor, boolean carried) implements CustomPacketPayload {
        static final Type<View> ID = new Type<>(View.class,new ResourceLocation("junran_gun_workshop:compact_carry_view"));
        public Type<View> type(){return ID;}
    }
    public static boolean eligible(Player p){
        return p!=null && p.isAlive() && !p.isSpectator() && !p.isPassenger() && p.getOffhandItem().isEmpty()
                && p.getMainHandItem().getItem() instanceof GunItem
                && GunHandling.compactCarry(p.getMainHandItem());
    }
    public static boolean visible(LivingEntity actor){return actor instanceof Player p && visible.containsKey(p);}
    private static boolean busy(ItemStack stack){
        var data=GunData.from(stack);
        return data.zooming.get() || data.reloading() || data.shootAnimationTimer.get()>0;
    }
    private static void change(ServerPlayer p,boolean on){
        if(on)held.put(p,new Held(p.getInventory().selected,p.getMainHandItem(),WorkshopShot.time(p.getMainHandItem())));
        else held.remove(p);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new View(p.getId(),on));
    }
    static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{
            var reg=e.registrar("1");
            reg.playToServer(Toggle.ID,ByteBufCodecs.VAR_INT.map(Toggle::new,Toggle::slot),(request,ctx)->{
                if(ctx.player() instanceof ServerPlayer p && request.slot==p.getInventory().selected
                        && eligible(p) && p.containerMenu==p.inventoryMenu && !busy(p.getMainHandItem()))
                    change(p,!held.containsKey(p));
            });
            reg.playToClient(View.ID,StreamCodec.composite(ByteBufCodecs.VAR_INT,View::actor,
                    ByteBufCodecs.BOOL,View::carried,View::new),(state,ctx)->{
                if(ctx.player().level().getEntity(state.actor) instanceof Player p){
                    if(state.carried)visible.put(p,true);else visible.remove(p);
                }
            });
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent event)->{if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(event.player instanceof ServerPlayer p))return;
            var pose=held.get(p);
            if(pose!=null && (pose.slot!=p.getInventory().selected || pose.stack!=p.getMainHandItem()
                    || !eligible(p) || busy(pose.stack) || pose.visualClock!=WorkshopShot.time(pose.stack)))
                change(p,false);
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event)->{
            if(event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer p && held.containsKey(p))
                PacketDistributor.sendToPlayer(viewer,new View(p.getId(),true));
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event)->{
            if(event.getEntity() instanceof ServerPlayer p)held.remove(p);
        });
    }
}
