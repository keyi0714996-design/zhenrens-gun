package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.gun.GunRenderContext;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.MuzzleOrigin;
import dev.junran.gunworkshop.TacticalPeek;
import dev.junran.projectiles.client.SpearCable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

/** Sample both SBW render passes after animation, including the active attachment's transform. */
public final class ModelSocket {
    private ModelSocket(){}
    private record Sent(LocalPlayer player,int slot,int tick,CameraType view,
                        MuzzleOrigin.Socket socket,MuzzleOrigin.Socket ready,int readyTick,
                        boolean waitingForReady,Release release){
        boolean sameGun(LocalPlayer p,java.util.UUID id){
            return player==p&&slot==p.getInventory().selected&&view==Minecraft.getInstance().options.getCameraType()
                    &&tick<=p.tickCount&&socket.gun().equals(id);
        }
        boolean matches(LocalPlayer p,java.util.UUID id){
            return p.tickCount-tick<=5&&sameGun(p,id);
        }
        // Tick catch-up can age the last render sample during a reload. Only the local
        // ready pose may bridge that gap, never the shot socket or its refresh deadline.
        boolean resume(LocalPlayer p,java.util.UUID id){
            return p.tickCount-tick<=20&&sameGun(p,id);
        }
    }
    // Only decay the small local jump at reload completion. Mouse input, the live shot
    // origin and the server packet are never interpolated. A new gun/view drops the offset.
    private record Release(long start,float right,float up,float forward){
        private static final long DURATION=140_000_000L;
        static Release from(MuzzleOrigin.Socket before,MuzzleOrigin.Socket after){
            float x=before.right()-after.right(),y=before.up()-after.up(),z=before.forward()-after.forward();
            return x*x+y*y+z*z<=.01f?new Release(System.nanoTime(),x,y,z):null;
        }
        MuzzleOrigin.Socket preview(MuzzleOrigin.Socket live){
            float t=(float)(System.nanoTime()-start)/DURATION;
            if(t>=1)return live;
            float k=1-t*t*(3-2*t);
            var result=new MuzzleOrigin.Socket(live.gun(),live.off(),live.right()+k*right,live.up()+k*up,live.forward()+k*forward);
            return result.valid()?result:live;
        }
    }
    private static final Sent[] sent=new Sent[2];
    static void clear(){java.util.Arrays.fill(sent,null);}
    static MuzzleOrigin.Socket latest(LocalPlayer player,ItemStack held,boolean off){
        var last=sent[off?1:0];
        if(last==null||!last.socket.valid()||!last.matches(player,GunData.from(held).getUuid()))return null;
        return last.socket;
    }
    // A reload moves the rendered barrel away from the line of fire. Keep only its last
    // ready local origin, never the camera rotation, world hit point or network sample.
    static MuzzleOrigin.Socket preview(LocalPlayer player,ItemStack held,boolean off){
        var last=sent[off?1:0];
        if(last==null)return null;
        var gun=GunData.from(held);
        if(gun.reloading())return last.resume(player,gun.getUuid())?last.ready:null;
        if(!last.matches(player,gun.getUuid()))return null;
        // One bad bone sample is not a command to aim from the eye. Never send this fallback.
        if(player.tickCount-last.readyTick>2)return null;
        return last.release==null?last.ready:last.release.preview(last.ready);
    }
    public static void capture(PoseStack pose,ItemDisplayContext view,ItemStack stack,GeoGunModel model,
                               Matrix4f resolved,float partial){
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p==null||p!=mc.getCameraEntity()||mc.screen!=null||mc.getConnection()==null||p.isPassenger()
                ||p.isSpectator()||!p.isAlive()||CrematorPlume.shadow())return;
        boolean first=view.firstPerson();
        if(first!=mc.options.getCameraType().isFirstPerson()
                ||!first&&(GunRenderContext.entity()!=p||view!=ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                        &&view!=ItemDisplayContext.THIRD_PERSON_RIGHT_HAND))return;
        if(!MuzzleOrigin.enabled(p.level(),false)&&!MuzzleOrigin.enabled(p.level(),true))return;
        boolean left=view==ItemDisplayContext.FIRST_PERSON_LEFT_HAND||view==ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        boolean off=left!=(p.getMainArm()==HumanoidArm.LEFT);
        var hand=first?ShieldFirstPerson.animationHand():null;
        // The two-handed clip uses the main view even for a shotgun in the offhand.
        if(first && hand==null)hand=dev.junran.gunworkshop.GunHandling.exclusiveHand(p);
        if(hand!=null)off=hand==net.minecraft.world.InteractionHand.OFF_HAND;
        int index=off?1:0;
        var held=off?p.getOffhandItem():p.getMainHandItem();
        var last=sent[index];
        if(!ItemStack.isSameItem(stack,held))return;
        var id=GunData.from(held).getUuid();
        if(id==null||stack!=held&&!id.equals(GunData.from(stack).getUuid()))return;
        var bone=resolved!=null?resolved:model.getGlobalTransform("muzzle_pos");
        if(bone==null)return;
        Vec3 point=SpearCable.worldPoint(new Matrix4f(pose.last().pose()).mul(bone));
        if(point==null)return;
        float yaw=p.getViewYRot(partial);
        Vec3 eye=first?mc.gameRenderer.getMainCamera().getPosition():
                p.getEyePosition(partial).add(TacticalPeek.displacement(yaw,TacticalPeek.sample(p,partial)));
        Vec3 delta=point.subtract(eye), right=TacticalPeek.axis(yaw), forward=p.getViewVector(partial);
        var socket=new MuzzleOrigin.Socket(id,off,(float)delta.dot(right),
                (float)delta.dot(right.cross(forward).normalize()),(float)delta.dot(forward));
        if(!socket.valid())socket=new MuzzleOrigin.Socket(id,off,0,0,0);
        boolean same=last!=null&&last.matches(p,id);
        boolean loading=GunData.from(held).reloading();
        boolean available=!loading&&socket.valid();
        boolean continuous=same||last!=null&&(loading||last.waitingForReady)&&last.resume(p,id);
        var ready=available?socket:continuous?last.ready:null;
        int readyTick=available?p.tickCount:continuous?last.readyTick:-1;
        boolean pending=continuous&&last.waitingForReady&&last.ready!=null;
        Release release=same&&!loading?last.release:null;
        if(available&&pending)release=Release.from(last.ready,socket);
        if(release!=null&&System.nanoTime()-release.start>=Release.DURATION)release=null;
        sent[index]=new Sent(p,p.getInventory().selected,p.tickCount,mc.options.getCameraType(),socket,ready,readyTick,
                loading||pending&&!available&&p.tickCount-readyTick<=2,release);
        // Render samples are per frame. Only the periodic network update is tick limited.
        if(!same||last.tick!=p.tickCount)PacketDistributor.sendToServer(socket);
    }
}
