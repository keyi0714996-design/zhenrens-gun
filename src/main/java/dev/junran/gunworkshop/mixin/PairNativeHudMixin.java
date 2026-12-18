package dev.junran.gunworkshop.mixin;
import java.util.*;
import com.sighs.apricityui.init.Document;
import com.atsuishio.superbwarfare.client.overlay.ammo.*;
import com.atsuishio.superbwarfare.config.client.DisplayConfig;
import com.atsuishio.superbwarfare.data.gun.GunData;
import dev.junran.gunworkshop.DualPistols;
import dev.junran.gunworkshop.client.PairHudScope;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
/** Run SBW's own binder and animations with one independent document per hand. */
@Mixin(value=AmmoBarHud.class,remap=false)
abstract class PairNativeHudMixin implements PairHudScope {
    @org.spongepowered.asm.mixin.gen.Invoker("getGunAmmoString") public abstract String workshop$ammo(GunData gun,Player p);
    @org.spongepowered.asm.mixin.gen.Invoker("getBackupAmmoString") public abstract String workshop$reserve(GunData gun,Player p);
    @Shadow public abstract void render(GunData data,Player p);
    @Unique private static boolean workshop$mirror;
    @Shadow private static Document document;
    @Unique private static Document workshop$document=null;
    @Shadow private static long generation;
    @Unique private static long workshop$generation=-1;
    @Shadow @Final @Mutable private static Map<String,String> values;
    @Unique private static Map<String,String> workshop$values=new LinkedHashMap<>();
    @Shadow private static Object gunIdentity;
    @Unique private static Object workshop$gunIdentity=null;
    @Shadow private static String lastIcon;
    @Unique private static String workshop$lastIcon="";
    @Shadow private static boolean wasReloading;
    @Unique private static boolean workshop$wasReloading=false;
    @Shadow private static long gunAnimationAt;
    @Unique private static long workshop$gunAnimationAt=0;
    @Shadow private static long reloadAt;
    @Unique private static long workshop$reloadAt=0;
    @Shadow private static String mode;
    @Unique private static String workshop$mode="";
    @Shadow private static long modeAt;
    @Unique private static long workshop$modeAt=0;
    @Shadow private static int selectedAmmo;
    @Unique private static int workshop$selectedAmmo=-1;
    @Shadow private static String sourceSignature;
    @Unique private static String workshop$sourceSignature="";
    @Shadow @Final @Mutable private static AmmoHudCarousel carousel;
    @Unique private static AmmoHudCarousel workshop$carousel=new AmmoHudCarousel();
    @Shadow @Final @Mutable private static AmmoHudFrames resourceFrames;
    @Unique private static AmmoHudFrames workshop$resourceFrames=new AmmoHudFrames();
    @Shadow @Final @Mutable private static List[] sourceSlots;
    @Unique private static List[] workshop$sourceSlots=new List[]{List.of(),List.of()};
    @Unique private static void workshop$swap(){
        {var old=document;document=workshop$document;workshop$document=old;}
        {var old=generation;generation=workshop$generation;workshop$generation=old;}
        {var old=values;values=workshop$values;workshop$values=old;}
        {var old=gunIdentity;gunIdentity=workshop$gunIdentity;workshop$gunIdentity=old;}
        {var old=lastIcon;lastIcon=workshop$lastIcon;workshop$lastIcon=old;}
        {var old=wasReloading;wasReloading=workshop$wasReloading;workshop$wasReloading=old;}
        {var old=gunAnimationAt;gunAnimationAt=workshop$gunAnimationAt;workshop$gunAnimationAt=old;}
        {var old=reloadAt;reloadAt=workshop$reloadAt;workshop$reloadAt=old;}
        {var old=mode;mode=workshop$mode;workshop$mode=old;}
        {var old=modeAt;modeAt=workshop$modeAt;workshop$modeAt=old;}
        {var old=selectedAmmo;selectedAmmo=workshop$selectedAmmo;workshop$selectedAmmo=old;}
        {var old=sourceSignature;sourceSignature=workshop$sourceSignature;workshop$sourceSignature=old;}
        {var old=carousel;carousel=workshop$carousel;workshop$carousel=old;}
        {var old=resourceFrames;resourceFrames=workshop$resourceFrames;workshop$resourceFrames=old;}
        {var old=sourceSlots;sourceSlots=workshop$sourceSlots;workshop$sourceSlots=old;}
    }
    public void workshop$left(Player p){workshop$swap();workshop$mirror=true;try{render(GunData.from(p.getItemInHand(DualPistols.side(p,false))),p);}finally{workshop$mirror=false;workshop$swap();}}
    public void workshop$closeLeft(){if(workshop$document!=null){workshop$document.remove();workshop$document=null;workshop$generation=-1;}}
    public void workshop$closeRight(){if(document!=null)AmmoBarHud.INSTANCE.close();}
    @ModifyConstant(method="render",constant=@Constant(stringValue="superbwarfare/ammo_bar.html"))
    private String workshop$path(String normal){return workshop$mirror?"junran_gun_workshop/left_ammo_bar.html":normal;}
    @ModifyConstant(method="update",constant=@Constant(doubleValue=160.0))
    private double workshop$anchor(double normal){return workshop$mirror?Minecraft.getInstance().getWindow().getGuiScaledWidth()+16+2*DisplayConfig.WEAPON_HUD_X_OFFSET.get():normal;}
}
