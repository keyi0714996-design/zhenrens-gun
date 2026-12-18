package dev.junran.gunworkshop;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

@Mod("junran_gun_workshop")
public final class GunWorkshop {
    private static final net.minecraftforge.registries.DeferredRegister<net.minecraft.world.item.Item> ITEMS=net.minecraftforge.registries.DeferredRegister.create(net.minecraftforge.registries.ForgeRegistries.ITEMS,"junran_gun_workshop");
    public static final net.minecraftforge.registries.RegistryObject<RepairUpgradeItem> REPAIR_BATTERY=ITEMS.register("repair_battery_upgrade",()->new RepairUpgradeItem(RepairToolUpgrades.Kind.BATTERY));
    public static final net.minecraftforge.registries.RegistryObject<RepairUpgradeItem> REPAIR_THERMAL=ITEMS.register("repair_thermal_upgrade",()->new RepairUpgradeItem(RepairToolUpgrades.Kind.THERMAL));
    public static final net.minecraftforge.registries.RegistryObject<CableRollerItem> CABLE_ROLLER=ITEMS.register("cable_roller",CableRollerItem::new);
    public static final net.minecraftforge.registries.RegistryObject<CowboyHolster> HOLSTER=ITEMS.register("cowboy_holster",CowboyHolster::new);
    public static final net.minecraftforge.registries.RegistryObject<AmmoStrip> CHAIN=ITEMS.register("revolver_chain",()->new AmmoStrip(0));
    public static final java.util.List<net.minecraftforge.registries.RegistryObject<AmmoStrip>> STRIPS=
            java.util.stream.Stream.of(2,4,6).map(n->ITEMS.register("revolver_strip_"+n,()->new AmmoStrip(n))).toList();
    public static final net.minecraftforge.registries.RegistryObject<BoxMagazine> BOX=ITEMS.register("box_magazine",BoxMagazine::new);
    public static final net.minecraftforge.registries.RegistryObject<CowboyHolster> DOUBLE_BELT=ITEMS.register("double_holster",CowboyHolster::new);
    public static final net.minecraft.resources.ResourceLocation COVER_ID=new net.minecraft.resources.ResourceLocation("junran_gun_workshop:cylinder_cover");
    public static final net.minecraftforge.registries.RegistryObject<com.atsuishio.superbwarfare.item.attachment.BasicAttachmentItem> CYLINDER_COVER=
            ITEMS.register(COVER_ID.getPath(),()->new com.atsuishio.superbwarfare.item.attachment.BasicAttachmentItem(COVER_ID.toString()));
    public GunWorkshop() {
        var bus=net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus();
        var container=net.minecraftforge.fml.ModLoadingContext.get().getActiveContainer();
        net.minecraftforge.fml.ModLoadingContext.get().registerConfig(net.minecraftforge.fml.config.ModConfig.Type.CLIENT,WorkshopOptions.SPEC);
        net.minecraftforge.fml.ModLoadingContext.get().registerConfig(net.minecraftforge.fml.config.ModConfig.Type.SERVER,WorkshopOptions.WORLD);
        if(net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient())
            dev.junran.gunworkshop.client.PackTabButton.registerOptions(container);
        dev.junran.gunworkshop.bridge.PackBridge.register(bus);
        MagazineFoley.SOUNDS.register(bus);BoxMagazine.catalog(ITEMS);ITEMS.register(bus);
        ChainMenu.MENUS.register(bus);
        WorkshopAbilities.register(bus);
        WorkshopLaser.register(bus);
        dev.junran.gunworkshop.bridge.ImportedLaserPulse.register(bus);
        WorkshopStock.register(bus);
        WorkshopRecoilOption.register(bus);
        BlockHoles.register(bus);
        DualPistols.register(bus); PairFlash.register(bus); PairReload.register(); BoxMagazine.register(bus);
        ExperimentalEquipment.register(bus);
        CrematorPack.register(bus);
        boolean superb = ModList.get().isLoaded("superbwarfare");
        bus.addListener((net.minecraftforge.event.BuildCreativeModeTabContentsEvent event)->{
            if(superb && event.getTabKey().equals(com.atsuishio.superbwarfare.init.ModTabs.ATTACHMENT_TAB.getKey()))event.accept(CYLINDER_COVER);
            if(superb && event.getTabKey().equals(com.atsuishio.superbwarfare.init.ModTabs.AMMO_TAB.getKey()))
                {event.accept(CHAIN);event.accept(BOX);BoxMagazine.TYPES.values().forEach(m->event.accept(m)); }
            if(superb && event.getTabKey().location().equals(new net.minecraft.resources.ResourceLocation("tools_and_utilities"))){
                if(ModList.get().isLoaded("curios")){event.accept(HOLSTER);event.accept(DOUBLE_BELT);}
                event.accept(REPAIR_BATTERY);event.accept(REPAIR_THERMAL);event.accept(CABLE_ROLLER);
            }
        });
        AmmoStrip.register(bus);
        RevolverCylinder.register(bus);
        CowboyDraw.register(bus);
        StudioBowSignal.register(bus);
        ThrowGesture.register(bus);
        FlightSignal.register(bus);
        BallisticShields.register(bus);
        ShieldReloadPose.register(bus);
        ObservedPose.register(bus);
        SealedMagazine.register();
        GunPaint.register(bus);
        WorkshopReloadAudio.register();
        WorkshopProne.register(bus);
        CompactCarry.register(bus);
        TacticalPeek.register(bus);
        MuzzleOrigin.register(bus);
        WeaponReaction.register();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(GunHandling::updateSightedSpeed);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(GunHandling::registerCommand);
        dev.junran.projectiles.WorkshopProjectiles.register(bus);
    }
    private static final class EngineApi {
        static final boolean AVAILABLE=available();
        private static boolean available(){
            if(!ModList.get().isLoaded("junran_vehicle_parts"))return false;
            try{
                Class.forName("dev.junran.vehicleparts.VehicleMotionRuntime",false,GunWorkshop.class.getClassLoader())
                    .getMethod("worldImpulse",com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity.class,net.minecraft.world.phys.Vec3.class,net.minecraft.world.phys.Vec3.class);
                return true;
            }catch(ReflectiveOperationException|LinkageError unavailable){return false;}
        }
    }
    static boolean engineApiAvailable(){return EngineApi.AVAILABLE;}
}
