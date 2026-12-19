package dev.junran.gunworkshop;

import java.util.List;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;

/** Common-side weapon handling families. Item tags are synchronized by Minecraft. */
public enum GunHandling {
    SIDEARM("sidearm"),
    COMPACT("compact"),
    RIFLE("rifle"),
    SHOTGUN("shotgun"),
    PRECISION("precision"),
    SUPPORT("support"),
    HANDHELD_LAUNCHER("handheld_launcher"),
    BOW("bow"), CROSSBOW("crossbow"),
    SPECIAL_HEAVY("special_heavy"),
    UNCLASSIFIED("unclassified");

    private static final List<GunHandling> STANDARD = List.of(
            SIDEARM, COMPACT, RIFLE, SHOTGUN, PRECISION, SUPPORT, HANDHELD_LAUNCHER, BOW, CROSSBOW);
    private static final TagKey<Item> ONE_HANDED = tag("one_handed");
    private static final TagKey<Item> DUAL_ELIGIBLE = tag("dual_eligible");
    private static final TagKey<Item> COMPACT_POSE = tag("compact_pose");
    private static final TagKey<Item> MICRO_SMG = tag("micro_smg");
    private static final ResourceLocation HEAVY_STOCK = new ResourceLocation("superbwarfare:oem_stock_heavy");
    private static final ResourceLocation DEFAULT_STOCK = new ResourceLocation("superbwarfare:oem_stock_standard");

    private final String id;
    private final TagKey<Item> items;

