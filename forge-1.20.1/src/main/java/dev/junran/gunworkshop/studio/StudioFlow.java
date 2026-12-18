package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;

/** An author-owned clip graph. IDs are independent of layout and the name of a source clip. */
public final class StudioFlow {
  public enum Kind {
    CLIP("播放片段"),
    ROUND("装入一发"),
    END("收尾片段"),
    GATE("仓内余弹");
    public final String label;

    Kind(String s) {
      label = s;
    }
  }

  public static final class Node {
    public String id, clip = "";
    public Kind kind;
    public int x, y;
    public Integer feedTick, unlockTick;
    public boolean hasEvents(){return feedTick!=null||unlockTick!=null;}
    public ReloadEventPair events(int frames) throws IOException {
      int end=unlockTick==null?Math.max(1,ticks(frames)-1):unlockTick;
      return ReloadEventPair.checked(feedTick==null?end:feedTick,end);
    }
    public String next = "", more = "";

    public Node() {}

    Node(String id, Kind k, int x, int y) {
      this.id = id;
      kind = k;
      this.x = x;
      this.y = y;
    }

    public String target(boolean repeat) {
      return repeat ? more : next;
    }

    public void target(boolean repeat, String id) {
      if (repeat) more = id;
      else next = id;
    }

    public String port(boolean repeat) {
      return kind == Kind.GATE
          ? (repeat ? "空仓" : "有弹")
          : kind == Kind.ROUND ? (repeat ? "继续" : "结束") : "播完";
    }
  }

  public List<Node> nodes = new ArrayList<>();
  public String entry = "";

  public Node get(String id) {
    return nodes.stream().filter(n -> n.id.equals(id)).findFirst().orElse(null);
  }

  public Node add(Kind k, int x, int y) {
    if (nodes.size() >= 64) throw new IllegalStateException("每张图最多 64 个节点");
    int i = 1;
    while (get("n" + i) != null) i++;
    var n = new Node("n" + i, k, x, y);
    nodes.add(n);
    if (entry.isEmpty()) entry = n.id;
    return n;
  }

  public void remove(Node n) {
    nodes.remove(n);
    if (entry.equals(n.id)) entry = "";
    for (var s : nodes) {
      if (s.next.equals(n.id)) s.next = "";
      if (s.more.equals(n.id)) s.more = "";
    }
  }

  public StudioFlow copy() {
    return StudioModel.JSON.fromJson(StudioModel.JSON.toJson(this), StudioFlow.class);
  }

  public static StudioFlow template() {
    var g = new StudioFlow();
    var a = g.add(Kind.CLIP, 0, 0);
    var b = g.add(Kind.ROUND, 165, 0);
    var c = g.add(Kind.END, 330, 0);
    a.next = b.id;
    b.more = b.id;
    b.next = c.id;
    return g;
  }

  public static StudioFlow magazine() {
    var g = new StudioFlow();
    var a = g.add(Kind.GATE, 0, 45);
    var b = g.add(Kind.END, 190, 0);
    var c = g.add(Kind.END, 190, 90);
    a.more = b.id;
    a.next = c.id;
    return g;
  }

  public void storage() throws IOException {
    if (nodes == null || nodes.size() > 64 || entry == null) throw new IOException("流程图格式无效");
    var ids = new HashSet<String>();
    for (var n : nodes)
      if (n == null
          || n.id == null
          || !n.id.matches("n[0-9]{1,4}")
          || !ids.add(n.id)
          || n.kind == null
          || n.next == null
          || n.more == null
          || n.clip == null
          || n.clip.length() > 256
          || Math.abs((long) n.x) > 20000
          || Math.abs((long) n.y) > 20000) throw new IOException("节点编号、坐标或类型无效");
  }

