package ru.darvell.game.hhg;

import java.util.List;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.ClashFact;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.ClashFacts;
import ru.darvell.game.hhg.domain.world.WorldPosition;

final class SpearPlayback {
    private SpearPlayback() {}

    static ClashFact lastFact(ClashFacts clash, double elapsed) {
        ClashFact previous = null;
        for (ClashFact fact : clash.getTimeline()) {
            if (fact.getOffset() > elapsed) break;
            previous = fact;
        }
        return previous;
    }

    static SpearClashState visibleState(ClashFacts clash, double elapsed) {
        ClashFact previous = lastFact(clash, elapsed);
        return previous == null ? clash.getBefore() : previous.getState();
    }

    static TacticalAttackResult.BraceStage visibleBraceStage(ClashFacts clash, double elapsed) {
        ClashFact fact = lastFact(clash, elapsed);
        if (fact == null || fact.getType() == TacticalAttackResult.EventType.ACTION_INTERRUPTED) {
            return TacticalAttackResult.BraceStage.NONE;
        }
        return fact.getBraceStage();
    }

    // Presentation seconds are independent of combat quanta.
    static final double QUANTUM_SECONDS = .09;
    static final double CONTACT_SECONDS = .18;
    static final double SEGMENT_SECONDS = .16;
    private static final double APPROACH_CONTACT_SECONDS = .24;
    private static final double APPROACH_REACTION_SECONDS = .18;
    private static final double APPROACH_IMPACT_PROGRESS = .65;

    private static boolean guardedApproach(ClashFact fact) {
        return fact.getType() == TacticalAttackResult.EventType.GUARDED_APPROACH_CONTACT;
    }

    private static double contactSeconds(ClashFact fact) {
        return guardedApproach(fact) ? APPROACH_CONTACT_SECONDS : CONTACT_SECONDS;
    }

    static double aftermathSeconds(ClashFact fact) {
        return fact.getContact() == null ? 0
            : guardedApproach(fact) ? APPROACH_CONTACT_SECONDS + APPROACH_REACTION_SECONDS
            : CONTACT_SECONDS + (fact.getRoute().size() - 1 - fact.getContactIndex()) * SEGMENT_SECONDS;
    }

    static boolean guardedImpact(ClashFacts clash, double seconds) {
        double shift = 0;
        for (ClashFact fact : clash.getTimeline()) {
            if (fact.getContact() == null) continue;
            double contact = fact.getOffset() * QUANTUM_SECONDS + shift;
            if (guardedApproach(fact) && seconds >= contact && seconds < contact + contactSeconds(fact)) return true;
            shift += aftermathSeconds(fact);
        }
        return false;
    }

    static double duration(TacticalAttackResult result) {
        double seconds = result.getDurationQuanta() * QUANTUM_SECONDS;
        for (ClashFact fact : result.getClash().getTimeline()) seconds += aftermathSeconds(fact);
        return seconds + .2; // The final body and terminal result receive a visible frame interval.
    }

    static double combatQuanta(ClashFacts clash, double seconds) {
        double shift = 0;
        for (ClashFact fact : clash.getTimeline()) {
            if (fact.getContact() == null) continue;
            double contact = fact.getOffset() * QUANTUM_SECONDS + shift;
            if (seconds < contact) break;
            double extra = aftermathSeconds(fact);
            if (seconds < contact + extra) return fact.getOffset();
            shift += extra;
        }
        return Math.max(0, (seconds - shift) / QUANTUM_SECONDS);
    }

    static String phase(TacticalAttackResult result, double seconds) {
        double shift = 0;
        for (ClashFact fact : result.getClash().getTimeline()) {
            if (fact.getContact() == null) continue;
            double contact = fact.getOffset() * QUANTUM_SECONDS + shift;
            if (seconds < contact) {
                if (guardedApproach(fact) && seconds >= fact.getMotionStart() * QUANTUM_SECONDS + shift)
                    return "Волк приближается к рогатине";
                break;
            }
            if (seconds < contact + contactSeconds(fact)) return "Контакт · " + CombatHud.contact(fact);
            if (seconds < contact + aftermathSeconds(fact)) {
                if (guardedApproach(fact)) {
                    switch (fact.getContact()) {
                        case APPROACH_HELD: return "Отдёрнут · восстановление " + fact.getWolfRecovery() + "q";
                        case APPROACH_PASSED: return "Ранен, но прошёл вплотную";
                        case APPROACH_BREACHED: return "Защита прорвана · волк вплотную";
                        default: break;
                    }
                }
                return fact.getContact() == SpearClashState.Result.REPELLED ? "Отбрасывание"
                    : fact.getContact() == SpearClashState.Result.GRAZED_PAST ? "Проскок"
                    : fact.getContact() == SpearClashState.Result.APPROACH_PASSED
                        || fact.getContact() == SpearClashState.Result.APPROACH_BREACHED ? "Сближение"
                    : fact.getContact() == SpearClashState.Result.UNPROTECTED_BODY_CONTACT
                        || fact.getContact() == SpearClashState.Result.INTERCEPT_SUCCESS
                        || fact.getContact() == SpearClashState.Result.INTERCEPT_TRADE
                        || fact.getContact() == SpearClashState.Result.INTERCEPT_FAILED
                        ? "Отскок" : "Завершение движения";
            }
            shift += aftermathSeconds(fact);
        }
        if (bodyHealth(result, seconds, true) == 0) return "Охотник повержен";
        if (bodyHealth(result, seconds, false) == 0) return "Волк повержен";
        return CombatHud.spearPlayback(result, combatQuanta(result.getClash(), seconds));
    }

