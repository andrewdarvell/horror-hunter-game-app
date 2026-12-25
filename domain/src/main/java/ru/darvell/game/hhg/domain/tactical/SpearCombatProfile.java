package ru.darvell.game.hhg.domain.tactical;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Arrays;
import lombok.Value;
import ru.darvell.game.hhg.domain.combat.outcome.OutcomeTable;
import ru.darvell.game.hhg.domain.combat.outcome.WeightedOutcome;
import ru.darvell.game.hhg.domain.tactical.SpearClashState.Result;

/** Неизменяемые последствия попытки атаки; ordinary combat выбирается без spear config. */
public final class SpearCombatProfile {
    public enum Id { REGRESSION, V2 }

    @Value
    public static class Consequence {
        int hunterDamage;
        int wolfDamage;
        long hunterRecovery;
        long wolfRecovery;

        public Consequence(int hunterDamage, int wolfDamage, long hunterRecovery, long wolfRecovery) {
            if (hunterDamage < 0 || wolfDamage < 0 || hunterRecovery < 0 || wolfRecovery <= 0) {
                throw new IllegalArgumentException("Invalid attack consequence");
            }
            this.hunterDamage = hunterDamage;
            this.wolfDamage = wolfDamage;
            this.hunterRecovery = hunterRecovery;
            this.wolfRecovery = wolfRecovery;
        }
    }

    private final Id id;
    private final Map<Result, Consequence> consequences;
    private final Consequence biteHit;
    private final Consequence biteMiss;
    private final long bitePreparation;
    private final long warning;
    private final OutcomeTable interceptionWeights;
    private final OutcomeTable guardedApproachWeights;

    public SpearCombatProfile(Id id, Map<Result, Consequence> consequences,
                              Consequence biteHit, Consequence biteMiss, long bitePreparation, long warning) {
        this(id, consequences, biteHit, biteMiss, bitePreparation, warning,
            id == Id.V2 ? interceptionTable(20, 30, 50) : null);
    }

    public SpearCombatProfile(Id id, Map<Result, Consequence> consequences,
                              Consequence biteHit, Consequence biteMiss, long bitePreparation, long warning,
                              OutcomeTable interceptionWeights) {
        if (id == null || consequences == null || biteHit == null || biteMiss == null
            || bitePreparation <= 0 || warning <= 0) throw new IllegalArgumentException("Invalid profile");
        EnumMap<Result, Consequence> copy = new EnumMap<>(Result.class);
        copy.putAll(consequences);
        if (id == Id.V2) {
            copy.putIfAbsent(Result.APPROACH_HELD, new Consequence(0, 0, 0, 6));
            copy.putIfAbsent(Result.APPROACH_PASSED, new Consequence(0, 1, 0, 2));
            copy.putIfAbsent(Result.APPROACH_BREACHED, new Consequence(1, 0, 0, 2));
        }
        for (Result result : Result.values()) {
            if (isApproach(result)) continue;
            if (id == Id.REGRESSION && (result == Result.UNPROTECTED_BODY_CONTACT
                || isIntercept(result))) continue;
            if (copy.get(result) == null) throw new IllegalArgumentException("Missing consequence: " + result);
        }
        if (id == Id.V2) {
            if (interceptionWeights == null || interceptionWeights.getOutcomes().size() != 3
                || interceptionWeights.getOutcomes().stream().noneMatch(o -> o.getWeight() > 0)) {
                throw new IllegalArgumentException("Positive interception weights are required");
            }
            for (int i = 0; i < 3; i++) {
                if (!interceptionWeights.getOutcomes().get(i).getId().equals(
                    new String[] {"INTERCEPT_SUCCESS", "INTERCEPT_TRADE", "INTERCEPT_FAILED"}[i])) {
                    throw new IllegalArgumentException("Invalid interception outcome order");
                }
            }
        }
        this.id = id;
        this.consequences = Collections.unmodifiableMap(copy);
        this.biteHit = biteHit;
        this.biteMiss = biteMiss;
        this.bitePreparation = bitePreparation;
        this.warning = warning;
        this.interceptionWeights = interceptionWeights;
        this.guardedApproachWeights = id == Id.V2 ? OutcomeTable.of(Arrays.asList(
            new WeightedOutcome(Result.APPROACH_HELD.name(), 60),
            new WeightedOutcome(Result.APPROACH_PASSED.name(), 30),
            new WeightedOutcome(Result.APPROACH_BREACHED.name(), 10))) : null;
    }

