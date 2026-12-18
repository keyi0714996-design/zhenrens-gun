package dev.junran.gunworkshop.client;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.joml.*;
import java.util.WeakHashMap;

/** Convert the owning player's hand projection to world space once per falling magazine.
 * The camera can move freely after release. Inventory, collision and pickup stay on that same entity. */
public final class MagazineExit {
    private record Socket(int owner,int tick,Vector3f ndc){}
    private static final Socket[] sockets=new Socket[2];
    private static final WeakHashMap<SpentGun,Vector3f> offsets=new WeakHashMap<>();
    private static Matrix4f clip(PoseStack p){return new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(p.last().pose());}
    private static Vector3f seated(ItemStack gun,GeoGunModel model,boolean right){
        var root=model.getBone("magazine_pos");var live=model.getGlobalTransform("magazine_pos");
        if(root==null||live==null||root.parentIndex()<0)return null;
        // During the shortened intro the source animation already moves this locator toward the
        // pocket. Reconstruct the seated socket on its moving receiver, never the extracted box.
        var mount=new Matrix4f(model.getGlobalTransform(root.parentIndex())).mul(root.getBindLocalTransform());
        var contact=dev.junran.projectiles.client.CommonGunPose.loadedMagazineContact(model,gun,right);
        return contact==null?mount.getTranslation(new Vector3f()):mount.mul(new Matrix4f(live).invert()).transformPosition(contact);
    }
    public static void frameRelease(ItemStack gun,GeoGunModel model,PoseStack pose,float partial){
        var m=ReloadMotion.read(gun);if(m==null)return;
        var data=GunData.from(gun);if(!data.reloading())return;
        float age=m.age(ReloadViewClock.single(data,partial));
        float lift=ReloadMotion.ramp(age,0,m.release())*(1-ReloadMotion.ramp(age,m.reach()+1,m.seated()));
        if(lift<=0)return;
        var mc=Minecraft.getInstance();var socket=seated(gun,model,mc.player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT);
        if(socket==null)return;
        var view=RenderSystem.getModelViewMatrix();var projection=RenderSystem.getProjectionMatrix();
        var v=new Matrix4f(view).mul(pose.last().pose()).transformPosition(socket);
        if(v.z>=-.03f)return;
        float y=projection.transformProject(new Vector3f(v)).y;
        float dy=net.minecraft.util.Mth.clamp(-.36f-y,0,1f)*(-v.z)/projection.m11()*lift;
        var delta=new Matrix4f(view).invert().transformDirection(new Vector3f(0,dy,0));
        pose.last().pose().translateLocal(delta.x,delta.y,delta.z);
    }
    public static void remember(ItemStack gun,GeoGunModel model,PoseStack pose){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||!mc.options.getCameraType().isFirstPerson()||!MagazineReload.quick(gun))return;
        var hand=ShieldFirstPerson.animationHand();if(hand==null)hand=InteractionHand.MAIN_HAND;
        var g=GunData.from(gun);var m=ReloadMotion.read(gun);
        if(!g.reloading()||(m!=null?m.age(g.reload.currentProgress())>m.release()+1:g.reload.currentProgress()>MagazineReload.RELEASE+.03f))return;
        boolean right=DualPistols.side(p,true)==hand;
        var pt=seated(gun,model,right);if(pt==null)return;
        var ndc=clip(pose).transformProject(pt);
        if(ndc.isFinite())sockets[right?1:0]=new Socket(p.getId(),p.tickCount,ndc);
    }
    public static void offset(SpentGun body,PoseStack pose,float partial){
        var mc=Minecraft.getInstance();var p=mc.player;int source=body.releaseSource();
        if(source==0 || p==null || java.lang.Math.abs(source)!=p.getId()+1 || body.tickCount>7 || mc.getCameraEntity()!=p || !mc.options.getCameraType().isFirstPerson())return;
        var delta=offsets.get(body);
        if(delta==null){
            var socket=sockets[source<0?1:0];
            if(socket==null||socket.owner!=p.getId()||p.tickCount-socket.tick>8||p.tickCount<socket.tick)return;
            var mat=clip(pose);var origin=mat.transformProject(new Vector3f());
            delta=mat.invert().transformProject(new Vector3f(socket.ndc.x,socket.ndc.y,origin.z));
            if(!delta.isFinite()||delta.lengthSquared()>1)return;
            offsets.put(body,delta);
        }
        float fade=1-ReloadMotion.ramp(body.tickCount+partial,0,7);
        pose.translate(delta.x*fade,delta.y*fade,delta.z*fade);
    }
}
