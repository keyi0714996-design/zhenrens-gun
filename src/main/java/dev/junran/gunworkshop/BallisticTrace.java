package dev.junran.gunworkshop;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One completed server flight. A contact is part of the polyline, not a second predicted ray. */
public record BallisticTrace(ResourceLocation dimension, String gun, String ammo, List<Sample> points,
                             boolean truncated) implements CustomPacketPayload {
    static final int MAX_POINTS=192, MAX_HITS=24, MAX_LABEL=128;
    static final Type<BallisticTrace> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:ballistic_trace"));
    static final StreamCodec<FriendlyByteBuf,BallisticTrace> CODEC=StreamCodec.of(BallisticTrace::write,BallisticTrace::read);
    public Type<BallisticTrace> type(){return ID;}

    public enum Kind { BLOCK, ENTITY, BOUNCE, PASS }
    public record Impact(float power,float radiusPercent,float resistance,float limit,float before,float after){
        public Impact {
            if(!valid(power)||!valid(radiusPercent)||!valid(resistance)||!valid(limit)||limit>90
                    ||!valid(before)||!valid(after)||after>before)throw new IllegalArgumentException("Invalid impact sample");
        }
    }
    public record Contact(Kind kind,String target,ImpactGrid.Material material,float angle,
                          float speed,float damage,float afterSpeed,float afterDamage,Impact impact) {
        public Contact {
            if(target.length()>MAX_LABEL || (kind==Kind.ENTITY)!=(material==null)
                    || !Float.isFinite(angle) || angle< -1 || angle>90
                    || !valid(speed) || !valid(damage) || !valid(afterSpeed) || !valid(afterDamage))
                throw new IllegalArgumentException("Invalid ballistic contact");
        }
        public boolean redirected(){return kind==Kind.BOUNCE || kind==Kind.PASS;}
    }
    public record Sample(Vec3 position,int tick,Contact contact) {
        public Sample {
            if(!validPoint(position)||tick<0||tick>65535)throw new IllegalArgumentException("Invalid flight sample");
        }
    }
    public BallisticTrace {
        points=List.copyOf(points);
        if(points.isEmpty()||points.size()>MAX_POINTS||gun.length()>MAX_LABEL||ammo.length()>MAX_LABEL)
            throw new IllegalArgumentException("Invalid flight size");
        int last=0,hits=0;
        for(var point:points){
            if(point.tick<last || (point.contact!=null && ++hits>MAX_HITS))throw new IllegalArgumentException("Invalid flight order");
            last=point.tick;
        }
    }
    static boolean validPoint(Vec3 p){return p!=null&&Math.abs(p.x)<=3.1e7&&Math.abs(p.z)<=3.1e7&&Math.abs(p.y)<=3.1e7;}
    static boolean valid(float n){return Float.isFinite(n)&&n>=0;}
    public double distance(){
        double sum=0;
        for(int i=1;i<points.size();i++)sum+=points.get(i-1).position.distanceTo(points.get(i).position);
        return sum;
    }
    static void write(FriendlyByteBuf b,BallisticTrace t){
        b.writeResourceLocation(t.dimension);b.writeUtf(t.gun,MAX_LABEL);b.writeUtf(t.ammo,MAX_LABEL);
        b.writeBoolean(t.truncated);b.writeByte(t.points.size());
        for(var p:t.points){
            b.writeDouble(p.position.x);b.writeDouble(p.position.y);b.writeDouble(p.position.z);b.writeShort(p.tick);
            var c=p.contact;
            b.writeBoolean(c!=null);
            if(c==null)continue;
            b.writeByte(c.kind.ordinal());b.writeUtf(c.target,MAX_LABEL);b.writeByte(c.material==null?-1:c.material.ordinal());
            var i=c.impact;b.writeBoolean(i!=null);
            if(i!=null){b.writeFloat(i.power);b.writeFloat(i.radiusPercent);b.writeFloat(i.resistance);
                b.writeFloat(i.limit);b.writeFloat(i.before);b.writeFloat(i.after);}
            b.writeFloat(c.angle);b.writeFloat(c.speed);b.writeFloat(c.damage);b.writeFloat(c.afterSpeed);b.writeFloat(c.afterDamage);
        }
    }
    static BallisticTrace read(FriendlyByteBuf b){
        var dim=b.readResourceLocation();String gun=b.readUtf(MAX_LABEL),ammo=b.readUtf(MAX_LABEL);
        boolean cut=b.readBoolean();int count=b.readUnsignedByte();
        if(count==0||count>MAX_POINTS)throw new IllegalArgumentException("Invalid flight count");
        var points=new ArrayList<Sample>(count);
        int hits=0;
        for(int i=0;i<count;i++){
            var pos=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());int tick=b.readUnsignedShort();
            Contact c=null;
            if(b.readBoolean()){
                int k=b.readUnsignedByte();String target=b.readUtf(MAX_LABEL);int m=b.readByte();
                if(++hits>MAX_HITS||k>=Kind.values().length||m< -1||m>=ImpactGrid.Material.values().length)
                    throw new IllegalArgumentException("Invalid contact type");
                Impact impact=b.readBoolean()?new Impact(b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat()):null;
                c=new Contact(Kind.values()[k],target,m<0?null:ImpactGrid.Material.values()[m],
                        b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),impact);
            }
            points.add(new Sample(pos,tick,c));
        }
        return new BallisticTrace(dim,gun,ammo,points,cut);
    }
}
