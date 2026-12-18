package dev.junran.gunworkshop.studio;

/** A visual pivot in the assembled model's bind space, in Bedrock pixels. */
public record StudioBalance(String root, double x, double y, double z, int strength) {
  public static final String DIRECTORY = "workshop_balance";
  public static final int END = 24;
  public boolean valid() {
    return root != null && !root.isBlank() && root.length() <= 256
        && Double.isFinite(x) && Math.abs(x)<=16384 && Double.isFinite(y) && Math.abs(y)<=16384
        && Double.isFinite(z) && Math.abs(z)<=16384 && strength>=1 && strength<=3;
  }
  /** 60 fps. One short impulse, then a smooth return to the original pose. */
  public float degrees(double frame, float aim) {
    if (!(frame>0 && frame<END)) return 0;
    double t=frame<3 ? frame/3 : (END-frame)/(END-3);
    return (float)((strength==1?2:strength==2?5:9)*t*t*(3-2*t)*(1-.48*net.minecraft.util.Mth.clamp(aim,0,1)));
  }
}
