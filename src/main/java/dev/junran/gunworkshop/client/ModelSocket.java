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
    private record Sent(LocalPlayer player,ItemStack held,int slot,int tick,CameraType view,MuzzleOrigin.Socket socket){}
    private static final Sent[] sent=new Sent[2];
    static void clear(){java.util.Arrays.fill(sent,null);}
    static MuzzleOrigin.Socket latest(LocalPlayer player,ItemStack held,boolean off){
        var last=sent[off?1:0];
        if(last==null||last.player!=player||last.held!=held||last.slot!=player.getInventory().selected
                ||last.view!=Minecraft.getInstance().options.getCameraType()
                ||player.tickCount<last.tick||player.tickCount-last.tick>5||!last.socket.valid()
                ||!last.socket.gun().equals(GunData.from(held).getUuid()))return null;
        return last.socket;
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
        if(last!=null&&last.player==p&&last.tick==p.tickCount||!ItemStack.isSameItem(stack,held))return;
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
        sent[index]=new Sent(p,held,p.getInventory().selected,p.tickCount,mc.options.getCameraType(),socket);
        PacketDistributor.sendToServer(socket);
    }
}
