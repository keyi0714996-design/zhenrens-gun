package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.ParticleEffectData;
import com.maydaymemory.mae.basic.Pose;
import com.maydaymemory.mae.basic.ArrayPoseBuilder;
import com.maydaymemory.mae.basic.ZYXBoneTransformFactory;
import com.maydaymemory.mae.blend.SimpleEulerAdditiveBlender;
import com.mojang.blaze3d.platform.InputConstants;
import dev.junran.gunworkshop.WorkshopProne;
import dev.junran.gunworkshop.bridge.PackBridge;
import java.util.Map;
import net.minecraft.client.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

public final class BridgeInspect {
  public static final KeyMapping KEY =
      new KeyMapping(
          "key.junran_gun_workshop.inspect",
          KeyConflictContext.IN_GAME,
          InputConstants.Type.KEYSYM,
          GLFW.GLFW_KEY_J,
          "key.categories.junran_gun_workshop");
  private static Item held;
  private static int slot;
  private static Object owner;
  private static long start;
  private static long invocation;
  private static boolean waitForVisible, inspecting;
  private static final SimpleEulerAdditiveBlender ADD =
      new SimpleEulerAdditiveBlender(new ZYXBoneTransformFactory(), ArrayPoseBuilder::new);
  private static final java.util.Random voiceRandom = new java.util.Random();
  private static long voiceBusyUntil;
  private static String offsetName;
  // Author's local display track: R changes stance, the synchronized mode chooses its variant.
  private static com.google.gson.JsonObject stance;
  private static Object stanceId;
  private static boolean alternate;
  private static long nextStance;

  public static void onReloadKey(net.minecraft.client.player.LocalPlayer p) {
    if (stance == null || owner != p || p.getInventory().selected != slot || p.isSpectator()
        || p.isPassenger() || p.tickCount < nextStance) return;
    var st = p.getMainHandItem();
    if (PackBridge.inspectStance(st) != stance) return;
    var data = GunData.from(st);
    if (!java.util.Objects.equals(stanceId, data.getUuid()) || data.reloading()) return;
    nextStance = p.tickCount + PackBridge.stanceDelay(st);
    alternate = !alternate;
    playTransition(alternate ? "enter" : "exit", p.tickCount);
  }

  private static void playTransition(String name, int now) {
    clearClip();
    clipName = stance.get(name).getAsString();
    start = now;
    invocation++;
  }

  private static void clearClip() {
    clipName = null;
    offsetName = null;
    waitForVisible = false;
    inspecting = false;
    heard = -.001f;
  }

  public static void interruptInspect() {
    if (inspecting) clearClip();
    // A click and J can arrive between the same two client ticks.
    while (KEY.consumeClick()) {}
  }
  private static String clipName;
  private static float heard;

  public static void tick() {
    var mc = Minecraft.getInstance();
    var p = mc.player;
    if (p == null) {
      owner = null;
      held = null;
      stance = null;
      stanceId = null;
      alternate = false;
      clearClip();
      while (KEY.consumeClick()) {}
      return;
    }
    var st = p.getMainHandItem();
    int selected = p.getInventory().selected;
    boolean changed = p != owner || st.getItem() != held || selected != slot;
    var current = PackBridge.inspectStance(st);
    Object id = current == null ? null : GunData.from(st).getUuid();
    boolean switched = current != stance && current != null && stance != null;
    changed |= !java.util.Objects.equals(stanceId, id);
    if (changed || current == null || stance == null) {
      nextStance = 0;
      alternate = false;
    }
    stanceId = id;
    stance = current;
    boolean outgoingMapped=changed&&p==owner&&held!=null&&StudioDrawClips.away(held.getDefaultInstance())!=null;
    if (owner != p) voiceBusyUntil = 0;
    owner = p;
    held = st.getItem();
    slot = selected;
    if (mc.screen != null
        || !mc.options.getCameraType().isFirstPerson()
        || mc.options.keyAttack.isDown()
        || mc.options.keyUse.isDown()
        || p.isSprinting()) {
      clearClip();
      while (KEY.consumeClick()) {}
      return;
    }
    if (changed) {
      offsetName = null;
      waitForVisible=outgoingMapped||waitForVisible;
      inspecting = false;
      clipName = StudioDrawClips.clip(st);
      if (clipName == null && stance != null) clipName = stance.get("draw").getAsString();
      if (clipName == null) clipName = PackBridge.drawClip(st);
      start = p.tickCount;
      invocation++;
      heard = -.001f;
    } else if (switched) {
      if (alternate) clearClip();
      else playTransition("switch", p.tickCount);
    }
    if (clipName != null && GunData.from(st).reloading()) clearClip();
    // Stance, mode and attachments can all change in the same slot.
    if (inspecting && (!clipName.equals(PackBridge.inspect(st, WorkshopProne.prone(p)))
        || !java.util.Objects.equals(offsetName, PackBridge.inspectOffset(st, clipName)))) clearClip();
    while (KEY.consumeClick()) {
      if (alternate || stance != null && p.tickCount < nextStance) continue;
      String inspect = PackBridge.inspect(st, WorkshopProne.prone(p));
      if (inspect == null || GunData.from(st).reloading()) continue;
      waitForVisible=false;
      inspecting = true;
      clipName = inspect;
      offsetName = PackBridge.inspectOffset(st, inspect);
      start = p.tickCount;
      invocation++;
      heard = -.001f;
    }
  }

