package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.junran.gunworkshop.client.EditorBinding;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import static com.atsuishio.superbwarfare.event.ClientEventHandler.*;

@Mixin(value=ClientEventHandler.class,remap=false)
abstract class EditorResetMixin {
    // Both the local slot tick and DrawClientMessage can arrive after the edit key.
    // Keep SBW's whole reset, including all inputs, and restore only the live UI.
    @WrapOperation(method="resetGunStatus",at=@At(value="INVOKE",
        target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;resetGunTransientState()V"))
    private void workshop$keepEditor(ClientEventHandler handler,Operation<Void> reset){
        var mc=Minecraft.getInstance();
        var screen=mc.screen;
        if(!isEditing||!(screen instanceof EditorBinding binding)){
            reset.call(handler);
            return;
        }
        int type=editingAttachmentType;
        var offset=new Vector3f(editFocusOffset);
        float yaw=editFocusYaw,pitch=editFocusPitch,time=editFocusReturnTime;
        reset.call(handler);
        if(mc.screen!=screen)return;
        if(!binding.workshop$matches(mc.player)){
            screen.onClose();
            return;
        }
        isEditing=true;
        editingAttachmentType=type;
        editFocusOffset.set(offset);
        editFocusYaw=yaw;
        editFocusPitch=pitch;
        editFocusReturnTime=time;
    }
}
