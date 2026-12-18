package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBedrockModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserve SBW's locator-subtree visibility on older authored models that wrapped the original locator. */
@Mixin(value=GeoGunModel.class,remap=false)
abstract class StudioLocatorVisibilityMixin {
    @Unique private BoneState workshop$rightBasis;
    @Unique private BoneState workshop$leftBasis;

    @Inject(method="<init>(Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/tree/TreeBedrockModel;Z)V",at=@At("RETURN"))
    private void workshop$findLocatorParents(TreeBedrockModel tree,boolean hands,CallbackInfo ci){
        var model=(GeoGunModel)(Object)this;
        workshop$rightBasis=workshop$basis(model,"righthand_pos");
        workshop$leftBasis=workshop$basis(model,"lefthand_pos");
    }

    @Unique private static BoneState workshop$parent(GeoGunModel model,BoneState node){
        return node==null||node.parentIndex()<0?null:model.getBone(node.parentIndex());
    }

    @Unique private static BoneState workshop$basis(GeoGunModel model,String hand){
        var parent=workshop$parent(model,model.getBone(hand));
        if(parent==null)return null;
        if(parent.name().equals("ws_basis_"+hand))return parent;
        if(!parent.name().equals("ws_palm_offset_"+hand))return null;
        var palm=workshop$parent(model,parent);
        if(palm==null||!palm.name().equals("ws_palm_basis_"+hand))return null;
        var outer=workshop$parent(model,palm);
        return outer!=null&&outer.name().equals("ws_basis_"+hand)?outer:palm;
    }

    @Inject(method="hideShellGeometry",at=@At("HEAD"))
    private void workshop$hideWrappedLocators(CallbackInfo ci){
        if(workshop$rightBasis!=null)workshop$rightBasis.visible=false;
        if(workshop$leftBasis!=null)workshop$leftBasis.visible=false;
    }
}
