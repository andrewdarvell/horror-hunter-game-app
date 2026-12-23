package ru.darvell.game.hhg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Ограниченная история раскрытых пакетов; не удерживает результаты симуляции. */
final class CombatHistory {
    private final List<String> packets = new ArrayList<>();
    private int firstVisible;
    private boolean following = true;
    private long removed;
    private int unread;
    private int lineOffset;
    private long nextId;
    private final List<Long> ids=new ArrayList<>();
    private final List<Integer> heights=new ArrayList<>();

    void add(String packet) {
        packets.add(packet); ids.add(nextId++); heights.add(18*packet.split("\\n",-1).length);
        if (!following) unread++;
        if (packets.size() > 200) {
            packets.remove(0); ids.remove(0); heights.remove(0);
            if(firstVisible==0) lineOffset=0;
            removed++;
            firstVisible = Math.max(0, firstVisible - 1);
        }
        if (following) firstVisible = Math.max(0, packets.size() - 3);
    }
    void scroll(int amount) {
        following = false;
        lineOffset+=amount*18;
        while(firstVisible<packets.size()-1 && lineOffset>=heights.get(firstVisible)) {
            lineOffset-=heights.get(firstVisible);firstVisible++;
        }
        while(lineOffset<0 && firstVisible>0) { firstVisible--;lineOffset+=heights.get(firstVisible); }
        lineOffset=Math.max(0,Math.min(lineOffset,Math.max(0,heights.isEmpty()?0:heights.get(firstVisible)-18)));

    }
    void latest() { following = true; unread = 0; lineOffset=0; firstVisible = Math.max(0, packets.size() - 3); }
    void packetHeight(int index,int pixels) { heights.set(index,Math.max(18,pixels)); }
    List<Long> packetIds() { return Collections.unmodifiableList(new ArrayList<>(ids)); }
    int lineOffset() { return lineOffset; }
    List<String> visible(boolean expanded) {
        int start = expanded ? firstVisible : Math.max(0, packets.size() - 3);
        return Collections.unmodifiableList(new ArrayList<>(packets.subList(start, packets.size())));
    }
    int size() { return packets.size(); }
    List<String> snapshot() { return Collections.unmodifiableList(new ArrayList<>(packets)); }
    long removed() { return removed; }
    int unread() { return unread; }
}
