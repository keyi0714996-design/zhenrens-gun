package dev.junran.gunworkshop;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

public record ImpactPatch(ResourceLocation dimension,List<Entry> entries) implements CustomPacketPayload {
    static final int MAX=32;
    public record Entry(long pos,int state,int material,long[] words) {}
    static final Type<ImpactPatch> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:impact_grid"));
    public Type<ImpactPatch> type(){return ID;}
    static final StreamCodec<FriendlyByteBuf,ImpactPatch> CODEC=StreamCodec.of(ImpactPatch::write,ImpactPatch::read);
    static void write(FriendlyByteBuf b,ImpactPatch p){
        b.writeResourceLocation(p.dimension);b.writeByte(p.entries.size());
        for(var e:p.entries){b.writeLong(e.pos);b.writeVarInt(e.state);b.writeByte(e.material);b.writeByte(e.words.length);for(long w:e.words)b.writeLong(w);}
    }
    static ImpactPatch read(FriendlyByteBuf b){
        var dim=b.readResourceLocation();int n=b.readUnsignedByte();
        if(n>MAX)throw new IllegalArgumentException("oversized impact batch");
        var entries=new ArrayList<Entry>(n);
        while(n-->0){
            long pos=b.readLong();int state=b.readVarInt(),id=b.readUnsignedByte(),len=b.readUnsignedByte();
            if(len>64||id>=ImpactGrid.Material.values().length)throw new IllegalArgumentException("invalid impact grid");
            long[] words=new long[len];for(int i=0;i<len;i++)words[i]=b.readLong();
            entries.add(new Entry(pos,state,id,words));
        }
        return new ImpactPatch(dim,entries);
    }
}
