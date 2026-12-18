package dev.junran.projectiles;


import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

public final class WorkshopProjectiles {
    // Existing worlds refer to these registry IDs.
    public static final String ID = "junran_projectiles";
    static ResourceLocation id(String path) { return new ResourceLocation(ID, path); }
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, ID);
    public static final RegistryObject<EntityType<dev.junran.gunworkshop.SpentGun>> SPENT_GUN=
            ENTITIES.register("spent_gun",()->EntityType.Builder.<dev.junran.gunworkshop.SpentGun>of(dev.junran.gunworkshop.SpentGun::new,MobCategory.MISC)
                    .sized(.58f,.14f).clientTrackingRange(8).updateInterval(1).build(id("spent_gun").toString()));
    public static final RegistryObject<EntityType<CableRider>> CABLE_RIDER=entity("cable_rider", CableRider::new,.12f,8);
    public static final RegistryObject<EntityType<WorkshopSpear>> SPEAR =
            entity("spear", WorkshopSpear::new, .14f, 8);
    public static final RegistryObject<EntityType<WorkshopArrow>> ARROW =
            entity("arrow", WorkshopArrow::new, .14f, 8);
    public static final RegistryObject<EntityType<GasPlume>> PLUME =
            entity("gas_plume", GasPlume::new, .25f, 12);
    public static final RegistryObject<SimpleParticleType> SMOKE =
            PARTICLES.register("green_smoke", () -> new SimpleParticleType(false) {});
    public static final RegistryObject<SimpleParticleType> JET =
            PARTICLES.register("jet_flame", () -> new SimpleParticleType(false) {});
    public static final RegistryObject<SimpleParticleType> SURFACE_JET =
            PARTICLES.register("surface_flame", () -> new SimpleParticleType(false) {});

    private static <T extends Entity> RegistryObject<EntityType<T>> entity(
            String name, EntityType.EntityFactory<T> factory, float size,int trackingChunks) {
        return ENTITIES.register(name, () -> EntityType.Builder.of(factory, MobCategory.MISC).sized(size, size)
                .clientTrackingRange(trackingChunks).updateInterval(1).build(id(name).toString()));
    }

    public static void register(IEventBus bus) {
        FieldLine.register(bus);
        BowShaftRules.register(bus);
        BowAmmoTypes.register(bus);
        ArrowPickup.register(bus);
        ENTITIES.register(bus);
        PARTICLES.register(bus);
        MinecraftForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new SpearProfiles()));
        MinecraftForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new ArrowTuning()));
        MinecraftForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(dev.junran.gunworkshop.studio.NativeReloadEvents.SERVER));
        MinecraftForge.EVENT_BUS.addListener(WorkshopRecoil::register);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract e)->{
            if(e.getLevel().isClientSide||!(e.getTarget() instanceof net.minecraft.world.entity.LivingEntity target)
                    ||e.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND||!e.getEntity().getMainHandItem().isEmpty())return;
            var player=e.getEntity();var eye=player.getEyePosition();
            var end=eye.add(player.getLookAngle().scale(player.getEntityReach()));
            var area=target.getBoundingBox().inflate(1);
            Entity selected=null;double best=Double.POSITIVE_INFINITY;
            for(var candidate:e.getLevel().getEntities(target,area,x->x instanceof WorkshopSpear s&&s.attachedTo(target)&&x.isPickable())){
                var point=candidate.getBoundingBox().inflate(candidate.getPickRadius()).clip(eye,end).orElse(null);
                if(point==null||eye.distanceToSqr(point)>=best||e.getLevel().clip(new net.minecraft.world.level.ClipContext(
                        eye,point,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,player))
                        .getType()!=net.minecraft.world.phys.HitResult.Type.MISS)continue;
                selected=candidate;best=eye.distanceToSqr(point);
            }
            if(selected!=null){
                var result=selected.interact(player,e.getHand());
                if(result.consumesAction()){e.setCancellationResult(result);e.setCanceled(true);}
            }
        });
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient())
            dev.junran.projectiles.client.WorkshopClient.register(bus);
    }

}