  public record Sample(String name, Pose pose,long since,float frame) {}

  public static Sample sample(
      ItemStack st, InteractionHand hand, Map<String, BedrockAnimation> clips, boolean idle,
      java.util.function.Consumer<ParticleEffectData> queueParticle) {
    if ((clipName == null && stance == null) || hand != InteractionHand.MAIN_HAND || st.getItem() != held) return null;
    var mc = Minecraft.getInstance();
    if (mc.player != owner
        || mc.level == null
        || mc.screen != null
        || !mc.options.getCameraType().isFirstPerson()) return null;
    if (clipName == null) return idle ? heldPose(clips) : null;
    var clip = clips.get(clipName);
    if (clip == null || !idle) {
      clearClip();
      return null;
    }
    if(waitForVisible){start=mc.player.tickCount;waitForVisible=false;}
    // A server day/time correction (or an earlier partial in another draw pass) is not a new draw.
    float t = Math.max(heard,(mc.player.tickCount - start + mc.getTimer().getGameTimeDeltaPartialTick(false)) / 20f);
    if (t >= 0 && t > heard) {
      // Sample once on the first visible frame. A new J restarts the pose, not a playing voice.
      if (inspecting && heard < 0 && t < clip.getSpecifiedEndTimeS() && mc.player.tickCount >= voiceBusyUntil) {
        String voice = PackBridge.inspectVoice(st, clipName, voiceRandom);
        var track = voice == null ? null : clips.get(voice);
        if (track != null) {
          voiceBusyUntil = mc.player.tickCount + (long)Math.ceil(track.getSpecifiedEndTimeS() * 20);
          cues(track, -.001f, 0, queueParticle);
        }
      }
      float until = Math.min(t, clip.getSpecifiedEndTimeS());
      cues(clip,heard,until,queueParticle);heard=until;
    }
    if (t < 0 || t >= clip.getSpecifiedEndTimeS()) {
      clearClip();
      return heldPose(clips);
    }
    Pose pose = clip.evaluate(t);
    var offset = offsetName == null ? null : clips.get(offsetName);
    if (offset != null && t < offset.getSpecifiedEndTimeS()) pose = ADD.blend(pose, offset.evaluate(t));
    return new Sample(clipName, pose,invocation,t*60);
  }
  private static Sample heldPose(Map<String, BedrockAnimation> clips) {
    if (stance == null) return null;
    var mc = Minecraft.getInstance();
    if (mc.options.keyAttack.isDown() || mc.options.keyUse.isDown() || mc.player.isSprinting()) return null;
    String name = stance.get(alternate ? "enter" : "idle").getAsString();
    var clip = clips.get(name);
    if (clip == null) return null;
    float at = alternate ? clip.getSpecifiedEndTimeS() : 0;
    return new Sample(name, clip.evaluate(at), invocation, at * 60);
  }
  public static void cues(BedrockAnimation clip,float heard,float until,java.util.function.Consumer<ParticleEffectData> queueParticle){
      var mc=Minecraft.getInstance();if(mc.player==null||until<=heard)return;
      // These overlays sample poses directly, bypassing the native animation runner's event cursor.
      // Queue once at the same clock as the pose; the native renderer owns emission and hand transforms.
      // Ask across the end key, then enforce (heard, until] below. In particular, the
      // first voice key is at exactly zero and must not slip between adjacent samples.
      float end = until + .001f;
      var particles = clip.<ParticleEffectData>clip("particle_effects", heard, end);
      if (particles != null)
        for (var cue : particles)
          if (cue.getValue() != null && cue.getTimeS() > heard && cue.getTimeS() <= until)
            queueParticle.accept(cue.getValue());
      var cues = clip.<net.minecraft.resources.ResourceLocation>clip("sound_effects", heard, end);
      if (cues != null)
        for (var cue : cues) {
          var id = cue.getValue();
          if (id != null && cue.getTimeS() > heard && cue.getTimeS() <= until)
            mc.player
                .level()
                .playLocalSound(
                    mc.player.getX(),
                    mc.player.getY(),
                    mc.player.getZ(),
                    net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id),
                    net.minecraft.sounds.SoundSource.PLAYERS,
                    1,
                    1,
                    false);
        }

  }
}
