package dev.tcgshop.client;

/** 2.4.0: a screen that knows which NPC it belongs to; that NPC waits while it is open (NpcTalkClient). */
public interface NpcScreen {
    /** Network id of the NPC, or -1 when it was not opened by an NPC (phone, registers...). */
    int npcId();
}
