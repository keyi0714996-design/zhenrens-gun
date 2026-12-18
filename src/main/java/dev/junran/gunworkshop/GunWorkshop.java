package dev.junran.gunworkshop;

import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;

@Mod("junran_gun_workshop")
public final class GunWorkshop {
    private static final net.neoforged.neoforge.registries.DeferredRegister.Items ITEMS=net.neoforged.neoforge.registries.DeferredRegister.createItems("junran_gun_workshop");
    public static final net.neoforged.neoforge.registries.DeferredItem<RepairUpgradeItem> REPAIR_BATTERY=ITEMS.register("repair_battery_upgrade",()->new RepairUpgradeItem(RepairToolUpgrades.Kind.BATTERY));
    public static final net.neoforged.neoforge.registries.DeferredItem<RepairUpgradeItem> REPAIR_THERMAL=ITEMS.register("repair_thermal_upgrade",()->new RepairUpgradeItem(RepairToolUpgrades.Kind.THERMAL));
    public static final net.neoforged.neoforge.registries.DeferredItem<CableRollerItem> CABLE_ROLLER=ITEMS.register("cable_roller",CableRollerItem::new);
    public static final net.neoforged.neoforge.registries.DeferredItem<CowboyHolster> HOLSTER=ITEMS.register("cowboy_holster",CowboyHolster::new);
    public static final net.neoforged.neoforge.registries.DeferredItem<AmmoStrip> CHAIN=ITEMS.register("revolver_chain",()->new AmmoStrip(0));
    public static final java.util.List<net.neoforged.neoforge.registries.DeferredItem<AmmoStrip>> STRIPS=
            java.util.stream.Stream.of(2,4,6).map(n->ITEMS.register("revolver_strip_"+n,()->new AmmoStrip(n))).toList();
    public static final net.neoforged.neoforge.registries.DeferredItem<BoxMagazine> BOX=ITEMS.register("box_magazine",BoxMagazine::new);
    public static final net.neoforged.neoforge.registries.DeferredItem<CowboyHolster> DOUBLE_BELT=ITEMS.register("double_holster",CowboyHolster::new);
    public static final net.minecraft.resources.ResourceLocation COVER_ID=net.minecraft.resources.ResourceLocation.parse("junran_gun_workshop:cylinder_cover");
    public static final net.neoforged.neoforge.registries.DeferredItem<com.atsuishio.superbwarfare.item.attachment.BasicAttachmentItem> CYLINDER_COVER=
            ITEMS.register(COVER_ID.getPath(),()->new com.atsuishio.superbwarfare.item.attachment.BasicAttachmentItem(COVER_ID.toString()));
    public GunWorkshop(net.neoforged.bus.api.IEventBus bus,net.neoforged.fml.ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,WorkshopOptions.SPEC);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,WorkshopOptions.WORLD);
        if(net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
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
        if(superb)bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent e)->
            e.registerItem(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.ITEM,
                (stack,ctx)->new com.atsuishio.superbwarfare.capability.energy.ItemEnergyStorage(stack,CableRollerItem.CAPACITY,1200,CableRollerItem.COST),CABLE_ROLLER.get()));
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event)->{
            if(superb && event.getTabKey().equals(com.atsuishio.superbwarfare.init.ModTabs.ATTACHMENT_TAB.getKey()))event.accept(CYLINDER_COVER);
            if(superb && event.getTabKey().equals(com.atsuishio.superbwarfare.init.ModTabs.getAMMO_TAB().getKey()))
                {event.accept(CHAIN);event.accept(BOX);BoxMagazine.TYPES.values().forEach(m->event.accept(m)); }
            if(superb && event.getTabKey().location().equals(net.minecraft.resources.ResourceLocation.withDefaultNamespace("tools_and_utilities"))){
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
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(GunHandling::updateSightedSpeed);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(GunHandling::registerCommand);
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
