package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.ActiveGun;
import com.atsuishio.superbwarfare.data.gun.GunData;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class RevolverCylinder {
    private RevolverCylinder(){}
    private static final int CHAMBERS=6;
    private static final String KEY="WorkshopCylinder";
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> FAMILY=net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,ResourceLocation.parse("junran_gun_workshop:ammo/trachelium"));
    private static String id(ItemStack s){return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    public static ItemStack model(com.atsuishio.superbwarfare.data.gun.AmmoConsumer c){return c.getPlayerAmmoType()!=null?c.getPlayerAmmoType().getItemStack(1):c.stack();}
    private static int typeOf(GunData g,ItemStack round){
        if(!round.is(FAMILY))return -1;var types=g.get(com.atsuishio.superbwarfare.data.gun.GunProp.AMMO_CONSUMER);
        for(int i=0;i<types.size();i++)if(model(types.get(i)).is(round.getItem()))return i;
        return -1;
    }
    private static ItemStack stored(net.minecraft.nbt.CompoundTag state,int pos){
        var key=ResourceLocation.tryParse(state.getString("Round"+pos));
        return key==null?ItemStack.EMPTY:net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(key).map(it->it.getDefaultInstance()).orElse(ItemStack.EMPTY);
    }
    // Preserve exact item IDs rather than consumer indices, which can change on a data reload.
    private static void remember(GunData g,net.minecraft.nbt.CompoundTag s,int bits){
        var selected=model(g.selectedAmmoConsumer());
        for(int i=0;i<6;i++){if((bits&(1<<i))==0)s.remove("Round"+i);else if(!s.contains("Round"+i))s.putString("Round"+i,id(selected));}
        s.putInt("Loaded",bits);s.putInt("Schema",2);
    }
    public static void migrate(GunData g,ServerPlayer p){
        if(!g.stack.is(RoundLoading.REVOLVERS))return;
        var old=state(g.stack);int bits=mask(old,g.ammo.get());
        if(old.getInt("Schema")==2 && old.getInt("Loaded")==bits)return;
        var s=old.copy();int refund=0;
        if(s.getInt("Schema")!=2){int foreign=bits&s.getInt("Shells")&s.getInt("Typed");
            if(g.selectedAmmoType.get()==1){foreign|=bits&~s.getInt("Typed");refund+=g.virtualAmmo.get();g.virtualAmmo.reset();}
            refund+=Integer.bitCount(foreign);bits&=~foreign;
            g.selectedAmmoType.set(0);g.ammo.set(Integer.bitCount(bits));g.cachedBackupAmmo=-1;g.save();g.invalidateProperties();
            s.remove("Shells");s.remove("Typed");
        }
        remember(g,s,bits);write(g.stack,s);
        if(refund>0){var item=com.atsuishio.superbwarfare.init.ModItems.SHOTGUN_AMMO.get();while(refund>0){int n=Math.min(64,refund);p.getInventory().placeItemBackInInventory(new ItemStack(item,n));refund-=n;}}
    }
    public static final int STEP=0, HOLD=1, RELEASE=2, DRY=3;
    private static final int LEASE=36;

    public record Turn(int slot,int action) implements CustomPacketPayload {
        static final Type<Turn> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:turn_cylinder"));
        static final StreamCodec<ByteBuf,Turn> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Turn::slot,
                ByteBufCodecs.VAR_INT,Turn::action,Turn::new);
        public Type<Turn> type(){return ID;}
    }
    public static void register(IEventBus bus){
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Pre e)->{
            if(e.getEntity() instanceof ServerPlayer p && p.getMainHandItem().is(RoundLoading.REVOLVERS))migrate(GunData.from(p.getMainHandItem()),p);
        });
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(Turn.ID,Turn.CODEC,(msg,ctx)->{
            if(ctx.player() instanceof ServerPlayer player && player.getInventory().selected==msg.slot() && available(player))
                turn(player,msg.action());
        }));
    }
    public static boolean available(Player player){
        return available(player,player.getMainHandItem());
    }
    public static boolean available(Player player,ItemStack stack){
        if(!player.isAlive() || player.isSpectator() || player.isPassenger() || !stack.is(RoundLoading.REVOLVERS))return false;
        var gun=GunData.from(stack);
        return !AmmoStrip.moving(player) && !gun.reloading() && !ActiveGun.isDeployed(gun,player.level().isClientSide());
    }
    private static net.minecraft.nbt.CompoundTag state(ItemStack stack){
        var custom=stack.get(DataComponents.CUSTOM_DATA);
        return custom==null?new net.minecraft.nbt.CompoundTag():custom.getUnsafe().getCompound(KEY);
    }
    private static void write(ItemStack stack,net.minecraft.nbt.CompoundTag state){
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.put(KEY,state));
    }
    private static int index(net.minecraft.nbt.CompoundTag s){return Math.floorMod(s.getInt("Index"),CHAMBERS);}
    private static boolean rolling(net.minecraft.nbt.CompoundTag s,long now){
        return s.contains("Hold") && now>=s.getLong("Hold") && now<=s.getLong("Lease");
    }
    public static boolean rolling(ItemStack stack,long now){return rolling(state(stack),now);}
    // Older saves only contain a total. Fill forward from the current position;
    // subsequent native reloads fill empty slots without moving existing rounds.
    private static int mask(net.minecraft.nbt.CompoundTag s,int ammo){
        int bits=s.getInt("Loaded")&63;
        int target=Mth.clamp(ammo,0,CHAMBERS);
        for(int i=0;i<CHAMBERS && Integer.bitCount(bits)!=target;i++){
            int bit=1<<((index(s)+i)%CHAMBERS);
            if(Integer.bitCount(bits)<target)bits|=bit;else bits&=~bit;
        }
        return bits;
    }
    private static void settle(net.minecraft.nbt.CompoundTag s,int next,float from,long now,int ticks){
        s.remove("Hold");s.remove("Lease");
        s.putInt("Index",next);s.putLong("Start",now);s.putInt("Duration",ticks);
        s.putFloat("From",from);
        float travel=(next*60f-from)%360;
        if(travel<0)travel+=360;
        s.putFloat("To",from+travel);
    }
    private static void turn(ServerPlayer p,int action){
        ItemStack stack=p.getMainHandItem();
        long now=p.level().getGameTime();
        if(action==DRY){
            if(WorkshopAbilities.displayOnly(p,stack))return;
            if(p.containerMenu==p.inventoryMenu && !p.hasEffect(com.atsuishio.superbwarfare.init.ModMobEffects.SHOCK)
                    && !p.getCooldowns().isOnCooldown(stack.getItem()))tryEmpty(p,GunData.from(stack));
            return;
        }
        var s=state(stack).copy();
        s.putInt("Loaded",mask(s,GunData.from(stack).ammo.get()));
        float from=angle(stack,now,0)%360;
        if(action==HOLD){
            if(!rolling(s,now)){
                s.putLong("Hold",now);s.putFloat("From",from);
                s.putInt("Index",p.getRandom().nextInt(CHAMBERS));
            }
            s.putLong("Lease",now+LEASE);
        }else if(action==RELEASE){
            if(!rolling(s,now))return;
            settle(s,p.getRandom().nextInt(CHAMBERS),from,now,4);
        }else if(action==STEP){
            if(rolling(s,now) || s.contains("Start") && s.getLong("Start")==now)return;
            settle(s,(index(s)+1)%CHAMBERS,from,now,4);
        }else return;
        write(stack,s);
        if(action!=HOLD || s.getLong("Hold")==now)
            p.level().playSound(null,p.getX(),p.getY(),p.getZ(),SoundEvents.LEVER_CLICK,SoundSource.PLAYERS,.38f,1.65f);
    }
    public static boolean ready(ItemStack stack,long now){
        var s=state(stack);
        return AmmoStrip.motion(stack,now,0)==null && !rolling(s,now) && (now>=s.getLong("NextPull") || now<s.getLong("LastPull"));
    }
    public static boolean pull(com.atsuishio.superbwarfare.data.gun.ShootParameters shot){
        if(!(shot.shooter instanceof ServerPlayer p) || (shot.data.stack!=p.getMainHandItem() && !(DualPistols.paired(p) && shot.data.stack==p.getOffhandItem())) || !shot.data.stack.is(RoundLoading.REVOLVERS))return true;
        return advance(p,shot.data);
    }
    static boolean sceneClick(ServerPlayer p,GunData gun){
        if(!ready(gun.stack,p.level().getGameTime()) || !advance(p,gun))return false;
        gun.ammo.set(Math.max(0,gun.ammo.get()-1));gun.save();return true;
    }
    static boolean tryEmpty(ServerPlayer p,GunData gun){
        if(!gun.stack.is(RoundLoading.REVOLVERS) || gun.ammo.get()>0)return false;
        if(available(p,gun.stack))advance(p,gun);
        return true;
    }
    private static boolean advance(ServerPlayer p,GunData gun){
        migrate(gun,p);
        ItemStack stack=gun.stack;
        long now=p.level().getGameTime();
        var s=state(stack).copy();
        if(AmmoStrip.moving(p) || CowboyDraw.drawing(p) || rolling(s,now) || !CowboyDraw.fastPull(p,stack) && now<s.getLong("NextPull") && now>=s.getLong("LastPull"))return false;
        int bits=mask(s,gun.ammo.get());
        int pos=index(s),bit=1<<pos;
        boolean live=(bits&bit)!=0;
        if(live){
            var round=stored(s,pos);int type=typeOf(gun,round);
            if(type<0)return false;
            if(type!=gun.selectedAmmoType.get()){gun.selectedAmmoType.set(type);gun.save();gun.invalidateProperties();}
        }
        s.remove("Round"+pos);
        s.putInt("Loaded",bits&~bit);
        settle(s,(pos+1)%CHAMBERS,angle(stack,now,0)%360,now,3);
        int gap=Math.max(1,(int)Math.ceil(1200.0/Math.max(1,gun.get(com.atsuishio.superbwarfare.data.gun.GunProp.RPM))));
        s.putLong("LastPull",now);s.putLong("NextPull",now+gap);
        write(stack,s);
        if(!live){
            p.playNotifySound(SoundEvents.DISPENSER_FAIL,SoundSource.PLAYERS,.45f,1.65f);
            CowboyDraw.fired(p,stack);
        }
        return live;
    }
    public static float hammer(ItemStack stack,long now,float partial){
        var s=state(stack);
        if(!s.contains("LastPull"))return 0;
        float age=now-s.getLong("LastPull")+partial;
        if(age<0 || age>=4)return 0;
        // A short, visible pose for each accepted input, including an empty chamber.
        return age<1?Mth.lerp(age,.55f,1):1-(float)Mth.smoothstep((age-1)/3);
    }
    public static int loadedMask(GunData gun){return mask(state(gun.stack),gun.ammo.get());}
    public static boolean fits(GunData gun,java.util.List<ItemStack> slots){
        var state=state(gun.stack);
        int occupied=mask(state,gun.ammo.get());
        for(int i=0;i<CHAMBERS;i++)
            if(typeOf(gun,slots.get(i))>=0 && (occupied & 1<<((index(state)+i)%CHAMBERS))==0)return true;
        return false;
    }

    // Link 1 aligns with the current chamber. An occupied chamber leaves its round on the chain.
    public static int transfer(GunData gun,java.util.List<ItemStack> slots){
        var state=state(gun.stack).copy();
        int occupied=mask(state,gun.ammo.get()),before=occupied;
        if(state.getInt("Schema")!=2 && (state.getInt("Shells")!=0 || gun.selectedAmmoType.get()!=0))return 0;
        remember(gun,state,occupied);
        for(int i=0;i<CHAMBERS;i++){
            int pos=(index(state)+i)%CHAMBERS,bit=1<<pos;
            var entry=slots.get(i);
            if(typeOf(gun,entry)<0 || (occupied&bit)!=0)continue;
            occupied|=bit; state.putString("Round"+pos,id(entry));
            slots.set(i,ItemStack.EMPTY);
        }
        int added=Integer.bitCount(occupied)-Integer.bitCount(before);
        if(added>0){
            state.putInt("Loaded",occupied);
            gun.ammo.set(Integer.bitCount(occupied));gun.save();write(gun.stack,state);
        }
        return added;
    }
    /** Native reserve policy applies to standard rounds; each variant refunds its own consumer. */
    public static boolean refundMixed(GunData gun,net.minecraft.world.entity.Entity entity){
        if(!gun.stack.is(RoundLoading.REVOLVERS) || !(entity instanceof ServerPlayer p))return false;
        migrate(gun,p);if(p.isCreative())return false;
        var s=state(gun.stack).copy();int bits=mask(s,gun.ammo.get());
        var types=gun.get(com.atsuishio.superbwarfare.data.gun.GunProp.AMMO_CONSUMER);
        if(!WorkshopAbilities.physical(p) && gun.virtualAmmo.get()>0){gun.selectedAmmoConsumer().withdraw(p,gun.virtualAmmo.get());gun.virtualAmmo.reset();}
        for(int pos=0;pos<CHAMBERS;pos++)if((bits&(1<<pos))!=0){var round=stored(s,pos);int type=typeOf(gun,round);
            if(type>=0)types.get(type).withdraw(p,1);else if(!round.isEmpty())p.getInventory().placeItemBackInInventory(round);
            s.remove("Round"+pos);
        }
        gun.ammo.reset();gun.cachedBackupAmmo=-1;gun.save();s.putInt("Loaded",0);write(gun.stack,s);return true;
    }
    public static int fillSlot(GunData gun,int count){
        var s=state(gun.stack);int bits=mask(s,count);
        for(int i=0;i<CHAMBERS;i++){int pos=(index(s)+i)%CHAMBERS;if((bits&(1<<pos))==0)return pos;}
        return -1;
    }
    public static void loaded(GunData gun){
        var s=state(gun.stack).copy();
        s.putInt("Loaded",mask(s,gun.ammo.get()));write(gun.stack,s);
    }
    public static float angle(ItemStack stack,long now,float partial){
        var s=state(stack);
        if(rolling(s,now))return s.getFloat("From")+((now-s.getLong("Hold"))%20+partial)*36f;
        long elapsed=now-s.getLong("Start");
        int duration=s.getInt("Duration");
        if(duration<1 || elapsed<0 || elapsed>=duration)return 60f*index(s);
        float t=Mth.clamp((elapsed+partial)/duration,0,1);
        return Mth.lerp(1-(1-t)*(1-t),s.getFloat("From"),s.getFloat("To"));
    }
}
