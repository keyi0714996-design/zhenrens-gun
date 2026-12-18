package dev.junran.gunworkshop.studio;

import java.util.*;

/** Per-pixel depth and face identity; paint and picks use exactly the same visible surface. */
public final class StudioPicking {
  public record Image(int width, int height, int[] face, int[] rgba) {
    public int hit(int x, int y) {
      return x >= 0 && x < width && y >= 0 && y < height ? face[y * width + x] : -1;
    }
  }

  public static Image image(StudioLayout l, int view, int w, int h, StudioAreas.Layer layer) {
    return image(l,view,w,h,layer,null);
  }

  /** Optional source face mask; paint, hit testing and depth all see the same isolated parts. */
  public static Image image(StudioLayout l, int view, int w, int h, StudioAreas.Layer layer, BitSet mask) {
    var ids = new int[w * h];
    Arrays.fill(ids, -1);
    var depth = new double[ids.length];
    Arrays.fill(depth, Double.NEGATIVE_INFINITY);
    int axis = StudioLayout.axes(view)[2];
    for (int i = 0; i < l.faces.size(); i++) {
      if(mask!=null&&!mask.get(i))continue;
      var f = l.faces.get(i);
      double[][] p = new double[f.v().length][3];
      for (int j = 0; j < p.length; j++) {
        var v = f.v()[j];
        var xy = l.screen(v, view, w, h);
        p[j] = new double[] {xy[0], xy[1], v.get(axis) * (view >= 3 ? -1 : 1)};
      }
      for (int j = 1; j + 1 < p.length; j++) {
        var a = p[0];
        var b = p[j];
        var c = p[j + 1];
        double den = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1]);
        if (Math.abs(den) < 1e-12) continue;
        int x0 = Math.max(0, (int) Math.floor(Math.min(a[0], Math.min(b[0], c[0])))),
            x1 = Math.min(w, (int) Math.ceil(Math.max(a[0], Math.max(b[0], c[0])))),
            y0 = Math.max(0, (int) Math.floor(Math.min(a[1], Math.min(b[1], c[1])))),
            y1 = Math.min(h, (int) Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        for (int y = y0; y < y1; y++)
          for (int x = x0; x < x1; x++) {
            double u = ((b[1] - c[1]) * (x + .5 - c[0]) + (c[0] - b[0]) * (y + .5 - c[1])) / den,
                v = ((c[1] - a[1]) * (x + .5 - c[0]) + (a[0] - c[0]) * (y + .5 - c[1])) / den,
                t = 1 - u - v;
            if (u < 0 || v < 0 || t < 0) continue;
            double z = u * a[2] + v * b[2] + t * c[2];
            int at = y * w + x;
            if (z >= depth[at]) {
              depth[at] = z;
              ids[at] = i;
            }
          }
      }
    }
    var rgb = new int[w * h];
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        int at = y * w + x, i = ids[at];
        int col = (x % 16 == 0 || y % 16 == 0) ? 0x263744 : 0x15232d;
        if (i >= 0) {
          var f = l.faces.get(i);
          boolean selected =
              layer != null
                  && layer.members.contains(
                      StudioAreas.member(layer.mode, f));
          col = f.color();
          if (selected) {
            int r = (col >> 16 & 255) / 2 + 22,
                g = (col >> 8 & 255) / 2 + 103,
                b = (col & 255) / 2 + 82;
            col = r << 16 | g << 8 | b;
          }
          if (x > 0 && ids[at - 1] != i || y > 0 && ids[at - w] != i)
            col = selected ? 0xa6f8d0 : 0x435665;
        }
        rgb[at] = col;
      }
    return new Image(w, h, ids, rgb);
  }
}
