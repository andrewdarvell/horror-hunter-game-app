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

    void add(String packet) {
        packets.add(packet);
        if (!following) unread++;
        if (packets.size() > 200) {
            packets.remove(0);
            removed++;
            firstVisible = Math.max(0, firstVisible - 1);
        }
        if (following) firstVisible = Math.max(0, packets.size() - 3);
    }
    void scroll(int amount) {
        following = false;
        if(amount>0 && firstVisible<packets.size()) {
            int lines=packets.get(firstVisible).split("\n",-1).length;
            if(++lineOffset>=lines) { lineOffset=0; firstVisible=Math.min(packets.size()-1,firstVisible+1); }
        } else if(amount<0) {
            if(lineOffset>0) lineOffset--;
            else firstVisible=Math.max(0,firstVisible-1);
        }
    }
    void latest() { following = true; unread = 0; lineOffset=0; firstVisible = Math.max(0, packets.size() - 3); }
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
