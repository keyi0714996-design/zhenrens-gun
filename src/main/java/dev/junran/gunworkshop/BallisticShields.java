package dev.junran.gunworkshop;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import top.theillusivec4.curios.api.CuriosApi;

public final class BallisticShields {
    private static final TagKey<Item> SHIELDS=TagKey.create(Registries.ITEM, id("ballistic_shields"));
    private static final TagKey<Item> ALLOW=TagKey.create(Registries.ITEM,id("handling/shield_whitelist"));
    private static final TagKey<Item> DENY=TagKey.create(Registries.ITEM,id("handling/shield_blacklist"));
    private static final TagKey<DamageType> ROUNDS=TagKey.create(Registries.DAMAGE_TYPE, id("ballistic_impacts"));
    private static final DeferredRegister.Items HD2=DeferredRegister.createItems("junran_hd2");
    public static final DeferredItem<ShieldItem> SH32=HD2.register("sh32", () -> new ShieldItem(
            new Item.Properties().durability(672)){
        @Override public void appendHoverText(ItemStack stack,TooltipContext ctx,List<Component> lines,TooltipFlag flag){
            lines.add(Component.translatable("item.junran_hd2.sh32.help"));
        }
    });
    public static final DeferredItem<Item> HARNESS=HD2.register("shield_harness",()->new Item(new Item.Properties().stacksTo(1)){
        @Override public void appendHoverText(ItemStack stack,TooltipContext ctx,List<Component> lines,TooltipFlag flag){
            lines.add(Component.translatable("item.junran_hd2.shield_harness.help"));
        }
    });
    private BallisticShields() {}
    private static ResourceLocation id(String path){return ResourceLocation.fromNamespaceAndPath("junran_gun_workshop",path);}
    public static boolean isShield(ItemStack stack){return stack.is(SHIELDS);}
    public static boolean paired(LivingEntity player){
        return isShield(player.getOffhandItem()) && sideGun(player.getMainHandItem());
    }
    /** Synced handling tags outrank the native type. An animation override never grants a shield. */
    public static boolean sideGun(ItemStack stack){
        if(!(stack.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem) || stack.is(DENY))return false;
        if(stack.is(ALLOW))return true;
        var family=GunHandling.worldFamily(stack);
        return family==GunHandling.SIDEARM || family==GunHandling.COMPACT;
    }
    static boolean compatible(ItemStack other){
        if(other.isEmpty())return true;
        if(other.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem)return sideGun(other);
        return !isShield(other) && !(other.getItem() instanceof BowItem) && !(other.getItem() instanceof CrossbowItem);
    }
    public static boolean usable(LivingEntity actor,InteractionHand shield){
        return isShield(actor.getItemInHand(shield))
                && compatible(shield==InteractionHand.MAIN_HAND?actor.getOffhandItem():actor.getMainHandItem());
    }
    /** Carrying a shield (including a harness slot) is independent of raising it. */
    public static boolean canRaise(LivingEntity p,InteractionHand hand){
        return usable(p,hand)&&!WorkshopProne.lowered(p)&&!ThrowGesture.using(p)&&!ThrowGesture.carrying(p);
    }
    public static boolean reversePair(LivingEntity p){return isShield(p.getMainHandItem()) && sideGun(p.getOffhandItem());}
    public static boolean hasHarness(LivingEntity p){
        return ModList.get().isLoaded("curios") && installed() && ShieldHarness.worn(p);
    }
    // Never clear the selected hotbar slot to stow a reverse-hand shield.
    public static boolean mainOnBack(LivingEntity p){
        return isShield(p.getMainHandItem()) && !isShield(p.getOffhandItem())
                && (WorkshopProne.lowered(p)||!compatible(p.getOffhandItem())) && hasHarness(p);
    }
    public static boolean installed(){
        return ModList.get().getModContainerById("junran_hd2").map(c -> c.getModInfo().getVersion()
                .compareTo(new org.apache.maven.artifact.versioning.DefaultArtifactVersion("0.4.19"))>=0).orElse(true);
    }
    static void register(IEventBus bus){
        if(installed()){
            HD2.register(bus);
            bus.addListener((BuildCreativeModeTabContentsEvent e)->{
                if(e.getTabKey().location().equals(ResourceLocation.withDefaultNamespace("combat")) || e.getTabKey().location().equals(ResourceLocation.parse("superbwarfare:item")))
                    {e.accept(SH32);if(ModList.get().isLoaded("curios"))e.accept(HARNESS);}
            });
        }
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e)->{
            if(isShield(e.getItemStack()) && !canRaise(e.getEntity(),e.getHand()))e.setCanceled(true);
        });
        // Vanilla keeps using the same shield when only the opposite slot changed.
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Pre e)->{
            var p=e.getEntity();
            if(p.isUsingItem() && isShield(p.getUseItem()) && !canRaise(p,p.getUsedItemHand()))p.stopUsingItem();
        });
        NeoForge.EVENT_BUS.addListener(BallisticShields::front);
        MovingShieldImpact.register();
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,(LivingShieldBlockEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p&&e.getBlocked()&&!e.isCanceled()&&isShield(p.getUseItem()))
                ShieldPayment.notify(p,e.getBlockedDamage());
        });
        if(installed() && ModList.get().isLoaded("curios")){ShieldHarness.register();NeoForge.EVENT_BUS.addListener(Back::protect);}
    }
    static boolean ballistic(DamageSource source){
        return !source.is(DamageTypeTags.IS_EXPLOSION) && (source.is(ROUNDS) || source.is(DamageTypeTags.IS_PROJECTILE));
    }
    private static double facing(LivingEntity target,DamageSource hit,float yaw){
        Vec3 origin=hit.getSourcePosition();
        Vec3 direction;
        if(hit.getDirectEntity() instanceof Projectile projectile && projectile.getDeltaMovement().horizontalDistanceSqr()>1.e-8)
            direction=projectile.getDeltaMovement().reverse();
        else{
            if(origin==null || origin.subtract(target.position()).horizontalDistanceSqr()<1.e-8){
                if(hit.getEntity()==null)return 0;
                origin=hit.getEntity().position();
            }
            direction=origin.subtract(target.position());
        }
        return Vec3.directionFromRotation(0,yaw).dot(direction.multiply(1,0,1).normalize());
    }
    private static void front(LivingShieldBlockEvent e){
        var actor=e.getEntity();
        if(!isShield(actor.getUseItem()))return;
        if(!canRaise(actor,actor.getUsedItemHand()) || actor instanceof ServerPlayer && ShieldReloadPose.sample(actor,0f)!=null){
            // A miss against the moving shield must not fall back to vanilla's frontal half space.
            e.setBlocked(false);
            return;
        }
        if(!actor.isBlocking() || !ballistic(e.getDamageSource()))return;
        // SBW can deliver a shot as a damage source at the hit position.
        e.setBlocked(facing(actor,e.getDamageSource(),actor.getYHeadRot())>0.01);
    }
    private static final class Back {
        static void protect(LivingIncomingDamageEvent e){
            if(!(e.getEntity() instanceof ServerPlayer p) || !ballistic(e.getSource()) || e.getAmount()<=0
                    || isShield(p.getOffhandItem()) || facing(p,e.getSource(),p.yBodyRot)>=-.26)return;
            if(isShield(p.getMainHandItem())){
                if(mainOnBack(p))block(e,p,p.getMainHandItem());
                return;
            }
            if(!ShieldHarness.worn(p))return;
            var back=CuriosApi.getCuriosInventory(p).flatMap(inv->inv.getStacksHandler(ShieldHarness.SLOT));
            if(back.isEmpty())return;
            var slots=back.get().getStacks();
            for(int i=0;i<slots.getSlots();i++){
                var stack=slots.getStackInSlot(i);
                if(!isShield(stack))continue;
                var worn=stack.copy();
                block(e,p,worn);
                slots.setStackInSlot(i,worn);
                return;
            }
        }
        private static void block(LivingIncomingDamageEvent e,ServerPlayer p,ItemStack shield){
            if(e.getAmount()>=3)shield.hurtAndBreak(1+(int)e.getAmount(),p.serverLevel(),p,
                    item->p.playSound(net.minecraft.sounds.SoundEvents.SHIELD_BREAK));
            ShieldPayment.notify(p,e.getAmount());
            p.level().playSound(null,p,net.minecraft.sounds.SoundEvents.SHIELD_BLOCK,p.getSoundSource(),.8f,1f);
            e.setCanceled(true);
        }
    }
}
