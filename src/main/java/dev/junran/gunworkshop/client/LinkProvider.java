package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.BlockHoles;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;

/** Shared by the YACL page, the native settings browser and the fallback screen. */
enum LinkProvider {
    SBW("superbwarfare","SBW"),
    HOLES("visceral_block_holes","BLOCK-HOLES"),
    PHOTON("photon","Photon 2"),
    PARCOOL("parcool","ParCool");

    final String id, label;
    LinkProvider(String id,String label){this.id=id;this.label=label;}
    String version(){
        return ModList.get().getModContainerById(id).map(c->c.getModInfo().getVersion().toString()).orElse("");
    }
    boolean installed(){return ModList.get().isLoaded(id);}
    boolean available(){
        return installed() && switch(this){
            case SBW -> true;
            case HOLES -> BlockHoles.ready();
            case PHOTON -> ModList.get().isLoaded("ldlib2");
            case PARCOOL -> version().startsWith("4.");
        };
    }
    Component unavailableReason(){
        if(!installed())return Component.translatable("junran.link.absent");
        if(this==PHOTON)return Component.translatable("junran.link.needsLdlib");
        return Component.translatable("junran_gun_workshop.panel.state.unsupported");
    }
    static int holeFlags(){
        var mc=Minecraft.getInstance();
        return mc.player!=null&&mc.getConnection()!=null ? mc.player.getPersistentData().getInt("JunranHoleUi") : 0;
    }
    static boolean impactReady(){
        int f=holeFlags();
        return HOLES.available() && (f&8)!=0 && (f&3)==2;
    }
    static boolean canEditImpact(){return impactReady() && (holeFlags()&16)!=0;}
}
