package ru.darvell.game.hhg;

import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.tactical.PrototypeBiteState;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.ClashFacts;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.ClashFact;

/** Только перевод доменных фактов в текст; правила риска остаются в domain. */
final class CombatHud {
    static String phase(WorldSceneState scene) {
        if (scene.getHunterHealth() == 0) return "Охотник повержен";
        if (scene.getCreatureHealth() == 0) return "Цель повержена";
        if (scene.getSpearClashState() != null) return spearPhase(scene.getSpearClashState());
        PrototypeBiteState state = scene.getBiteState();
        if (state == null) return "";
        switch (state.getPhase()) {
            case PREPARING: return "Укус через 1 ед. · все 8 соседних клеток с прямой видимостью. Отойдите за зону.";
            case RECOVERING: return "Восстановление: " + state.getRemainingUnits()
                + " ед. без укуса. Затем рядом начнётся подготовка.";
            default: return "Нет подготовки · сближение начнёт подготовку";
        }
    }
    static String risk(TacticalAttackResult preview) {
        if (preview.getClash() != null) return "Риск контакта · исход определится при столкновении";
        if (preview.getOutcome() == TacticalAttackResult.Outcome.INTERRUPTED) {
            return "Смертельный укус через " + preview.getDuration() + " ед. · удар будет прерван";
        }
        return preview.getHunterDamage() == 0 ? "Без укуса за этот удар"
            : "Ожидается укус: −" + preview.getHunterDamage() + " HP"
                + (preview.isHunterDefeated() ? " · охотник погибнет после удара" : "");
    }
    static String breakout(TacticalAttackResult r) {
        if(!r.isAccepted()) return "Невозможно: " + rejection(r.getRejectionReason()) + " · 0 ед.";
        String cost="Цена: " + ticks(r.getPlannedDurationQuanta()) + " ед. · прошло: " + ticks(r.getDurationQuanta()) + " ед. ";
        if (r.getClash() != null && r.getOutcome() == TacticalAttackResult.Outcome.INTERRUPTED) {
            String cause = r.getRejectionReason() == null ? spearResult(r) : rejection(r.getRejectionReason());
            return cost + "Прорыв прерван · " + cause;
        }
        if (r.getClash() != null && r.getClash().getLastContact() != null) {
            return cost + (r.getOutcome() == TacticalAttackResult.Outcome.ESCAPED ? "Ожидается выход · " : "")
                + spearResult(r);
        }
        if(r.isHunterDefeated()) return cost + "Смертельный укус · "
            + (r.getPositionBefore().equals(r.getPositionAfter()) ? "перемещения не будет" : "смерть в конечной клетке");
        return cost + (r.getOutcome()==TacticalAttackResult.Outcome.ESCAPED ? "Ожидается выход" : "Угроза остаётся · tactical")
            + (r.getHunterDamage()>0 ? " · −"+r.getHunterDamage()+" HP" : " · без урона");
    }
    static String spearPhase(SpearClashState state) {
        return spearPhase(state, 0);
    }

    private static String spearPhase(SpearClashState state, long elapsed) {
        long wolf = Math.max(0, state.getWolfRemaining() - elapsed);
        long hunter = Math.max(0, state.getHunterRecovery() - elapsed);
        String stance = state.isBraced() ? "Рогатина выставлена" : "Рогатина опущена";
        String detail;
        switch (state.getWolfPhase()) {
            case STEPPING: detail = "Волк перемещается: " + wolf + " кв."; break;
            case PREPARING: detail = (state.isBite() ? "Волк готовит укус: " : "Волк готовится: ")
                + wolf + " кв. (" + ticks(wolf) + " т.)"; break;
            case IN_FLIGHT: detail = "Волк в прыжке: " + wolf + " кв. (" + ticks(wolf) + " т.)"; break;
            case RECOVERING: detail = "Волк восстанавливается: " + wolf + " кв. (" + ticks(wolf) + " т.)"; break;
            default: detail = state.isNoRoute() ? "У волка нет пути" : "Волк готов"; break;
        }
        return "Направление " + state.getFacing() + " · " + stance + " · " + detail
            + (hunter == 0 ? "" : " · Восстановление охотника: " + hunter + " кв.");
    }

