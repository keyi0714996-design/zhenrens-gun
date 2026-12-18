package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.CrematorJet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** A tick of emission has two sampled ends. Intermediate rays are clipped at birth,
 * then advected by age; rotating the camera never rotates the existing curve. */
final class JetSpan {
    private final Vec3[] origins, dirs;
    private final CrematorEquipment.Ports[] ports;
    private final double[] limits;
    final double max;
    JetSpan(ClientLevel w,CrematorJet.Wave a,CrematorEquipment.Ports ap,CrematorJet.Wave b,CrematorEquipment.Ports bp){
        int n=CrematorJet.substeps(a.direction(),b.direction());origins=new Vec3[n+1];dirs=new Vec3[n+1];ports=new CrematorEquipment.Ports[n+1];limits=new double[n+1];double longest=0;
        for(int i=0;i<=n;i++){double t=i/(double)n;var o=origins[i]=a.origin().lerp(b.origin(),t);var dir=CrematorJet.direction(a.direction(),b.direction(),t);dirs[i]=dir;limits[i]=CrematorJet.tracePath(w,o,dir).distance();longest=Math.max(longest,limits[i]);ports[i]=new CrematorEquipment.Ports(ap.top().lerp(bp.top(),t),ap.bottom().lerp(bp.bottom(),t),ap.inside().lerp(bp.inside(),t));
        }max=longest;
    }
    int subdivisions(){return limits.length-1;}
    static double ease(double lo,double hi,double d){double t=net.minecraft.util.Mth.clamp((d-lo)/(hi-lo),0,1);return t*t*(3-2*t);}
    static Vec3 nozzle(CrematorEquipment.Ports ports,Vec3 dir,double d,int port){
        var lip=(port==0?ports.top():ports.bottom()).lerp(ports.middle(),ease(.36,1.35,d));
        return CrematorJet.point(lip,ports.forward(dir),d);
    }
    static Vec3 point(Vec3 origin,Vec3 dir,CrematorEquipment.Ports ports,double l,double d,int port){
        if(d>l+.003)return null;
        var world=CrematorJet.point(origin,dir,d);
        double end=Math.min(CrematorJet.REACH,Math.max(.015,l));
        if(d>=end)return world;
        // Meet the far game ray at a point, with its tangent. Blending to each
        // intermediate point of the offset game ray visibly bowed a stationary stream.
        var mouth=ports.middle();var target=origin.add(dir.scale(end));
        double length=mouth.distanceTo(target),t=d/end,rest=1-t;
        var center=mouth.lerp(target,t*t*(3-2*t)).add(ports.forward(dir).scale(length*t*rest*rest))
            .subtract(dir.scale(length*t*t*rest));
        var lip=port==0?ports.top():ports.bottom();
        return center.add(lip.subtract(mouth).scale((1-ease(.36,1.35,d))*rest)).add(0,-CrematorJet.sag(d),0);
    }
    private Vec3 point(int i,double d,int port){return point(origins[i],dirs[i],ports[i],limits[i],d,port);}
    Vec3 at(double t,double d,int port){double k=net.minecraft.util.Mth.clamp(t,0,1)*subdivisions();int i=Math.min(subdivisions()-1,(int)k);var a=point(i,d,port);var b=point(i+1,d,port);if(k==i)return a;if(k==i+1)return b;
        return a==null||b==null?null:a.lerp(b,k-i);}
}
