package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** The stack carries an artwork key. The world owns the lossless PNG, including after the painter logs out. */
public final class PaintTransfer {
    public static final int GET=0,UPLOAD=1,IMAGE=2,SAVED=3,FAILED=4;
    private static final int CHUNK=24*1024;
    public static final String HD="workshop_hd_paint";
    public record Part(int op,UUID id,int slot,String item,String gun,int offset,int size,byte[] bytes) implements CustomPacketPayload {
        static final Type<Part> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","artwork"));
        static final StreamCodec<RegistryFriendlyByteBuf,Part> CODEC=StreamCodec.of((b,p)->{
            b.writeByte(p.op);b.writeUUID(p.id);b.writeByte(p.slot);b.writeUtf(p.item,256);b.writeUtf(p.gun,36);
            b.writeVarInt(p.offset);b.writeVarInt(p.size);b.writeByteArray(p.bytes);
        },b->new Part(b.readUnsignedByte(),b.readUUID(),b.readByte(),b.readUtf(256),b.readUtf(36),b.readVarInt(),b.readVarInt(),b.readByteArray(CHUNK)));
        public Type<Part> type(){return TYPE;}
    }
    public static Consumer<Part> client=p->{};
    public static Part signal(int action,UUID id){return new Part(action,id,-1,"","",0,0,new byte[0]);}
    public static void send(int op,UUID id,int slot,String item,String gun,byte[] data,Consumer<Part> receiver){
        if(data.length<1 || data.length>PaintImages.MAX_PNG)throw new IllegalArgumentException("Invalid PNG length");
        for(int start=0;start<data.length;start+=CHUNK){
            receiver.accept(new Part(op,id,slot,item,gun,start,data.length,Arrays.copyOfRange(data,start,Math.min(start+CHUNK,data.length))));
        }
    }
    public static final class Assembly {
        private final Part first;
        private final long started=System.nanoTime();
        private final ByteArrayOutputStream data=new ByteArrayOutputStream(CHUNK);
        public Assembly(Part first){this.first=first;}
        public byte[] append(Part p) throws IOException {
            if(!p.id.equals(first.id) || p.size!=first.size || !p.item.equals(first.item) || p.slot!=first.slot || !p.gun.equals(first.gun)
                    || p.size<1 || p.size>PaintImages.MAX_PNG || p.offset!=data.size() || p.bytes.length<1
                    || p.bytes.length!=Math.min(CHUNK,p.size-p.offset) || System.nanoTime()-started>120_000_000_000L)
                throw new IOException("Incomplete paint transfer");
            data.write(p.bytes);
            if(data.size()!=p.size)return null;
            byte[] png=data.toByteArray();
            if(!PaintImages.id(png).equals(p.id))throw new IOException("Artwork checksum mismatch");
            return png;
        }
    }
    private static final Map<ServerPlayer,Assembly> uploads=new WeakHashMap<>();
    public static void register(RegisterPayloadHandlersEvent e){
        e.registrar("1").playBidirectional(Part.TYPE,Part.CODEC,(p,c)->{
            if(c.player() instanceof ServerPlayer player)server(player,p);
            else client.accept(p);
        });
    }
    private static void server(ServerPlayer player,Part p){
        if(p.op!=UPLOAD && p.op!=GET)return;
        var path=player.server.getWorldPath(LevelResource.ROOT).resolve("data/junran_gun_paint").resolve(p.id+".png");
        try{
            if(p.op==GET){
                if(!Files.isRegularFile(path) || Files.size(path)>PaintImages.MAX_PNG)throw new IOException("Missing paint");
                send(IMAGE,p.id,-1,"","",Files.readAllBytes(path),part->PacketDistributor.sendToPlayer(player,part));return;
            }
            var stack=dev.junran.gunworkshop.DualPistols.edit(player);
            if(player.getInventory().selected!=p.slot || !GunPaint.supported(stack))throw new IOException("Gun changed");
            var gun=GunData.from(stack);
            if(!gun.id.equals(p.item) || !String.valueOf(gun.getUuid()).equals(p.gun))throw new IOException("Gun changed");
            if(p.offset==0)uploads.put(player,new Assembly(p));
            var session=uploads.get(player);if(session==null)throw new IOException("No upload");
            byte[] png=session.append(p);if(png==null)return;
            uploads.remove(player);
            if(!Files.isRegularFile(path)){
                PaintImages.read(new ByteArrayInputStream(png),PaintImages.SIDE,true);
                PaintImages.store(path,png);
            }
            CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->{
                tag.remove(GunPaint.ART);tag.putUUID(GunPaint.REV,p.id);tag.putBoolean(HD,true);
            });
            gun.skinId.set(GunPaint.SKIN);
            player.inventoryMenu.broadcastChanges();
            PacketDistributor.sendToPlayer(player,signal(SAVED,p.id));
        }catch(IOException | IllegalArgumentException ex){
            if(p.op==UPLOAD)uploads.remove(player);
            PacketDistributor.sendToPlayer(player,signal(FAILED,p.id));
        }
    }
    private PaintTransfer(){}
}
