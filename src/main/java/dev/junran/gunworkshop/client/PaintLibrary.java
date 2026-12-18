package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

public final class PaintLibrary {
    private static final Map<UUID,Long> requested=new HashMap<>();
    private static final Map<UUID,PaintTransfer.Assembly> downloads=new HashMap<>();
    public static Path library(){return Minecraft.getInstance().gameDirectory.toPath().resolve("gun-paints");}
    private static Path cache(UUID id){return library().resolve(".cache").resolve(id+".png");}
    public static void disconnect(){
        requested.clear();downloads.clear();
    }
    static UUID saveCache(byte[] png) throws IOException{
        var id=PaintImages.id(png);PaintImages.store(cache(id),png);return id;
    }
    static BufferedImage readArt(ItemStack stack) throws IOException{
        var data=stack.get(DataComponents.CUSTOM_DATA);
        if(data==null)return null;
        var tag=data.getUnsafe();
        if(tag.getBoolean(PaintTransfer.HD) && tag.hasUUID(GunPaint.REV)){
            UUID id=tag.getUUID(GunPaint.REV);
            var path=cache(id);
            if(Files.isRegularFile(path)){
                try(var in=Files.newInputStream(path)){return PaintImages.read(in,PaintImages.SIDE,true);}
                catch(IOException ex){Files.deleteIfExists(path);}
            }
            long now=System.currentTimeMillis();
            if(now-requested.getOrDefault(id,0L)>15_000){
                requested.put(id,now);PacketDistributor.sendToServer(PaintTransfer.signal(PaintTransfer.GET,id));
            }
            return null;
        }
        byte[] pixels=tag.getByteArray(GunPaint.ART);
        if(pixels.length!=GunPaint.BYTES)return null;
        var old=new BufferedImage(GunPaint.SIZE,GunPaint.SIZE,BufferedImage.TYPE_INT_ARGB);
        for(int i=0;i<pixels.length;i+=4)old.setRGB(i/4%GunPaint.SIZE,i/4/GunPaint.SIZE,(pixels[i+3]&255)<<24
                |(pixels[i]&255)<<16|(pixels[i+1]&255)<<8|pixels[i+2]&255);
        return old;
    }
    static boolean waiting(ItemStack stack){
        var data=stack.get(DataComponents.CUSTOM_DATA);
        return data!=null && data.getUnsafe().getBoolean(PaintTransfer.HD);
    }
    public static void receive(PaintTransfer.Part part){
        var mc=Minecraft.getInstance();
        boolean ok=part.op()!=PaintTransfer.FAILED;
        if(part.op()==PaintTransfer.IMAGE){
            if(!requested.containsKey(part.id()))return;
            try{
                if(part.offset()==0)downloads.put(part.id(),new PaintTransfer.Assembly(part));
                var pending=downloads.get(part.id());if(pending==null)return;
                byte[] bytes=pending.append(part);if(bytes==null)return;
                PaintImages.store(cache(part.id()),bytes);
                requested.remove(part.id());
            }catch(IOException ex){ok=false;}
            downloads.remove(part.id());
        }
        if(part.op()==PaintTransfer.FAILED)downloads.remove(part.id());
        if(mc.screen instanceof GunPaintScreen editor)editor.transferFinished(part.id(),part.op(),ok);
    }
    private PaintLibrary(){}
}
