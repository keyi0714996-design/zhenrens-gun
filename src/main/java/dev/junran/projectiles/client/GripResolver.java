package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.GripTuning;
import dev.junran.gunworkshop.GripTuning.Style;
import dev.junran.gunworkshop.GunHandling;
import dev.junran.gunworkshop.PointingTuning;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;

/** Resolve a display rig independently of handling tags and first-person animation. */
public final class GripResolver {
    private GripResolver(){}
    private static final ResourceLocation HEAVY=ResourceLocation.parse("superbwarfare:oem_stock_heavy");
    static boolean trachelium(ItemStack stack){return "superbwarfare:trachelium".equals(PointingTuning.item(stack));}
    public static Style style(ItemStack stack){
        if(!(stack.getItem() instanceof GunItem)||DraftMannequin.forStack(stack)!=null)return Style.AUTO;
        String id=PointingTuning.item(stack);
        var choice=GripTuning.get(id);
        boolean flower=id.equals("superbwarfare:trachelium"), micro=CompactStance.micro(stack);
        if(choice.stocked()!=Style.AUTO||flower||micro){
            var stock=GunData.from(stack).attachment.id(AttachmentType.STOCK);
            boolean fitted=stock!=null&&!stock.toString().equals("superbwarfare:oem_stock_standard");
            var selected=choice.select(fitted);
            if(selected!=Style.AUTO)return selected;
            // Only this authored variant has a matching built-in stock mesh.
            // The separate HandGuard flag selects a hand clip, never the stock preset.
            if(flower?HEAVY.equals(stock):micro&&fitted)return Style.COMPACT;
        }
        if(choice.base()!=Style.AUTO)return choice.base();
        if(CrematorCarry.supports(stack)||WorkshopPoses.profile(stack)!=null)return Style.AUTO;
        if(micro)return Style.SINGLE;
        var shape=ModelGrip.profile(stack);
        if(shape!=null){
            if("shoulder_launcher".equals(shape.sizeClass()))return Style.SHOULDER;
            if("crew_served".equals(shape.sizeClass()))return Style.PAIRED_HANDLES;
            if("special_shotgun".equals(shape.sizeClass()))return Style.SPECIAL_SHOTGUN;
            if("short_launcher".equals(shape.sizeClass()))return Style.GRENADE;
        }
        return switch(id){
            case "superbwarfare:raubtier","superbwarfare:super_star_shooter" -> Style.PAIRED_HANDLES;
            case "sbw_tacz:g/zeta/gl21" -> Style.GRENADE;
            case "superbwarfare:m_60","sbw_tacz:g/zeta/m206" -> Style.MACHINE;
            default -> switch(GunHandling.poseFamily(stack)){
                case HANDHELD_LAUNCHER -> Style.GRENADE;
                case SUPPORT -> Style.SUPPORT;
                default -> Style.AUTO;
            };
        };
    }
    static GunHandling family(Style style,GunHandling original){
        return switch(style){
            case AUTO -> original;
            case NATIVE -> GunHandling.UNCLASSIFIED;
            case SINGLE,PISTOL -> GunHandling.SIDEARM;
            case COMPACT,GRENADE -> GunHandling.COMPACT;
            case SHOTGUN,SPECIAL_SHOTGUN -> GunHandling.SHOTGUN;
            case MARKSMAN,SNIPER -> GunHandling.PRECISION;
            case RIFLE -> GunHandling.RIFLE;
            case SHOULDER -> GunHandling.HANDHELD_LAUNCHER;
            case SUPPORT,MACHINE,PAIRED_HANDLES -> GunHandling.SUPPORT;
        };
    }
}
