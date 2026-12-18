package dev.junran.gunworkshop;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record PairFlash(int actor,boolean off,ResourceLocation item) implements CustomPacketPayload {
    static final Type<PairFlash> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:pair_flash"));
    public Type<PairFlash> type(){return ID;}
    static void notify(ServerPlayer p,ItemStack s){
        if(s!=p.getMainHandItem()&&s!=p.getOffhandItem()&&
           !(com.atsuishio.superbwarfare.event.DeployedWeaponHandler.isDeployed(p)&&s==com.atsuishio.superbwarfare.data.gun.ActiveGun.stackOf(p)))return;
        var notice=new PairFlash(p.getId(),s==p.getOffhandItem(),net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()));
        if(DualPistols.paired(p)||FastRun.active(p))PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,notice);
        else if(FastRun.available())PacketDistributor.sendToPlayer(p,notice);
    }
    static void register(IEventBus bus){ShieldPayment.register(bus);bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(ID,
        StreamCodec.<RegistryFriendlyByteBuf,PairFlash>of((b,m)->{b.writeVarInt(m.actor);b.writeBoolean(m.off);b.writeResourceLocation(m.item);},b->new PairFlash(b.readVarInt(),b.readBoolean(),b.readResourceLocation())),
        (m,c)->{var level=c.player().level();
            if(level.getEntity(m.actor) instanceof Player actor)dev.junran.projectiles.client.FastRunView.confirm(actor,m.off,m.item);
            if(level.getEntity(m.actor) instanceof Player p&&DualPistols.paired(p)){
            var s=p.getItemInHand(m.off?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);
            if(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).equals(m.item))dev.junran.gunworkshop.client.PairFlashView.record(p,s);
        }}));}
}
