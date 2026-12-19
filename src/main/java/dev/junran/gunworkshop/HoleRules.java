package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.atsuishio.superbwarfare.entity.vehicle.base.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.*;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.*;

public final class HoleRules {
    public static final String MARK="JunranBlockImpact",VEHICLE="@vehicle",TURRET="@turret",KEEP="@keep";
    public static final String BOUNCE="@bounce",PASS="@pass",BODIES="@bodies",DECALS="@decals";
    public static boolean enabled(CompoundTag rules,String key){return rules.contains(key)?rules.getInt(key)==1:BOUNCE.equals(key)||PASS.equals(key)||BODIES.equals(key);}
    public static final class World extends SavedData{
        final CompoundTag values;World(){this(new CompoundTag());}World(CompoundTag n){values=n;}
        public CompoundTag save(CompoundTag n,net.minecraft.core.HolderLookup.Provider r){n.put("Rules",values.copy());return n;}
    }
    private static final SavedData.Factory<World> FACTORY=new SavedData.Factory<>(World::new,(n,r)->new World(n.getCompound("Rules")),null);
    static World world(ServerLevel l){return l.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY,"junran_block_impact_rules");}
    public static boolean keep(ServerLevel l){return world(l).values.getInt(KEEP)>0;}
    public static String gun(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    public static String key(String gun,AmmoConsumer c,int index){
        // The consumer's own ammo/slot and ordinal distinguish payloads that share an entity type.
        return gun+"#"+index+":"+String.join(",",c.getAmmo())+":"+Objects.toString(c.getAmmoSlot(),"");
    }
    public static void stamp(Entity entity,ShootParameters shot){
        if(!(entity instanceof net.minecraft.world.entity.projectile.Projectile))return;
        var d=shot.data;var g=d.stack==null||d.stack.isEmpty()?BuiltInRegistries.ITEM.getKey(d.item).toString():gun(d.stack);var a=d.get(GunProp.AMMO_CONSUMER);int i=d.selectedAmmoType.get();
        var mark=new CompoundTag();mark.putString("Gun",g);
        if(i>=0&&i<a.size())mark.putString("Ammo",key(g,a.get(i),i));
        if(shot.ammoSupplier instanceof VehicleEntity v){
            mark.putString("Mount",mount(v));mark.putString("Platform",BuiltInRegistries.ENTITY_TYPE.getKey(v.getType()).toString());
        }
        if(shot.shooter instanceof ServerPlayer p)mark.putUUID("Player",p.getUUID());
        entity.getPersistentData().put(MARK,mark);
    }
    private static final class MountTags {
        static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> TURRETS=net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,ResourceLocation.parse("junran_gun_workshop:turrets"));
    }
    static String mount(VehicleEntity v){return v instanceof ArtilleryEntity||v.getType().is(MountTags.TURRETS)?TURRET:VEHICLE;}
    public static int setting(CompoundTag values,ImpactProfile.Field field,String key){
        if(key.isEmpty())return -1;
        int v=values.getInt(field.prefix+key);
        return field.valid(v)?v:-1;
    }
    public static int resolve(CompoundTag values,ImpactProfile.Field field,String gun,String ammo,ImpactProfile defaults,double scale){
        int v=setting(values,field,ammo);
        if(v<0)v=setting(values,field,gun);
        if(v>0)return v;
        // Legacy depth presets only scale inherited penetration, never radius or range.
        return field.clamp(field.get(defaults)*switch(field){
            case PENETRATION->scale;case DESTRUCTION,RANGE->1.;
        });
    }
    public static ImpactProfile profile(CompoundTag values,String gun,String ammo,double scale,double damage,double speed){
        var base=ImpactProfile.preset(gun,ammo);
        if(base==null)base=ImpactProfile.automatic(damage,speed);
        return new ImpactProfile(resolve(values,ImpactProfile.Field.PENETRATION,gun,ammo,base,scale),
                resolve(values,ImpactProfile.Field.DESTRUCTION,gun,ammo,base,scale),
                resolve(values,ImpactProfile.Field.RANGE,gun,ammo,base,scale));
    }
    public static double scale(CompoundTag values,String mount,String gun,String ammo,boolean ordinary){
        if(!mount.isEmpty()&&values.getInt(mount)!=1)return 0;
        int tier=values.contains(ammo)&&!ammo.isEmpty()?values.getInt(ammo):values.contains(gun)&&!gun.isEmpty()?values.getInt(gun):-1;
        // A nonstandard entity can still belong to a registered Workshop/SBW item.
        // Do not enable unrelated projectiles just because their NBT contains a string.
        return switch(tier){
            case 0->0;case 1->.5;case 2->1;case 3->1.7;
            default->ordinary||!mount.isEmpty()||sourceItem(gun)!=null?1:0;
        };
    }
    public record Edit(String key,int value) implements CustomPacketPayload{
        static final Type<Edit> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:impact_edit"));public Type<Edit> type(){return ID;}}
    public record State(CompoundTag values,boolean edit) implements CustomPacketPayload{
        static final Type<State> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:impact_state"));public Type<State> type(){return ID;}}
    static void sync(ServerPlayer p){PacketDistributor.sendToPlayer(p,new State(world(p.serverLevel()).values.copy(),BlockHoles.editable(p)));}
    private static GunItem sourceItem(String key){
        var id=ResourceLocation.tryParse(key);
        return id!=null&&BuiltInRegistries.ITEM.getOptional(id).orElse(null) instanceof GunItem item?item:null;
    }
    private static boolean valid(String k,int v){
        if(k.equals(VEHICLE)||k.equals(TURRET)||k.equals(DECALS)||k.equals(KEEP)||k.equals(BOUNCE)||k.equals(PASS)||k.equals(BODIES))return v==0||v==1;
        boolean field=false;
        for(var f:ImpactProfile.Field.values())if(k.startsWith(f.prefix)){
            if(v!=-1&&!f.valid(v))return false;
            k=k.substring(f.prefix.length());field=true;break;
        }
        if(k.isEmpty()||(!field&&(v< -1||v>3)))return false;
        int at=k.indexOf('#');
        var item=sourceItem(at<0?k:k.substring(0,at));if(item==null)return false;if(at<0)return true;
        var id=BuiltInRegistries.ITEM.getKey(item).toString();
        var ammo=GunData.from(item.getDefaultInstance()).get(GunProp.AMMO_CONSUMER);for(int i=0;i<ammo.size();i++)if(key(id,ammo.get(i),i).equals(k))return true;return false;
    }
    static void register(IEventBus b){b.addListener((RegisterPayloadHandlersEvent e)->{var r=e.registrar("2");
        r.playToServer(Edit.ID,StreamCodec.<RegistryFriendlyByteBuf,Edit>of((o,m)->{o.writeUtf(m.key,512);o.writeVarInt(m.value);},i->new Edit(i.readUtf(512),i.readVarInt())),(m,c)->{
            if(!(c.player() instanceof ServerPlayer p))return;
            if(!m.key.isEmpty()&&BlockHoles.editable(p)&&valid(m.key,m.value)){var w=world(p.serverLevel());
                if(m.value<0)w.values.remove(m.key);else w.values.putInt(m.key,m.value);w.setDirty();p.server.getPlayerList().getPlayers().forEach(HoleRules::sync);
            }else sync(p);});
        r.playToClient(State.ID,StreamCodec.<RegistryFriendlyByteBuf,State>of((o,m)->{o.writeNbt(m.values);o.writeBoolean(m.edit);},i->new State(Objects.requireNonNull(i.readNbt()),i.readBoolean())),(m,c)->{
            c.player().getPersistentData().put("JunranImpactRules",m.values);c.player().getPersistentData().putBoolean("JunranImpactAdmin",m.edit);});});}
}