    static int health(TacticalAttackResult result, double seconds, boolean hunter) {
        return health(result, seconds, hunter, false);
    }

    static int bodyHealth(TacticalAttackResult result, double seconds, boolean hunter) {
        return health(result, seconds, hunter, true);
    }

    private static int health(TacticalAttackResult result, double seconds, boolean hunter, boolean body) {
        int health = hunter ? result.getHunterBefore() : result.getCreatureBefore();
        double shift = 0;
        for (ClashFact fact : result.getClash().getTimeline()) {
            double time = fact.getOffset() * QUANTUM_SECONDS + shift;
            int next = hunter ? fact.getHunterHealth() : fact.getWolfHealth();
            // Lethal damage is already committed in domain; reveal death after physical motion.
            if (next == 0 && (body || result.getClash().getBefore().getProfile()
                != ru.darvell.game.hhg.domain.tactical.SpearCombatProfile.Id.V2)) time += aftermathSeconds(fact);
            if (seconds < time) break;
            health = next;
            shift += aftermathSeconds(fact);
        }
        return health;
    }

    static WorldPosition wolfPosition(ClashFacts clash, double seconds) {
        WorldPosition position = clash.getWolfBefore();
        double shift = 0;
        for (ClashFact fact : clash.getTimeline()) {
            List<WorldPosition> route = fact.getRoute();
            if (route.isEmpty()) continue;
            double start = Math.max(0, fact.getMotionStart()) * QUANTUM_SECONDS + shift;
            double contact = fact.getOffset() * QUANTUM_SECONDS + shift;
            if (seconds < start) return position;
            if (guardedApproach(fact)) {
                WorldPosition origin = route.get(0);
                WorldPosition impact = towards(origin, fact.getAttemptedStepTarget(), APPROACH_IMPACT_PROGRESS);
                WorldPosition destination = route.get(route.size() - 1);
                if (seconds < contact) return towards(origin, impact,
                    Math.min(1, (seconds - start) / Math.max(1e-9, contact - start)));
                double reaction = seconds - contact - contactSeconds(fact);
                if (reaction < 0) return impact;
                if (reaction < APPROACH_REACTION_SECONDS)
                    return towards(impact, destination, reaction / APPROACH_REACTION_SECONDS);
                position = destination;
                shift += aftermathSeconds(fact);
                continue;
            }
            int index = fact.getContact() == null ? route.size() - 1 : fact.getContactIndex();
            if (seconds < contact) {
                return along(route.subList(0, index + 1), (seconds - start) / (contact - start));
            }
            if (fact.getContact() != null) {
                double moving = seconds - contact - CONTACT_SECONDS;
                if (moving < 0) return route.get(index);
                double duration = (route.size() - 1 - index) * SEGMENT_SECONDS;
                if (moving < duration) return along(route.subList(index, route.size()), moving / duration);
            }
            position = route.get(route.size() - 1);
            shift += aftermathSeconds(fact);
        }
        return position;
    }

    private static WorldPosition towards(WorldPosition from, WorldPosition to, double progress) {
        return from.translate((to.getX() - from.getX()) * progress,
            (to.getY() - from.getY()) * progress);
    }

    private static WorldPosition along(List<WorldPosition> route, double progress) {
        int segments = route.size() - 1;
        if (segments == 0) return route.get(0);
        double cursor = progress * segments;
        int index = Math.min((int) cursor, segments - 1);
        double fraction = cursor - index;
        WorldPosition start = route.get(index);
        WorldPosition end = route.get(index + 1);
        return start.translate((end.getX() - start.getX()) * fraction, (end.getY() - start.getY()) * fraction);
    }
}
