package dev.junran.gunworkshop;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import static dev.junran.gunworkshop.BallisticTrace.*;

/** Mutable only until the server sends this shot. No simulation or world queries here. */
final class FlightLog {
    private final String gun,ammo;
    private final ArrayList<Sample> samples=new ArrayList<>();
    private int hits;
    private boolean cut;

    FlightLog(String gun,String ammo){
        this.gun=label(gun);
        this.ammo=label(ammo.startsWith(gun+"#")?ammo.substring(gun.length()):ammo);
    }
    private static String label(String value){return value.substring(0,Math.min(value.length(),MAX_LABEL));}
    boolean full(){return cut||samples.size()>=MAX_POINTS||hits>=MAX_HITS;}
    void sample(Vec3 pos,int tick){
        if(!appendable(pos,tick))return;
        if(!samples.isEmpty()&&last().position().distanceToSqr(pos)<1e-14)return;
        samples.add(new Sample(pos,tick,null));
    }
    private Sample last(){return samples.get(samples.size()-1);}
    private boolean appendable(Vec3 pos,int tick){
        if(full()||!validPoint(pos)||tick<0||tick>65535||(!samples.isEmpty()&&tick<last().tick()))cut=true;
        return !cut;
    }
    void hit(Vec3 pos,int tick,String target,ImpactGrid.Material material,Vec3 normal,Vec3 velocity,float damage){
        if(!appendable(pos,tick))return;
        float speed=(float)velocity.length();
        if(!valid(speed)||!valid(damage)){cut=true;return;}
        // Measured from the surface, not from the normal: grazing = 0, head-on = 90.
        float angle=normal==null||speed==0?-1:(float)Math.toDegrees(Math.asin(Math.min(1,Math.abs(velocity.normalize().dot(normal)))));
        var c=new Contact(material==null?Kind.ENTITY:Kind.BLOCK,label(target),material,angle,speed,damage,0,0,null);
        samples.add(new Sample(pos,tick,c));hits++;
    }
    void impact(Impact impact){
        if(cut||samples.isEmpty())return;
        var p=last();var c=p.contact();
        if(c==null||c.kind()!=Kind.BLOCK)return;
        samples.set(samples.size()-1,new Sample(p.position(),p.tick(),
                new Contact(c.kind(),c.target(),c.material(),c.angle(),c.speed(),c.damage(),0,0,impact)));
    }
    void redirect(Kind kind,float speed,float damage){
        if(cut||samples.isEmpty())return;
        var p=last();var c=p.contact();
        if(c==null||c.kind()!=Kind.BLOCK)return;
        if(!valid(speed)||!valid(damage)){cut=true;return;}
        samples.set(samples.size()-1,new Sample(p.position(),p.tick(),
                new Contact(kind,c.target(),c.material(),c.angle(),c.speed(),c.damage(),speed,damage,c.impact())));
    }
    BallisticTrace finish(ResourceLocation dimension,Vec3 end,int tick,boolean interrupted){
        if(samples.isEmpty())return null;
        // SBW can advance by the entire pre-impact vector after discard. That position
        // is beyond the collision, so the last contact must win on that tick.
        if(!interrupted && last().contact()==null)sample(end,tick);
        return new BallisticTrace(dimension,gun,ammo,samples,interrupted||cut);
    }
}
