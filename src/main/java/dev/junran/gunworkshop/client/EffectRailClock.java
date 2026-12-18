package dev.junran.gunworkshop.client;
/** The evaluated animation runners, including the independently played fire overlay. */
public interface EffectRailClock {
  interface Sink {void sample(String lane,String clip,Object playback,float frame);}
  void workshop$effectFrames(Sink sink);
}
