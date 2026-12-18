package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.init.ModItems;
import io.netty.buffer.ByteBuf;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import dev.junran.forge.RegisterPayloadHandlersEvent;

public final class AmmoStrip extends Item {
    @Override public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> accept){
        dev.junran.gunworkshop.client.FoldingChainRenderer.register(accept);
    }
    public static final int INSERT = 23;
    public static final int DURATION = 38;
    private static final String VISUAL = "WorkshopStripMotion";
    private record Action(ItemStack gun, ItemStack supply, int slot, long start, boolean empty,int duration,int seat,
                          net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> level) {}
    private static final java.util.Map<ServerPlayer,Action> actions = new java.util.WeakHashMap<>();
    private final int legacyRounds;
    public static final int CAPACITY=6;

    public static int rounds(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof AmmoStrip strip)) return 0;
        if (strip.legacyRounds>0) return strip.legacyRounds;
        return Integer.bitCount(MagazineContents.mask(MagazineContents.positions(stack)));
    }

    public record Motion(float age, int capacity, int remaining, boolean inserted,int visible,int shells,float elapsed,boolean empty) {}
    public static boolean compatible(ItemStack stack){
        return stack.is(RevolverCylinder.FAMILY);
    }
    public static net.minecraft.core.NonNullList<ItemStack> contents(ItemStack chain){
        var slots=MagazineContents.positions(chain);
        if(chain.getItem() instanceof AmmoStrip strip && strip.legacyRounds>0)
            for(int i=0;i<strip.legacyRounds;i++)slots.set(i,ModItems.RIFLE_AMMO.get().getDefaultInstance());
        return slots;
    }
    public static int shells(java.util.List<ItemStack> slots){
        int bits=0;
        for(int i=0;i<slots.size();i++)if(slots.get(i).is(ModItems.SHOTGUN_AMMO.get()))bits|=1<<i;
        return bits;
    }
    public static Motion motion(ItemStack stack,long tick,float partial) {
        var data = dev.junran.forge.CustomData.get(stack);
        if(data==null || !data.getUnsafe().contains(VISUAL))return null;
        var tag=data.getUnsafe().getCompound(VISUAL);
        float age=tick-tag.getLong("Start")+partial;
        int duration=tag.contains("Duration")?tag.getInt("Duration"):DURATION;
        if(age<0 || age>=duration)return null;
        return new Motion(age*DURATION/duration,tag.getInt("Capacity"),tag.getInt("Remaining"),tag.getBoolean("Inserted"),tag.getInt("Visible"),tag.getInt("Shells"),age,tag.getBoolean("Empty"));
    }
    public static boolean moving(net.minecraft.world.entity.LivingEntity p) {
        return motion(ShieldReloadPose.gun(p),p.level().getGameTime(),0)!=null;
    }
    private static void mark(Action a,int capacity,int remaining,boolean inserted,java.util.List<ItemStack> slots) {
        var tag=new net.minecraft.nbt.CompoundTag();
        tag.putLong("Start",a.start);tag.putInt("Duration",a.duration);tag.putBoolean("Empty",a.empty);
        tag.putInt("Capacity",capacity);
        tag.putInt("Remaining",remaining);
        tag.putBoolean("Inserted",inserted);
        tag.putInt("Visible",MagazineContents.mask(slots));tag.putInt("Shells",shells(slots));
        dev.junran.forge.CustomData.update(a.gun,t->t.put(VISUAL,tag));
    }
    private static void finish(ServerPlayer p) {
        var action=actions.remove(p);
        if(action!=null)dev.junran.forge.CustomData.update(action.gun,t->t.remove(VISUAL));
    }
    public AmmoStrip(int legacyRounds){
        super(new Properties().stacksTo(legacyRounds==0 ? 1 : 16));
        this.legacyRounds=legacyRounds;
    }

    @Override public boolean overrideOtherStackedOnMe(ItemStack chain,ItemStack cursor,net.minecraft.world.inventory.Slot slot,
            net.minecraft.world.inventory.ClickAction action,Player player,net.minecraft.world.entity.SlotAccess carried) {
        if (legacyRounds!=0 || action!=net.minecraft.world.inventory.ClickAction.SECONDARY
                || !slot.allowModification(player) || !compatible(cursor)) return false;
        if (MagazineContents.fill(chain,cursor,CAPACITY)>0) slot.setChanged();
        return true;
    }

    @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,
            Player player,net.minecraft.world.InteractionHand hand) {
        var chain=player.getItemInHand(hand);
        if(legacyRounds==0 && player.isShiftKeyDown()){
            if(player instanceof ServerPlayer server)ChainMenu.open(server,hand);
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(chain,level.isClientSide());
        }
        if (legacyRounds!=0 || rounds(chain)>=CAPACITY) return net.minecraft.world.InteractionResultHolder.pass(chain);
        var supply=MagazineContents.firstCarried(player, AmmoStrip::compatible);
        if (supply.isEmpty()) return net.minecraft.world.InteractionResultHolder.pass(chain);
        if (!level.isClientSide()) {
            MagazineContents.fill(chain,supply,CAPACITY);
            player.getInventory().setChanged();
        }
        return net.minecraft.world.InteractionResultHolder.sidedSuccess(chain,level.isClientSide());
    }

    @Override public boolean isBarVisible(ItemStack stack){return true;}
    @Override public int getBarWidth(ItemStack stack){return Math.round(13f*rounds(stack)/CAPACITY);}
    @Override public int getBarColor(ItemStack stack){return 0xD4A454;}

    @Override public void appendHoverText(ItemStack stack,net.minecraft.world.level.Level context,java.util.List<net.minecraft.network.chat.Component> lines,net.minecraft.world.item.TooltipFlag flag){
        lines.add(net.minecraft.network.chat.Component.translatable("junran_gun_workshop.strip.help",
                net.minecraft.network.chat.Component.keybind("key.superbwarfare.reload"),rounds(stack)));
    }

    public record Load(int slot) implements CustomPacketPayload {
        static final Type<Load> ID=new Type<>(Load.class,new ResourceLocation("junran_gun_workshop:load_strip"));
        static final StreamCodec<Load> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Load::slot,Load::new);
        public Type<Load> type(){return ID;}
    }
    public static void register(IEventBus bus){
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.PlayerTickEvent event)->{if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(event.player instanceof ServerPlayer p)tick(p);
        });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event)->{
            if(event.getEntity() instanceof ServerPlayer p)finish(p);
        });
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent event)->event.registrar("1").playToServer(Load.ID,Load.CODEC,(msg,ctx)->{
            if(ctx.player() instanceof ServerPlayer p && p.getInventory().selected==msg.slot())load(p);
        }));
    }
    public static ItemStack find(Player p,int need){
        return need<=0 ? ItemStack.EMPTY : MagazineContents.firstCarried(p,stack->rounds(stack)>0);
    }
    public static boolean hasSupply(Player p,GunData gun){
        return dev.junran.gunworkshop.bridge.PackBridge.allowsStrip(gun.stack)&&!MagazineContents.firstCarried(p, stack->rounds(stack)>0 && RevolverCylinder.fits(gun,contents(stack))).isEmpty();
    }
    public static void load(ServerPlayer p){
        var stack=ShieldReloadPose.gun(p);
        if(!dev.junran.gunworkshop.bridge.PackBridge.allowsStrip(stack) || actions.containsKey(p) || !RevolverCylinder.available(p,stack) || p.containerMenu!=p.inventoryMenu)return;
        var gun=GunData.from(stack);
        long now=p.level().getGameTime();
        if(gun.shootTimer.get()>0 || RevolverCylinder.rolling(gun.stack,now))return;
        RevolverCylinder.migrate(gun,p);
        int need=6-gun.ammo.get();
        if(need<=0)return;
        var supply=MagazineContents.firstCarried(p, chain -> rounds(chain)>0 && RevolverCylinder.fits(gun,contents(chain)));
        if(supply.isEmpty())return;
        if(ShieldReloadPose.defer(p,gun.stack,true))return;
        boolean empty=gun.ammo.get()==0;var spec=dev.junran.gunworkshop.bridge.PackBridge.stripSpec(stack,empty);
        var action=new Action(gun.stack,supply,p.getInventory().selected,now,empty,spec==null?DURATION:spec.get("duration").getAsInt(),spec==null?INSERT:spec.get("seat").getAsInt(),p.level().dimension());
        actions.put(p,action);
        mark(action,rounds(supply),rounds(supply),false,contents(supply));
        p.inventoryMenu.broadcastChanges();
    }
    private static void tick(ServerPlayer p) {
        var action=actions.get(p);
        if(action==null)return;
        long age=p.level().getGameTime()-action.start;
        if(age<0 || age>=action.duration || !p.isAlive() || p.isSpectator() || p.isPassenger()
                || p.getInventory().selected!=action.slot || ShieldReloadPose.gun(p)!=action.gun
                || p.level().dimension()!=action.level || p.containerMenu!=p.inventoryMenu) {
            finish(p);
            return;
        }
        var gun=GunData.from(action.gun);
        if(gun.reloading()) {finish(p);return;}
        var visual=motion(action.gun,p.level().getGameTime(),0);
        if(visual==null){finish(p);return;}
        var spec=dev.junran.gunworkshop.bridge.PackBridge.stripSpec(action.gun,action.empty);
        if(spec!=null){var cue=spec.getAsJsonObject("sounds").get(Long.toString(age));if(cue!=null){var id=ResourceLocation.tryParse(cue.getAsString());if(id!=null)p.level().playSound(null,p.getX(),p.getY(),p.getZ(),net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id),SoundSource.PLAYERS,.8f,1f);}}
        if(visual.inserted)return;
        int capacity=rounds(action.supply);
        boolean present=p.getOffhandItem()==action.supply || p.getInventory().items.stream().anyMatch(stack->stack==action.supply);
        if(!present || action.supply.isEmpty() || capacity!=visual.capacity || gun.ammo.get()>=6){finish(p);return;}
        if(age<action.seat)return;
        var chain=action.supply;
        var slots=contents(chain);
        int added=RevolverCylinder.transfer(gun,slots);
        if(added==0){finish(p);return;}
        if (((AmmoStrip)chain.getItem()).legacyRounds>0) {
            var converted=GunWorkshop.CHAIN.get().getDefaultInstance();
            MagazineContents.store(converted,slots);
            if(p.getOffhandItem()==chain && chain.getCount()==1)p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,converted);
            else {chain.shrink(1);if(!p.getInventory().add(converted))p.drop(converted,false);}
        } else MagazineContents.store(chain,slots);
        mark(action,capacity,capacity-added,true,slots);
        if(spec==null)p.level().playSound(null,p.getX(),p.getY(),p.getZ(),SoundEvents.IRON_TRAPDOOR_CLOSE,SoundSource.PLAYERS,.35f,1.5f);
        p.inventoryMenu.broadcastChanges();
    }
}
