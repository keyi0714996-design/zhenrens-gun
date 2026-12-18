package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.tools.VectorToolKt;
import dev.junran.gunworkshop.bridge.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

/** Use the same camera projection as the SBW HUD, independent of entity render passes. */
public final class ImportedAimMark {
    public static void register(RegisterGuiLayersEvent e) {
        e.registerAboveAll(ResourceLocation.parse("junran_gun_workshop:imported_fire_control"),(gui,clock)->{
            var mc=Minecraft.getInstance();
            if(mc.options.hideGui || mc.screen!=null || !(mc.getCameraEntity() instanceof LivingEntity viewer))return;
            if(mc.options.getCameraType().isFirstPerson())SmartFrame.draw(gui,viewer);
            var profile=ImportedFireControl.activeProfile(viewer.getMainHandItem());
            if((profile==null||profile.cone()<.5)&&dev.junran.gunworkshop.DualPistols.paired(viewer))profile=ImportedFireControl.activeProfile(viewer.getOffhandItem());
            if(profile==null || profile.cone()<.5)return;
            var mark=ImportedFireControl.select(viewer,profile);
            if(mark==null)return;
            var target=mark.entity();
            var point=target.getPosition(clock.getGameTimeDeltaPartialTick(false)).add(mark.point().subtract(target.position()));
            var screen=VectorToolKt.worldToScreen(point);
            if(screen.z<=0 || screen.x<0 || screen.y<0 || screen.x>=gui.guiWidth() || screen.y>=gui.guiHeight())return;
            var pose=gui.pose();pose.pushPose();pose.translate(screen.x,screen.y,0);
            float scale=(float)Mth.clamp(10/screen.z,.5,1.25);pose.scale(scale,scale,1);
            gui.drawString(mc.font,"[+]",-mc.font.width("[+]")/2,-mc.font.lineHeight/2,0xffff5555,true);
            pose.popPose();
        });
    }
}
