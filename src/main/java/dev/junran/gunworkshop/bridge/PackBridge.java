package dev.junran.gunworkshop.bridge;

import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import net.neoforged.neoforge.event.*;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.world.item.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import com.atsuishio.superbwarfare.item.gun.GeoGunItem;
import com.atsuishio.superbwarfare.item.attachment.BasicAttachmentItem;
import com.atsuishio.superbwarfare.init.ModTabs;
import java.util.*;

public final class PackBridge {
    public static final String NS="sbw_tacz";
    private static final Set<String> capacityUpgrades=new HashSet<>();
    public static boolean capacityUpgrade(ResourceLocation id){return id!=null&&capacityUpgrades.contains(id.toString());}
    private static final Map<String,String> meleeEnds=new HashMap<>();
    public static boolean meleeEnd(String id,String slot){return slot.equals(meleeEnds.get(id));}
    public static String stockMotion(ItemStack stack){
        var row=weapon(stack);
        if(row==null||!row.has("stockMotionVariants"))return null;
        var variants=row.getAsJsonObject("stockMotionVariants");
        var data=com.atsuishio.superbwarfare.data.gun.GunData.from(stack);
        var part=data.attachment.id(com.atsuishio.superbwarfare.data.gun.value.AttachmentType.STOCK);
        var motion=variants.getAsJsonObject(data.reloading()&&variants.has("StockMotionReload")?"StockMotionReload":"StockMotion");
        boolean mixed=part!=null&&part.toString().equals(variants.get("part").getAsString());
        return motion.get(mixed?"mixed":"plain").getAsString();
    }
    private static final Map<String,String> origins=new HashMap<>(),inspects=new HashMap<>();
    private static final List<DeferredItem<?>>guns=new ArrayList<>(),attachments=new ArrayList<>(),ammo=new ArrayList<>();
    public static String pack(ItemStack s){var id=BuiltInRegistries.ITEM.getKey(s.getItem());return id.getNamespace().equals(NS)?origins.get(id.getPath()):null;}
    private static final Map<String,String> animationModels=new HashMap<>();
    private static final Map<String,String> descriptions=new HashMap<>();
    public static String firedId(String description){return descriptions.get(description);}
    public static String animationModel(String path){return animationModels.get(path);}
    public static String label(String key){for(var p:BridgeFiles.choices)if(p.id().equals(key))return p.name();return key;}
    public static String drawClip(ItemStack s){var row=weapon(s);return row!=null&&row.has("drawClip")?row.get("drawClip").getAsString():null;}
    public static String inspect(ItemStack s){return inspect(s,false);}
    public static com.google.gson.JsonObject inspectStance(ItemStack s){
        var m=weapon(s);
        if(m==null||!m.has("InspectStance"))return null;
        String mode=com.atsuishio.superbwarfare.data.gun.GunData.from(s).selectedFireModeInfo().mode.name();
        return m.getAsJsonObject("InspectStance").getAsJsonObject(mode);
    }
    public static int stanceDelay(ItemStack s){
        var m=weapon(s);
        return m!=null&&m.has("inspectStanceDelay")?m.get("inspectStanceDelay").getAsInt():0;
    }
    public static String inspectOffset(ItemStack s,String base){
        var row=weapon(s);
        if(row==null||!row.has("InspectOffsets"))return null;
        var grip=com.atsuishio.superbwarfare.data.gun.GunData.from(s).attachment.id(com.atsuishio.superbwarfare.data.gun.value.AttachmentType.GRIP);
        if(grip==null)return null;
        var tracks=row.getAsJsonObject("InspectOffsets").getAsJsonObject(grip.toString());
        return tracks==null||!tracks.has(base)?null:tracks.get(base).getAsString();
    }
    public static String inspectVoice(ItemStack s,String base,java.util.Random random){
        var row=weapon(s);
        if(row==null||!row.has("InspectVoice")||!("inspect".equals(base)||"inspect_empty".equals(base)))return null;
        var voice=row.getAsJsonObject("InspectVoice");
        var cycle=voice.getAsJsonArray("cycle");
        int draw=1+random.nextInt(voice.get("draws").getAsInt());
        String name=cycle.get(draw%cycle.size()).getAsString();
        return name.isEmpty()?null:name;
    }
    public static String inspect(ItemStack s,boolean prone){
        var m=weapon(s);
        if(m==null)return null;
        if(m.has("InspectStance")){
            var stance=inspectStance(s);
            return stance==null?null:stance.get("inspect").getAsString();
        }
        if(m.has("inspectEmpty")||m.has("InspectLevels")||m.has("InspectEmptyLevels")||m.has("InspectByForm")||m.has("InspectVariants")||m.has("InspectCharged")){
            var g=com.atsuishio.superbwarfare.data.gun.GunData.from(s);
            int count=g.ammo.get();
            String interrupted=InterruptedReload.inspect(s,m,count<=0);
            if(interrupted!=null)return interrupted;
            if(m.has("InspectSingle")&&count>0){
                // SBW has one aggregate count. A pending action does not imply a ready last item.
                if(g.bolt.actionTimer.get()>0)return null;
                var options=m.getAsJsonObject("InspectSingle");
                String key=g.bolt.needed.get()?"pending":count==1?g.selectedFireModeInfo().mode.name():null;
                if(key!=null&&options.has(key))return options.get(key).getAsString();
            }
            if(m.has("InspectCharged")){
                var rule=m.getAsJsonObject("InspectCharged");
                if(count>=rule.get("minimum").getAsInt())return rule.get("clip").getAsString();
            }
            if(m.has("InspectByForm")){
                String form=g.selectedFireModeInfo().mode.name()+":"+count;
                var clip=m.getAsJsonObject("InspectByForm").get(form);
                return clip==null?null:clip.getAsString();
            }
            var levels=PackInput.array(m,count<=0?"InspectEmptyLevels":"InspectLevels");
            if(!levels.isEmpty()){
                int level=com.atsuishio.superbwarfare.data.gun.GunDataKt.magazineLevel(g);
                int visible=shellLevel(s,level);
                int index=visible<0?level:visible;
                if(index>=0&&index<levels.size())return levels.get(index).getAsString();
            }
            if(m.has("InspectVariants")){
                var variants=m.getAsJsonObject("InspectVariants");
                var state=prone?variants.get("PRONE"):null;
                if(state==null&&variants.has("GRIP")&&g.attachment.id(com.atsuishio.superbwarfare.data.gun.value.AttachmentType.GRIP)!=null)
                    state=variants.get("GRIP");
                if(state==null)state=variants.get(g.selectedFireModeInfo().mode.name());
                if(state!=null)return state.getAsJsonObject().get(count<=0?"empty":"normal").getAsString();
            }
            if(count<=0&&m.has("inspectEmpty"))return m.get("inspectEmpty").getAsString();
        }
        return inspects.get(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath());
    }
    private static final Map<String,com.google.gson.JsonObject> weapons=new HashMap<>();
    public record BulletAsset(DeferredHolder<net.minecraft.world.entity.EntityType<?>,net.minecraft.world.entity.EntityType<ImportedBullet>> type,String model,String texture){}
    public static final List<BulletAsset> bullets=new ArrayList<>();
    private static final Set<String> incendiary=new HashSet<>();
    public static boolean ignites(net.minecraft.world.item.ItemStack round){return incendiary.contains(BuiltInRegistries.ITEM.getKey(round.getItem()).toString());}
    static com.google.gson.JsonObject weapon(ItemStack s){var k=BuiltInRegistries.ITEM.getKey(s.getItem());return k.getNamespace().equals(NS)?weapons.get(k.getPath()):null;}
    public static SortedMap<String,String> gunsIn(String pack){var list=new TreeMap<String,String>();weapons.forEach((k,m)->{if(pack.equals(m.get("pack").getAsString()))list.put(m.get("source").getAsString(),"item."+NS+"."+k.replace('/','.'));});return list;}
    public static String source(ItemStack s){var m=weapon(s);return m==null?null:m.get("source").getAsString();}
    private static final Map<String,ProjectileProfile> flights=new HashMap<>();
    private static final Map<String,ImportedLaserSpec> lasers=new HashMap<>();
    public static ImportedLaserSpec laser(ItemStack s){var k=BuiltInRegistries.ITEM.getKey(s.getItem());return k.getNamespace().equals(NS)?lasers.get(k.getPath()):null;}
    public static ProjectileProfile flight(ItemStack s){var k=BuiltInRegistries.ITEM.getKey(s.getItem());return k.getNamespace().equals(NS)?flights.get(k.getPath()):null;}
    public static double smartCone(ItemStack s){var f=ImportedFireControl.activeProfile(s);return f==null?0:f.cone();}
    public static DeferredHolder<net.minecraft.world.entity.EntityType<?>,net.minecraft.world.entity.EntityType<ImportedBullet>> kinetic;
    public static void visitProps(ItemStack s,java.util.function.Consumer<String> cb){var m=weapon(s);if(m!=null)for(var n:m.getAsJsonArray("reloadProps"))cb.accept(n.getAsString());}
    public static boolean originalMotion(ItemStack s){return weapon(s)!=null;}
    public static boolean looseCylinder(ItemStack stack){var m=weapon(stack);return m!=null&&m.has("looseCylinder");}
    public static boolean allowsStrip(ItemStack stack){return !originalMotion(stack)||authorLoader(stack);}
    public static boolean authorLoader(ItemStack stack){var m=weapon(stack);return m!=null&&m.has("authoredCylinderLoader");}
    public static com.google.gson.JsonObject stripSpec(ItemStack stack,boolean empty){var m=weapon(stack);return authorLoader(stack)?m.getAsJsonObject("cylinderSequence").getAsJsonObject(empty?"empty":"tactical"):null;}
    public static String spinBone(ItemStack s){var m=weapon(s);return m!=null&&m.has("spinBone")?m.get("spinBone").getAsString():"";}
    public static int shellLevel(ItemStack stack,int level){var m=weapon(stack);if(m==null||!m.has("magazineSkins"))return -1;var skins=m.getAsJsonArray("magazineSkins");int cap=dev.junran.gunworkshop.MagazineUpgrades.seatedCapacity(stack);if(cap>0){String item=stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).getUnsafe().getCompound("WorkshopInstalledBox").getString("id");var keys=PackInput.array(m,"magazineItems");for(int i=0;i<keys.size();i++)if(item.equals(NS+":"+keys.get(i).getAsString()))return i;for(int i=0;i<skins.size();i++)if(skins.get(i).getAsJsonObject().get("capacity").getAsInt()==cap)return i;}return Math.clamp(level,0,skins.size()-1);}
    public static String shellItem(ItemStack s,int level){var m=weapon(s);if(m==null)return "";var a=PackInput.array(m,"magazineItems");if(a.isEmpty())return "";int i=shellLevel(s,level);return i>=0&&i<a.size()?a.get(i).getAsString():"";}
    public static boolean spareShell(ItemStack stack,int level,String clip,java.util.function.BiConsumer<String,Boolean> set){var m=weapon(stack);if(m==null||!m.has("spareShells"))return false;var a=m.getAsJsonArray("spareShells");String pick=a.get(shellLevel(stack,level)).getAsString();boolean show=!pick.isEmpty()&&clip!=null&&m.getAsJsonArray("additionalMagazineClips").contains(new com.google.gson.JsonPrimitive(clip));set.accept("additional_magazine",show);for(var v:a)if(!v.getAsString().isEmpty())set.accept(v.getAsString(),show&&pick.equals(v.getAsString()));return true;}
    public static boolean shellVisibility(ItemStack s,int level,java.util.function.BiConsumer<String,Boolean> change){var m=weapon(s);int i=shellLevel(s,level);if(i<0)return false;String selected=m.getAsJsonArray("magazineSkins").get(i).getAsJsonObject().get("bone").getAsString();boolean present=!dev.junran.gunworkshop.BoxMagazine.missing(s);for(var n:m.getAsJsonArray("magazineVisibility"))change.accept(n.getAsString(),present&&selected.equals(n.getAsString()));return true;}
    public static String magazineBone(ItemStack s){var m=weapon(s);return m!=null&&m.has("magBone")?m.get("magBone").getAsString():"";}
    public static void defaults(ItemStack stack){var m=weapon(stack);if(m==null||!m.has("factoryScope"))return;
        var component=net.minecraft.core.component.DataComponents.CUSTOM_DATA;if(stack.getOrDefault(component,net.minecraft.world.item.component.CustomData.EMPTY).contains("WorkshopFactoryOptic"))return;
        var data=com.atsuishio.superbwarfare.data.gun.GunData.from(stack);var scope=com.atsuishio.superbwarfare.data.gun.value.AttachmentType.SCOPE;
        if(data.attachment.id(scope)==null){data.attachment.set(scope,net.minecraft.resources.ResourceLocation.parse(m.get("factoryScope").getAsString()));data.save();}
        net.minecraft.world.item.component.CustomData.update(component,stack,t->t.putBoolean("WorkshopFactoryOptic",true));}
    public static void register(IEventBus bus){try{BridgeFiles.prepare(FMLPaths.GAMEDIR.get());}catch(Exception e){throw new IllegalStateException("Cannot load read-only SBW TaCZ folder",e);}var reg=DeferredRegister.createItems(NS);var soundReg=DeferredRegister.create(net.minecraft.core.registries.Registries.SOUND_EVENT,NS);var entities=DeferredRegister.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,NS);var soundKeys=new TreeSet<String>();
        kinetic=entities.register("kinetic",()->net.minecraft.world.entity.EntityType.Builder.<ImportedBullet>of(ImportedBullet::new,net.minecraft.world.entity.MobCategory.MISC).sized(.125f,.125f).clientTrackingRange(10).updateInterval(1).build(NS+":kinetic"));
        for(var el:BridgeFiles.items){var m=el.getAsJsonObject();String k=m.get("key").getAsString();origins.put(k,m.get("pack").getAsString());
            if(k.startsWith("g/")){weapons.put(k,m);if(m.has("flight"))flights.put(k,ProjectileProfile.from(m.getAsJsonObject("flight")));if(m.has("laserShot"))lasers.put(k,ImportedLaserSpec.load(m.getAsJsonObject("laserShot")));PortedFlash.register(m);descriptions.put("item."+NS+"."+k.replace('/','.'),NS+":"+k);animationModels.put("workshop_clips/ported/"+k+".animation.json",m.get("model").getAsString());for(var x:m.getAsJsonArray("sounds"))soundKeys.add(x.getAsString());
                guns.add(reg.register(k,()->m.has("initialOptions")?new InitialOptionsItem(m.getAsJsonObject("initialOptions")):new GeoGunItem(new Item.Properties().stacksTo(1))));
                var clip=m.get("inspect");if(clip!=null&&!clip.getAsString().isBlank())inspects.put(k,clip.getAsString());}
            else if(k.startsWith("mag/")){String gun=m.get("weapon").getAsString(),round=m.get("round").getAsString();int cap=m.get("capacity").getAsInt();var t=reg.register(k,()->new dev.junran.gunworkshop.BoxMagazine(gun,round,cap));if(dev.junran.gunworkshop.BoxMagazine.TYPES.putIfAbsent(gun+"/"+cap,t)!=null)dev.junran.gunworkshop.BoxMagazine.TYPES.put(NS+":"+k,t);dev.junran.gunworkshop.BoxMagazine.INDEXED.add(gun);}
            else if(k.startsWith("ammo/")){if(m.has("ignites")&&m.get("ignites").getAsBoolean())incendiary.add(NS+":"+k);ammo.add(reg.register(k,()->new Item(new Item.Properties().stacksTo(m.get("stack").getAsInt()))));if(m.get("projectile").getAsBoolean()){String id="p/"+k.substring(5);var type=entities.register(id,()->net.minecraft.world.entity.EntityType.Builder.<ImportedBullet>of(ImportedBullet::new,net.minecraft.world.entity.MobCategory.MISC).sized(.125f,.125f).clientTrackingRange(10).updateInterval(1).build(NS+":"+id));bullets.add(new BulletAsset(type,m.has("projectileModel")?m.get("projectileModel").getAsString():"",m.has("projectileTexture")?m.get("projectileTexture").getAsString():""));}}
            else if(k.startsWith("a/")){ImportedBooks.register(NS+":"+k,m);if(m.has("capacityUpgrade"))capacityUpgrades.add(NS+":"+k);if(m.has("meleeEnd"))meleeEnds.put(NS+":"+k,m.get("meleeEnd").getAsString());attachments.add(reg.register(k,()->new BasicAttachmentItem(NS+":"+k)));}}
        for(String key:soundKeys)soundReg.register(key,id->net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id));soundReg.register(bus);entities.register(bus);reg.register(bus);BridgeKillFeed.register(bus);bus.addListener(PackBridge::resources);bus.addListener(PackBridge::tabs);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e)->{if(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p){defaults(p.getMainHandItem());defaults(p.getOffhandItem());ImportedPayload.tickFeed(p,p.getMainHandItem());ImportedPayload.tickFeed(p,p.getOffhandItem());}});
    }
    private static void resources(AddPackFindersEvent e){var file=BridgeFiles.generated;if(file==null)return;var type=e.getPackType();e.addRepositorySource(sink->{var info=new PackLocationInfo("junran:sbw_tacz",Component.literal("TaCZ × 卓越"),PackSource.BUILT_IN,Optional.empty());var pack=Pack.readMetaAndCreate(info,new FilePackResources.FileResourcesSupplier(file),type,new PackSelectionConfig(true,Pack.Position.TOP,true));if(pack!=null)sink.accept(pack);});}
    private static void tabs(BuildCreativeModeTabContentsEvent e){if(e.getTabKey().equals(ModTabs.getGUN_TAB().getKey()))guns.forEach(i->e.accept(i));if(e.getTabKey().equals(ModTabs.ATTACHMENT_TAB.getKey()))attachments.forEach(i->e.accept(i));if(e.getTabKey().equals(ModTabs.getAMMO_TAB().getKey()))ammo.forEach(i->e.accept(i));}
}
