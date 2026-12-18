package dev.junran.projectiles;


import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class WorkshopProjectiles {
    // Existing worlds refer to these registry IDs.
    public static final String ID = "junran_projectiles";
    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, ID);
    public static final DeferredHolder<EntityType<?>, EntityType<dev.junran.gunworkshop.SpentGun>> SPENT_GUN=
            ENTITIES.register("spent_gun",()->EntityType.Builder.<dev.junran.gunworkshop.SpentGun>of(dev.junran.gunworkshop.SpentGun::new,MobCategory.MISC)
                    .sized(.58f,.14f).clientTrackingRange(8).updateInterval(1).build(id("spent_gun").toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<CableRider>> CABLE_RIDER=entity("cable_rider", CableRider::new,.12f,8);
    public static final DeferredHolder<EntityType<?>, EntityType<WorkshopSpear>> SPEAR =
            entity("spear", WorkshopSpear::new, .14f, 8);
    public static final DeferredHolder<EntityType<?>, EntityType<WorkshopArrow>> ARROW =
            entity("arrow", WorkshopArrow::new, .14f, 8);
    public static final DeferredHolder<EntityType<?>, EntityType<GasPlume>> PLUME =
            entity("gas_plume", GasPlume::new, .25f, 12);
    public static final DeferredHolder<net.minecraft.core.particles.ParticleType<?>, SimpleParticleType> SMOKE =
            PARTICLES.register("green_smoke", () -> new SimpleParticleType(false) {});
    public static final DeferredHolder<net.minecraft.core.particles.ParticleType<?>, SimpleParticleType> JET =
            PARTICLES.register("jet_flame", () -> new SimpleParticleType(false) {});
    public static final DeferredHolder<net.minecraft.core.particles.ParticleType<?>, SimpleParticleType> SURFACE_JET =
            PARTICLES.register("surface_flame", () -> new SimpleParticleType(false) {});

    private static <T extends Entity> DeferredHolder<EntityType<?>, EntityType<T>> entity(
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
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new SpearProfiles()));
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(new ArrowTuning()));
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> e.addListener(dev.junran.gunworkshop.studio.NativeReloadEvents.SERVER));
        NeoForge.EVENT_BUS.addListener(WorkshopRecoil::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e)->{
            if(e.getLevel().isClientSide||!(e.getTarget() instanceof net.minecraft.world.entity.LivingEntity target)
                    ||e.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND||!e.getEntity().getMainHandItem().isEmpty())return;
            var player=e.getEntity();var eye=player.getEyePosition();
            var end=eye.add(player.getLookAngle().scale(player.entityInteractionRange()));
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
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
            dev.junran.projectiles.client.WorkshopClient.register(bus);
    }

}
