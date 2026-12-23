package dev.tcgshop.duel.quests;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 1.8.0 (Phase 4): "tcgshop debug selftest" step "quests": quest rotation deterministic per day / week, quest progress
 * and the anti-abuse filter, duel pass tier math and rewards, season / week boundaries and the day / season roll-over
 * of a player's save. Pure (no world needed); throws on the first failed check.
 */
public final class QuestSelfTest {
    private QuestSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("quests: " + what);
    }

    public static String run() {
        // rotation: same day -> same quests; 3 distinct kinds; days differ over a month
        long day = LocalDate.of(2026, 12, 17).toEpochDay();
        check(QuestDefs.daily(day).equals(QuestDefs.daily(day)), "daily rotation is not deterministic");
        check(QuestDefs.weekly(QuestDefs.weekOf(day)).equals(QuestDefs.weekly(QuestDefs.weekOf(day))), "weekly rotation is not deterministic");
        Set<List<QuestDefs.Quest>> seen = new HashSet<>();
        for (int i = 0; i < 30; i++) {
            List<QuestDefs.Quest> q = QuestDefs.daily(day + i);
            check(q.size() == QuestDefs.DAILY, "daily count");
            check(q.stream().map(QuestDefs.Quest::kind).distinct().count() == q.size(), "daily kinds repeat");
            List<QuestDefs.Quest> w = QuestDefs.weekly(QuestDefs.weekOf(day) + i);
            check(w.size() == QuestDefs.WEEKLY && w.stream().map(QuestDefs.Quest::kind).distinct().count() == w.size(), "weekly kinds repeat");
            seen.add(q);
        }
        check(seen.size() >= 10, "daily quests barely rotate (" + seen.size() + " sets in 30 days)");
        // week boundary: Sunday 2026-12-20 and Monday 2026-12-21
        long sun = LocalDate.of(2026, 12, 20).toEpochDay(), mon = sun + 1;
        check(QuestDefs.weekOf(sun) + 1 == QuestDefs.weekOf(mon), "week does not start on Monday");
        check(QuestDefs.weekOf(mon) == QuestDefs.weekOf(mon + 6), "week shorter than 7 days");
        // season boundary
        long dec31 = LocalDate.of(2026, 12, 31).toEpochDay();
        check(QuestDefs.seasonOf(dec31) + 1 == QuestDefs.seasonOf(dec31 + 1), "season does not change on Jan 1");
        check(QuestDefs.seasonOf(LocalDate.of(2027, 2, 1).toEpochDay()) == QuestDefs.seasonOf(LocalDate.of(2027, 2, 28).toEpochDay()), "February split");
        check(QuestDefs.seasonName(QuestDefs.seasonOf(dec31 + 1)).equals("2027-01"), "season name");
        check(QuestDefs.seasonDaysLeft(dec31) == 1 && QuestDefs.seasonDaysLeft(LocalDate.of(2027, 2, 1).toEpochDay()) == 28, "season days left");
        // pass tiers
        check(QuestDefs.tierFor(0) == 0 && QuestDefs.tierFor(149) == 0 && QuestDefs.tierFor(150) == 1, "first tier at 150 XP");
        for (int t = 1; t <= QuestDefs.MAX_TIER; t++) {
            check(QuestDefs.tierFor(QuestDefs.cumulative(t)) == t, "tierFor(cumulative(" + t + "))");
            check(QuestDefs.tierFor(QuestDefs.cumulative(t) - 1) == t - 1, "tierFor just below tier " + t);
            QuestDefs.Reward r = QuestDefs.reward(t);
            check(r.kind() != QuestDefs.RewardKind.COSMETIC || !r.cosmetic().isEmpty(), "tier " + t + " cosmetic id");
        }
        for (String k : QuestDefs.PASS_COSMETICS) check(dev.tcgshop.duel.Cosmetics.exists(k), "pass cosmetic " + k + " is not defined in Cosmetics");
        check(QuestDefs.cumulative(QuestDefs.MAX_TIER) == 8_850, "total pass XP " + QuestDefs.cumulative(QuestDefs.MAX_TIER));
        check(QuestDefs.tierFor(Integer.MAX_VALUE / 2) == QuestDefs.MAX_TIER, "tier cap");
        // progress + anti-abuse
        QuestDefs.MatchView fireWinHard = new QuestDefs.MatchView(true, true, false, 2, 14, "standard", List.of("Fire", "colorless"));
        check(QuestDefs.progress(new QuestDefs.Quest(QuestDefs.Kind.WIN_TYPE, "fire", 1, 0, 0), fireWinHard) == 1, "win with fire");
        check(QuestDefs.progress(new QuestDefs.Quest(QuestDefs.Kind.WIN_TYPE, "darkness", 1, 0, 0),
                new QuestDefs.MatchView(true, true, false, 1, 9, null, List.of("dark"))) == 1, "dark = darkness");
        check(QuestDefs.progress(new QuestDefs.Quest(QuestDefs.Kind.WIN_LEVEL, "2", 1, 0, 0), fireWinHard) == 1, "win at Hard");
        check(QuestDefs.progress(new QuestDefs.Quest(QuestDefs.Kind.WIN_LEVEL, "3", 1, 0, 0), fireWinHard) == 0, "Hard is not Champion");
        check(QuestDefs.progress(new QuestDefs.Quest(QuestDefs.Kind.WIN_PVP, "", 1, 0, 0), fireWinHard) == 0, "AI win is not PvP");
        check(QuestDefs.progress(new QuestDefs.Quest(QuestDefs.Kind.LONG_GAME, "12", 1, 0, 0), fireWinHard) == 1, "long game");
        // 1.8.0 anti-abuse: refuse(winnerSeat, seat, turns, minutes, ai, ranked, level, casualToday, vsOpponentToday)
        check(QuestDefs.refuse(0, 0, 2, 9, true, false, 2, 0, 0) != null, "2-turn match counted");
        check(QuestDefs.refuse(-1, 0, 20, 9, true, false, 2, 0, 0) != null, "aborted match counted");
        check(QuestDefs.refuse(1, 0, 5, 9, true, false, 2, 0, 0) != null, "a 5-turn AI loss (concede loop) counted");
        check(QuestDefs.refuse(1, 0, 12, 1, true, false, 2, 0, 0) != null, "a 1-minute AI loss counted");
        check(QuestDefs.refuse(1, 0, 12, 5, true, false, 2, 0, 0) == null, "a real AI loss refused");
        check(QuestDefs.refuse(0, 0, 10, 5, true, false, 0, QuestDefs.EASY_DAILY, 0) != null, "6th casual Easy match counted");
        check(QuestDefs.refuse(0, 0, 10, 5, true, false, 1, QuestDefs.EASY_DAILY, 0) != null, "6th casual Normal match counted");
        check(QuestDefs.refuse(0, 0, 10, 5, true, true, 1, 99, 0) == null, "League match vs Normal capped");
        check(QuestDefs.refuse(0, 0, 10, 5, true, false, 2, 99, 0) == null, "casual Hard match capped");
        check(QuestDefs.refuse(1, 0, 4, 9, false, true, 0, 0, 0) != null, "a 4-turn PvP match counted");
        check(QuestDefs.refuse(0, 0, 9, 4, false, true, 0, 0, QuestDefs.PVP_PER_OPPONENT) != null, "3rd PvP match vs the same opponent counted");
        check(QuestDefs.refuse(1, 0, 9, 4, false, false, 0, 0, 1) == null, "a real PvP loss refused");
        check(!QuestDefs.firstWinEligible(true, true, false, 0, 10, 5, 0) && QuestDefs.firstWinEligible(true, true, false, 1, 10, 5, 0), "first win vs Easy / Normal");
        check(!QuestDefs.firstWinEligible(true, false, false, 0, 30, 30, 1), "first win from a friendly PvP match");
        check(QuestDefs.progress(new QuestDefs.Quest(QuestDefs.Kind.PRIZES, "", 8, 0, 0),
                new QuestDefs.MatchView(true, true, false, 2, 9, null, List.of(), 6)) == 6, "Prize quest progress");
        // roll-over of a save
        QuestState.P d = new QuestState.P();
        DuelQuests.roll(d, dec31);
        d.daily[0] = 2; d.weekly[1] = 3; d.passXp = 900; d.passTier = 4; d.easyCount = 5;
        check(!DuelQuests.roll(d, dec31) && d.daily[0] == 2 && d.passXp == 900, "same-day roll changed the save");
        check(DuelQuests.roll(d, dec31 + 1), "new season did not reset the pass");
        check(d.daily[0] == 0 && d.easyCount == 0 && d.passXp == 0 && d.passTier == 0, "new day / season not reset");
        return "rotation 30 days (" + seen.size() + " distinct), pass " + QuestDefs.cumulative(QuestDefs.MAX_TIER) + " XP / " + QuestDefs.MAX_TIER + " tiers, boundaries OK";
    }
}
