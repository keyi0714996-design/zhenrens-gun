package dev.junran.gunworkshop.studio;

import java.io.IOException;
import static dev.junran.gunworkshop.studio.DisplayGauge.*;

/** Calibration changes space on the dial, never the input used by digits or independent layers. */
public record DisplayScale(int midpoint, boolean fixedInk) {
    public void check() throws IOException {
        if (midpoint < 1 || midpoint > 99) throw new IOException("半程读数须在 1% 至 99% 之间");
    }
    public static double position(DisplayScale scale, double reading) {
        if (scale == null || scale.midpoint == 50) return reading;
        double k = scale.midpoint / 100d;
        return reading <= k ? .5 * reading / k : .5 + .5 * (reading - k) / (1 - k);
    }
    private double reading(double position) {
        double k = midpoint / 100d;
        return position <= .5 ? 2 * position * k : k + 2 * (position - .5) * (1 - k);
    }
    public interface Vertex { void add(float u, float v, int argb); }

    /** Both the studio and the shipped material draw these same UVs and per-vertex colors. */
    public void paint(Style s, Palette p, double raw, Vertex out) {
        if (!Double.isFinite(raw) || raw < 0) return;
        raw = Math.min(1,raw);
        double filled = position(this,raw);
        int n = s.cells(), lit = p.at(raw), complete = (int)Math.floor(filled*n+1e-8);
        for (int i=0; i<n; i++) {
            boolean radial = s.direction().radial();
            double gap = n==1 ? 0 : (radial ? .055 : .07)/n;
            double start = i/(double)n + (radial || i>0 ? gap : 0);
            double end = (i+1d)/n - (radial || i<n-1 ? gap : 0);
            double edge = n==1 ? filled : i<complete ? end : start;
            if (edge>start) {
                if (fixedInk) colored(s,p,start,edge,out);
                else band(s.direction(),start,edge,lit,lit,out);
            }
            if (end>edge) band(s.direction(),edge,end,p.empty,p.empty,out);
        }
    }
    private void colored(Style s,Palette p,double left,double right,Vertex out) {
        // Split at painted thresholds and the calibration knee. Gradients interpolate on the
        // GPU; step bands retain hard edges, including when a stop falls inside one cell.
        for (int i=0;i<p.pos.length-1;i++) {
            double a=Math.max(left,position(this,p.pos[i]/100d));
            double b=Math.min(right,position(this,p.pos[i+1]/100d));
            if (b<=a) continue;
            if (p.blend==Blend.STEP) band(s.direction(),a,b,p.col[i],p.col[i],out);
            else if (a<.5 && b>.5) {
                band(s.direction(),a,.5,p.at(reading(a)),p.at(reading(.5)),out);
                band(s.direction(),.5,b,p.at(reading(.5)),p.at(reading(b)),out);
            } else band(s.direction(),a,b,p.at(reading(a)),p.at(reading(b)),out);
        }
    }
    private static int mix(int a,int b,double f) {
        if(a==b || f<=0)return a;if(f>=1)return b;
        int result=0;
        for(int sh=0;sh<=24;sh+=8) {
            int lo=(a>>>sh)&255, hi=(b>>>sh)&255;
            result|=(int)Math.round(lo+(hi-lo)*f)<<sh;
        }
        return result;
    }
    private static void band(Direction d,double start,double end,int first,int last,Vertex out) {
        if (end<=start || ((first|last)>>>24)==0) return;
        if(d==Direction.CCW||d==Direction.LEFT||d==Direction.UP) {
            double old=start;start=1-end;end=1-old;
            int oldColor=first;first=last;last=oldColor;
        }
        if(!d.radial()) {
            float a=(float)start,b=(float)end;
            if(d==Direction.RIGHT||d==Direction.LEFT) {
                out.add(a,0,first);out.add(a,1,first);out.add(b,1,last);out.add(b,0,last);
            } else {
                out.add(0,a,first);out.add(0,b,last);out.add(1,b,last);out.add(1,a,first);
            }
            return;
        }
        int steps=Math.max(1,(int)Math.ceil(60*(end-start)));
        double angle=Math.toRadians(135+270*start),x=Math.cos(angle),y=Math.sin(angle);int c=first;
        for(int i=1;i<=steps;i++){
            double f=i/(double)steps, next=Math.toRadians(135+270*(start+(end-start)*f)),u=Math.cos(next),v=Math.sin(next);
            int k=mix(first,last,f);
            out.add((float)(.5+.485*x),(float)(.5+.485*y),c);out.add((float)(.5+.32*x),(float)(.5+.32*y),c);
            out.add((float)(.5+.32*u),(float)(.5+.32*v),k);out.add((float)(.5+.485*u),(float)(.5+.485*v),k);
            x=u;y=v;c=k;
        }
    }
}
