package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.init.ModDataComponents;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.*;
import io.netty.buffer.ByteBuf;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.List;

public final class BoxMagazine extends Item {
    private static final String SETTING="WorkshopBoxFeeds", INSERTED="WorkshopInstalledBox";
    final String pattern,round;final int limit;
    public BoxMagazine(){this("","",0);} public BoxMagazine(String gun,String round,int limit){super(new Properties().stacksTo(1));this.pattern=gun;this.round=round;this.limit=limit;}
    public static final java.util.Map<String,net.neoforged.neoforge.registries.DeferredItem<BoxMagazine>> TYPES=new java.util.LinkedHashMap<>();
    public static final java.util.Set<String> INDEXED=new java.util.HashSet<>();
    static void catalog(net.neoforged.neoforge.registries.DeferredRegister.Items register){try(var input=BoxMagazine.class.getResourceAsStream("/magazine-index.tsv")){if(input==null)throw new IllegalStateException("Missing magazine catalog");for(String l:new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().toList()){var a=l.split("\t");int size=Integer.parseInt(a[3]);INDEXED.add(a[1]);TYPES.put(a[1]+"/"+size,register.register(a[0],()->new BoxMagazine(a[1],a[2],size)));}}catch(java.io.IOException e){throw new IllegalStateException(e);}}
    public static String weapon(ItemStack s){return s.getItem() instanceof BoxMagazine m&&!m.pattern.isEmpty()?m.pattern:tag(s).getString("Gun");}
    public static String ammo(ItemStack s){return s.getItem() instanceof BoxMagazine m&&!m.round.isEmpty()?m.round:tag(s).getString("Round");}
    public static ItemStack forGun(GunData g){String k=dev.junran.gunworkshop.bridge.PackBridge.shellItem(g.stack,GunDataKt.magazineLevel(g));if(!k.isEmpty()){var item=item("sbw_tacz:"+k);if(item instanceof BoxMagazine)return item.getDefaultInstance();}var type=TYPES.get(id(g.stack)+"/"+g.get(GunProp.MAGAZINE));if(type!=null)return type.toStack();var s=GunWorkshop.BOX.toStack();bind(s,g.stack);return s;}
    @Override public Component getName(ItemStack s){return cap(s)>0?Component.translatable("junran.mag.name",item(weapon(s)).getDescription(),cap(s)):super.getName(s);}
    public static boolean fast(Player p){return !p.getPersistentData().getBoolean("WorkshopHandPack");}
    public record Packing(boolean fast) implements CustomPacketPayload {static final Type<Packing> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:pack_mode"));public Type<Packing> type(){return ID;}}
    public static boolean compatible(ItemStack mag,ItemStack loose){if(loose.isEmpty()||cap(mag)<=0)return false;if(loose.is(item(ammo(mag))))return true;var base=item(weapon(mag));if(!(base instanceof GunItem))return false;for(var c:GunData.from(base.getDefaultInstance()).get(GunProp.AMMO_CONSUMER))if(RevolverCylinder.model(c).is(loose.getItem()))return true;return false;}
    public static java.util.List<ItemStack> rounds(ItemStack s){var list=new java.util.ArrayList<ItemStack>();s.getOrDefault(DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.EMPTY).nonEmptyItems().forEach(v->list.add(v.copyWithCount(1)));if(list.isEmpty()&&count(s)>0)for(int i=0;i<count(s);i++)list.add(item(ammo(s)).getDefaultInstance());return list;}
    static void store(ItemStack s,java.util.List<ItemStack> r){s.set(DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.fromItems(r));set(s,r.size());}
    public static boolean enabled(Player p){return p!=null&&p.getPersistentData().getBoolean(SETTING);}
    public record Setting(boolean on) implements CustomPacketPayload {
        static final Type<Setting> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:box_feeds"));public Type<Setting> type(){return ID;}
    }
    private static void sync(ServerPlayer p){PacketDistributor.sendToPlayer(p,new Setting(enabled(p)));PacketDistributor.sendToPlayer(p,new Packing(fast(p)));MagazineReload.sync(p);}
    public static void register(IEventBus bus){MagazineReload.register(bus);MagazinePacking.register(bus);NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e)->{if(e.getEntity() instanceof ServerPlayer sp){if(sp.tickCount%20==0)MagazineUpgrades.inventory(sp);for(var hand:InteractionHand.values()){var st=sp.getItemInHand(hand);MagazineUpgrades.apply(sp,st);if(st.getItem() instanceof GunItem && MagazineReload.active(st))MagazineReload.idle(GunData.from(st));}}});bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playBidirectional(Packing.ID,ByteBufCodecs.BOOL.map(Packing::new,Packing::fast),(m,c)->{c.player().getPersistentData().putBoolean("WorkshopHandPack",!m.fast);if(c.player() instanceof ServerPlayer sp)sync(sp);}));bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playBidirectional(Setting.ID,ByteBufCodecs.BOOL.map(Setting::new,Setting::on),(m,c)->{var p=c.player();p.getPersistentData().putBoolean(SETTING,m.on);if(p instanceof ServerPlayer sp){MagazineUpgrades.inventory(sp);for(var h:InteractionHand.values())if(p.getItemInHand(h).getItem() instanceof GunItem)GunData.from(p.getItemInHand(h)).cachedBackupAmmo=-1;sync(sp);}}));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.Clone e)->{e.getEntity().getPersistentData().putBoolean(SETTING,enabled(e.getOriginal()));e.getEntity().getPersistentData().putBoolean("WorkshopHandPack",!fast(e.getOriginal()));});
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});}
    private static CompoundTag tag(ItemStack s){return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();}
    private static String id(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    private static Item item(String id){var rl=ResourceLocation.tryParse(id);return rl==null?Items.AIR:BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.AIR);}
    public static int count(ItemStack s){return Math.max(0,tag(s).getInt("Rounds"));}
    public static int cap(ItemStack s){return s.getItem() instanceof BoxMagazine m&&m.limit>0?m.limit:tag(s).getInt("Capacity");}
    public static boolean supports(GunData g){return g.stack.getItem() instanceof GunItem && FeedKind.of(g)==FeedKind.BOX;}
    public static boolean uses(Player p,GunData g){return MagazineReload.active(g.stack)?MagazineReload.physical(g.stack):enabled(p)&&supports(g);}
    public static boolean bind(ItemStack mag,ItemStack gun){if(!mag.is(GunWorkshop.BOX.get())||cap(mag)>0||!(gun.getItem() instanceof GunItem))return false;var g=GunData.from(gun);if(!supports(g))return false;
        CustomData.update(DataComponents.CUSTOM_DATA,mag,n->{n.putString("Gun",id(gun));n.putString("Round",id(RevolverCylinder.model(g.selectedAmmoConsumer())));n.putInt("Capacity",g.get(GunProp.MAGAZINE));});return true;}
    private static void set(ItemStack mag,int n){CustomData.update(DataComponents.CUSTOM_DATA,mag,t->t.putInt("Rounds",n));}
    public static boolean pack(ItemStack mag,ItemStack loose){if(!(mag.getItem() instanceof BoxMagazine)||!compatible(mag,loose)||count(mag)>=cap(mag))return false;var r=rounds(mag);r.add(loose.split(1));store(mag,r);return true;}
    @Override public boolean overrideStackedOnOther(ItemStack mag,Slot slot,ClickAction action,Player p){
        var gun=slot.getItem();if(action!=ClickAction.SECONDARY||slot.container!=p.getInventory()||!slot.allowModification(p)||!(gun.getItem() instanceof GunItem)||p.isSpectator())return false;
        if(p instanceof ServerPlayer && p.containerMenu!=p.inventoryMenu)return false;
        if(p.level().isClientSide&&!dev.junran.gunworkshop.client.MagazineHands.personal())return false;
        if(cap(mag)==0){if(!supports(GunData.from(gun)))return false;p.containerMenu.setCarried(forGun(GunData.from(gun)));return true;}
        if(!enabled(p))return false;var g=GunData.from(gun);
        if(!supports(g)||!fits(mag,g)||g.reloading()||g.reload.time()>0||mag.getCount()!=1)return true;
        if(p instanceof ServerPlayer sp && activeClaims(sp).stream().anyMatch(c->c.gun==gun||c.magazine==mag))return true;
        if(p instanceof ServerPlayer sp)MagazinePacking.show(sp,gun,mag);else dev.junran.gunworkshop.client.MagazineHands.creativeShow(p,slot,mag);
        var result=seat(p,g,mag,g.ammo.get()>0&&g.item.hasBulletInBarrel(g));p.containerMenu.setCarried(result);
        slot.setChanged();p.getInventory().setChanged();return true;
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player p,InteractionHand h){var mag=p.getItemInHand(h);if(cap(mag)==0){var other=p.getItemInHand(h==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);if(bind(mag,other))return InteractionResultHolder.sidedSuccess(forGun(GunData.from(other)),level.isClientSide);if(!level.isClientSide)p.displayClientMessage(Component.translatable("junran.mag.bind"),true);return InteractionResultHolder.fail(mag);}if(MagazinePacking.magHand(p)!=null)return InteractionResultHolder.consume(mag);if(!enabled(p)||!fast(p)||!p.getItemInHand(MagazinePacking.other(h)).isEmpty())return InteractionResultHolder.pass(mag);if(level.isClientSide)dev.junran.gunworkshop.client.MagazineOrderScreen.open(h);return InteractionResultHolder.sidedSuccess(mag,level.isClientSide);}
    @Override public void appendHoverText(ItemStack s,TooltipContext ctx,List<Component> lines,TooltipFlag flag){lines.add(cap(s)==0?Component.translatable("junran.mag.bind"):Component.translatable("junran.mag.info",item(weapon(s)).getDescription(),count(s),cap(s)));lines.add(Component.translatable("junran.mag.pack"));}
    static boolean fits(ItemStack s,GunData g){return s.getItem() instanceof BoxMagazine&&weapon(s).equals(id(g.stack))&&cap(s)>0&&(cap(s)==g.get(GunProp.MAGAZINE)||TYPES.containsKey(id(g.stack)+"/"+cap(s)));}
    private record Claim(ItemStack gun,ItemStack magazine,long started){}
    private static final java.util.WeakHashMap<Player,java.util.List<Claim>> claims=new java.util.WeakHashMap<>();
    private static java.util.List<Claim> activeClaims(Player p){var c=claims.computeIfAbsent(p,k->new java.util.ArrayList<>());c.removeIf(x->!(p.getMainHandItem()==x.gun||p.getOffhandItem()==x.gun)||p.level().getGameTime()-x.started>5&&!GunData.from(x.gun).reloading()&&GunData.from(x.gun).reload.time()==0);return c;}
    private static int slot(Player p,GunData g,int chamber){
        var inv=p.getInventory();int current=Math.max(0,g.ammo.get()-chamber);var c=p instanceof ServerPlayer?activeClaims(p):java.util.List.<Claim>of();
        var own=c.stream().filter(x->x.gun==g.stack).findFirst();
        // Vanilla arrow precedence: offhand, main hand, then inventory order. An already promised magazine belongs to its own reload.
        for(int k=-2;k<inv.getContainerSize();k++){int i=k==-2?40:k==-1?inv.selected:k;var m=inv.getItem(i);
            if((own.isPresent()&&own.get().magazine!=m)||c.stream().anyMatch(x->x.gun!=g.stack&&x.magazine==m))continue;
            if(fits(m,g)&&count(m)>current)return i;
        }return -1;
    }
    public static int reserve(Player p,GunData g){int i=slot(p,g,g.item.hasBulletInBarrel(g)?1:0);return i<0?0:count(p.getInventory().getItem(i));}
    // Commit in the native seat frame. Until then the inventory and the gun both retain their originals.
    private static java.util.List<ItemStack> remain(Player p,GunData g){var order=new java.util.ArrayList<ItemStack>();var prev=ItemStack.parseOptional(p.registryAccess(),tag(g.stack).getCompound(INSERTED));if(!prev.isEmpty())order.addAll(rounds(prev));while(order.size()>g.ammo.get())order.remove(0);while(order.size()<g.ammo.get())order.add(RevolverCylinder.model(g.selectedAmmoConsumer()).copyWithCount(1));return order;}
    public static void selectNext(ServerPlayer p,GunData g){if(!uses(p,g)||g.ammo.get()<=0||!tag(g.stack).contains(INSERTED))return;var order=remain(p,g);if(order.isEmpty())return;var types=g.get(GunProp.AMMO_CONSUMER);for(int i=0;i<types.size();i++)if(RevolverCylinder.model(types.get(i)).is(order.getFirst().getItem())){if(g.selectedAmmoType.get()!=i){g.selectedAmmoType.set(i);g.invalidateProperties();g.save();}return;}}
    private static void drop(ServerPlayer p,GunData g,ItemStack old){var sign=p.getItemInHand(DualPistols.side(p,true))==g.stack?-1:1;var body=SpentGun.fallFromHand(p,old,sign,g.reloading());if(!p.level().addFreshEntity(body))p.getInventory().placeItemBackInInventory(old);}
    public static boolean eject(ServerPlayer p,GunData g){if(!uses(p,g))return false;var old=remain(p,g);if(tag(g.stack).getBoolean("WorkshopNoBox")){for(var round:old)p.getInventory().placeItemBackInInventory(round);}else{var shell=shell(p,g);while(old.size()>cap(shell))p.getInventory().placeItemBackInInventory(old.removeFirst());store(shell,old);p.getInventory().placeItemBackInInventory(shell);}g.ammo.reset();CustomData.update(DataComponents.CUSTOM_DATA,g.stack,t->{t.remove(INSERTED);t.putBoolean("WorkshopNoBox",true);});g.cachedBackupAmmo=-1;g.save();return true;}
    private static ItemStack shell(Player p,GunData g){var old=ItemStack.parseOptional(p.registryAccess(),tag(g.stack).getCompound(INSERTED));return old.getItem() instanceof BoxMagazine?old:forGun(g);}
    public static void exchange(ServerPlayer p,GunData g,boolean keepChamber){int chamber=g.ammo.get()>0&&keepChamber&&g.item.hasBulletInBarrel(g)?1:0;int i=slot(p,g,chamber);activeClaims(p).removeIf(x->x.gun==g.stack);
        if(i>=0){var inv=p.getInventory();boolean throwOld=MagazineReload.quick(g.stack);var old=seat(p,g,inv.getItem(i),chamber!=0);inv.setItem(i,throwOld?ItemStack.EMPTY:old);if(throwOld&&!old.isEmpty())drop(p,g,old);inv.setChanged();}
        g.reload.setState(com.atsuishio.superbwarfare.data.gun.value.ReloadState.NOT_RELOADING);g.fireIndex.reset();g.cachedBackupAmmo=-1;g.invalidateProperties();g.save();p.inventoryMenu.broadcastChanges();}
    private static ItemStack seat(Player p,GunData g,ItemStack selected,boolean keepChamber){
        var remaining=remain(p,g);var order=new java.util.ArrayList<ItemStack>();if(keepChamber&&!remaining.isEmpty())order.add(remaining.removeFirst());
        var old=missing(g.stack)?ItemStack.EMPTY:shell(p,g);if(!old.isEmpty())store(old,remaining);
        var incoming=selected.copyWithCount(1);order.addAll(rounds(incoming));store(incoming,order);
        CustomData.update(DataComponents.CUSTOM_DATA,g.stack,t->{MagazineUpgrades.seat(t,incoming);t.put(INSERTED,incoming.save(p.registryAccess()));t.remove("WorkshopNoBox");t.remove("WorkshopThrowBox");});
        g.ammo.set(order.size());g.bolt.needed.set(false);g.fireIndex.reset();g.cachedBackupAmmo=-1;g.invalidateProperties();g.save();return old;
    }
    static void release(ServerPlayer p,GunData g){
        if(!uses(p,g)||!g.reloading())return;
        detach(p,g,g.reload.state()==com.atsuishio.superbwarfare.data.gun.value.ReloadState.NORMAL_RELOADING);
    }
    public static boolean missing(ItemStack gun){return tag(gun).getBoolean("WorkshopNoBox");}
    static boolean hasSpare(Player p,GunData g){return reserve(p,g)>0;}
    static void noSpare(ServerPlayer p,ItemStack st){if(!(st.getItem() instanceof GunItem))return;var g=GunData.from(st);if(uses(p,g)&&!missing(st)&&!hasSpare(p,g)&&!g.reloading()&&g.reload.time()==0&&g.bolt.actionTimer.get()==0)detach(p,g,true);}
    private static void detach(ServerPlayer p,GunData g,boolean keepChamber){
        if(missing(g.stack))return;
        var shell=shell(p,g);var remaining=remain(p,g);var retained=new java.util.ArrayList<ItemStack>();
        if(!remaining.isEmpty()&&keepChamber&&g.item.hasBulletInBarrel(g))retained.add(remaining.removeFirst());
        store(shell,remaining);var chamber=forGun(g);store(chamber,retained);CustomData.update(DataComponents.CUSTOM_DATA,g.stack,t->{t.put(INSERTED,chamber.save(p.registryAccess()));t.putBoolean("WorkshopNoBox",true);});g.ammo.set(retained.size());g.cachedBackupAmmo=-1;g.save();drop(p,g,shell);p.inventoryMenu.broadcastChanges();
    }
    // ItemStack.copy() may share SBW's mutable root even after the two stacks
    // have received distinct ItemTag wrappers. A tick on the other slot can then
    // overwrite the active timer before the inventory packet takes its snapshot.
    private static void separateCopies(ServerPlayer player,ItemStack active){
        var type=ModDataComponents.ITEM_TAG.get();
        var source=active.get(type);
        if(source==null)return;
        var inventory=player.getInventory();
        for(int i=0;i<inventory.getContainerSize();i++){
            var other=inventory.getItem(i);
            if(other==active||!other.is(active.getItem()))continue;
            var data=other.get(type);
            if(data==null||data.tag!=source.tag)continue;
            // The written snapshot belongs to this slot. The cached GunData
            // still points at the old root and must be rebuilt on its next read.
            other.set(type,new ModDataComponents.ItemTag(data.written.copy(),data.written.copy()));
            GunData.DATA_CACHE.invalidate(other);
        }
    }
    public static boolean plan(ServerPlayer p,GunData g){
        if(!supports(g))return true;
        if(enabled(p)){int i=slot(p,g,g.item.hasBulletInBarrel(g)?1:0);if(i<0)return false;
            var c=activeClaims(p);c.removeIf(x->x.gun==g.stack);c.add(new Claim(g.stack,p.getInventory().getItem(i),p.level().getGameTime()));}
        separateCopies(p,g.stack);
        MagazineReload.lock(p,g);return true;
    }
}
