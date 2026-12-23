package dev.tcgshop.entity;

/**
 * 2.4.0: the rules of "an NPC does not walk away while you are talking to it", without any game class so the selftest
 * can run them. One {@link Talk} = one player with one NPC. Times are game ticks.
 * <ul>
 *   <li>A right-click holds the NPC for {@link #CLICK_HOLD} (15 s), as before 2.4.0: enough for spoken lines, chat
 *       offers and players without the client part of the mod.</li>
 *   <li>While a screen that came from the NPC is open, the client sends a beat every {@link #BEAT_EVERY}. Each beat
 *       keeps the hold for {@link #BEAT_TIMEOUT}, so a client that vanishes frees the NPC by itself.</li>
 *   <li>Closing the screen frees the NPC after {@link #LINGER}, also when the 15 s of the click are not over.</li>
 *   <li>One screen conversation can't pin an NPC for more than {@link #MAX_SCREEN}; a new right-click starts over.</li>
 * </ul>
 */
public final class NpcTalkRules {
    /** Hold after a right-click (15 s). */
    public static final int CLICK_HOLD = 20 * 15;
    /** The click hold ends when the player is farther than this. */
    public static final double CLICK_RANGE = 6.0;
    /** The client's heartbeat while a screen of the NPC is open. */
    public static final int BEAT_EVERY = 20;
    /** No beat for this long: the client is gone. */
    public static final int BEAT_TIMEOUT = 60;
    /** The NPC stays this long after its screen closed. */
    public static final int LINGER = 30;
    /** A screen holds the NPC up to this distance (a little more than the reach of any of the screens). */
    public static final double SCREEN_RANGE = 12.0;
    /** Longest conversation in one go (30 min). */
    public static final int MAX_SCREEN = 20 * 60 * 30;
    /** Right after a click the screen may still be on its way: timers already wait. */
    public static final int OPENING = 20;
    /** How long after the last contact (click, NPC-initiated offer) a first beat is believed. */
    public static final int CONTACT = 20 * 30;

    private NpcTalkRules() {}

    public static final class Talk {
        private long contact, clickUntil = Long.MIN_VALUE, openingUntil = Long.MIN_VALUE, screenUntil = Long.MIN_VALUE, screenSince = -1;

        public Talk(long now) { contact = now; }

        /** The player right-clicked the NPC. */
        public void click(long now) {
            contact = now;
            clickUntil = now + CLICK_HOLD;
            openingUntil = now + OPENING;
            if (!screen(now)) screenSince = -1; // a new conversation: the 30 minutes start over
        }

        /** The NPC itself opens a screen for the player (nobody clicked it). */
        public void invite(long now) {
            contact = now;
            openingUntil = now + OPENING;
            if (!screen(now)) screenSince = -1;
        }

        /** A client heartbeat. False = refused (no recent contact, or the conversation is over its limit). */
        public boolean beat(long now) {
            if (!screen(now) && now - contact > CONTACT) return false;
            if (screenSince < 0) screenSince = now;
            if (now - screenSince > MAX_SCREEN) return false;
            contact = now;
            screenUntil = now + BEAT_TIMEOUT;
            return true;
        }

        /** The client closed the screen: stay a moment, then free. */
        public void close(long now) {
            clickUntil = Math.min(clickUntil, now + LINGER);
            openingUntil = Math.min(openingUntil, now + LINGER);
            screenUntil = Math.min(screenUntil, now + LINGER);
            screenSince = -1;
        }

        /** Its screen is open (or closed a moment ago). */
        public boolean screen(long now) { return now <= screenUntil; }

        /** Its screen is open or about to open: life timers, visits and patience wait. */
        public boolean talking(long now) { return screen(now) || now <= openingUntil; }

        /** Held by a right-click only. */
        public boolean click(long now, double distSqr) { return now <= clickUntil && distSqr <= CLICK_RANGE * CLICK_RANGE; }

        /** Nothing left to remember. */
        public boolean over(long now) { return !talking(now) && now > clickUntil && now - contact > CONTACT; }

        public long contact() { return contact; }
    }

    /**
     * Client side: which NPC the open screen belongs to. Fed once per client tick; {@link #beat} / {@link #closed} say
     * what to send. A right-clicked NPC owns the first screen that opens within {@link #OPEN_WAIT} ticks; screens that
     * know their NPC (npc &ge; 0) are always bound to it; a follow-up screen within {@link #GAP} ticks keeps the NPC.
     */
    public static final class ScreenWatch {
        public static final int OPEN_WAIT = 80, CHAT_WAIT = 200, GAP = 20;
        /** Kinds of screen: none (or one the player opened on their own: inventory, pause, phone...), the chat, any other. */
        public static final int NONE = 0, CHAT = 1, OTHER = 2;

        private int clicked = -1, bound = -1;
        private long clickedAt, lastOpen, lastBeat;
        private boolean closeSent;
        /** After {@link #tick}: NPC to send a heartbeat for / whose screen was closed, or -1. */
        public int beat = -1, closed = -1;

        public void click(int npc, long now) {
            clicked = npc;
            clickedAt = now;
        }

        public void reset() { clicked = bound = beat = closed = -1; }

        public int bound() { return bound; }

        public void tick(long now, int kind, int npc) {
            beat = closed = -1;
            if (kind == NONE) {
                if (bound < 0) return;
                if (!closeSent) { // told at once: the server keeps it LINGER ticks more, enough for a follow-up screen
                    closeSent = true;
                    closed = bound;
                }
                if (now - lastOpen > GAP) bound = -1;
                return;
            }
            int before = bound;
            if (npc >= 0) bound = npc;
            else if (clicked >= 0 && now - clickedAt <= (kind == CHAT ? CHAT_WAIT : OPEN_WAIT)) bound = clicked;
            clicked = -1; // used up, or this screen is not its
            if (bound < 0) return;
            if (before >= 0 && before != bound && !closeSent) closed = before;
            if (before != bound || closeSent || now - lastBeat >= BEAT_EVERY) {
                beat = bound;
                lastBeat = now;
            }
            closeSent = false;
            lastOpen = now;
        }
    }
}