    GunHandling(String id) {
        this.id = id;
        this.items = tag(id);
    }

    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, new ResourceLocation(
                "junran_gun_workshop", "handling/" + name));
    }

    public static GunHandling classify(ItemStack stack) {
        return classify(stack, false);
    }

    /** Presentation may trust a native type without granting a gameplay capability. */
    public static GunHandling worldFamily(ItemStack stack) {
        return classify(stack, true);
    }

    // A visual override must not change the handling template or enable dual wield.
    public static GunHandling poseFamily(ItemStack stack) {
        return stack.is(COMPACT_POSE) ? COMPACT : worldFamily(stack);
    }

    public static boolean compactCarry(ItemStack stack) {
        return stack.is(COMPACT_POSE) || classify(stack)==COMPACT;
    }

    private static GunHandling classify(ItemStack stack, boolean world) {
        if (stack.isEmpty()) return UNCLASSIFIED;
        if (stack.is(SPECIAL_HEAVY.items)) return SPECIAL_HEAVY;
        GunHandling match = UNCLASSIFIED;
        for (GunHandling family : STANDARD) {
            if (!stack.is(family.items)) continue;
            // Conflicting pack assignments cannot safely select an arm rig.
            if (match != UNCLASSIFIED) return UNCLASSIFIED;
            match = family;
        }
        if(world && match==UNCLASSIFIED && nativeBow(stack))return BOW;
        if(match==UNCLASSIFIED && stack.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem) {
            var type=GunData.from(stack).get(com.atsuishio.superbwarfare.data.gun.GunProp.GUN_TYPE);
            if(type==com.atsuishio.superbwarfare.data.gun.GunType.HANDGUN)return SIDEARM;
            if(world && type!=null)return switch(type) {
                case SMG -> COMPACT;
                case RIFLE -> RIFLE;
                case SHOTGUN -> SHOTGUN;
                case SNIPER -> PRECISION;
                case MACHINE_GUN -> SUPPORT;
                // A launcher needs an explicit handheld tag: the native type includes shoulder systems.
                default -> UNCLASSIFIED;
            };
        }
        return match;
    }

    public static boolean nativeBow(ItemStack stack) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())
                .equals(new ResourceLocation("superbwarfare","bocek"));
    }

    public boolean usesCommonPose() {
        return this != SPECIAL_HEAVY && this != UNCLASSIFIED;
    }

    public static boolean canHoldOneHanded(ItemStack stack) {
        return classify(stack).usesCommonPose() && stack.is(ONE_HANDED);
    }

    private static boolean dualEligible(ItemStack stack) {
        return canHoldOneHanded(stack) && stack.is(DUAL_ELIGIBLE);
    }

    public static boolean canPair(ItemStack main, ItemStack off) {
        return dualEligible(main) && dualEligible(off);
    }

    /** Render one active item while preserving both inventory stacks. */
    public static InteractionHand exclusiveHand(LivingEntity actor) {
        if (!(actor instanceof Player player)) return null;
        var main = actor.getMainHandItem();
        var off = actor.getOffhandItem();
        if (off.getItem() instanceof GunItem && main.getItem() instanceof GunItem)
            return DualPistols.paired(actor) ? null : InteractionHand.MAIN_HAND;
        if (dev.junran.projectiles.BowShaftRules.bocek(off) && (main.isEmpty() || SpearLoading.selectedArrow(player)>=0))
            return InteractionHand.OFF_HAND;
        if (dev.junran.projectiles.BowShaftRules.bocek(main) && SpearLoading.arrowIndex(main,off)>=0)
            return InteractionHand.MAIN_HAND;
        return null;
    }

    /** A real off-hand animation, not a virtual main hand like the bow. */
    public static boolean soloOffhand(LivingEntity actor) {
        if (!(actor instanceof Player) || !actor.getMainHandItem().isEmpty()) return false;
        var off = actor.getOffhandItem();
        return off.getItem() instanceof GunItem && (canHoldOneHanded(off) || classify(off)==SIDEARM);
    }

    /** Slot used by SBW before it resolves a possible subweapon. Never swap inventory items. */
    public static ItemStack heldStack(LivingEntity actor) {
        // The empty main hand is on the ledge. Route only this action to the other
        // slot on both sides; never change the selected slot or the inventory.
        if(actor.getMainHandItem().isEmpty() && actor.getOffhandItem().getItem() instanceof GunItem
                &&FastRun.climbing(actor)&&!actor.isUsingItem()
                &&(canHoldOneHanded(actor.getOffhandItem())||actor.getOffhandItem().is(tag("micro_smg"))&&!prefersTwo(actor.getOffhandItem())))
            return actor.getOffhandItem();
        return soloOffhand(actor) || BallisticShields.reversePair(actor) || exclusiveHand(actor) == InteractionHand.OFF_HAND
                ? actor.getOffhandItem() : actor.getMainHandItem();
    }

    public static boolean prefersSingle(ItemStack st){return st.is(tag("prefer_single"));}
    public static boolean prefersTwo(ItemStack st){return st.is(tag("prefer_two"));}
    static final String SINGLE_GRIP="WorkshopSingleGrip";
    public static boolean soloPistol(Player p){
        return p!=null && !p.isPassenger() && p.getOffhandItem().isEmpty()
                && p.getMainHandItem().getItem() instanceof GunItem && classify(p.getMainHandItem())==SIDEARM;
    }
    public static boolean canSwitchGrip(Player p){
        return soloPistol(p)&&p.isAlive()&&!p.isSpectator()&&!p.isUsingItem()&&!FastRun.sliding(p)
                &&p.containerMenu==p.inventoryMenu&&!GunData.from(p.getMainHandItem()).reloading()&&!AmmoStrip.moving(p);
    }
    public static boolean hasGripChoice(ItemStack stack){
        var custom=dev.junran.forge.CustomData.get(stack);
        return custom!=null&&custom.contains(SINGLE_GRIP);
    }
    public static boolean singleReady(net.minecraft.world.entity.LivingEntity actor) {
        if (classify(actor.getMainHandItem()) != SIDEARM) return false;
        if(actor.getOffhandItem().isEmpty()&&hasGripChoice(actor.getMainHandItem()))
            return dev.junran.forge.CustomData.get(actor.getMainHandItem()).copyTag().getBoolean(SINGLE_GRIP);
        if (actor.getOffhandItem().isEmpty() || exclusiveHand(actor)==InteractionHand.MAIN_HAND) return prefersSingle(actor.getMainHandItem())||(!prefersTwo(actor.getMainHandItem())&&CowboyHolster.wornBy(actor));
        return BallisticShields.paired(actor);
    }

    private static final AttributeModifier SIGHTED_SPEED=new AttributeModifier(
            java.util.UUID.nameUUIDFromBytes("junran_gun_workshop:single_pistol_aim".getBytes(java.nio.charset.StandardCharsets.UTF_8)),"single_pistol_aim",
            -.10,AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final AttributeModifier HEAVY_CARRY=new AttributeModifier(java.util.UUID.nameUUIDFromBytes("junran_gun_workshop:cremator_carry".getBytes(java.nio.charset.StandardCharsets.UTF_8)),"junran_gun_workshop:cremator_carry",-.15,AttributeModifier.Operation.MULTIPLY_TOTAL);
    // SBW's steady, standing ADS cone, including the weapon's attachments. Environmental
    // movement belongs to the direction of the whole shot, not the random cone of each pellet.
    public static double mechanicalSpread(GunData gun){
        double base=gun.get(com.atsuishio.superbwarfare.data.gun.GunProp.SPREAD);
        double rate=gun.get(com.atsuishio.superbwarfare.data.gun.GunProp.ZOOM_SPREAD_RATE);
        return Math.max(0,base*rate*(gun.isShotgun()?1.14:.45));
    }

    static void updateSightedSpeed(PlayerTickEvent event) {if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        var player=event.player;
        if(player.level().isClientSide())return;
        if(player instanceof net.minecraft.server.level.ServerPlayer server)SpearLoading.quickSelect(server);
        var speed=player.getAttribute(Attributes.MOVEMENT_SPEED);
        if(speed==null)return;
        var stack=player.getMainHandItem();
        if(CrematorPack.isGun(stack)){if(!speed.hasModifier(HEAVY_CARRY))speed.addTransientModifier(HEAVY_CARRY);}
        else if(speed.hasModifier(HEAVY_CARRY))speed.removeModifier(HEAVY_CARRY);
        boolean active=player.getOffhandItem().isEmpty() && singleReady(player) && GunData.from(stack).zooming.get() && !GunData.from(stack).reloading();
        if(active && !speed.hasModifier(SIGHTED_SPEED))speed.addTransientModifier(SIGHTED_SPEED);
        else if(!active && speed.hasModifier(SIGHTED_SPEED))speed.removeModifier(SIGHTED_SPEED);
    }

    public static void registerCommand(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gunworkshop")
                .then(Commands.literal("handling").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    var main = player.getMainHandItem();
                    var off = player.getOffhandItem();
                    var result = Component.translatable("junran_gun_workshop.handling.inspect",
                            description(main), description(off), yesOrNo(canPair(main, off)));
                    ctx.getSource().sendSuccess(() -> result, false);
                    return 1;
                })));
    }

    private static Component description(ItemStack stack) {
        if (stack.isEmpty()) return Component.translatable("junran_gun_workshop.handling.empty");
        return Component.translatable("junran_gun_workshop.handling.item", stack.getHoverName(),
                Component.translatable("junran_gun_workshop.handling." + classify(stack).id),
                yesOrNo(canHoldOneHanded(stack)), yesOrNo(dualEligible(stack)));
    }

    private static Component yesOrNo(boolean value) {
        return Component.translatable(value ? "gui.yes" : "gui.no");
    }
}
