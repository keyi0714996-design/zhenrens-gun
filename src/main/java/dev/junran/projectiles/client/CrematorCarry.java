package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A rigid two-grip carry. The physical right hand stays at the rear regardless of inventory hand. */
final class CrematorCarry {
    private static final ResourceLocation MINIGUN=ResourceLocation.parse("superbwarfare:minigun");
    private static boolean minigun(ItemStack item){
        return MINIGUN.equals(BuiltInRegistries.ITEM.getKey(item.getItem()));
    }
    static boolean supports(ItemStack item){
        return dev.junran.gunworkshop.CrematorPack.isGun(item) || minigun(item);
    }
    private record Contacts(Vector3f rear,Vector3f front,Matrix3f basis,float scale){}
    private static Contacts contacts(ItemStack item,GeoGunModel gun){
        if(minigun(item)){
            var hand=gun.getBindGlobalTransform("thirdperson_hand");
            var handle=gun.getBindGlobalTransform("tiba");
            if(hand==null || handle==null)return null;
            // The pivot is at the base, not on the crossbar. Use the same mesh
            // centre as the first-person reference. Bedrock X is mirrored in the bind matrix.
            var bar=handle.transformPosition(new Vector3f(-1.52419f,9.10132f,-.31581f).div(16));
            var from=HeldWeaponRig.basis(new Vector3f(0,0,-1),new Vector3f(0,1,0));
            float scale=WeaponSizes.scale(item,WeaponSizes.wholeSpan(gun),.5f)*WorldPoseSize.scale(item);
            return new Contacts(hand.getTranslation(new Vector3f()),bar,from,scale);
        }
        var rear=gun.getBindGlobalTransform("IK_right");var side=gun.getBindGlobalTransform("foregrip_contact");
        var lip=gun.getBindGlobalTransform("outlet_upper");var bottom=gun.getBindGlobalTransform("outlet_lower");
        var inside=gun.getBindGlobalTransform("outlet_inboard");if(rear==null||side==null||lip==null||bottom==null||inside==null)return null;
        var upper=lip.getTranslation(new Vector3f());var lower=bottom.getTranslation(new Vector3f());
        var axis=upper.lerp(lower,.5f,new Vector3f()).sub(inside.getTranslation(new Vector3f())).normalize();
        var from=HeldWeaponRig.basis(axis,upper.sub(lower).normalize());
        return new Contacts(rear.getTranslation(new Vector3f()),side.getTranslation(new Vector3f()),from,1.20f*16f/15f);
    }
    static CommonGunPose.Frame pose(LivingEntity actor,PlayerModel<?> body,PlayerArmRig arms,float t,float age){
        var item=actor.getMainHandItem();var gun=GeoGunModel.create(GunResource.compute(item).getModel());
        if(gun==null)return null;
        var grip=contacts(item,gun);if(grip==null)return null;
        float crawl=actor.getSwimAmount(t);
        float yaw=body.head.yRot;
        float pitch=crawl>0?Mth.clamp(Mth.lerp(t,actor.xRotO,actor.getXRot()),-80,80)*Mth.DEG_TO_RAD:body.head.xRot;
        var turn=new Quaternionf().rotateX(-crawl*(Mth.HALF_PI+pitch)).rotateY(yaw).rotateX(pitch);
        // The minigun has a centred top bar, not the Cremator's side grip.
        // Bank the bar toward the support hand (+X) so the body hangs to
        // the player's right (-X). Keep the original prone endpoint.
        boolean topBar=minigun(item);
        var up=new Vector3f(Mth.lerp(crawl,topBar?.68f:-.55f,-.74f),
                Mth.lerp(crawl,topBar?-.733f:-.835f,-.673f),0).normalize().rotate(turn);
        var to=HeldWeaponRig.basis(new Vector3f(0,0,-1).rotate(turn),up);
        // Native showcase, 3.50 s (back) and 4.80 s (side): the tank follows the
        // spine while the receiver passes in front of the belt. Follow the facing
        // direction with the upper body; otherwise a head turn can aim behind it.
        float twist=Mth.lerp(crawl,yaw+.57f,.50f);
        body.body.yRot=twist;
        body.jacket.copyFrom(body.body);
        var across=new Quaternionf().rotateY(twist);
        // SBW can already have translated the vanilla upper arms for a different
        // grip. Both sockets belong to this torso, independent of those offsets.
        var rearShoulder=new Vector3f(-5,2,0).rotate(across).add(body.body.x,body.body.y,body.body.z);
        var frontShoulder=new Vector3f(5,2,0).rotate(across).add(body.body.x,body.body.y,body.body.z);
        var rearPoint=grip.rear;var sidePoint=grip.front;
        // The forward shoulder leads a little; the wrist at the rear handle sits
        // just outside the right hip. Both points use the torso's own front plane.
        frontShoulder.add(new Vector3f(-.35f,0,-1.35f).rotate(across).mul(1-crawl));
        // Let the support shoulder follow the cross-body reach in facing
        // space. Translating the mesh after solving would detach both palms.
        if(topBar)frontShoulder.add(new Vector3f(-1.5f,0,-.45f).rotateY(yaw).mul(1-crawl));
        var rearHand=new Vector3f(-7.3f,11.3f,-1.6f).rotate(across).add(body.body.x,body.body.y,body.body.z)
                .lerp(new Vector3f(-4.8f,4.4f,1.8f).rotate(turn).add(0,0,6.5f),crawl);
        var basis=new Matrix4f(to.mul(grip.basis.transpose())).scale(grip.scale);
        var delta=basis.transformDirection(new Vector3f(sidePoint).sub(rearPoint)).mul(16);
        // Intersect the two reach spheres and choose the point nearest the hanging
        // rear hand. Both hands stay on the rigid gun without straightening the front arm.
        if(crawl<1){
            var centers=new Vector3f(frontShoulder).sub(delta).sub(rearShoulder);float span=centers.length();
            float rearReach=topBar?8.3f:10.3f,frontReach=topBar?11.2f:8.85f;
            float minSpan=Math.abs(rearReach-frontReach);
            if(span>minSpan&&span<rearReach+frontReach){
                centers.div(span);
                float t0=(rearReach*rearReach-frontReach*frontReach+span*span)/(2*span);
                var circle=new Vector3f(rearShoulder).fma(t0,centers);
                var down=new Vector3f(rearHand).sub(circle);down.fma(-down.dot(centers),centers);
                if(down.lengthSquared()>.001f)rearHand.lerp(circle.fma((float)Math.sqrt(Math.max(0,rearReach*rearReach-t0*t0)),down.normalize()),1-crawl);
            }
        }
        // Translate the pair together if a steep pitch or crawl transition puts either hand out of reach.
        var frontHand=new Vector3f(rearHand).add(delta);var move=new Vector3f();
        for(int i=0;i<5;i++){PlayerArmRig.bringWithinReach(move,rearHand,rearShoulder);PlayerArmRig.bringWithinReach(move,frontHand,frontShoulder);}
        rearHand.add(move);frontHand.add(move);
        arms.faceGrip(true,new Vector3f(),PlayerArmRig.Wrist.GRIP);
        arms.faceGrip(false,new Vector3f(),PlayerArmRig.Wrist.GRIP);
        arms.pose(true,frontShoulder,frontHand,new Vector3f(1.25f,.72f,.54f),body.leftArm,body.leftSleeve,1.17f);
        arms.pose(false,rearShoulder,rearHand,new Vector3f(-.40f,.1f,1),body.rightArm,body.rightSleeve,1.17f);
        var matrix=new Matrix4f().translation(new Vector3f(rearHand).div(16)).mul(basis).translate(-rearPoint.x,-rearPoint.y,-rearPoint.z);
        return new CommonGunPose.Frame(InteractionHand.MAIN_HAND,item,matrix,rearHand,frontHand,new Vector3f(),0,0,0,age,age,null,false,null,null,null);
    }
}
