package dev.junran.projectiles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.WorkshopShot;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.WeakHashMap;

/** The renderer measures the mounted handle in the wearer's model space, including rail adjustments. */
public final class GripContact {
    private record Contact(ItemStack stack,ResourceLocation grip,int tick,Vector3f rear,Vector3f palm) {}
    private static final WeakHashMap<LivingEntity,Contact> targets=new WeakHashMap<>();
    private static final WeakHashMap<LivingEntity,UpperAim> motion=new WeakHashMap<>();
    static void body(LivingEntity actor,UpperAim shift){
        if(shift==null)motion.remove(actor);else motion.put(actor,shift);
    }
    private static LivingEntity current;
    private static final Matrix4f inverseBody=new Matrix4f();
    public static void begin(LivingEntity holder,ItemStack stack,PoseStack pose) {
        current=null;
        if(holder.getMainHandItem().getItem()!=stack.getItem() || !stack.is(WorkshopShot.ANIMATED))return;
        current=holder;inverseBody.set(pose.last().pose()).invert();
    }
    public static void end(){current=null;}
    public static void measure(ItemStack stack,Matrix4f modelToCamera,Vector3f contact) {
        if(current==null || current.getMainHandItem().getItem()!=stack.getItem())return;
        var at=inverseBody.transformPosition(modelToCamera.transformPosition(new Vector3f(contact))).mul(16);
        targets.put(current,new Contact(stack,GunData.from(stack).attachment.id(AttachmentType.GRIP),current.tickCount,null,at));
    }
    public static boolean place(ItemStack stack,com.atsuishio.superbwarfare.client.model.gun.GeoGunModel model,
                                PoseStack pose, HeldWeaponRig rig,Vector3f grip,float partial) {
        if(current==null || current.getMainHandItem().getItem()!=stack.getItem())return false;
        var placed=rig.place(current,model,grip,partial);
        if(placed==null)return false;
        // Contacts feed next frame's local IK. Apply the body motion only to the display matrix.
        var shift=motion.get(current);
        if(shift!=null)shift.matrix(placed.gun());
        var transform=new Matrix4f(inverseBody).invert().mul(placed.gun());
        HeldWeaponRig.setTransform(pose,transform);
        targets.put(current,new Contact(stack,GunData.from(stack).attachment.id(AttachmentType.GRIP),
                current.tickCount,placed.main(),placed.support()));
        return true;
    }
    public static Vector3f eulerZYX(org.joml.Quaternionf q) {
        // MC 1.21.1 uses JOML 1.10.5. Extract ZYX from the rotated axes so the
        // result round-trips through ModelPart.translateAndRotate at steep angles.
        var m = new org.joml.Matrix3f().rotation(q);
        float horizontal = (float)Math.hypot(m.m00(),m.m01());
        if (horizontal < 1e-6f) return new Vector3f((float)Math.atan2(-m.m21(),m.m11()),(float)Math.atan2(-m.m02(),horizontal),0);
        return new Vector3f((float)Math.atan2(m.m12(),m.m22()),(float)Math.atan2(-m.m02(),horizontal),
                (float)Math.atan2(m.m01(),m.m00()));
    }
    public static Vector3f target(LivingEntity actor,boolean main) {
        var sample=targets.get(actor);
        if(sample==null || actor.tickCount-sample.tick>2 || actor.getMainHandItem().getItem()!=sample.stack.getItem()
                || !java.util.Objects.equals(sample.grip,GunData.from(actor.getMainHandItem()).attachment.id(AttachmentType.GRIP)))return null;
        return main?sample.rear:sample.palm;
    }
    public static boolean aim(LivingEntity actor,ModelPart arm,boolean main) {
        var goal=target(actor,main);
        if(goal==null)return false;
        // Minecraft has one rigid arm per side. Bring its palm (nine model pixels
        // below the shoulder) to the handle and account for the palm's lateral offset.
        var v=new Vector3f(goal).sub(arm.x,arm.y,arm.z);
        float sign=actor.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?1:-1;
        if(main)sign=-sign;
        float length=v.length();
        if(length<1e-4f || !Float.isFinite(length))return false;
        // A small shoulder reach accommodates screen interpolation and slim skins.
        float minimum=main?6:6.4f;
        float maximum=main?10.5f:13.2f;
        float extend=net.minecraft.util.Mth.clamp(length-net.minecraft.util.Mth.clamp(length,minimum,maximum),-3.5f,3.5f);
        arm.x+=v.x/length*extend;arm.y+=v.y/length*extend;arm.z+=v.z/length*extend;
        length-=extend;
        float pitch=(float)Math.atan2(-Math.hypot(v.x,v.z),v.y);
        float yaw=(float)Math.atan2(-v.x,-v.z);
        arm.yScale=net.minecraft.util.Mth.clamp((float)Math.sqrt(Math.max(0,length*length-1))/9f,.48f,1.48f);
        var orientation=eulerZYX(new org.joml.Quaternionf().rotateY(yaw).rotateX(pitch)
            .rotateZ((float)Math.atan2(sign,9*arm.yScale)));
        arm.setRotation(orientation.x,orientation.y,orientation.z);
        return true;
    }
}