  public String issue(Map<String, Integer> frames) {
    if (nodes.isEmpty()) return "先添加片段，或使用逐发模板";
    if (get(entry) == null) return "未设入口：选择起始节点，点「设为入口」";
    var queue = new ArrayDeque<Node>();
    queue.add(get(entry));
    var seen = new HashSet<String>();
    while (!queue.isEmpty()) {
      var n = queue.remove();
      if (!seen.add(n.id)) continue;
      if (n.kind == Kind.GATE && !n.id.equals(entry)) return "仓内余弹在进入换弹时判断，请把它设为入口";
      if (n.kind != Kind.GATE && (!frames.containsKey(n.clip) || frames.get(n.clip) < 1))
        return n.id + "：请选择一个有时长的片段";
      for (boolean r : ports(n)) {
        var dest = get(n.target(r));
        if (dest != null && dest.kind == Kind.GATE) return "仓态判断为一次性入口，不能接入回边";
        if (dest == null) return n.id + " 的「" + n.port(r) + "」尚未连接";
        queue.add(dest);
      }
    }
    if (seen.size() != nodes.size()) return "有节点无法从入口到达";
    // With cancellation latched or ammunition exhausted, every path must eventually finish.
    for (var n : nodes) {
      var visit = new HashSet<String>();
      Node p = n;
      while (p.kind != Kind.END) {
        if (!visit.add(p.id)) return "结束路径存在闭环：" + p.id;
        p = get(p.next);
      }
    }
    return "";
  }

  public static List<Boolean> ports(Node n) {
    return switch (n.kind) {
      case CLIP -> List.of(false);
      case ROUND, GATE -> List.of(true, false);
      case END -> List.of();
    };
  }

  public String publishIssue(Map<String, Integer> frames) {
    String issue = issue(frames);
    if (!issue.isEmpty()) return issue;
    var a = get(entry);
    for(var n:nodes)if(n.hasEvents()){
      if(a.kind!=Kind.GATE || n.kind!=Kind.END)return "整装事件必须绑定在仓态分支的结束片段";
      try{n.events(frames.get(n.clip));}catch(IOException ex){return n.id+"："+ex.getMessage();}
    }
    if (a.kind == Kind.GATE) {
      if (get(a.more).kind != Kind.END || get(a.next).kind != Kind.END)
        return "弹匣换弹发布需将空仓、有弹两路各接至结束片段";
      return "";
    }
    var b = get(a.next);
    if (nodes.size() != 3
        || a.kind != Kind.CLIP
        || b == null
        || b.kind != Kind.ROUND
        || !b.id.equals(b.more)
        || get(b.next).kind != Kind.END) return "可预演；发布逐发流程需接成：准备 → 装一发（继续回自身）→ 收尾";
    for (var n : nodes) if (frames.get(n.clip) < 6) return n.id + "：原生逐发阶段至少需要 2 游戏刻（6 帧）";
    return "";
  }

  public static Map<String, Integer> lengths(JsonObject clips) {
    var result = new TreeMap<String, Integer>();
    for (var e : clips.entrySet()) {
      if (!e.getValue().isJsonObject()) continue;
      var clip = e.getValue().getAsJsonObject();
      double t = 0;
      try {
        if (clip.has("animation_length")) t = clip.get("animation_length").getAsDouble();
        else if (clip.has("bones"))
          for (var b : clip.getAsJsonObject("bones").entrySet())
            if (b.getValue().isJsonObject())
              for (var c : b.getValue().getAsJsonObject().entrySet())
                if (c.getValue().isJsonObject())
                  for (var key : c.getValue().getAsJsonObject().keySet())
                    try {
                      t = Math.max(t, Double.parseDouble(key));
                    } catch (NumberFormatException ignored) {
                    }
      } catch (RuntimeException ignored) {
        continue;
      }
      if (Double.isFinite(t) && t > 0 && t <= 3600)
        result.put(e.getKey(), Math.max(1, (int) Math.round(t * StudioMotion.FPS)));
    }
    return result;
  }

  public JsonObject eventResource(Map<String,Integer> frames) throws IOException {
    var r=new JsonObject();var entryNode=get(entry);if(entryNode==null||entryNode.kind!=Kind.GATE)return r;
    for(String kind:List.of("empty","tactical")){var n=get(entryNode.target(kind.equals("empty")));if(n==null||!n.hasEvents())continue;
      var pair=n.events(frames.get(n.clip));var v=new JsonObject();v.addProperty("clip",n.clip);v.addProperty("feed",pair.feed());v.addProperty("unlock",pair.unlock());r.add(kind,v);}return r;
  }