    static String directedBrace(ru.darvell.game.hhg.domain.tactical.Facing facing, long turn, long price) {
        return facing + " · " + turn + "q + " + (price - turn) + "q = " + price + "q · Отмена: клетка охотника";
    }

    static String spearResult(TacticalAttackResult result) {
        if (!result.isAccepted()) return "Действие недоступно";
        ClashFacts clash = result.getClash();
        ClashFact last = clash.getLastContact();
        String reason = result.getKind() == TacticalAttackResult.Kind.WAIT
            && clash.getStopReason() == SpearClashState.StopReason.GUARD_LIMIT ? "Ожидание завершено" : stop(clash.getStopReason());
        String end = reason.isEmpty() ? "" : " · " + reason;
        if (last == null) {
            String time = "Время: " + result.getDurationQuanta() + " кв.";
            if (result.getKind() != TacticalAttackResult.Kind.ATTACK) return time + end;
            return time + " · " + (result.getOutcome() == TacticalAttackResult.Outcome.HIT ? "Попадание" : "Промах")
                + end;
        }
        return contact(last) + " · Урон: " + result.getHunterDamage() + "/" + result.getCreatureDamage()
            + " · Восстановление: " + last.getHunterRecovery() + "/" + last.getWolfRecovery() + " кв."
            + (result.isHunterDefeated() ? " · Охотник повержен" : end);
    }

    static String spearPlayback(TacticalAttackResult result, double elapsed) {
        ClashFacts clash = result.getClash();
        ClashFact current = SpearPlayback.lastFact(clash, elapsed);
        if (current == null) return spearPhase(clash.getBefore(), (long) elapsed);
        ClashFact lastContact = null;
        for (ClashFact fact : clash.getTimeline()) {
            if (fact.getOffset() > elapsed) break;
            if (fact.getContact() != null) lastContact = fact;
        }
        String event = lastContact != null && lastContact.getOffset() == current.getOffset()
            ? contact(lastContact) : event(current.getType());
        String stage;
        switch (SpearPlayback.visibleBraceStage(clash, elapsed)) {
            case TURNING: stage = "Поворот"; break;
            case WAITING_RECOVERY: stage = "Ожидание восстановления"; break;
            case PREPARING: stage = "Подготовка рогатины"; break;
            default: stage = ""; break;
        }
        String hunter = current.getObservation() != null
            && "ATTACK_SPENT".equals(current.getObservation().getHunterPhase())
            ? " · Атака израсходована до q" + current.getObservation().getHunterUntil() : "";
        return event + (stage.isEmpty() || stage.equals(event) ? "" : " · " + stage)
            + hunter + " · " + spearPhase(current.getState(), (long) elapsed - current.getOffset());
    }

    private static String stop(SpearClashState.StopReason reason) {
        switch (reason) {
            case SIDE_THREAT: return "Угроза сбоку · выберите действие";
            case GUARDED_APPROACH: return "Контроль дистанции · выберите действие";
            case LEAP_RESOLVED: return "Прыжок завершён";
            case GUARD_LIMIT: return "Лимит удержания";
            case NO_ROUTE: return "У волка нет пути";
            default: return "";
        }
    }

    static String ticks(long quanta) {
        return Long.toString(quanta / 2) + (quanta % 2 == 0 ? "" : ",5");
    }

    static String contact(ClashFact fact) {
        if (fact.getType() == TacticalAttackResult.EventType.BITE) return "Укус";
        if (fact.getType() == TacticalAttackResult.EventType.BITE_MISS) return "Укус мимо";
        return contact(fact.getContact());
    }

