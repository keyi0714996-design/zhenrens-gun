package dev.junran.gunworkshop.client;

import java.io.*;
import java.util.zip.GZIPInputStream;
import dev.junran.gunworkshop.CrematorPack;
import net.minecraft.server.packs.resources.ResourceManager;

// The workshop's JFX1 frame stream, independent of the original demo item.
record FlameClip(int fps, Frame[] frames) {
    record Mesh(float[] vertices, int[] indices) {}
    record Frame(Mesh fire, Mesh sparks) {}
    static FlameClip load(ResourceManager manager) throws IOException {
        try (var src = manager.open(CrematorPack.id("fx/flamethrower.bin.gz"));
             var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(src)))) {
            if (in.readInt()!=0x4a465831) throw new IOException("Expected JFX1 flame");
            int fps=bounded(in.readInt(),1,120), count=bounded(in.readInt(),31,240);
            Frame[] frames=new Frame[count];
            long remaining=128L*1024*1024;
            for(int i=0;i<count;i++) {
                var fire=mesh(in); var sparks=mesh(in);
                remaining-=4L*(fire.indices().length+fire.vertices().length+sparks.indices().length+sparks.vertices().length);
                if (remaining<0) throw new IOException("Flame clip exceeds decoded size limit");
                frames[i]=new Frame(fire,sparks);
            }
            if (in.read()!=-1) throw new IOException("Trailing flame data");
            return new FlameClip(fps,frames);
        }
    }
    static int bounded(int n,int lo,int hi) throws IOException { if(n<lo||n>hi) throw new IOException("Invalid asset count: "+n);return n; }
    static float finite(float f) throws IOException { if(!Float.isFinite(f)) throw new IOException("Nonfinite asset coordinate");return f; }
    static Mesh mesh(DataInputStream in) throws IOException {
        int n=bounded(in.readInt(),0,50000),ix=bounded(in.readInt(),0,150000);
        if(ix%6!=0) throw new IOException("Nontriangular mesh");
        float[] v=new float[n*9];for(int i=0;i<v.length;i++)v[i]=finite(in.readFloat());
        for(int i=0;i<n;i++)for(int j=5;j<9;j++)if(v[i*9+j]<0||v[i*9+j]>1)throw new IOException("Invalid RGBA");
        int[] ids=new int[ix];for(int i=0;i<ix;i++)ids[i]=bounded(in.readInt(),0,n-1);
        return new Mesh(v,ids);
    }
}