  public void publish(Map<String, Integer> frames, JsonObject slots, JsonObject gun)
      throws IOException {
    if (nodes.isEmpty()) return;
    var issue = publishIssue(frames);
    if (!issue.isEmpty()) throw new IOException(issue);
    var open = get(entry);
    if (open.kind == Kind.GATE) {
      var empty = get(open.more);
      var normal = get(open.next);
      // SBW otherwise routes even a partially loaded magazine to EMPTY_RELOADING.
      gun.addProperty("TacticalReload", true);
      slots.addProperty("ReloadEmpty", empty.clip);
      slots.addProperty("ReloadNormal", normal.clip);
      gun.addProperty("EmptyReloadTime", empty.hasEvents()?empty.events(frames.get(empty.clip)).countdown():ticks(frames.get(empty.clip)));
      gun.addProperty("NormalReloadTime", normal.hasEvents()?normal.events(frames.get(normal.clip)).countdown():ticks(frames.get(normal.clip)));
      return;
    }
    var loop = get(open.next);
    var end = get(loop.next);
    int a = ticks(frames.get(open.clip)),
        b = ticks(frames.get(loop.clip)),
        c = ticks(frames.get(end.clip));
    slots.addProperty("Prepare", open.clip);
    slots.addProperty("Iterative", loop.clip);
    slots.addProperty("Finish", end.clip);
    var types = new JsonArray();
    types.add("Iterative");
    gun.add("ReloadTypes", types);
    gun.addProperty("PrepareTime", a);
    gun.addProperty("PrepareEmptyTime", a);
    gun.addProperty("PrepareLoadTime", 0);
    gun.addProperty("PrepareAmmoLoadTime", -1);
    gun.addProperty("IterativeTime", b);
    gun.addProperty("IterativeLoadAmount", 1);
    gun.addProperty("IterativeAmmoLoadTime", 1);
    gun.addProperty("FinishTime", c);
  }

  static int ticks(int frames) {
    return (frames + 2) / 3;
  }

  /**
   * Sampled at clip boundaries only. Pressing cancel never seeks or accelerates the active clip.
   */
  public static final class Player {
    public final StudioFlow flow;
    final Map<String, Integer> frames;
    public Node at;
    public int count, remaining;
    public double frame;
    public boolean cancel, finished;
    public String lastFrom = "";
    public boolean lastRepeat;
    public final List<String> trace = new ArrayList<>();

    public Player(StudioFlow flow, Map<String, Integer> frames, int wanted, boolean empty) {
      var issue = flow.issue(frames);
      if (!issue.isEmpty()) throw new IllegalArgumentException(issue);
      this.flow = flow;
      this.frames = frames;
      remaining = net.minecraft.util.Mth.clamp(wanted, 1, 64);
      at = flow.get(flow.entry);
      trace.add(at.id);
      if (at.kind == Kind.GATE) {
        lastRepeat = empty;
        lastFrom = at.id;
        at = flow.get(at.target(empty));
        trace.add(at.id);
      }
    }

    @FunctionalInterface
    public interface Segment {
      void play(String clip, double after, double through);
    }

    public void advance(double delta) {
      advance(delta, null);
    }

    public void advance(double delta, Segment listener) {
      if (!Double.isFinite(delta) || delta <= 0) return;
      while (!finished && delta > 0) {
        int length = frames.get(at.clip);
        double left = length - frame;
        if (listener != null)
          listener.play(at.clip, frame == 0 ? -.0001 : frame, Math.min(length, frame + delta));
        if (delta < left) {
          frame += delta;
          return;
        }
        delta -= left;
        frame = length;
        if (at.kind == Kind.END) {
          finished = true;
          return;
        }
        if (at.kind == Kind.ROUND) {
          count++;
          remaining--;
        }
        lastRepeat = at.kind == Kind.ROUND && remaining > 0 && !cancel;
        lastFrom = at.id;
        at = flow.get(at.target(lastRepeat));
        trace.add(at.id);
        frame = 0;
      }
    }
  }
}
