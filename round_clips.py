"""Cut the installed SBW revolver take into three clips for its native player."""
import json
from bisect import bisect_right

PORT = 1.7333
PRESS = 2.0333
RELEASE = 2.1667
END = 3.2


def vector(key, side):
    return key.get(side, key.get("post", key.get("pre"))) if isinstance(key, dict) else key


def value_at(track, t):
    times = sorted(track)
    i = bisect_right(times, t) - 1
    if i < 0:
        return vector(track[times[0]], "pre")
    if i == len(times) - 1 or t == times[i]:
        return vector(track[times[i]], "post")
    a, b = times[i:i + 2]
    u = (t - a) / (b - a)
    return [round(x + (y - x) * u, 6) for x, y in
            zip(vector(track[a], "post"), vector(track[b], "pre"))]


def section(channel, stops, bridge_first=False):
    if isinstance(channel, list):
        return channel
    track = {float(t): k for t, k in channel.items()}
    result = {}
    for (start, a), (end, b) in zip(stops, stops[1:]):
        interior = [] if bridge_first and start == 0 else [
            t for t in sorted(track, reverse=b < a) if min(a, b) < t < max(a, b)]
        points = [a, *interior, b]
        for t in points:
            time = start + (t - a) / (b - a) * (end - start)
            result[f"{time:.5f}"] = track.get(t, value_at(track, t))
    return result


def native_round_clips(jar):
    path = "assets/superbwarfare/animations/bedrock/gun/trachelium.animation.json"
    originals = json.loads(jar.read(path))["animations"]
    clips = {}
    for suffix in ("", "_hand_guard"):
        bones = originals["animation.trachelium.reload" + suffix]["bones"]
        for phase, stops in {
            "prepare": [(0, 0), (PORT, PORT)],
            "insert": [(0, PORT), (.56, PRESS), (.8, PORT)],
            "finish": [(0, PORT), (.32, RELEASE), (.32 + END - RELEASE, END)],
        }.items():
            sliced = {}
            for bone in ("root", "lefthand", "righthand", "camera", "qian"):
                sliced[bone] = {name: section(channel, stops, bridge_first=phase == "finish") for name, channel in bones[bone].items()}
            if phase == "insert":
                # Measured from the authored hand socket to the cylinder centre at
                # full insertion, expressed in Bedrock parent-space pixels.
                offset = (.96131, -1.11245, -1.34857)
                channel = sliced["lefthand"]["position"]
                for t, key in list(channel.items()):
                    u = min(float(t) / .56, (.8 - float(t)) / .24)
                    weight = u * u * (3 - 2 * u)
                    channel[t] = [round(v + w * weight, 6) for v, w in zip(vector(key, "post"), offset)]
            clips["workshop.trachelium." + phase + suffix] = {
                "animation_length": round(stops[-1][0], 5), "bones": sliced}
    return json.dumps({"format_version": "1.8.0", "animations": clips}, separators=(",", ":"))
