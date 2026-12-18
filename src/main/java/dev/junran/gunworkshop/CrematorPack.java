package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.List;

public final class CrematorPack extends Item {
    public static final ResourceLocation GUN = id("cremator");
    public static final int CONTINUOUS_COST=100, PILOT_COST=1, PULSE_COST=1000, PILOT_IDLE_TICKS=240;
    public static final int CAPACITY=150*20*CONTINUOUS_COST;
    private static final String SPENT="cremator_fuel_units_used", OLD_TICKS="cremator_spent_ticks";
    private static final String DEADLINE="cremator_pilot_until", IDLE_PAID="cremator_idle_paid";
    private static final java.util.WeakHashMap<Player,ItemStack> litGuns=new java.util.WeakHashMap<>();
    private static boolean curios(){return net.neoforged.fml.ModList.get().isLoaded("curios");}
    private static class Back {
        static top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler slots(LivingEntity user){
            return top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(user).flatMap(i->i.getStacksHandler("back")).map(i->i.getStacks()).orElse(null);
        }
        static ItemStack get(LivingEntity user){var h=slots(user);if(h!=null)for(int i=0;i<h.getSlots();i++)if(h.getStackInSlot(i).getItem() instanceof CrematorPack)return h.getStackInSlot(i);return ItemStack.EMPTY;}
        static boolean insert(LivingEntity user,ItemStack pack){var h=slots(user);if(h==null || !get(user).isEmpty())return false;
            for(int i=0;i<h.getSlots();i++)if(h.getStackInSlot(i).isEmpty() && h.isItemValid(i,pack) && h.insertItem(i,pack.copyWithCount(1),false).isEmpty()){pack.shrink(1);return true;}return false;}
    }
    public static ItemStack tank(LivingEntity user){return curios()?Back.get(user):ItemStack.EMPTY;}
    public static int remaining(ItemStack pack){return pack.getItem() instanceof CrematorPack?CAPACITY-used(pack):0;}
    public static float fraction(ItemStack pack){return remaining(pack)/(float)CAPACITY;}
    private static String seconds(ItemStack pack){return String.format(java.util.Locale.ROOT,"%.1f",remaining(pack)/(20.0*CONTINUOUS_COST));}
    static boolean pay(ItemStack pack,int amount){if(remaining(pack)<amount)return false;if(amount>0)setUsed(pack,used(pack)+amount);return true;}
    static int alreadyPaid(ItemStack gun,long now){var t=gun.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();return t.contains(IDLE_PAID)&&t.getLong(IDLE_PAID)==now?PILOT_COST:0;}
    private static final String FUEL_USED = "cremator_used";
    private static final String PILOT = "cremator_pilot";
    public static final int STOP_TICKS = 7;
    private static final String BEGIN = "cremator_begin", LAST = "cremator_last";
    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("junran_hd2", path); }

    public CrematorPack() { super(new Properties().stacksTo(1)); }
    static void register(IEventBus bus) {
        var items = DeferredRegister.createItems("junran_hd2");
        var pack = items.register("cremator_pack", CrematorPack::new);
        items.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey().location().equals(ResourceLocation.parse("superbwarfare:item"))) event.accept(pack);
        });
        NeoForge.EVENT_BUS.addListener(CrematorPack::refill);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e)->{
            var p=e.getEntity();if(p.level().isClientSide || !curios())return;
            var old=p.getItemBySlot(EquipmentSlot.CHEST);if(old.getItem() instanceof CrematorPack && Back.insert(p,old))p.setItemSlot(EquipmentSlot.CHEST,ItemStack.EMPTY);
        });
        CrematorJet.register(bus);
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var held=player.getItemInHand(hand);if(!curios())return InteractionResultHolder.pass(held);
        if(level.isClientSide)return InteractionResultHolder.success(held);
        return Back.insert(player,held)?InteractionResultHolder.consume(held):InteractionResultHolder.fail(held);
    }
    private static int used(ItemStack stack) {
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        if(tag.contains(SPENT))return Math.clamp(tag.getInt(SPENT),0,CAPACITY);
        int ticks=tag.contains(OLD_TICKS)?Math.clamp(tag.getInt(OLD_TICKS),0,960):4*Math.clamp(tag.getInt(FUEL_USED),0,240);
        return (int)Math.round(CAPACITY*(ticks/960.0));
    }
    private static void setUsed(ItemStack pack, int value) {
        CustomData.update(DataComponents.CUSTOM_DATA, pack, tag -> {tag.putInt(SPENT,value);tag.remove(FUEL_USED);tag.remove(OLD_TICKS);});
    }
    @Override public boolean isBarVisible(ItemStack stack) { return used(stack) > 0; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13f * (CAPACITY-used(stack))/CAPACITY); }
    @Override public int getBarColor(ItemStack stack) { return 0xe3a24e; }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("item.junran_hd2.cremator_pack.fuel", seconds(stack), CAPACITY/(20*CONTINUOUS_COST)));
        lines.add(Component.translatable("item.junran_hd2.cremator_pack.guide"));
    }
    private static void refill(PlayerInteractEvent.RightClickItem event) {
        var player = event.getEntity();
        var pack = tank(player);
        if (!player.isShiftKeyDown() || !(pack.getItem() instanceof CrematorPack) || used(pack)==0 || !event.getItemStack().is(Items.BLAZE_POWDER)) return;
        if (!player.level().isClientSide) {
            setUsed(pack, Math.max(0, used(pack)-CAPACITY/4));
            event.getItemStack().consume(1, player);
            player.displayClientMessage(Component.translatable("item.junran_hd2.cremator_pack.fuel", seconds(pack), CAPACITY/(20*CONTINUOUS_COST)), true);
        }
        event.setCancellationResult(net.minecraft.world.InteractionResult.sidedSuccess(player.level().isClientSide));
        event.setCanceled(true);
    }
    public static boolean isGun(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(GUN); }
    public static boolean equipped(Entity entity) {
        return entity instanceof LivingEntity living && !tank(living).isEmpty();
    }
    public static boolean supplied(Entity entity) {
        return entity instanceof LivingEntity living && remaining(tank(living))>0;
    }
    public static boolean ready(Entity owner, ItemStack gun) {
        var tag=gun.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        return tag.getBoolean(PILOT) && tag.getLong(DEADLINE)>owner.level().getGameTime() && supplied(owner);
    }
    private static void extinguish(ItemStack gun){CustomData.update(DataComponents.CUSTOM_DATA,gun,t->{t.remove(PILOT);t.remove(DEADLINE);t.remove(IDLE_PAID);});}
    static void idle(net.minecraft.server.level.ServerPlayer player,long now){
        var gun=player.getMainHandItem();var old=litGuns.get(player);
        if(old!=null&&old!=gun){extinguish(old);litGuns.remove(player);}
        if(!isGun(gun))return;
        var t=gun.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        if(!t.getBoolean(PILOT))return;
        if(!ready(player,gun)){extinguish(gun);litGuns.remove(player);return;}
        litGuns.put(player,gun);
        if(player.getAbilities().instabuild || t.contains(LAST)&&t.getLong(LAST)==now || alreadyPaid(gun,now)>0)return;
        var pack=tank(player);pay(pack,PILOT_COST);
        if(remaining(pack)==0)extinguish(gun);
        else CustomData.update(DataComponents.CUSTOM_DATA,gun,v->v.putLong(IDLE_PAID,now));
    }
    static void toggle(net.minecraft.server.level.ServerPlayer p,int slot) {
        var gun=p.getMainHandItem();
        if(!p.isAlive() || p.isSpectator() || p.getInventory().selected!=slot || !isGun(gun))return;
        boolean was=ready(p,gun);
        if(!was && !supplied(p)){p.displayClientMessage(Component.translatable("message.junran_hd2.pilot_dry"),true);return;}
        if(was)extinguish(gun);else CustomData.update(DataComponents.CUSTOM_DATA,gun,tag->{tag.putBoolean(PILOT,true);tag.putLong(DEADLINE,p.level().getGameTime()+PILOT_IDLE_TICKS);tag.remove(LAST);tag.remove(BEGIN);});
        p.displayClientMessage(Component.translatable(was?"message.junran_hd2.pilot_off":"message.junran_hd2.pilot_on"),true);
        if(!was)p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.FLINTANDSTEEL_USE,
                net.minecraft.sounds.SoundSource.PLAYERS,.5f,1.2f);
        p.inventoryMenu.broadcastChanges();
    }
    public static boolean pulse(ShootParameters shot) {
        if (!(shot.shooter instanceof net.minecraft.server.level.ServerPlayer player) || !ready(player,shot.data.stack)) return false;
        return CrematorJet.request(player,shot.data.selectedFireModeInfo().mode==com.atsuishio.superbwarfare.data.gun.FireMode.AUTO);
    }
    static void fired(net.minecraft.server.level.ServerPlayer player,ItemStack gun,long time,boolean first){
        CustomData.update(DataComponents.CUSTOM_DATA,gun,tag->{if(first)tag.putLong(BEGIN,time);tag.putLong(LAST,time);tag.putLong(DEADLINE,time+PILOT_IDLE_TICKS);if(!supplied(player))tag.remove(PILOT);});
    }
    public static long start(ItemStack gun,long now) {
        var tag = gun.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        long age = now-tag.getLong(LAST);
        return tag.contains(LAST) && age>=0 && age<STOP_TICKS ? tag.getLong(BEGIN) : -1;
    }
}