    public Id getId() { return id; }
    public boolean isV2() { return id == Id.V2; }
    public Consequence consequence(Result result) { return consequences.get(result); }
    public Consequence bite(boolean hit) { return hit ? biteHit : biteMiss; }
    public long getBitePreparation() { return bitePreparation; }
    public long getWarning() { return warning; }
    public OutcomeTable getInterceptionWeights() { return interceptionWeights; }
    public OutcomeTable getGuardedApproachWeights() { return guardedApproachWeights; }
    public Consequence guardedApproachConsequence(Result result) {
        if (!isV2() || !isApproach(result)) throw new IllegalArgumentException("Invalid guarded approach result");
        return consequences.get(result);
    }

    public SpearCombatProfile withGuardedApproachConsequence(Result result, Consequence consequence) {
        if (!isV2() || !isApproach(result) || consequence == null || consequence.getHunterRecovery() != 0) {
            throw new IllegalArgumentException("Invalid guarded approach consequence");
        }
        EnumMap<Result, Consequence> updated = new EnumMap<>(consequences);
        updated.put(result, consequence);
        return new SpearCombatProfile(id, updated, biteHit, biteMiss, bitePreparation, warning, interceptionWeights);
    }

    public static OutcomeTable interceptionTable(double success, double trade, double failed) {
        return OutcomeTable.of(Arrays.asList(new WeightedOutcome(Result.INTERCEPT_SUCCESS.name(), success),
            new WeightedOutcome(Result.INTERCEPT_TRADE.name(), trade),
            new WeightedOutcome(Result.INTERCEPT_FAILED.name(), failed)));
    }

    private static boolean isIntercept(Result result) {
        return result == Result.INTERCEPT_SUCCESS || result == Result.INTERCEPT_TRADE
            || result == Result.INTERCEPT_FAILED;
    }

    private static boolean isApproach(Result result) {
        return result == Result.APPROACH_HELD || result == Result.APPROACH_PASSED
            || result == Result.APPROACH_BREACHED;
    }

    public static SpearCombatProfile regression() { return defaults(Id.REGRESSION); }
    public static SpearCombatProfile v2() { return defaults(Id.V2); }

    private static SpearCombatProfile defaults(Id id) {
        boolean v2 = id == Id.V2;
        EnumMap<Result, Consequence> values = new EnumMap<>(Result.class);
        values.put(Result.REPELLED, new Consequence(0, 1, 2, v2 ? 4 : 6));
        values.put(Result.GRAZED_PAST, new Consequence(v2 ? 1 : 0, 1, 4, v2 ? 2 : 4));
        values.put(Result.BROKE_THROUGH, new Consequence(v2 ? 1 : 0, 0, v2 ? 4 : 6, v2 ? 1 : 2));
        values.put(Result.HIT, new Consequence(1, 0, 2, 4));
        values.put(Result.MISS, new Consequence(0, 0, 0, 4));
        values.put(Result.BLOCKED, new Consequence(0, 0, 0, 4));
        values.put(Result.STOPPED, new Consequence(0, 0, 2, 4));
        if (v2) {
            values.put(Result.UNPROTECTED_BODY_CONTACT, values.get(Result.HIT));
            values.put(Result.INTERCEPT_SUCCESS, new Consequence(0, 1, 0, 4));
            values.put(Result.INTERCEPT_TRADE, new Consequence(1, 1, 2, 3));
            values.put(Result.INTERCEPT_FAILED, new Consequence(1, 0, 4, 2));
        }
        return new SpearCombatProfile(id, values, new Consequence(1, 0, 2, 2),
            new Consequence(0, 0, 0, 2), 1, 1);
    }
}
