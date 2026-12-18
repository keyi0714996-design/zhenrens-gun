package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.*;
import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.data.attachment.*;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.perk.js.PmcProxy;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import dev.junran.gunworkshop.bridge.PackBridge;
import java.util.Map;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;

/** The source selects muzzle, then stock, then the gun. Keep unrelated stock modifiers active. */
@Mixin(value=AttachmentDefinition.class,remap=false)
abstract class ImportedMeleePriorityMixin {
    @Shadow public abstract String getId();
    @Unique private boolean workshop$shadowed(PMC<GunData,DefaultGunData> context){
        if(!PackBridge.meleeEnd(getId(),"Stock"))return false;
        var gun=context.getData();var muzzle=gun.attachment.id(AttachmentType.MUZZLE);
        return muzzle!=null&&PackBridge.originalMotion(gun.stack)&&PackBridge.meleeEnd(muzzle.toString(),"Muzzle");
    }
    @WrapWithCondition(method="modifyProperty(Lcom/atsuishio/superbwarfare/data/PMC;Z)V",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/JsonOverrideApplier;modifyProperty(Lcom/atsuishio/superbwarfare/data/PMC;)V"))
    private boolean workshop$endOverride(JsonOverrideApplier applier,PMC<GunData,DefaultGunData> context){return !workshop$shadowed(context);}
    @WrapWithCondition(method="modifyProperty(Lcom/atsuishio/superbwarfare/data/PMC;Z)V",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/attachment/AttachmentModifier;apply(Lcom/atsuishio/superbwarfare/perk/js/PmcProxy;Ljava/util/Map;)V"))
    private boolean workshop$endDelay(AttachmentModifier modifier,PmcProxy proxy,Map<?,?> values,@Local(argsOnly=true) PMC<GunData,DefaultGunData> context){return !"MeleeDuration".equals(modifier.getProp())||!workshop$shadowed(context);}
}
