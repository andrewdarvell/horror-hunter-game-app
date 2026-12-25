package ru.darvell.game.hhg;

import ru.darvell.game.hhg.domain.scene.SceneMode;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.ClashFact;

/** Текстовая проекция результата: не рассчитывает и не применяет боевое состояние. */
public final class CombatDebugLog {
    private CombatDebugLog() { }

    public enum Mode { COMPACT, TRACE }

    public static String format(String profile, long seed, TacticalAttackResult result, Mode mode) {
        if (mode == Mode.TRACE) return format(profile, seed, result);
        if (!result.isAccepted()) throw new IllegalArgumentException("Expected accepted result");
        StringBuilder text = new StringBuilder("COMPACT ").append(profile).append(" seed=").append(seed)
            .append(" q").append(result.getStartQuanta()).append(" ").append(result.getKind())
            .append(" база ").append(result.getPlannedDurationQuanta()).append("q");
        if (result.getClash() != null) text.append(" направление=").append(result.getClash().getTargetFacing());
        text.append("\nНачало H=").append(result.getPositionBefore());
        if (result.getInitialObservation()!=null) text.append(" W=").append(result.getInitialObservation().getWolfPosition());
        text.append(" HP ").append(result.getHunterBefore()).append("/").append(result.getCreatureBefore());
        long previous = -1;
        int previousHunter = result.getHunterBefore(), previousWolf = result.getCreatureBefore();
        if (result.getClash()!=null) for (ClashFact fact : result.getClash().getTimeline()) {
            long q = result.getStartQuanta()+fact.getOffset();
            text.append(q==previous ? "; " : "\nq"+q+" ").append(eventLine(fact.getType(),fact.getObservation(),
                fact.getHunterHealth(),fact.getWolfHealth(),fact.getContact()==null?"":fact.getContact().name(),
                previousHunter,previousWolf));
            if (fact.getContact() != null) text.append(" cause=").append(fact.getContactCause());
            previousHunter=fact.getHunterHealth(); previousWolf=fact.getWolfHealth();
            previous=q;
        } else for (TacticalAttackResult.Event e : result.getEvents()) {
            text.append("\nq").append(result.getStartQuanta()+e.getOffsetQuanta()).append(" ")
                .append(eventLine(e.getType(),e.getObservation(),e.getObservation()==null?-1:e.getObservation().getHunterHealth(),
                    e.getObservation()==null?-1:e.getObservation().getWolfHealth(),"",previousHunter,previousWolf));
            if(e.getObservation()!=null) { previousHunter=e.getObservation().getHunterHealth(); previousWolf=e.getObservation().getWolfHealth(); }
        }
        text.append("\nКонец H=").append(result.getPositionAfter());
        if(result.getClash()==null && result.getInitialObservation()!=null)
            text.append(" W=").append(result.getInitialObservation().getWolfPosition());
        if (result.getClash()!=null) text.append(" W=").append(result.getClash().getWolfAfter())
            .append(" ").append(result.getClash().getAfter());
        text.append(" HP ").append(result.getHunterAfter()).append("/").append(result.getCreatureAfter())
            .append(" elapsed=").append(result.getDurationQuanta()).append("q ").append(stop(result)).append("\n");
        if(result.getClash()==null && result.getBiteAfter()!=null) text.append("Волк ")
            .append(result.getBiteAfter().getPhase()).append(" остаток ").append(result.getBiteAfter().getRemainingUnits()*2L).append("q\n");
        return text.toString();
    }

    static String eventLine(TacticalAttackResult.EventType type,
                            ru.darvell.game.hhg.domain.tactical.CombatObservation observation,
                            int hunter, int wolf, String contact) {
        return eventLine(type,observation,hunter,wolf,contact,-1,-1);
    }
    static String eventLine(TacticalAttackResult.EventType type,
                            ru.darvell.game.hhg.domain.tactical.CombatObservation observation,
                            int hunter, int wolf, String contact, int previousHunter, int previousWolf) {
        String actor = type.name().startsWith("WOLF") || type.name().startsWith("LEAP")
            || type == TacticalAttackResult.EventType.BITE || type == TacticalAttackResult.EventType.BITE_MISS
            || type == TacticalAttackResult.EventType.BITE_PREPARATION_STARTED
            || type == TacticalAttackResult.EventType.GUARDED_APPROACH_CONTACT ? "Волк" : "Охотник";
        String line = actor + " · " + CombatHud.event(type) + " [" + type + "]"
            + (contact.isEmpty() ? "" : " · " + CombatHud.contact(SpearClashState.Result.valueOf(contact))
                + " [" + contact + "]");
        if (observation!=null) {
            if(hunter>=0 && previousHunter>=0 && (hunter!=previousHunter || wolf!=previousWolf))
                line += " · ΔHP " + (hunter-previousHunter)+"/"+(wolf-previousWolf);
            if ((type==TacticalAttackResult.EventType.ACTION_INTERRUPTED || type==TacticalAttackResult.EventType.BREAKOUT_INTERRUPTED))
                line += " · причина " + observation.getCause();
        }
        return line;
    }

    static String stop(TacticalAttackResult r) {
        String reason = r.getClash()==null ? r.isHunterDefeated() || r.isCreatureDefeated()?"TERMINAL":"COMMAND_COMPLETED"
            : r.getClash().getStopReason().name();
        return r.isHunterDefeated() ? reason+" · Поражение · ввод закрыт"
            : r.isCreatureDefeated() ? reason+" · Победа · exploration после показа"
            : reason+" · Можно действовать после показа";
    }

