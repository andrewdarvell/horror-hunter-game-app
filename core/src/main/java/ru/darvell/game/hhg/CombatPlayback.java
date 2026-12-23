package ru.darvell.game.hhg;

import java.util.ArrayList;
import java.util.List;
import ru.darvell.game.hhg.domain.tactical.CombatObservation;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.ClashFact;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Event;

/** Один монотонный presentation cursor; принимает только применённый результат. */
final class CombatPlayback {
    static final class Packet {
        final long offset;
        final double seconds;
        String text = "";
        CombatObservation observation;
        Packet(long offset, double seconds) { this.offset = offset; this.seconds = seconds; }
    }
    final TacticalAttackResult result;
    final double duration;
    final List<Packet> packets = new ArrayList<>();
    private double seconds;
    private int next;
    private boolean finished;
    private CombatObservation visible;
    boolean paused;
    double speed = 1;

    CombatPlayback(TacticalAttackResult result, double duration) {
        this.result = result;
        this.duration = duration;
        visible = result.getInitialObservation();
        if(visible!=null) visible=new CombatObservation(visible.getTime(),visible.getHunterHealth(),visible.getWolfHealth(),
            visible.getHunterPosition(),visible.getWolfPosition(),visible.getFacing(),visible.isBraced(),
            result.getKind().name(),Math.addExact(result.getStartQuanta(),result.getPlannedDurationQuanta()),
            visible.getRecoveryUntil(),visible.getWolfPhase(),visible.getWolfUntil(),visible.getContactAt(),visible.getCause());
        packet(0, 0).text = result.getKind() + " · начало";
        double shift = 0;
        int previousHunter=result.getHunterBefore(), previousWolf=result.getCreatureBefore();
        if (result.getClash() != null) {
            for (ClashFact fact : result.getClash().getTimeline()) {
                Packet p = packet(fact.getOffset(), fact.getOffset() * SpearPlayback.QUANTUM_SECONDS + shift);
                p.text += "\n" + CombatDebugLog.eventLine(fact.getType(), fact.getObservation(),
                    fact.getHunterHealth(), fact.getWolfHealth(), fact.getContact() == null ? "" : fact.getContact().name(),
                    previousHunter,previousWolf);
                previousHunter=fact.getHunterHealth(); previousWolf=fact.getWolfHealth();
                p.observation = fact.getObservation();
                shift += SpearPlayback.aftermathSeconds(fact);
            }
        } else {
            for (Event fact : result.getEvents()) {
                Packet p = packet(fact.getOffsetQuanta(), eventSeconds(fact.getOffsetQuanta()));
                int h=fact.getObservation()==null?-1:fact.getObservation().getHunterHealth();
                int w=fact.getObservation()==null?-1:fact.getObservation().getWolfHealth();
                p.text += "\n" + CombatDebugLog.eventLine(fact.getType(), fact.getObservation(), h, w, "",previousHunter,previousWolf);
                if(h>=0) { previousHunter=h; previousWolf=w; }
                p.observation = fact.getObservation();
            }
        }
        // Граница q конца раскрывается после последнего факта, итог — после визуального хвоста.
        packet(result.getDurationQuanta(), eventSeconds(result.getDurationQuanta()));
    }
    private double eventSeconds(long q) {
        if (result.getClash() == null) return result.getDurationQuanta() == 0 ? 0
            : duration * ((double) q / result.getDurationQuanta());
        double shift = 0;
        for (ClashFact f : result.getClash().getTimeline()) {
            if (f.getOffset() >= q) break;
            shift += SpearPlayback.aftermathSeconds(f);
        }
        return q * SpearPlayback.QUANTUM_SECONDS + shift;
    }
    private Packet packet(long q, double time) {
        if (!packets.isEmpty() && packets.get(packets.size() - 1).offset == q) return packets.get(packets.size() - 1);
        Packet p = new Packet(q, time);
        packets.add(p);
        return p;
    }
    void advance(double delta, CombatHistory history) {
        if (!paused && Double.isFinite(delta) && delta > 0) seconds = Math.min(duration, seconds + delta * speed);
        reveal(history);
    }
    void step(CombatHistory history) {
        paused = true;
        if (complete()) return;
        seconds = next < packets.size() ? Math.min(duration, Math.max(seconds, packets.get(next).seconds)) : duration;
        reveal(history);
    }
    private void reveal(CombatHistory history) {
        while (next < packets.size() && packets.get(next).seconds <= seconds + 1e-10) {
            Packet p = packets.get(next++);
            if (p.observation != null) visible = p.observation;
            String text = p.text.trim();
            if (!text.isEmpty()) history.add("q" + (result.getStartQuanta() + p.offset) + " " + text);
        }
        if (seconds >= duration && !finished) {
            finished = true;
            history.add("q" + result.getEndQuanta() + " " + CombatDebugLog.stop(result));
        }
    }
    CombatObservation visible() { return visible; }
    double seconds() { return seconds; }
    double remaining() { return Math.max(0, duration - seconds); }
    boolean complete() { return seconds >= duration && finished; }
    long now() {
        return result.getStartQuanta()+(long)relativeQuanta();
    }
    double fractionalNow() {
        return result.getStartQuanta()+relativeQuanta();
    }
    private double relativeQuanta() {
        double q = result.getClash() == null ? duration == 0 ? 0 : seconds / duration * result.getDurationQuanta()
            : SpearPlayback.combatQuanta(result.getClash(), seconds);
        return Math.min(result.getDurationQuanta(),q);
    }
}
