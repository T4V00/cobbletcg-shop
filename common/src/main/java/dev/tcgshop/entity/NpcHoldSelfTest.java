package dev.tcgshop.entity;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.NpcTalkRules.ScreenWatch;
import dev.tcgshop.entity.NpcTalkRules.Talk;

import java.util.ArrayList;
import java.util.List;

/** 2.4.0 selftest "npc_hold": the rules that keep an NPC still while its window is open (pure, {@link NpcTalkRules}). */
public final class NpcHoldSelfTest {
    private NpcHoldSelfTest() {}

    public static String run() {
        List<String> bad = new ArrayList<>();
        server(bad);
        client(bad);
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] npc_hold FAIL: {}", b);
        return bad.isEmpty() ? "OK" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    private static void check(List<String> bad, boolean ok, String what) { if (!ok) bad.add(what); }

    private static void server(List<String> bad) {
        Talk t = new Talk(1000);
        t.click(1000);
        check(bad, t.click(1300, 4), "a click no longer holds 15 s");
        check(bad, !t.click(1301, 4), "a click holds longer than 15 s");
        check(bad, !t.click(1010, 49), "a click holds a player who walked away");
        check(bad, t.talking(1005) && !t.screen(1005), "timers do not wait while the window is on its way");
        // a window open for ten minutes, one beat per second
        long now = 1002;
        for (; now < 13_000; now += NpcTalkRules.BEAT_EVERY) {
            check(bad, t.beat(now), "beat refused at " + now);
            if (!bad.isEmpty()) return;
        }
        long last = now - NpcTalkRules.BEAT_EVERY;
        check(bad, t.screen(last + NpcTalkRules.BEAT_TIMEOUT), "one late beat frees the NPC");
        check(bad, !t.screen(last + NpcTalkRules.BEAT_TIMEOUT + 1), "a client that vanished keeps the NPC");
        // closing frees it a moment later, even with the click's 15 s still running
        Talk c = new Talk(0);
        c.click(0);
        c.beat(3);
        c.close(20);
        check(bad, c.screen(20 + NpcTalkRules.LINGER) && !c.talking(21 + NpcTalkRules.LINGER) && !c.click(21 + NpcTalkRules.LINGER, 1), "closing does not free the NPC after a moment");
        check(bad, c.beat(40), "a follow-up window right after the first is refused");
        // believed only after real contact
        Talk old = new Talk(0);
        old.click(0);
        check(bad, !old.beat(NpcTalkRules.CONTACT + 1), "a beat long after the last contact is believed");
        check(bad, old.over(NpcTalkRules.CONTACT + 1) && !old.over(10), "forgetting a finished talk");
        Talk inv = new Talk(0);
        inv.invite(0);
        check(bad, inv.beat(5) && !inv.click(5, 0), "an NPC that opens its own window is not held by it");
        // the cap, and a new click after it
        Talk cap = new Talk(0);
        cap.click(0);
        long n = 0;
        while (cap.beat(n) && n < 200_000) n += NpcTalkRules.BEAT_EVERY;
        check(bad, n > NpcTalkRules.MAX_SCREEN - 40 && n <= NpcTalkRules.MAX_SCREEN + 40, "conversation cap at " + n);
        long later = n + NpcTalkRules.BEAT_TIMEOUT + 1;
        cap.click(later);
        check(bad, cap.beat(later + 1), "no new conversation after the cap");
    }

    private static void client(List<String> bad) {
        ScreenWatch w = new ScreenWatch();
        w.click(7, 100);
        w.tick(101, ScreenWatch.NONE, -1);
        check(bad, w.beat < 0 && w.closed < 0, "something sent before a window opens");
        w.tick(105, ScreenWatch.OTHER, -1);
        check(bad, w.beat == 7, "the window after a click is not the NPC's");
        int beats = 0;
        for (int i = 106; i <= 205; i++) { w.tick(i, ScreenWatch.OTHER, -1); if (w.beat == 7) beats++; }
        check(bad, beats == 5, beats + " beats in 5 s");
        w.tick(206, ScreenWatch.NONE, -1);
        check(bad, w.closed == 7, "closing is not told");
        w.tick(207, ScreenWatch.NONE, -1);
        check(bad, w.closed < 0, "closing told twice");
        w.tick(210, ScreenWatch.OTHER, -1);
        check(bad, w.beat == 7, "a follow-up window lost its NPC");
        for (int i = 211; i < 240; i++) w.tick(i, ScreenWatch.NONE, -1);
        w.tick(240, ScreenWatch.OTHER, -1);
        check(bad, w.beat < 0 && w.bound() < 0, "a later window still belongs to the NPC");
        w.tick(241, ScreenWatch.OTHER, 9);
        check(bad, w.beat == 9, "a window that knows its NPC is not bound");
        w.tick(242, ScreenWatch.OTHER, 11);
        check(bad, w.beat == 11 && w.closed == 9, "switching NPCs does not free the first one");
        ScreenWatch late = new ScreenWatch();
        late.click(3, 0);
        late.tick(ScreenWatch.OPEN_WAIT + 1, ScreenWatch.OTHER, -1);
        check(bad, late.beat < 0, "a window long after the click belongs to the NPC");
        ScreenWatch chat = new ScreenWatch();
        chat.click(3, 0);
        chat.tick(ScreenWatch.OPEN_WAIT + 1, ScreenWatch.CHAT, -1);
        check(bad, chat.beat == 3, "answering an offer in chat does not hold the NPC");
    }
}