    static String contact(SpearClashState.Result contact) {
        switch (contact) {
            case REPELLED: return "Отбросило";
            case GRAZED_PAST: return "Напоролся и проскочил";
            case BROKE_THROUGH: return "Прорвался вплотную";
            case APPROACH_HELD: return "Удержал дистанцию";
            case APPROACH_PASSED: return "Напоролся и прошёл";
            case APPROACH_BREACHED: return "Прорвал защиту и атаковал";
            case HIT: return "Удар прыжком";
            case UNPROTECTED_BODY_CONTACT: return "Столкновение с охотником";
            case INTERCEPT_SUCCESS: return "Перехват: успех";
            case INTERCEPT_TRADE: return "Перехват: взаимное попадание";
            case INTERCEPT_FAILED: return "Перехват: неудача";
            case MISS: return "Прыжок мимо";
            case BLOCKED: return "Путь прыжка перекрыт";
            default: return "Волк остановился";
        }
    }

    private static String rejection(TacticalAttackResult.RejectionReason r) {
        if(r==null) return "выберите цель";
        switch(r) {
            case INVALID_DISTANCE: return "дальность 2–4 клетки";
            case BLOCKED_PATH: return "путь перекрыт (радиус/угол)";
            case BLOCKED_START: return "исходная позиция заблокирована";
            case BLOCKED_CENTER: return "конечная позиция заблокирована";
            case OCCUPIED_PATH: return "путь занят существом";
            case HUNTER_DEFEATED: return "охотник повержен";
            case NOT_TACTICAL: return "нужен tactical";
            default: return "некорректная цель";
        }
    }
    static String event(TacticalAttackResult.EventType type) {
        switch (type) {
            case BREAKOUT_MOVED: return "Прорыв: перемещение";
            case BREAKOUT_INTERRUPTED: return "Прорыв прерван";
            case TACTICAL_EXITED: return "Выход из тактики";
            case HIT: return "Удар −1";
            case ATTACK_MISS: return "Промах удара";
            case BITE: return "Укус −1";
            case BITE_MISS: return "Промах укуса";
            case PREPARATION_STARTED: return "Подготовка";
            case RECOVERY_STARTED: return "Восстановление";
            case RECOVERY_ENDED: return "Конец восстановления";
            case TURN_STARTED: return "Поворот";
            case BRACE_WAITING_RECOVERY: return "Ожидание восстановления";
            case BRACE_PREPARATION_STARTED: return "Подготовка рогатины";
            case TURN_COMPLETED: return "Поворот завершён";
            case BRACE_READY: return "Рогатина выставлена";
            case SPEAR_LOWERED: return "Рогатина снята";
            case LEAP_LAUNCHED: return "Волк прыгнул";
            case LEAP_CANCELLED: return "Прыжок отменён";
            case LEAP_CONTACT: return "Контакт прыжка";
            case ATTACK_CONSUMED: return "Атака израсходована";
            case LEAP_MISSED: return "Прыжок мимо";
            case LEAP_BLOCKED: return "Путь прыжка перекрыт";
            case ACTION_INTERRUPTED: return "Действие прервано";
            case BREAKOUT_BLOCKED: return "Прорыв перекрыт";
            case HUNTER_RECOVERY_STARTED: return "Охотник восстанавливается";
            case HUNTER_RECOVERY_ENDED: return "Охотник готов";
            case WOLF_RECOVERY_STARTED: return "Волк восстанавливается";
            case WOLF_RECOVERY_ENDED: return "Волк готов";
            case WOLF_STEP_STARTED: return "Волк сближается";
            case WOLF_FLANK_STARTED: return "Волк заходит сбоку";
            case WOLF_MOVED: return "Волк сменил позицию";
            case GUARDED_APPROACH_CONTACT: return "Контакт пешего сближения";
            case WOLF_STEP_BLOCKED: return "Шаг волка заблокирован";
            case WOLF_NO_ROUTE: return "Волку некуда идти";
            case BITE_PREPARATION_STARTED: return "Волк готовит укус";
            case LEAP_PREPARATION_STARTED: return "Волк готовит прыжок";
            case STANCE_RELEASED: return "Стойка отменена";
            default: throw new IllegalArgumentException("Unknown event");
        }
    }
}
