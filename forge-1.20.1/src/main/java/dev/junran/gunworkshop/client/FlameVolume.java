package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Draw the interior of a single turning plume. All cells intersect the same view planes;
 * reversing direction or looking along the jet changes the slices, not the shape or UVs. */
final class FlameVolume {
    private static final int N=10;
    private static final double DX=.14, START=.48;
    private final Vec3 eye,look,left,up;
    private final double now,offset;
    private final TreeMap<Integer,List<Face>> planes=new TreeMap<>(Comparator.reverseOrder());
    private record P(Vec3 pos,double s,double u,double v,double z) {}
    private record Face(P[] points) {}
    FlameVolume(Vec3 eye,Vec3 look,Vec3 left,Vec3 up,double now){
        this.eye=eye;this.look=look;this.left=left;this.up=up;this.now=now;
        offset=Math.IEEEremainder(-eye.dot(look),DX);
    }
    static double grow(double d){return JetSpan.ease(4.9,14,d);}
    private static P cross(P a,P b,double z){
        if((a.z<=z)==(b.z<=z))return null;
        double t=(z-a.z)/(b.z-a.z);
        return new P(a.pos.lerp(b.pos,t),a.s+(b.s-a.s)*t,a.u+(b.u-a.u)*t,a.v+(b.v-a.v)*t,z);
    }
    private void cell(P[] a,P[] b){
        double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
        for(int k=0;k<N;k++){lo=min(lo,min(a[k].z,b[k].z));hi=max(hi,max(a[k].z,b[k].z));}
        for(int i=(int)ceil((max(.04,lo)-offset)/DX);offset+i*DX<hi;i++){
            double z=offset+i*DX;P[] pts=new P[3*N];int count=0;
            for(int k=0;k<N;k++){
                int j=(k+1)%N;P p=cross(a[k],a[j],z);if(p!=null)pts[count++]=p;
                p=cross(b[k],b[j],z);if(p!=null)pts[count++]=p;
                p=cross(a[k],b[k],z);if(p!=null)pts[count++]=p;
            }
            if(count<3)continue;
            var center=Vec3.ZERO;for(int j=0;j<count;j++)center=center.add(pts[j].pos);
            final Vec3 mid=center.scale(1d/count);
            Arrays.sort(pts,0,count,Comparator.comparingDouble(p->{var d=p.pos.subtract(mid);return atan2(d.dot(up),d.dot(left));}));
            planes.computeIfAbsent(i,j->new ArrayList<>()).add(new Face(Arrays.copyOf(pts,count)));
        }
    }
    void add(List<CrematorStream.Knot> knots){
        P[] last=null;Vec3 normal=null,oldCenter=null;
        for(int j=0;j<knots.size();j++){
            var k=knots.get(j);double d=k.distance();
            if(d<START-.4)continue;
            var c=k.position().subtract(eye);
            double spacing=d<5?.16:.32;
            if(j+1<knots.size() && oldCenter!=null && c.distanceToSqr(oldCenter)<spacing*spacing)continue;
            var t=knots.get(min(j+1,knots.size()-1)).position().subtract(knots.get(max(0,j-1)).position()).normalize();
            if(t.lengthSqr()<.5)continue;
            oldCenter=c;
            var ref=normal==null?(abs(t.y)<.85?new Vec3(0,1,0):new Vec3(1,0,0)):normal;
            var n=ref.subtract(t.scale(ref.dot(t)));
            if(n.lengthSqr()<1.e-6)n=t.cross(abs(t.z)<.85?new Vec3(0,0,1):new Vec3(1,0,0));
            normal=n.normalize();var side=t.cross(normal).normalize();
            double g=grow(d),p=d-1.12*now;
            // Broad eddies carry adjoining cross sections together. A different random
            // sprite or randomly rotated frame at each sample would split the stream.
            c=c.add(side.scale(g*(.16*sin(p*.87)+.10*cos(p*1.66))))
                .add(normal.scale(g*(.23+.18*sin(p*.71+.7))));
            double inlet=JetSpan.ease(.3,2.1,d)*(1-JetSpan.ease(4.8,8,d));
            double radius=.088+.052*JetSpan.ease(.4,3,d)+.12*inlet+.07*JetSpan.ease(4.5,7.5,d)
                +g*(.33+.080*min(d,22))*(1-.67*JetSpan.ease(24,42,d));
            var ring=new P[N];
            for(int h=0;h<N;h++){
                double a=2*PI*h/N,u=cos(a),v=sin(a);
                double folds=.12*sin(2*a+.58*p)+.11*cos(3*a-.67*p)+.15*cos(p*1.01);
                double r=radius*(1+g*folds+inlet*(.16*sin(3*a-2.1*p)+.14*sin(2*a+1.4*p)));
                var pos=c.add(side.scale(r*u)).add(normal.scale(r*v*(1+.18*g)));
                ring[h]=new P(pos,d,u,v,pos.dot(look));
            }
            if(last!=null)cell(last,ring);last=ring;
        }
    }
    private static void vertex(VertexConsumer v,P p){
        ReviewedCremator.vertex(v,ReviewedCremator.SCENE_POSE,p.pos.toVector3f(),(float)p.s,(float)p.u,
            110,(int)Math.round((.5+.5*net.minecraft.util.Mth.clamp(p.v,-1,1))*255),255,1);
    }
    void draw(MultiBufferSource.BufferSource buffers){
        if(planes.isEmpty())return;
        var type=ReviewedCremator.VOLUME;var out=buffers.getBuffer(type);
        for(var faces:planes.values())for(var face:faces){
            var p=face.points;
            for(int j=1;j+1<p.length;j+=2){
                vertex(out,p[0]);vertex(out,p[j]);vertex(out,p[j+1]);vertex(out,p[min(j+2,p.length-1)]);
            }
        }
        buffers.endBatch(type);planes.clear();
    }
}
