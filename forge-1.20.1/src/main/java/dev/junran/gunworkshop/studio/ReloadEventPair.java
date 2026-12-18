package dev.junran.gunworkshop.studio;

import java.io.IOException;

/** Elapsed game ticks; SBW's countdown includes the final tick at remaining == 1. */
public record ReloadEventPair(int feed, int unlock) {
    public static ReloadEventPair checked(int feed, int unlock) throws IOException {
        if (feed < 1 || unlock < 1 || unlock > 72000 || feed > unlock)
            throw new IOException("入弹和解锁必须为 1–72000 游戏刻，入弹不能晚于解锁");
        return new ReloadEventPair(feed, unlock);
    }
    public int countdown() { return unlock + 1; }
}
