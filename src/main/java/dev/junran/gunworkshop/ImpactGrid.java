package dev.junran.gunworkshop;

import java.util.BitSet;
import java.util.function.Consumer;

/** Local coordinates in blocks. A set bit is empty. This is also the wire and disk layout. */
public final class ImpactGrid {
    private ImpactGrid() {}
    public static final int N=16, SIZE=N*N*N;
    // Players still stand on the original block. Never turn it into an invisible full collider.
    static final int MAX_REMOVED=SIZE*3/4;
    public static int index(int x,int y,int z){return x+(y<<4)+(z<<8);}
    // Bits 0..5 are negative/positive X, Y, Z. Shared by surface clipping and backing faces.
    public static int openSides(BitSet removed){
        int sides=0;
        for(int i=removed.nextSetBit(0);i>=0&&sides!=63;i=removed.nextSetBit(i+1)){
            for(int a=0;a<3;a++){
                int cell=(i>>(a*4))&15;
                if(cell==0||cell==15)sides|=1<<(a*2+(cell==15?1:0));
            }
        }
        return sides;
    }
    public enum Material {
        // Cost per voxel of skin/core, maximum grazing cosine, speed retained.
        EARTH(.60,.46,0,0), TIMBER(.78,.62,0,0), MASONRY(1.10,1.35,.24,.36),
        METAL(2.1,2.6,.42,.55), BRITTLE(.42,.38,0,0), GENERIC(1,1,0,0);
        final double skin,core,graze,retention;
        public double grazingLimitDegrees(){return Math.toDegrees(Math.asin(graze));}
        Material(double a,double b,double c,double d){skin=a;core=b;graze=c;retention=d;}
    }
    public record Flight(double x,double y,double z,double retained) {}
    /** Unit face normal points out. Bounce only on a glancing entry, never on exit. */
    static Flight reflect(Material m,double x,double y,double z,int nx,int ny,int nz,int count){
        return reflect(m,x,y,z,nx,ny,nz,count,m.graze);
    }
    static Flight reflect(Material m,double x,double y,double z,int nx,int ny,int nz,int count,double limit){
        double speed=Math.sqrt(x*x+y*y+z*z), dot=x*nx+y*ny+z*nz;
        if(count>=2||!Double.isFinite(speed)||speed<.8||dot>=-1e-6||-dot>speed*limit)return null;
        double k=m.retention*(1+.35*dot/speed)*(count==0?1:.8);
        return new Flight((x-2*dot*nx)*k,(y-2*dot*ny)*k,(z-2*dot*nz)*k,k);
    }
    public record Cut(BitSet removed,double remaining,boolean exit) {}
    /** Walk voxel boundaries, charging only for new material. The brush tapers behind the lip. */
    static Cut carve(BitSet old,Material material,double x,double y,double z,double dx,double dy,double dz,
                     double budget,double radius,boolean skim){
        return carve(old,material,x,y,z,dx,dy,dz,budget,radius,skim,ImpactBounds.FULL);
    }
    static Cut carve(BitSet old,Material material,double x,double y,double z,double dx,double dy,double dz,
                     double budget,double radius,boolean skim,ImpactBounds bounds){
        BitSet mask=(BitSet)old.clone();
        double length=Math.sqrt(dx*dx+dy*dy+dz*dz);
        if(!(length>1e-8)||!Double.isFinite(length+x+y+z+budget+radius)||budget<=0)return new Cut(mask,0,false);
        dx/=length;dy/=length;dz/=length;
        x=x*N+dx*1e-5;y=y*N+dy*1e-5;z=z*N+dz*1e-5;
        double t=0;int depth=0;
        for(int step=0;step<3*N+1;step++){
            double a=x+t*dx,b=y+t*dy,c=z+t*dz;
            int i=(int)Math.floor(a),j=(int)Math.floor(b),k=(int)Math.floor(c);
            if((i|j|k)<0||i>=N||j>=N||k>=N)return new Cut(mask,budget,depth>0);
            double span=Math.min(edge(a,i,dx),Math.min(edge(b,j,dy),edge(c,k,dz)));
            if(bounds.contains(index(i,j,k))&&!old.get(index(i,j,k))){
                boolean skin=bounds.skin(i,j,k);
                double cost=(skin?material.skin:material.core)*Math.max(.45,span);
                // The first solid voxel costs just as much on a new wall as on a repeat hit.
                if(budget<cost)return new Cut(mask,0,false);
                budget=Math.max(0,budget-cost);
                double r=radius*(depth==0?1.22:depth<3?1:.8);
                if(skim)r=.92*radius/1.4;
                brush(bounds,mask,i,j,k,a+.5*span*dx,b+.5*span*dy,c+.5*span*dz,r,dx,dy,dz);
                if(++depth==3&&skim||budget==0)return new Cut(mask,0,false);
            }
            t+=span+1e-6;
        }
        return new Cut(mask,0,false);
    }
    private static double edge(double p,int i,double d){return d==0?Double.POSITIVE_INFINITY:((d>0?i+1:i)-p)/d;}
    private static void brush(ImpactBounds bounds,BitSet bits,int x,int y,int z,double a,double b,double c,double r,double dx,double dy,double dz){
        bits.set(index(x,y,z));int n=(int)Math.ceil(r);
        for(int i=Math.max(0,x-n);i<=Math.min(15,x+n);i++)for(int j=Math.max(0,y-n);j<=Math.min(15,y+n);j++)
            for(int k=Math.max(0,z-n);k<=Math.min(15,z+n);k++){
                double u=i+.5-a,v=j+.5-b,w=k+.5-c;
                // Paint sideways. The next axial cell must be paid for by the ray, even with a wide brush.
                if(bounds.contains(index(i,j,k))&&u*u+v*v+w*w<=r*r && (i-x)*dx+(j-y)*dy+(k-z)*dz<=.5)bits.set(index(i,j,k));
            }
    }
    // For a plane perpendicular to axis A, UV coordinates run along (A+1)%3 and (A+2)%3.
    public record Face(int axis,int sign,int plane,int u,int v,int endU,int endV) {
        public boolean outer(){return plane==0||plane==N;}
    }
    /** Greedy meshing: emit only the solid/air boundary, never individual cubes. */
    public static void mesh(BitSet removed,Consumer<Face> out){
        int[] stride={1,16,256};int[] rows=new int[16];
        for(int axis=0;axis<3;axis++)for(int plane=0;plane<=N;plane++)for(int sign=-1;sign<=1;sign+=2){
            int solid=plane-(sign==1?1:0),air=solid+sign;
            if(solid<0||solid>=N)continue;
            for(int v=0;v<N;v++){
                int row=0,p=solid*stride[axis]+v*stride[(axis+2)%3];
                for(int u=0;u<N;u++,p+=stride[(axis+1)%3])
                    if(!removed.get(p)&&(air<0||air>=N||removed.get(p+sign*stride[axis])))row|=1<<u;
                rows[v]=row;
            }
            for(int v=0;v<N;v++)while(rows[v]!=0){
                int u=Integer.numberOfTrailingZeros(rows[v]);
                int w=Integer.numberOfTrailingZeros(~(rows[v]>>>u));int rect=((1<<w)-1)<<u;
                int end=v;while(end<N&&(rows[end]&rect)==rect)rows[end++]&=~rect;
                out.accept(new Face(axis,sign,plane,u,v,u+w,end));
            }
        }
    }
}