    public static String format(String profile, long seed, TacticalAttackResult result) {
        if (!result.isAccepted()) throw new IllegalArgumentException("Expected an accepted resolution");
        StringBuilder log = new StringBuilder("COMBAT profile=").append(profile).append(" seed=").append(seed)
            .append(" q=").append(result.getStartQuanta()).append(" command=").append(result.getKind())
            .append(" planned=").append(result.getPlannedDurationQuanta()).append("q");
        if (result.getClash() != null && result.getClash().getTargetFacing() != null) {
            log.append(" targetFacing=").append(result.getClash().getTargetFacing());
        }
        log.append('\n');
        log.append("  HP hunter=").append(result.getHunterBefore()).append(" wolf=").append(result.getCreatureBefore())
            .append(" hunterPosition=").append(result.getPositionBefore());
        if (result.getClash() != null) {
            log.append(" wolfPosition=").append(result.getClash().getWolfBefore()).append('\n');
            log.append("  before ").append(result.getClash().getBefore()).append('\n');
            int hunterHp = result.getHunterBefore(), wolfHp = result.getCreatureBefore();
            for (ClashFact fact : result.getClash().getTimeline()) {
                log.append("  q=").append(Math.addExact(result.getStartQuanta(), fact.getOffset()))
                    .append(' ').append(fact.getType())
                    .append(" HP hunter=").append(hunterHp).append("->").append(fact.getHunterHealth())
                    .append(" wolf=").append(wolfHp).append("->").append(fact.getWolfHealth())
                    .append(" damage=").append(hunterHp - fact.getHunterHealth()).append('/')
                    .append(wolfHp - fact.getWolfHealth());
                if (fact.getContact() != null) log.append(" contact=").append(fact.getContact());
                if (fact.getContact() != null) log.append(" cause=").append(fact.getContactCause());
                if (fact.getAttackOutcome() != null) log.append(" attackOutcome=").append(fact.getAttackOutcome());
                if (fact.getContact() != null) log.append(" occupiedUntil=").append(fact.getOccupiedUntil())
                    .append(" recoveryUntil=").append(fact.getRecoveryUntil())
                    .append(" contactGuard=").append(fact.getContactGuard());
                if (!fact.getRoute().isEmpty()) {
                    log.append(" motionStartQ=").append(Math.addExact(result.getStartQuanta(), fact.getMotionStart()))
                        .append(" route=").append(fact.getRoute()).append(" contactIndex=").append(fact.getContactIndex());
                }
                if (fact.getHunterRecovery() != 0 || fact.getWolfRecovery() != 0) {
                    log.append(" consequenceRecovery=").append(fact.getHunterRecovery()).append('/')
                        .append(fact.getWolfRecovery()).append('q');
                }
                if (fact.getBraceStage() != TacticalAttackResult.BraceStage.NONE) {
                    log.append(" braceStage=").append(fact.getBraceStage());
                }
                log.append(" state=").append(fact.getState()).append('\n');
                if(fact.getObservation()!=null) log.append("    known hunter=")
                    .append(fact.getObservation().getHunterPhase()).append(" until=")
                    .append(fact.getObservation().getHunterUntil()).append(" recovery=")
                    .append(fact.getObservation().getRecoveryUntil()).append(" wolf=")
                    .append(fact.getObservation().getWolfPhase()).append(" until=")
                    .append(fact.getObservation().getWolfUntil()).append(" contact=")
                    .append(fact.getObservation().getContactAt()).append(" cause=")
                    .append(fact.getObservation().getCause()).append('\n');
                hunterHp = fact.getHunterHealth();
                wolfHp = fact.getWolfHealth();
            }
        } else {
            log.append(" bite=").append(result.getBiteBefore()).append('\n');
            for (TacticalAttackResult.Event event : result.getEvents()) {
                log.append("  q=").append(Math.addExact(result.getStartQuanta(), event.getOffsetQuanta()))
                    .append(' ').append(event.getType()).append('\n');
            }
        }
        log.append("  q=").append(result.getEndQuanta()).append(" outcome=").append(result.getOutcome())
            .append(" rejection=").append(result.getRejectionReason())
            .append(" elapsed=").append(result.getDurationQuanta()).append("q HP hunter=")
            .append(result.getHunterBefore()).append("->").append(result.getHunterAfter())
            .append(" wolf=").append(result.getCreatureBefore()).append("->").append(result.getCreatureAfter())
            .append(" damage=").append(result.getHunterDamage()).append('/').append(result.getCreatureDamage())
            .append(" hunterPosition=").append(result.getPositionBefore()).append("->").append(result.getPositionAfter());
        if (result.getClash() != null) {
            log.append(" wolfPosition=").append(result.getClash().getWolfBefore()).append("->")
                .append(result.getClash().getWolfAfter()).append('\n');
            SpearClashState after = result.getClash().getAfter();
            log.append("  next ").append(after).append("\n  stop=").append(result.getClash().getStopReason());
        } else {
            log.append("\n  next bite=").append(result.getBiteAfter()).append("\n  stop=")
                .append(result.isHunterDefeated() || result.isCreatureDefeated() ? "TERMINAL" : "COMMAND_COMPLETED");
        }
        log.append(result.isHunterDefeated() ? " control=DISABLED_TERMINAL"
                : result.getModeAfter() == SceneMode.EXPLORATION ? " control=EXPLORATION_AFTER_PLAYBACK"
                : " control=AFTER_PLAYBACK")
            .append(" mode=").append(result.getModeBefore()).append("->").append(result.getModeAfter())
            .append(" battle=").append(result.isHunterDefeated() ? "DEFEAT" : result.isCreatureDefeated() ? "VICTORY"
                : result.getModeAfter() == SceneMode.EXPLORATION ? "ESCAPED" : "ONGOING").append('\n');
        return log.toString();
    }
}
