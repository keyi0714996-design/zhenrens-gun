package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import java.util.*;

/** Supplements the existing SBW notification with the projectile's weapon; never enqueues another kill. */
public final class BridgeKillFeed {
    public record Attribution(UUID shooter,UUID target,ResourceLocation weapon) implements CustomPacketPayload{
        static final Type<Attribution> TYPE=new Type<>(ResourceLocation.parse("junran_gun_workshop:ported_kill_weapon"));
        static final StreamCodec<RegistryFriendlyByteBuf,Attribution> CODEC=StreamCodec.of((b,a)->{b.writeUUID(a.shooter);b.writeUUID(a.target);b.writeResourceLocation(a.weapon);},b->new Attribution(b.readUUID(),b.readUUID(),b.readResourceLocation()));public Type<Attribution> type(){return TYPE;}}
    record Pair(UUID shooter,UUID target){} record Stamp(ResourceLocation id,long time){}
    private static final Map<Level,LinkedHashMap<Pair,Stamp>> pending=new WeakHashMap<>();
    public static void register(IEventBus bus){bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1").playToClient(Attribution.TYPE,Attribution.CODEC,(msg,c)->{var level=c.player().level();var map=pending.computeIfAbsent(level,k->new LinkedHashMap<>());map.entrySet().removeIf(e->level.getGameTime()-e.getValue().time()>40);while(map.size()>=64)map.remove(map.keySet().iterator().next());map.put(new Pair(msg.shooter(),msg.target()),new Stamp(msg.weapon(),level.getGameTime()));}));}
    public static void before(LivingDeathEvent e){var hit=e.getSource().getDirectEntity();if(hit==null||!(e.getEntity().level() instanceof ServerLevel world))return;var shooter=hit instanceof net.minecraft.world.entity.projectile.Projectile p&&p.getOwner() instanceof LivingEntity?p.getOwner():e.getSource().getEntity();if(shooter==null)return;String gun=hit.getPersistentData().getString("JunranPortedWeapon");if(gun.isEmpty()&&hit instanceof ProjectileEntity p)gun=PackBridge.firedId(p.getGunItemId());if(gun==null||!gun.startsWith("sbw_tacz:g/"))return;var id=ResourceLocation.tryParse(gun);if(id!=null&&BuiltInRegistries.ITEM.containsKey(id))PacketDistributor.sendToPlayersInDimension(world,new Attribution(shooter.getUUID(),e.getEntity().getUUID(),id));}
    public static ItemStack resolve(ItemStack normal,Level level,Entity shooter,Entity target){var map=pending.get(level);if(map==null||shooter==null||target==null)return normal;var stamp=map.remove(new Pair(shooter.getUUID(),target.getUUID()));if(stamp==null||level.getGameTime()-stamp.time()>40||!BuiltInRegistries.ITEM.containsKey(stamp.id()))return normal;return new ItemStack(BuiltInRegistries.ITEM.get(stamp.id()));}
}
