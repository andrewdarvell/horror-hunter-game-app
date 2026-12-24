package ru.darvell.game.hhg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import ru.darvell.game.hhg.domain.tactical.CombatIntent;
import ru.darvell.game.hhg.domain.tactical.CombatObservation;

/** Модель принимает только известный снимок и базовое намерение. */
final class CombatTimeScale {
    /** Окно сохраняет начало оси и начало стадий между раскрытыми пакетами. */
    static final class Window {
        private Long start;
        private long end;
        private CombatTimeScale previous;
        void reset() { start=null; previous=null; }
        CombatTimeScale update(CombatObservation state,long now,CombatIntent intent) {
            CombatTimeScale fresh=from(state,state.getTime(),intent);
            if(start==null) { start=now; end=fresh.end; }
            end=Math.max(end,fresh.end);
            List<Track> tracks=new ArrayList<>();
            for(Track track:fresh.tracks) {
                List<Segment> segments=new ArrayList<>();
                for(Segment segment:track.segments) {
                    long begin=segment.start;
                    if(previous!=null && !segment.selected) for(Track old:previous.tracks)
                        if(old.id.equals(track.id)) for(Segment prior:old.segments)
                            if(prior.phase.equals(segment.phase) && prior.end==segment.end
                                && prior.parallel==segment.parallel) begin=prior.start;
                    segments.add(new Segment(segment.phase,begin,segment.end,segment.selected,segment.parallel));
                }
                if(previous!=null && intent==null) for(Track old:previous.tracks) if(old.id.equals(track.id)) {
                    for(Segment prior:old.segments) {
                        if(prior.selected) continue;
                        boolean continued=false;
                        for(Segment current:segments) if(current.phase.equals(prior.phase)
                            && current.start==prior.start && current.parallel==prior.parallel) continued=true;
                        if(!continued && prior.start<state.getTime()) segments.add(new Segment(prior.phase,prior.start,
                            Math.min(prior.end,state.getTime()),false,prior.parallel));
                    }
                }
                tracks.add(new Track(track.id,track.name,segments));
            }
            previous=new CombatTimeScale(start,fresh.contact,tracks,end);
            return previous;
        }
    }
    static final class Segment {
        final String phase;
        final long start, end;
        final boolean selected, parallel;
        Segment(String phase,long start,long end,boolean selected,boolean parallel) {
            this.phase=phase; this.start=start; this.end=end; this.selected=selected; this.parallel=parallel;
        }
    }
    static final class Track {
        final String id, name;
        final List<Segment> segments;
        Track(String id,String name,List<Segment> segments) {
            this.id=id; this.name=name; this.segments=Collections.unmodifiableList(new ArrayList<>(segments));
        }
    }
    final long now, end;
    final Long contact;
    final List<Track> tracks;

    CombatTimeScale(long now, Long contact,List<Track> tracks) {
        this(now,contact,tracks,now);
    }
    private CombatTimeScale(long now,Long contact,List<Track> tracks,long horizon) {
        this.now=now; this.contact=contact;
        this.tracks=Collections.unmodifiableList(new ArrayList<>(tracks));
        long last = now <= Long.MAX_VALUE-8 ? now+8 : now;
        if (contact!=null) last=Math.max(last,contact);
        for (Track t:tracks) for(Segment s:t.segments) last=Math.max(last,s.end);
        end=Math.max(last,horizon);
    }
    static CombatTimeScale from(CombatObservation state,long now,CombatIntent intent) {
        List<Segment> hunter=new ArrayList<>(), wolf=new ArrayList<>();
        if(intent!=null) {
            long turn = add(now,intent.getTurnQuanta());
            long prepare = turn;
            if (intent.getTurnQuanta()>0) hunter.add(new Segment("Поворот",now,turn,true,false));
            long prepareDuration=Math.max(0,intent.getDurationQuanta()-intent.getTurnQuanta());
            if(intent.getKind()==ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Kind.BRACE
                && state.getRecoveryUntil()!=null && state.getRecoveryUntil()>now) {
                long recovery=state.getRecoveryUntil();
                hunter.add(new Segment("Recovery",now,recovery,false,true));
                if(recovery>turn) hunter.add(new Segment("Ожидание recovery",turn,recovery,true,false));
                prepare=Math.max(turn,recovery);
            }
            long until=add(prepare,prepareDuration);
            if(until>prepare) hunter.add(new Segment(intent.getKind()==ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Kind.BRACE
                ?"Подготовка рогатины":intent.getKind().name(),prepare,until,true,false));
        } else {
            segment(hunter,"ATTACK_SPENT".equals(state.getHunterPhase())
                ? "Атака израсходована" : state.getHunterPhase(),now,state.getHunterUntil(),false);
            segment(hunter,"Recovery",now,state.getRecoveryUntil(),true);
        }
        segment(wolf,state.getWolfPhase(),now,state.getWolfUntil(),false);
        if("PREPARING".equals(state.getWolfPhase()) && state.getContactAt()!=null && state.getWolfUntil()!=null
            && state.getContactAt()>state.getWolfUntil()) {
            wolf.add(new Segment("Полёт",state.getWolfUntil(),state.getContactAt(),false,false));
        }
        List<Track> tracks=new ArrayList<>();
        tracks.add(new Track("hunter","Охотник",hunter)); tracks.add(new Track("wolf","Волк",wolf));
        return new CombatTimeScale(now,state.getContactAt(),tracks);
    }
    private static long add(long now,long delta) {
        if (delta > 0 && now > Long.MAX_VALUE - delta) return Long.MAX_VALUE;
        if (delta < 0 && now < Long.MIN_VALUE - delta) return Long.MIN_VALUE;
        return now + delta;
    }
    private static void segment(List<Segment> list,String phase,long now,Long until,boolean parallel) {
        if(until!=null && until>=now) list.add(new Segment(phase,now,until,false,parallel));
    }
    double position(long q) {
        if (end == now) return 0;
        java.math.BigDecimal numerator = java.math.BigDecimal.valueOf(q).subtract(java.math.BigDecimal.valueOf(now));
        java.math.BigDecimal denominator = java.math.BigDecimal.valueOf(end).subtract(java.math.BigDecimal.valueOf(now));
        return numerator.divide(denominator, java.math.MathContext.DECIMAL64).doubleValue();
    }
}
