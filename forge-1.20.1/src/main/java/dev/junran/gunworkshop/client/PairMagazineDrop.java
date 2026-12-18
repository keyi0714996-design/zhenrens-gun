package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.DualPistols;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;

/** Hide the attached model while the released shell is drawn in world space. */
public final class PairMagazineDrop {
    static void clear(){}
    public static final class Saved {
        final BoneState b;final float x,y,z;final boolean visible;final Quaternionf rot;
        Saved(BoneState b){this.b=b;x=b.x;y=b.y;z=b.z;visible=b.visible;rot=new Quaternionf(b.rotation);}
        public void restore(){b.x=x;b.y=y;b.z=z;b.visible=visible;b.rotation.set(rot);}
    }
    public static Saved apply(ItemStack stack,GeoGunModel model,PoseStack pose,float partial){
        var p=Minecraft.getInstance().player;var hand=ShieldFirstPerson.animationHand();
        if(p==null)return null;
        if(dev.junran.gunworkshop.BoxMagazine.enabled(p)&&dev.junran.gunworkshop.BoxMagazine.missing(stack)&&!com.atsuishio.superbwarfare.data.gun.GunData.from(stack).reloading()){
            var bone=model.getBone("magazine_pos");if(bone==null)return null;var saved=new Saved(bone);bone.visible=false;return saved;}
        if(hand==null||!DualPistols.paired(p))return null;
        float phase=PairMotion.phase(p,hand,partial);
        if(phase<PairMotion.RELEASE||phase>=dev.junran.gunworkshop.MagazineReload.PAIR_SEAT)return null;
        var b=model.getBone("magazine_pos");if(b==null||b.parentIndex()<0)return null;
        var saved=new Saved(b);
        // The reload packet now creates the only falling model, including in native ammo mode.
        // Turning off the effect hides the ejected model without restoring the old camera-space copy.
        b.visible=false;return saved;
    }
}
