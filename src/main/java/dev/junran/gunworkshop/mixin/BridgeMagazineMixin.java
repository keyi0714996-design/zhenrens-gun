package dev.junran.gunworkshop.mixin;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import com.atsuishio.superbwarfare.data.gun.*;
import dev.junran.gunworkshop.bridge.PackBridge;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=GeoGunRenderer.class,remap=false)
abstract class BridgeMagazineMixin {
    @Unique private static final String[] workshop$mag={"mag_standard","mag_extended_1","mag_extended_2","mag_extended_3"};
    @Inject(method="renderMagazine",at=@At("RETURN")) private void workshop$variant(ItemStack stack,GeoGunModel model,CallbackInfo ci){
        if(PackBridge.source(stack)==null)return;if(PackBridge.shellVisibility(stack,GunDataKt.magazineLevel(GunData.from(stack)),(n,on)->{int ix=model.getIndex(n);if(ix>=0)model.getBone(ix).visible=on;}))return;if(model.getIndex(workshop$mag[0])<0)return;int level=Math.max(0,Math.min(3,GunDataKt.magazineLevel(GunData.from(stack))));while(level>0&&model.getIndex(workshop$mag[level])<0)level--;for(int i=0;i<4;i++){int idx=model.getIndex(workshop$mag[i]);if(idx>=0)model.getBone(idx).visible=i==level&&!dev.junran.gunworkshop.BoxMagazine.missing(stack);}
    }
    @Inject(method="renderAttachments",at=@At("RETURN")) private void workshop$props(ItemStack stack,GeoGunModel model,net.minecraft.world.item.ItemDisplayContext context,com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource buffers,int light,int overlay,CallbackInfo ci){
        if(PackBridge.source(stack)==null)return;boolean editing=com.atsuishio.superbwarfare.event.ClientEventHandler.isEditing&&context.firstPerson();
        if(editing)model.setRenderHand(false);boolean loading=!editing&&GunData.from(stack).reloading();var client=net.minecraft.client.Minecraft.getInstance();var g=GunData.from(stack);
        String clip=null;if(context.firstPerson()&&!editing){var hand=dev.junran.gunworkshop.client.ShieldFirstPerson.animationHand();if(hand==null)hand=net.minecraft.world.InteractionHand.MAIN_HAND;var state=com.github.mcmodderanchor.simplebedrockmodel.v1.client.handler.FirstPersonRenderHandler.getActiveAnimationInstance(hand);if(state instanceof dev.junran.gunworkshop.client.AuthorClipView playing&&state.currentItem()!=null&&ItemStack.isSameItem(state.currentItem(),stack))clip=playing.workshop$currentClip();}
        boolean spare=PackBridge.spareShell(stack,GunDataKt.magazineLevel(g),clip,(n,on)->{int i=model.getIndex(n);if(i>=0)model.getBone(i).visible=on;});
        if(PackBridge.authorLoader(stack)&&context.firstPerson()&&!editing&&client.level!=null){
            var strip=dev.junran.gunworkshop.AmmoStrip.motion(stack,client.level.getGameTime(),client.getTimer().getGameTimeDeltaPartialTick(false));
            int mask=dev.junran.gunworkshop.RevolverCylinder.loadedMask(g);int stage=g.reload.stage();boolean loose=stage>0&&strip==null&&PackBridge.looseCylinder(stack);
            if(loose||strip!=null){
            int timer=g.reload.iterativeLoadTimer.get();int slot=dev.junran.gunworkshop.RevolverCylinder.fillSlot(g,g.ammo.get());
            boolean carrying=loose&&(stage==1||stage==2&&timer>g.get(GunProp.ITERATIVE_AMMO_LOAD_TIME));
            model.getBone("reloader").visible=strip!=null||carrying;model.getBone("reloader_main").visible=strip!=null;
            for(int i=0;i<6;i++){model.getBone("bullet_"+(i+1)).visible=(mask&(1<<i))!=0;
                model.getBone("bullet_"+(i+7)).visible=strip!=null?(strip.visible()&(1<<i))!=0:carrying&&i==slot;}
            return;}
        }
        if(loading&&context.firstPerson()){
            // Undo our idle-only masks; the source scale keys now decide what appears and when.
            PackBridge.visitProps(stack,n->{int i=model.getIndex(n);if(i>=0&&!(spare&&n.equals("additional_magazine")))model.getBone(i).visible=true;});
            if(PackBridge.authorLoader(stack))for(int n=1;n<=12;n++){int i=model.getIndex("bullet_"+n);if(i>=0)model.getBone(i).visible=true;}
            return;
        }
        PackBridge.visitProps(stack,n->{int i=model.getIndex(n);if(i>=0&&!(spare&&n.equals("additional_magazine"))&&!(loading&&PackBridge.authorLoader(stack)))model.getBone(i).visible=loading&&(!n.equals("reloader")||PackBridge.spinBone(stack).isEmpty());});
        var level=net.minecraft.client.Minecraft.getInstance().level;String spin=PackBridge.spinBone(stack);if(level!=null&&!spin.isEmpty()&&!editing&&!(loading&&PackBridge.authorLoader(stack))){int idx=model.getIndex(spin);if(idx>=0)model.getBone(idx).rotation.rotationZ(-dev.junran.gunworkshop.RevolverCylinder.angle(stack,level.getGameTime(),net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))*net.minecraft.util.Mth.DEG_TO_RAD);int mask=dev.junran.gunworkshop.RevolverCylinder.loadedMask(GunData.from(stack));if(!loading)for(int n=0;n<6;n++){int b=model.getIndex("bullet_"+(1+n));if(b>=0)model.getBone(b).visible=(mask&(1<<n))!=0;}}
        String mag=PackBridge.magazineBone(stack);if(PackBridge.shellLevel(stack,0)<0&&!mag.isEmpty()&&!mag.equals("mag_standard")){int i=model.getIndex(mag);if(i>=0&&dev.junran.gunworkshop.BoxMagazine.missing(stack))model.getBone(i).visible=false;}
    }
}
