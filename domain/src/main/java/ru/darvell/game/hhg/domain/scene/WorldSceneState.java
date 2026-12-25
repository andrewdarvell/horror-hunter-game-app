package ru.darvell.game.hhg.domain.scene;

import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState.Behavior;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.combat.timeline.CombatTimeline;
import ru.darvell.game.hhg.domain.combat.outcome.WeightedOutcomeResolver;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import ru.darvell.game.hhg.domain.tactical.TacticalExitResult;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.CombatObservation;
import ru.darvell.game.hhg.domain.tactical.CombatIntent;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Outcome;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Kind;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.RejectionReason;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Event;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.EventType;
import ru.darvell.game.hhg.domain.tactical.PrototypeBiteState;
import ru.darvell.game.hhg.domain.tactical.PrototypeBiteState.Phase;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.LongToDoubleFunction;
import lombok.Value;
import ru.darvell.game.hhg.domain.tactical.TacticalMoveResult;
import ru.darvell.game.hhg.domain.tactical.TacticalEntryPlanner;
import ru.darvell.game.hhg.domain.tactical.TacticalEntryResult;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearCombatProfile.Consequence;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.SpearClashState.WolfPhase;
import ru.darvell.game.hhg.domain.tactical.SpearClashState.StopReason;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.BraceStage;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.ClashFact;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.ClashFacts;
import ru.darvell.game.hhg.domain.tactical.TacticalPlacement;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

import static ru.darvell.game.hhg.domain.combat.timeline.CombatTimeline.QUANTA_PER_TICK;

/** Владеет независимыми копиями участников; наружу выдаёт только значения состояния. */
public final class WorldSceneState {
    private static final double EXPLORATION_STEP_SECONDS = 0.01;
    private static final double STEP_ROUNDING_SECONDS = 1e-12;
    private static final long BITE_PREPARATION = QUANTA_PER_TICK;
    private static final long BITE_RECOVERY = 3 * QUANTA_PER_TICK;

    private final TacticalGrid grid;
    private final WorldGeometry geometry;
    private final TacticalEntryPlanner planner = new TacticalEntryPlanner();
    private final SpearClashConfig spearConfig;
    private final SpearClash spearClash;
    private final LongToDoubleFunction clashSample;
    private SceneSnapshot state;
    private boolean initialObservationDone;
    private double explorationRemainder;
    private double pendingDirectionX;
    private double pendingDirectionY;
    private WorldPosition hunterBeforeEntry;
    private WorldPosition creatureBeforeEntry;

    public WorldSceneState(HunterState hunter, CreaturePatrolState creature,
                           TacticalGrid grid, WorldGeometry geometry) {
        this(hunter, creature, grid, geometry, null);
    }

    public WorldSceneState(HunterState hunter, CreaturePatrolState creature, TacticalGrid grid,
                           WorldGeometry geometry, SpearClashConfig spearConfig) {
        this(hunter, creature, grid, geometry, spearConfig, 0, null, WolfTurn.ready(false, false));
    }

    WorldSceneState(HunterState hunter, CreaturePatrolState creature, TacticalGrid grid, WorldGeometry geometry,
                    SpearClashConfig spearConfig, long now, LongToDoubleFunction clashSample, WolfTurn initialTurn) {
        this(hunter, creature, grid, geometry, spearConfig, now, clashSample, initialTurn, false);
    }

    WorldSceneState(HunterState hunter, CreaturePatrolState creature, TacticalGrid grid, WorldGeometry geometry,
                    SpearClashConfig spearConfig, long now, LongToDoubleFunction clashSample, WolfTurn initialTurn,
                    boolean initialBraced) {
        if (hunter == null || creature == null || grid == null || geometry == null) {
            throw new IllegalArgumentException("Scene components must be present");
        }
        this.grid = grid;
        this.geometry = geometry;
        this.spearConfig = spearConfig;
        this.spearClash = spearConfig == null ? null : new SpearClash(grid, geometry, spearConfig);
        this.clashSample = clashSample != null || spearConfig == null ? clashSample
            : cursor -> SpearClash.sample(spearConfig.getSeed(), cursor);
        ClashTiming clash = spearConfig == null ? null
            : new ClashTiming(spearConfig.getFacing(), initialBraced, initialTurn, 0, 0);
        state = new SceneSnapshot(hunter.copy(), creature.copy(), SceneMode.EXPLORATION, now,
            null, null, false, false, clash);
    }

    /** null означает отсутствие запроса в этом обновлении. */
    public TacticalEntryResult.Outcome update(double x, double y, double delta, boolean manualEntry) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(delta) || delta < 0.0) {
            throw new IllegalArgumentException("Direction and non-negative time must be finite");
        }
        if (state.mode == SceneMode.TACTICAL) {
            return manualEntry ? TacticalEntryResult.Outcome.ALREADY_TACTICAL : null;
        }
        double total = explorationRemainder + delta;
        double stepCount = (total + STEP_ROUNDING_SECONDS) / EXPLORATION_STEP_SECONDS;
        if (stepCount >= Long.MAX_VALUE) {
            throw new IllegalArgumentException("Exploration interval has too many steps");
        }
        // Учитываем округление на границе шага, включая суммирование частей из разных кадров.
        long steps = delta == 0.0 ? 0 : (long) stepCount;

        TacticalEntryResult.Outcome outcome = null;
        if (!initialObservationDone) {
            initialObservationDone = true;
            if (observeEngagementEdge()) {
                outcome = enterTactical();
                manualEntry = false;
                if (state.mode == SceneMode.TACTICAL) return outcome;
            }
        }

        for (long i = 0; i < steps; i++) {
            boolean pending = i == 0 && explorationRemainder > 0.0;
            state.hunter.move(pending ? pendingDirectionX : x, pending ? pendingDirectionY : y,
                EXPLORATION_STEP_SECONDS, geometry, state.creature.isDefeated() ? null : state.creature.getPosition(),
                state.creature.getRadius());

            if (observeEngagementEdge() || manualEntry) {
                outcome = enterTactical();
                manualEntry = false;
                if (state.mode == SceneMode.TACTICAL) return outcome;
            }

            state.creature.advanceExploration(EXPLORATION_STEP_SECONDS,
                state.hunter.isDefeated() ? null : state.hunter.getPosition(), state.hunter.getRadius());
            if (observeEngagementEdge()) {
                outcome = enterTactical();
                if (state.mode == SceneMode.TACTICAL) return outcome;
            }
            state.creature.finishExplorationStep();
        }
        if (manualEntry) {
            outcome = enterTactical();
            if (state.mode == SceneMode.TACTICAL) return outcome;
        }
        if (delta > 0.0) {
            if (steps > 0 || explorationRemainder == 0.0) {
                pendingDirectionX = x;
                pendingDirectionY = y;
            }
            double remainder = total - steps * EXPLORATION_STEP_SECONDS;
            explorationRemainder = steps > 0 && remainder <= STEP_ROUNDING_SECONDS ? 0.0 : remainder;
        }
        return outcome;
    }

    private boolean observeEngagementEdge() {
        SceneSnapshot before = state;
        boolean detected = before.creature.observeHunter(before.hunter.getPosition(), !before.hunter.isDefeated());
        boolean engagement = canEngage(before.hunter, before.creature, detected);
        boolean newEngagement = engagement && !before.engaged;
        if (detected != before.detected || engagement != before.engaged) {
            state = new SceneSnapshot(before.hunter, before.creature, before.mode, before.nowQuanta,
                before.biteTiming, before.lastResolution, detected, engagement, before.clash);
        }
        return newEngagement;
    }

    private static boolean canEngage(HunterState h, CreaturePatrolState c, boolean detected) {
        if (!detected) return false;
        WorldPosition from = c.getPosition();
        WorldPosition to = h.getPosition();
        double distance = Math.hypot(to.getX() - from.getX(), to.getY() - from.getY());
        return distance >= h.getRadius() + c.getRadius()
            && distance <= c.getBehaviorConfig().getEngagementRange();
    }

    public TacticalEntryResult.Outcome enterTactical() {
        SceneSnapshot before = state;
        if (before.mode == SceneMode.TACTICAL) return TacticalEntryResult.Outcome.ALREADY_TACTICAL;
        HunterState hunter = before.hunter;
        CreaturePatrolState creature = before.creature;
        TacticalEntryResult result = creature.isDefeated()
            ? planner.planHunterOnly(hunter.getPosition(), hunter.getRadius(), grid, geometry)
            : planner.plan(hunter.getPosition(), hunter.getRadius(),
            creature.getPosition(), creature.getRadius(), grid, geometry);
        if (result.getOutcome() == TacticalEntryResult.Outcome.SUCCESS) {
            HunterState preparedHunter = hunter.withTacticalPosition(result.getHunterCenter());
            CreaturePatrolState preparedCreature = result.creatureCenter()
                .map(creature::withTacticalPosition).orElse(creature);
            BiteTiming preparedBite = before.biteTiming;
            if (spearConfig == null && !preparedCreature.isDefeated() && preparedBite == null) {
                preparedBite = canContact(preparedHunter, preparedCreature)
                    ? new BiteTiming(Phase.PREPARING, Math.addExact(before.nowQuanta, BITE_PREPARATION))
                    : BiteTiming.READY;
            }
            ClashTiming clash = before.clash;
            if (clash != null && clash.wolf.getPhase() == WolfPhase.READY
                && !preparedCreature.isDefeated() && !preparedHunter.isDefeated()) {
                WolfTurn next = chooseWolfTurn(clash.wolf, preparedHunter, preparedCreature, clash.facing,
                    false, true, before.nowQuanta);
                // An entry has no command journal. Report a blocked route on the first paid action.
                if (next.getPhase() != WolfPhase.READY) clash = clash.withWolf(constrainContact(next, clash.contactGuard));
            }
            SceneSnapshot prepared = new SceneSnapshot(preparedHunter, preparedCreature, SceneMode.TACTICAL,
                before.nowQuanta, preparedBite, before.lastResolution, before.detected, before.engaged, clash);
            // Публикация только после полной подготовки: без вызовов, проверок и callbacks.
            hunterBeforeEntry = hunter.getPosition();
            creatureBeforeEntry = creature.getPosition();
            explorationRemainder = 0.0;
            initialObservationDone = true;
            state = prepared;
        }
        return result.getOutcome();
    }

    private WolfTurn chooseWolfTurn(WolfTurn current, HunterState hunter, CreaturePatrolState wolf,
                                    Facing facing, boolean braced, boolean mayAttack, long now) {
        if (spearConfig.getProfile().isV2() && canContact(hunter, wolf)) {
            return WolfTurn.biting(spearClash.plan(hunter.getPosition(), wolf.getPosition()),
                Math.addExact(now, spearConfig.getProfile().getBitePreparation()), current.isFlankUsed());
        }
        if (braced && !current.isFlankUsed() && mayAttack) {
            WorldPosition flank = spearClash.stepTarget(hunter, wolf, facing, true);
            if (flank != null) return scheduleStep(current, wolf, flank, now, true);
        }
        SpearClash.Plan plan = spearClash.plan(hunter.getPosition(), wolf.getPosition());
        if (spearClash.canLaunch(plan, hunter, wolf, facing, braced)
            && (!spearConfig.getProfile().isV2() || !plan.isLunge())) {
            if (!mayAttack) return WolfTurn.ready(current.isFlankUsed(), false);
            long launch = Math.addExact(now, spearConfig.getPreparationQuanta());
            return WolfTurn.preparing(plan, launch, Math.addExact(launch, spearConfig.getFlightQuanta()),
                current.isFlankUsed());
        }
        WorldPosition closer = spearClash.stepTarget(hunter, wolf, facing, false);
        return closer == null ? WolfTurn.ready(current.isFlankUsed(), true)
            : scheduleStep(current, wolf, closer, now, false);
    }

    private WolfTurn constrainContact(WolfTurn turn, long guard) {
        if (!spearConfig.getProfile().isV2() || turn.getPhase() != WolfPhase.PREPARING
            || guard <= turn.getContact()) return turn;
        return turn.isBite() ? WolfTurn.biting(turn.getLeap(), guard, turn.isFlankUsed())
            : WolfTurn.preparing(turn.getLeap(), Math.subtractExact(guard, spearConfig.getFlightQuanta()),
                guard, turn.isFlankUsed());
    }

    private WolfTurn scheduleStep(WolfTurn current, CreaturePatrolState wolf, WorldPosition target,
                                  long now, boolean flank) {
        return WolfTurn.stepping(new WolfTurn.Step(wolf.getPosition(), target, now, flank),
            Math.addExact(now, spearConfig.getWolfStepQuanta()), current.isFlankUsed());
    }

    public TacticalExitResult exitTacticalAvailability() {
        if (state.mode != SceneMode.TACTICAL) return TacticalExitResult.NOT_TACTICAL;
        if (state.hunter.isDefeated()) return TacticalExitResult.HUNTER_DEFEATED;
        ClashTiming clash = state.clash;
        boolean jumpThreat = clash != null && spearClash.canLaunch(clash.wolf.getLeap(), state.hunter,
            state.creature, clash.facing, clash.braced);
        if (jumpThreat || state.creature.canDetect(state.hunter.getPosition()) || canContact(state.hunter, state.creature)) {
            return TacticalExitResult.ACTIVE_THREAT;
        }
        return TacticalExitResult.SUCCESS;
    }

    public TacticalExitResult tryExitTactical() {
        TacticalExitResult result = exitTacticalAvailability();
        if (result == TacticalExitResult.SUCCESS) {
            state = new SceneSnapshot(state.hunter, state.creature, SceneMode.EXPLORATION, state.nowQuanta,
                state.biteTiming, state.lastResolution, false, false,
                state.clash == null ? null : state.clash.afterExit());
        }
        return result;
    }

    /** Проверки и подготовка предшествуют публикации в однопоточной сцене. */
    public TacticalMoveResult tryMoveHunterTo(CellCoordinates target) {
        if (state.mode != SceneMode.TACTICAL) return TacticalMoveResult.NOT_TACTICAL;
        TacticalMoveResult validation = validateMove(target, state.hunter, state.creature);
        if (validation == TacticalMoveResult.SUCCESS) resolve(Kind.MOVE, target, QUANTA_PER_TICK, true);
        return validation;
    }

    private TacticalMoveResult validateMove(CellCoordinates target, HunterState hunter, CreaturePatrolState creature) {
        if (hunter.isDefeated()) return TacticalMoveResult.HUNTER_DEFEATED;
        if (target == null) return TacticalMoveResult.INVALID_INPUT;
        CellCoordinates current = grid.worldToCell(hunter.getPosition());
        if (target.equals(current)) return TacticalMoveResult.SAME_CELL;
        long dx = (long) target.getX() - current.getX();
        long dy = (long) target.getY() - current.getY();
        if (Math.max(Math.abs(dx), Math.abs(dy)) != 1) return TacticalMoveResult.NOT_ADJACENT;
        if (!creature.isDefeated() && target.equals(grid.worldToCell(creature.getPosition()))) return TacticalMoveResult.OCCUPIED;
        WorldPosition center = grid.cellToWorldCenter(target);
        double cellX = Math.floor((center.getX() - grid.getOriginX()) / grid.getCellSize());
        double cellY = Math.floor((center.getY() - grid.getOriginY()) / grid.getCellSize());
        if (!Double.isFinite(center.getX()) || !Double.isFinite(center.getY())
            || cellX != target.getX() || cellY != target.getY()
            || !Double.isFinite(Math.hypot(center.getX() - hunter.getPosition().getX(),
                center.getY() - hunter.getPosition().getY()))) return TacticalMoveResult.INVALID_INPUT;
        if (!geometry.isCirclePositionValid(center, hunter.getRadius())) return TacticalMoveResult.BLOCKED_CENTER;
        if (!geometry.isCirclePathValid(hunter.getPosition(), center, hunter.getRadius(),
            creature.isDefeated() ? null : creature.getPosition(), creature.getRadius())) {
            return TacticalMoveResult.BLOCKED_PATH;
        }
        return TacticalMoveResult.SUCCESS;
    }

    public int getHunterMaxHealth() { return state.hunter.getMaxHealth(); }
    public int getCreatureMaxHealth() { return state.creature.getMaxHealth(); }
    public int getHunterHealth() { return state.hunter.getHealth(); }
    public int getCreatureHealth() { return state.creature.getHealth(); }
    public long getTacticalTimeQuanta() { return state.nowQuanta; }
    public long getTacticalTimeUnits() { return toTacticalUnits(state.nowQuanta); }
    public TacticalAttackResult getLastResolution() { return state.lastResolution; }
    public PrototypeBiteState getBiteState() { return state.biteView(); }
    public SpearClashState getSpearClashState() { return state.clashView(); }

    public TacticalAttackResult previewSpearAction(Kind kind, Facing direction) {
        return spearAction(kind, direction, false);
    }

    public TacticalAttackResult trySpearAction(Kind kind, Facing direction) {
        return spearAction(kind, direction, true);
    }

    private TacticalAttackResult spearAction(Kind kind, Facing direction, boolean publish) {
        long duration = spearActionQuanta(kind, direction);
        if (duration > 0) return resolve(kind, null, direction, duration, publish);
        return new TacticalAttackResult(Outcome.REJECTED, getHunterHealth(), getHunterHealth(),
            getCreatureHealth(), getCreatureHealth(), 0, getBiteState(), getBiteState(), Collections.emptyList(),
            kind, null, 0L, getHunterPosition(), getHunterPosition(), state.mode, state.mode, null, state.nowQuanta);
    }

    public long spearActionQuanta(Kind kind, Facing direction) {
        ClashTiming clash = state.clash;
        if (kind == null || clash == null || state.mode != SceneMode.TACTICAL || state.hunter.isDefeated()) return 0;
        switch (kind) {
            case BRACE: return bracePrice(clash.facing, clash.braced, direction);
            case LOWER_SPEAR: return clash.braced ? spearConfig.getLowerQuanta() : 0;
            case TURN: return direction == null ? 0 : Math.multiplyExact(spearConfig.getTurnQuanta(), clash.facing.stepsTo(direction));
            case WAIT: return spearConfig.getProfile().isV2() && clash.braced && clash.wolf.getDeadline() > state.nowQuanta
                ? spearConfig.getGuardLimitQuanta() : 0;
            default: return 0;
        }
    }

    public CombatIntent describeIntent(Kind kind, Facing direction, CellCoordinates target) {
        long price;
        if (kind == Kind.ATTACK) price = attackAvailability(target) == Outcome.HIT ? 4 : 0;
        else if (kind == Kind.MOVE) price = validateMove(target, state.hunter, state.creature) == TacticalMoveResult.SUCCESS ? 2 : 0;
        else if (kind == Kind.BREAKOUT) {
            if (state.mode != SceneMode.TACTICAL || breakoutRejection(target, state.hunter, state.creature) != null) return null;
            long dx = (long)target.getX() - state.placement.getHunterCell().getX();
            long dy = (long)target.getY() - state.placement.getHunterCell().getY();
            price = (dx * dx + dy * dy == 4 ? 2 : 3) * QUANTA_PER_TICK;
        } else price = spearActionQuanta(kind, direction);
        if (price <= 0) return null;
        long turn = 0;
        if (state.clash != null && (kind == Kind.TURN || kind == Kind.BRACE && spearConfig.getProfile().isV2())) {
            Facing chosen = direction == null ? state.clash.facing : direction;
            turn = Math.multiplyExact(spearConfig.getTurnQuanta(), state.clash.facing.stepsTo(chosen));
            direction = chosen;
        }
        return new CombatIntent(kind, direction, turn, price);
    }

    public CombatObservation getCombatObservation() {
        ClashTiming c = state.clash;
        long now = state.nowQuanta;
        String phase = c == null ? state.biteTiming == null ? "READY"
            : state.biteTiming.phase == Phase.PREPARING ? "BITE" : state.biteTiming.phase.name()
            : c.wolf.getPhase() == WolfPhase.PREPARING && c.wolf.isBite() ? "BITE" : c.wolf.getPhase().name();
        Long until = c == null ? state.biteTiming == null || state.biteTiming == BiteTiming.READY ? null
            : state.biteTiming.deadline : c.wolf.getDeadline() == 0 ? null : c.wolf.getDeadline();
        Long contact = c != null ? c.wolf.getLeap() == null ? null : c.wolf.getContact()
            : "BITE".equals(phase) ? until : null;
        return new CombatObservation(now, state.hunter.getHealth(), state.creature.getHealth(),
            state.hunter.getPosition(), state.creature.getPosition(), c == null ? null : c.facing,
            c != null && c.braced, state.hunter.isDefeated()?"DEFEATED":c!=null && c.braced?"BRACED":"READY",
            null, null, state.creature.isDefeated()?"DEFEATED":phase,
            state.creature.isDefeated()?null:until,
            state.hunter.isDefeated() || state.creature.isDefeated()?null:contact, "");
    }

    private long bracePrice(Facing from, boolean braced, Facing target) {
        if (!spearConfig.getProfile().isV2()) return braced ? 0 : spearConfig.getBraceQuanta();
        Facing destination = target == null ? from : target;
        if (braced && destination == from) return 0;
        return Math.addExact(Math.multiplyExact(spearConfig.getTurnQuanta(), from.stepsTo(destination)),
            spearConfig.getBraceQuanta());
    }

    /** Checks nominally reachable responses without resolving contact or consuming RNG. */
    boolean hasTimelySideResponse(HunterState hunter, CreaturePatrolState creature, Facing facing,
                                  boolean braced, Facing lane, long now, long untilContact) {
        if (untilContact >= QUANTA_PER_TICK) {
            CellCoordinates home = grid.worldToCell(hunter.getPosition());
            for (Facing candidate : Facing.values()) {
                CellCoordinates step = SpearClash.shift(home, candidate.getDx(), candidate.getDy());
                if (step != null && validateMove(step, hunter, creature) == TacticalMoveResult.SUCCESS) return true;
            }
        }
        if (untilContact >= 2 * QUANTA_PER_TICK && canContact(hunter, creature)) return true;
        for (Facing candidate : Facing.values()) {
            if (!spearClash.inSector(candidate, lane)) continue;
            if (spearConfig.getProfile().isV2()) {
                try {
                    long price = bracePrice(facing, braced, candidate);
                    if (price > 0 && price <= untilContact
                        && price <= Long.MAX_VALUE - now) return true;
                } catch (ArithmeticException unrepresentable) {
                    // An unrepresentable command cannot be a timely response.
                }
            } else if (Math.multiplyExact(spearConfig.getTurnQuanta(), facing.stepsTo(candidate))
                + spearConfig.getBraceQuanta() <= untilContact) return true;
        }
        return false;
    }

    public Outcome attackAvailability(CellCoordinates target) {
        if (state.mode != SceneMode.TACTICAL) return Outcome.NOT_TACTICAL;
        HunterState hunter = state.hunter;
        CreaturePatrolState creature = state.creature;
        if (hunter.isDefeated()) return Outcome.HUNTER_DEFEATED;
        if (target == null) return Outcome.INVALID_TARGET;
        if (creature.isDefeated()) return Outcome.TARGET_DEFEATED;
        if (!target.equals(state.placement.getCreatureCell())) return Outcome.INVALID_TARGET;
        if (!adjacent(state.placement.getHunterCell(), target)) return Outcome.OUT_OF_RANGE;
        if (!geometry.hasLineOfSight(hunter.getPosition(), creature.getPosition())) return Outcome.BLOCKED;
        return Outcome.HIT;
    }

    public TacticalAttackResult tryAttackCreature(CellCoordinates target) {
        return attack(target, true);
    }

    /** Использует ровно тот же расчёт, но ничего не публикует. */
    public TacticalAttackResult previewAttackCreature(CellCoordinates target) {
        return attack(target, false);
    }

    private TacticalAttackResult attack(CellCoordinates target, boolean publish) {
        Outcome check = attackAvailability(target);
        if (check != Outcome.HIT) {
            PrototypeBiteState bite = getBiteState();
            return new TacticalAttackResult(check, getHunterHealth(), getHunterHealth(),
                getCreatureHealth(), getCreatureHealth(), 0L, bite, bite, Collections.emptyList(),
                Kind.ATTACK, null, 0L, null, null, null, null, null, state.nowQuanta);
        }
        return resolve(Kind.ATTACK, null, 2 * QUANTA_PER_TICK, publish);
    }

    public TacticalAttackResult tryBreakoutTo(CellCoordinates target) { return breakout(target, true); }

    public TacticalAttackResult previewBreakoutTo(CellCoordinates target) { return breakout(target, false); }

    private RejectionReason breakoutRejection(CellCoordinates target, HunterState hunter, CreaturePatrolState creature) {
        if (hunter.isDefeated()) return RejectionReason.HUNTER_DEFEATED;
        if (target == null) return RejectionReason.INVALID_TARGET;
        WorldPosition end = grid.cellToWorldCenter(target);
        if (!Double.isFinite(end.getX()) || !Double.isFinite(end.getY())
            || Math.floor((end.getX() - grid.getOriginX()) / grid.getCellSize()) != target.getX()
            || Math.floor((end.getY() - grid.getOriginY()) / grid.getCellSize()) != target.getY()
            || !Double.isFinite(Math.hypot(end.getX() - hunter.getPosition().getX(),
                end.getY() - hunter.getPosition().getY()))) return RejectionReason.INVALID_TARGET;
        CellCoordinates current = grid.worldToCell(hunter.getPosition());
        long dx = (long) target.getX() - current.getX();
        long dy = (long) target.getY() - current.getY();
        if (Math.abs(dx) > 4 || Math.abs(dy) > 4 || dx * dx + dy * dy < 4
            || dx * dx + dy * dy > 16) return RejectionReason.INVALID_DISTANCE;
        if (!geometry.isCirclePositionValid(hunter.getPosition(), hunter.getRadius())) return RejectionReason.BLOCKED_START;
        if (!geometry.isCirclePositionValid(end, hunter.getRadius())) return RejectionReason.BLOCKED_CENTER;
        if (!geometry.isCirclePathValid(hunter.getPosition(), end, hunter.getRadius())) return RejectionReason.BLOCKED_PATH;
        if (!creature.isDefeated()) {
            WorldPosition from = hunter.getPosition(), c = creature.getPosition();
            double x = end.getX() - from.getX(), y = end.getY() - from.getY();
            double length = Math.hypot(x, y), ux = x / length, uy = y / length;
            double projection = Math.max(0, Math.min(length,
                (c.getX() - from.getX()) * ux + (c.getY() - from.getY()) * uy));
            if (target.equals(grid.worldToCell(c)) || Math.hypot(c.getX() - from.getX() - ux * projection,
                c.getY() - from.getY() - uy * projection) < hunter.getRadius() + creature.getRadius()) {
                return RejectionReason.OCCUPIED_PATH;
            }
        }
        return null;
    }

    private TacticalAttackResult breakout(CellCoordinates target, boolean publish) {
        RejectionReason rejection = state.mode == SceneMode.TACTICAL
            ? breakoutRejection(target, state.hunter, state.creature) : RejectionReason.NOT_TACTICAL;
        if (rejection != null) {
            PrototypeBiteState bite = getBiteState();
            return new TacticalAttackResult(Outcome.REJECTED,
                getHunterHealth(), getHunterHealth(), getCreatureHealth(), getCreatureHealth(), 0,
                bite, bite, Collections.emptyList(), Kind.BREAKOUT, rejection, 0,
                getHunterPosition(), getHunterPosition(), state.mode, state.mode, null, state.nowQuanta);
        }
        long dx = (long) target.getX() - state.placement.getHunterCell().getX();
        long dy = (long) target.getY() - state.placement.getHunterCell().getY();
        long duration = (dx * dx + dy * dy == 4 ? 2 : 3) * QUANTA_PER_TICK;
        return resolve(Kind.BREAKOUT, target, duration, publish);
    }

    private boolean canContact(HunterState h, CreaturePatrolState c) {
        return !h.isDefeated() && !c.isDefeated()
            && adjacent(grid.worldToCell(h.getPosition()), grid.worldToCell(c.getPosition()))
            && geometry.hasLineOfSight(h.getPosition(), c.getPosition());
    }

    private static boolean adjacent(CellCoordinates a, CellCoordinates b) {
        long dx = (long) a.getX() - b.getX(), dy = (long) a.getY() - b.getY();
        return Math.max(Math.abs(dx), Math.abs(dy)) == 1;
    }

    private TacticalAttackResult resolve(Kind kind, CellCoordinates target, long duration, boolean publish) {
        return resolve(kind, target, null, duration, publish);
    }

    private TacticalAttackResult resolve(Kind kind, CellCoordinates target, Facing direction, long duration,
                                         boolean publish) {
        TacticalTransition transition = CombatTimeline.advanceToBoundary(
            new TacticalTransition(state, kind, target, direction, duration),
            TacticalTransition::atBoundary, TacticalTransition::nextDeadline, TacticalTransition::resolveBatch);
        SceneSnapshot after = transition.finish();
        if (publish) state = after;
        return after.lastResolution;
    }

    private static long toTacticalUnits(long quanta) {
        if (quanta % QUANTA_PER_TICK != 0) {
            throw new IllegalStateException("Expected a whole number of tactical ticks");
        }
        return quanta / QUANTA_PER_TICK;
    }

    private static int toResultUnits(long quanta) {
        return Math.toIntExact(toTacticalUnits(quanta));
    }

    /** Тактический расчёт использует относительные сроки до фактической остановки. */
    private final class TacticalTransition {
        private final SceneSnapshot before;
        private final CombatObservation initialObservation;
        private final Kind kind;
        private final CellCoordinates target;
        private final long duration;
        private final Facing direction;
        private final boolean needsFirstBoundary;
        private final List<Event> events = new ArrayList<>();
        private final List<ClashFact> clashFacts = new ArrayList<>();
        private HunterState hunter;
        private CreaturePatrolState creature;
        private BiteTiming bite;
        private long offset;
        private Outcome strike = Outcome.INTERRUPTED;
        private Facing facing;
        private boolean braced;
        private WolfTurn wolf;
        private long hunterRecovery;
        private long cursor;
        private long contactGuard;
        private boolean interrupted;
        private boolean attackConsumed;
        private final boolean directedBrace;
        private BraceStage braceStage = BraceStage.NONE;
        private long stageDeadline;
        private RejectionReason lateBlock;
        private long guardStart = -1;
        private boolean terminal;
        private boolean flankFinished;
        private boolean leapResolved;
        private boolean guardedApproachFinished;
        private boolean adjacentStepFinished;
        private StopReason stopReason;
        private String observationCause = "";

        private TacticalTransition(SceneSnapshot before, Kind kind, CellCoordinates target, Facing direction,
                                   long duration) {
            this.before = before;
            initialObservation = getCombatObservation();
            this.kind = kind;
            this.target = target;
            directedBrace = kind == Kind.BRACE && before.clash != null && spearConfig.getProfile().isV2();
            this.direction = directedBrace && direction == null ? before.clash.facing : direction;
            if (directedBrace) Math.addExact(before.nowQuanta, duration);
            this.duration = duration;
            if (kind == Kind.WAIT) Math.addExact(before.nowQuanta, duration);
            hunter = kind == Kind.MOVE ? before.hunter.withTacticalPosition(grid.cellToWorldCenter(target)) : before.hunter;
            creature = before.creature;
            bite = before.biteTiming == null ? null : before.biteTiming.rebase(-before.nowQuanta);
            needsFirstBoundary = kind == Kind.BREAKOUT || bite == BiteTiming.READY;
            if (before.clash != null) {
                facing = before.clash.facing;
                wolf = before.clash.wolf;
                cursor = before.clash.cursor;
                contactGuard = before.clash.contactGuard;
                if (kind == Kind.WAIT) {
                    braced = before.clash.braced;
                    guardStart = 0;
                } else {
                    if (before.clash.braced) record(EventType.STANCE_RELEASED);
                    if (directedBrace) {
                        if (facing != this.direction) {
                            braceStage = BraceStage.TURNING;
                            stageDeadline = duration - spearConfig.getBraceQuanta();
                            record(EventType.TURN_STARTED);
                        } else {
                            startBracePreparation(before.nowQuanta);
                        }
                    }
                    if (wolf.getPhase() == WolfPhase.READY) planWolf(before.nowQuanta);
                }
            }
        }

        private boolean atBoundary() {
            if (before.clash == null) return offset == duration || hunter.isDefeated();
            if (terminal) stopReason = StopReason.TERMINAL;
            else if (commandActive() || hunterRecovery > 0) return false;
            else if (guardedApproachFinished) stopReason = StopReason.GUARDED_APPROACH;
            else if (adjacentStepFinished) stopReason = StopReason.SIDE_THREAT;
            else if (!braced) stopReason = StopReason.HUNTER_READY;
            else if (leapResolved && !spearConfig.getProfile().isV2()) stopReason = StopReason.LEAP_RESOLVED;
            else if (flankFinished && newSideThreat()) stopReason = StopReason.SIDE_THREAT;
            else if (wolf.getDeadline() == 0) stopReason = StopReason.NO_ROUTE;
            else if (offset - guardStart >= spearConfig.getGuardLimitQuanta()
                || kind != Kind.WAIT
                    && (wolf.getDeadline() - before.nowQuanta) - guardStart > spearConfig.getGuardLimitQuanta()) {
                stopReason = StopReason.GUARD_LIMIT;
            }
            return stopReason != null;
        }

        private boolean commandActive() {
            return !interrupted && (directedBrace ? braceStage != BraceStage.NONE
                : kind != Kind.WAIT && offset < duration);
        }

        private void startBracePreparation(long now) {
            Math.addExact(now, spearConfig.getBraceQuanta());
            stageDeadline = Math.addExact(offset, spearConfig.getBraceQuanta());
            braceStage = BraceStage.PREPARING;
            record(EventType.BRACE_PREPARATION_STARTED);
        }

        private Long nextDeadline() {
            if (before.clash != null) {
                boolean stageScheduled = commandActive() && braceStage != BraceStage.WAITING_RECOVERY;
                long next = stageScheduled ? (directedBrace ? stageDeadline : duration) : Long.MAX_VALUE;
                if (wolf.getDeadline() != 0) next = Math.min(next, wolf.getDeadline() - before.nowQuanta);
                if (hunterRecovery > 0) next = Math.min(next, hunterRecovery);
                if (kind == Kind.BREAKOUT && commandActive() && offset < QUANTA_PER_TICK) {
                    next = Math.min(next, QUANTA_PER_TICK);
                }
                // Граница осознанного ожидания — срок решения охотника, не событие волка.
                if (kind == Kind.WAIT && offset < duration) next = Math.min(next, duration);
                if (next <= offset || (!stageScheduled && wolf.getDeadline() == 0 && hunterRecovery == 0
                    && !(kind == Kind.WAIT && offset < duration))) {
                    throw new IllegalStateException("Expected a future tactical deadline");
                }
                return next;
            }
            long next = duration;
            if (bite != null && bite.phase != Phase.READY) next = Math.min(next, bite.deadline);
            if (needsFirstBoundary && offset < QUANTA_PER_TICK) next = Math.min(next, QUANTA_PER_TICK);
            return next;
        }

        private TacticalTransition resolveBatch(long next) {
            long now = Math.addExact(before.nowQuanta, next);
            offset = next;
            if (before.clash != null) {
                resolveClashBatch(now);
                return this;
            }

            if (kind == Kind.ATTACK && offset == duration) resolveStrike();
            boolean biteDue = bite != null && bite.deadline == offset;
            if (biteDue) resolveBite();
            if (hunter.isDefeated()) {
                if (kind == Kind.BREAKOUT) record(EventType.BREAKOUT_INTERRUPTED);
                return this;
            }

            boolean firstBoundary = needsFirstBoundary && offset == QUANTA_PER_TICK;
            if (firstBoundary && kind == Kind.BREAKOUT) moveForBreakout();
            if (bite == BiteTiming.READY && (firstBoundary || biteDue) && canContact(hunter, creature)) {
                bite = new BiteTiming(Phase.PREPARING, offset + BITE_PREPARATION);
                record(EventType.PREPARATION_STARTED);
            }
            return this;
        }

        private void resolveClashBatch(long now) {
            flankFinished = false;
            leapResolved = false;
            boolean interceptOnStrikeDeadline = kind == Kind.ATTACK && !interrupted
                && !attackConsumed && offset == duration && wolf.getPhase() == WolfPhase.IN_FLIGHT
                && wolf.getDeadline() == now && spearClash.bodyFirst(wolf.getLeap(), hunter, creature, facing, braced);
            if (directedBrace) {
                if (braceStage == BraceStage.TURNING && offset == stageDeadline) {
                    facing = direction;
                    braceStage = BraceStage.WAITING_RECOVERY;
                    record(EventType.TURN_COMPLETED);
                } else if (braceStage == BraceStage.PREPARING && offset == stageDeadline) {
                    braceStage = BraceStage.NONE;
                    completeHunterCommand();
                }
            } else if (!interrupted && offset == duration && !interceptOnStrikeDeadline) completeHunterCommand();
            if (terminal) return;

            boolean blockedStep = false;
            if (wolf.getDeadline() == now) {
                switch (wolf.getPhase()) {
                    case STEPPING: blockedStep = !finishWolfStep(); break;
                    case PREPARING:
                        if (wolf.isBite()) resolveSpearBite(now);
                        else { wolf = wolf.launch(); record(EventType.LEAP_LAUNCHED); }
                        break;
                    case IN_FLIGHT: resolveLeap(now); break;
                    default: break;
                }
            }
            if (interceptOnStrikeDeadline && !attackConsumed && !terminal) completeHunterCommand();
            if (terminal) return;

            if (kind == Kind.BREAKOUT && offset == QUANTA_PER_TICK && !interrupted) {
                lateBlock = breakoutRejection(target, hunter, creature);
                if (lateBlock == null) applyBreakoutMove();
                else {
                    interrupted = true;
                    record(EventType.BREAKOUT_BLOCKED);
                }
            }
            if (hunterRecovery > 0 && hunterRecovery == offset) {
                hunterRecovery = 0;
                record(EventType.HUNTER_RECOVERY_ENDED);
            }
            if (wolf.getPhase() == WolfPhase.RECOVERING && wolf.getDeadline() == now) {
                wolf = WolfTurn.ready(false, false);
                record(EventType.WOLF_RECOVERY_ENDED);
            }
            if (kind == Kind.BREAKOUT && !interrupted && breakoutReady()
                && breakoutEndSafe(creature.canDetect(hunter.getPosition()))) {
                terminal = true;
                return;
            }
            if (braceStage == BraceStage.WAITING_RECOVERY) {
                if (hunterRecovery == 0) startBracePreparation(now);
                else if (offset == stageDeadline) record(EventType.BRACE_WAITING_RECOVERY);
            }
            if (!blockedStep && wolf.getPhase() == WolfPhase.READY) planWolf(now);
        }

        private void completeHunterCommand() {
            switch (kind) {
                case ATTACK:
                    if (attackConsumed) break;
                    resolveStrike();
                    if (creature.isDefeated()) {
                        boolean cancelled = wolf.getLeap() != null;
                        wolf = WolfTurn.ready(false, false);
                        terminal = true;
                        if (cancelled) record(EventType.LEAP_CANCELLED);
                    }
                    break;
                case TURN: facing = direction; record(EventType.TURN_COMPLETED); break;
                case BRACE: braced = true; guardStart = offset; record(EventType.BRACE_READY); break;
                case LOWER_SPEAR: record(EventType.SPEAR_LOWERED); break;
                default: break;
            }
        }

        private void planWolf(long now) {
            if (creature.isDefeated() || hunter.isDefeated()) return;
            WolfTurn previous = wolf;
            wolf = chooseWolfTurn(previous, hunter, creature, facing, braced, spearConfig.getProfile().isV2() || hunterRecovery == 0, now);
            wolf = constrainContact(wolf, contactGuard);
            switch (wolf.getPhase()) {
                case STEPPING:
                    record(wolf.getStep().isFlank() ? EventType.WOLF_FLANK_STARTED : EventType.WOLF_STEP_STARTED);
                    break;
                case PREPARING: record(wolf.isBite() ? EventType.BITE_PREPARATION_STARTED : EventType.LEAP_PREPARATION_STARTED); break;
                case READY:
                    if (wolf.isNoRoute() && !previous.isNoRoute()) record(EventType.WOLF_NO_ROUTE);
                    break;
                default: break;
            }
        }

        private boolean finishWolfStep() {
            WolfTurn.Step step = wolf.getStep();
            wolf = WolfTurn.ready(wolf.isFlankUsed(), false);
            if (!spearClash.canStep(step.getFrom(), step.getTo(), hunter, creature)) {
                record(EventType.WOLF_STEP_BLOCKED);
                return false;
            }
            if (spearConfig.getProfile().isV2() && braced
                && spearClash.guardedApproach(step.getFrom(), step.getTo(), hunter, facing)) {
                resolveGuardedApproach(step);
                return true;
            }
            creature = creature.withTacticalPosition(step.getTo());
            flankFinished = step.isFlank();
            adjacentStepFinished = spearConfig.getProfile().isV2()
                && !adjacent(grid.worldToCell(hunter.getPosition()), grid.worldToCell(step.getFrom()))
                && canContact(hunter, creature);
            recordClashFact(EventType.WOLF_MOVED, step.getStart() - before.nowQuanta,
                Arrays.asList(step.getFrom(), step.getTo()), null, 0, 0);
            return true;
        }

        private void resolveGuardedApproach(WolfTurn.Step step) {
            SpearClashState.Result result = SpearClashState.Result.valueOf(WeightedOutcomeResolver.resolve(
                spearConfig.getProfile().getGuardedApproachWeights(), () -> {
                    double sample = clashSample.applyAsDouble(cursor);
                    cursor = Math.incrementExact(cursor);
                    return sample;
                }));
            Consequence consequence = spearConfig.getProfile().guardedApproachConsequence(result);
            if (result != SpearClashState.Result.APPROACH_HELD) {
                creature = creature.withTacticalPosition(step.getTo());
                braced = false;
            }
            hunter = hunter.withDamage(consequence.getHunterDamage());
            creature = creature.withDamage(consequence.getWolfDamage());
            guardedApproachFinished = true;
            List<WorldPosition> route = result == SpearClashState.Result.APPROACH_HELD
                ? Collections.singletonList(step.getFrom()) : Arrays.asList(step.getFrom(), step.getTo());
            recordClashFact(EventType.GUARDED_APPROACH_CONTACT, step.getStart() - before.nowQuanta,
                route, result, 0, consequence.getWolfRecovery(), 0, step.getTo());
            if (hunter.isDefeated() || creature.isDefeated()) {
                terminal = true;
                return;
            }
            wolf = WolfTurn.recovering(Math.addExact(Math.addExact(before.nowQuanta, offset),
                consequence.getWolfRecovery()), wolf.isFlankUsed());
            record(EventType.WOLF_RECOVERY_STARTED);
        }

        private boolean newSideThreat() {
            SpearClash.Plan plan = wolf.getLeap();
            if (wolf.getPhase() != WolfPhase.PREPARING || wolf.isBite() || plan.isLunge() || spearClash.inSector(facing, plan.getLane())) {
                return false;
            }
            return hasTimelySideResponse(hunter, creature, facing, braced, plan.getLane(),
                Math.addExact(before.nowQuanta, offset), wolf.getContact() - before.nowQuanta - offset);
        }

        private void resolveLeap(long now) {
            SpearClash.Impact impact = spearClash.resolve(wolf.getLeap(), hunter, creature, facing, braced,
                kind == Kind.ATTACK && !interrupted && !attackConsumed && offset <= duration,
                spearConfig.getWeights(), () -> {
                    double sample = clashSample.applyAsDouble(cursor);
                    cursor = Math.incrementExact(cursor);
                    return sample;
                });
            leapResolved = true;
            Consequence consequence = spearConfig.getProfile().consequence(impact.getResult());
            creature = creature.withTacticalPosition(SpearClash.last(impact.getPath())).withDamage(consequence.getWolfDamage());
            hunter = hunter.withDamage(consequence.getHunterDamage());
            SpearClashState.Result result = impact.getResult();
            boolean interception = result == SpearClashState.Result.INTERCEPT_SUCCESS
                || result == SpearClashState.Result.INTERCEPT_TRADE
                || result == SpearClashState.Result.INTERCEPT_FAILED;
            if (interception) {
                attackConsumed = true;
                strike = Outcome.valueOf(result.name());
            }
            EventType contactType;
            switch (result) {
                case MISS: contactType = EventType.LEAP_MISSED; break;
                case BLOCKED: contactType = EventType.LEAP_BLOCKED; break;
                default: braced = false; contactType = EventType.LEAP_CONTACT; break;
            }
            if (!hunter.isDefeated() && !creature.isDefeated()) {
                if (consequence.getHunterRecovery() > 0) {
                    Math.addExact(now, consequence.getHunterRecovery());
                    hunterRecovery = Math.max(hunterRecovery,
                        Math.addExact(offset, consequence.getHunterRecovery()));
                }
                if (spearConfig.getProfile().isV2() && (interception || consequence.getHunterRecovery() > 0)) {
                    long readyAt = Math.max(hunterRecovery, interception ? duration : offset);
                    contactGuard = Math.max(contactGuard, Math.addExact(
                        Math.addExact(before.nowQuanta, readyAt), spearConfig.getProfile().getWarning()));
                }
            }
            recordClashFact(contactType, offset - spearConfig.getFlightQuanta(), impact.getPath(), result,
                consequence.getHunterRecovery(), consequence.getWolfRecovery(), impact.getContactIndex());
            if (interception) record(EventType.ATTACK_CONSUMED);
            if (result == SpearClashState.Result.HIT
                || result == SpearClashState.Result.UNPROTECTED_BODY_CONTACT) interruptOnHit(false);
            if (hunter.isDefeated() || creature.isDefeated()) {
                terminal = true;
                wolf = WolfTurn.ready(false, false);
                return;
            }
            if (consequence.getHunterRecovery() > 0) record(EventType.HUNTER_RECOVERY_STARTED);
            wolf = WolfTurn.recovering(Math.addExact(now, consequence.getWolfRecovery()), wolf.isFlankUsed());
            record(EventType.WOLF_RECOVERY_STARTED);
        }

        private void resolveSpearBite(long now) {
            SpearClash.Plan plan = wolf.getLeap();
            boolean hit = canContact(hunter, creature) && creature.getPosition().equals(plan.getStart())
                && hunter.getPosition().equals(plan.getTarget());
            Consequence consequence = spearConfig.getProfile().bite(hit);
            hunter = hunter.withDamage(consequence.getHunterDamage());
            creature = creature.withDamage(consequence.getWolfDamage());
            leapResolved = true;
            if (hit) braced = false;
            recordClashFact(hit ? EventType.BITE : EventType.BITE_MISS, offset,
                Collections.singletonList(creature.getPosition()), hit ? SpearClashState.Result.HIT : SpearClashState.Result.MISS,
                consequence.getHunterRecovery(), consequence.getWolfRecovery());
            if (hit) interruptOnHit(true);
            if (hunter.isDefeated() || creature.isDefeated()) {
                terminal = true;
                wolf = WolfTurn.ready(false, false);
                return;
            }
            if (consequence.getHunterRecovery() > 0) {
                Math.addExact(now, consequence.getHunterRecovery());
                hunterRecovery = Math.max(hunterRecovery, Math.addExact(offset, consequence.getHunterRecovery()));
                contactGuard = Math.addExact(Math.addExact(before.nowQuanta, hunterRecovery), spearConfig.getProfile().getWarning());
                record(EventType.HUNTER_RECOVERY_STARTED);
            }
            wolf = WolfTurn.recovering(Math.addExact(now, consequence.getWolfRecovery()), wolf.isFlankUsed());
            record(EventType.WOLF_RECOVERY_STARTED);
        }

        private void interruptOnHit(boolean ordinaryBite) {
            if (!commandActive()) return;
            boolean survives = spearConfig.getProfile().isV2() && !hunter.isDefeated()
                && (kind == Kind.TURN || braceStage == BraceStage.TURNING
                    || braceStage == BraceStage.WAITING_RECOVERY
                    || ordinaryBite && (kind == Kind.ATTACK || kind == Kind.BREAKOUT));
            if (survives) return;
            interrupted = true;
            observationCause = (ordinaryBite ? "BITE" : "LEAP_CONTACT/HIT")
                + (hunter.isDefeated() ? " / смерть" : "") + " / " + braceStage;
            record(kind == Kind.BREAKOUT ? EventType.BREAKOUT_INTERRUPTED : EventType.ACTION_INTERRUPTED);
            braceStage = BraceStage.NONE;
        }

        private void resolveStrike() {
            // Удар нацелен на единственного участника-противника, а не на исходную клетку.
            if (!canContact(hunter, creature)) {
                strike = Outcome.MISS;
                record(EventType.ATTACK_MISS);
                return;
            }
            creature = creature.withDamage(1);
            strike = Outcome.HIT;
            record(EventType.HIT);
            if (creature.isDefeated()) bite = null;
        }

        private void resolveBite() {
            if (bite.phase == Phase.PREPARING) {
                boolean hit = canContact(hunter, creature);
                if (hit) hunter = hunter.withDamage(1);
                record(hit ? EventType.BITE : EventType.BITE_MISS);
                bite = new BiteTiming(Phase.RECOVERING, offset + BITE_RECOVERY);
                record(EventType.RECOVERY_STARTED);
            } else {
                bite = BiteTiming.READY;
                record(EventType.RECOVERY_ENDED);
            }
        }

        private void moveForBreakout() {
            RejectionReason rejection = breakoutRejection(target, hunter, creature);
            if (rejection != null) {
                throw new IllegalStateException("Validated breakout path became invalid: " + rejection);
            }
            applyBreakoutMove();
        }

        private void applyBreakoutMove() {
            hunter = hunter.withTacticalPosition(grid.cellToWorldCenter(target));
            record(EventType.BREAKOUT_MOVED);
        }

        private void record(EventType type) {
            if (before.clash == null) events.add(new Event(type, offset, observation()));
            else recordClashFact(type, offset, Collections.emptyList(), null, 0, 0);
        }

        private void recordClashFact(EventType type, long motionStart, List<WorldPosition> route,
                                     SpearClashState.Result contact, long hunterDuration, long wolfDuration) {
            recordClashFact(type, motionStart, route, contact, hunterDuration, wolfDuration,
                Math.max(0, route.size() - 1));
        }

        private void recordClashFact(EventType type, long motionStart, List<WorldPosition> route,
                                     SpearClashState.Result contact, long hunterDuration, long wolfDuration,
                                     int contactIndex) {
            recordClashFact(type, motionStart, route, contact, hunterDuration, wolfDuration, contactIndex, null);
        }

        private void recordClashFact(EventType type, long motionStart, List<WorldPosition> route,
                                     SpearClashState.Result contact, long hunterDuration, long wolfDuration,
                                     int contactIndex, WorldPosition attemptedStepTarget) {
            if (offset > 0) events.add(new Event(type, offset));
            long now = Math.addExact(before.nowQuanta, offset);
            int previousHunter = clashFacts.isEmpty() ? before.hunter.getHealth()
                : clashFacts.get(clashFacts.size() - 1).getHunterHealth();
            int previousWolf = clashFacts.isEmpty() ? before.creature.getHealth()
                : clashFacts.get(clashFacts.size() - 1).getWolfHealth();
            clashFacts.add(new ClashFact(type, offset, clashTiming().view(now, Math.max(0, hunterRecovery - offset), spearConfig.getProfile().getId()),
                motionStart, route, contact, hunterDuration, wolfDuration, contactIndex,
                hunter.getHealth(), creature.getHealth(), braceStage, observation(),
                previousHunter - hunter.getHealth(), previousWolf - creature.getHealth(), attemptedStepTarget));
        }

        private Long observedAt(long relative) {
            if (relative < offset || relative > Long.MAX_VALUE - before.nowQuanta) return null;
            return before.nowQuanta + relative;
        }

        private CombatObservation observation() {
            long now = Math.addExact(before.nowQuanta, offset);
            boolean dead = hunter.isDefeated();
            String hPhase = dead ? "DEFEATED" : braceStage != BraceStage.NONE ? braceStage.name()
                : attackConsumed && offset < duration ? "ATTACK_SPENT"
                : hunterRecovery > offset && (attackConsumed || offset >= duration) ? "RECOVERING"
                : !interrupted && offset < duration ? kind.name() : braced ? "BRACED" : "READY";
            Long hUntil = dead || interrupted ? null : braceStage == BraceStage.WAITING_RECOVERY
                ? observedAt(hunterRecovery) : braceStage != BraceStage.NONE ? observedAt(stageDeadline)
                : offset < duration ? observedAt(duration) : braced && guardStart >= 0
                    && guardStart <= Long.MAX_VALUE - spearConfig.getGuardLimitQuanta()
                    ? observedAt(guardStart + spearConfig.getGuardLimitQuanta()) : null;
            String wPhase = creature.isDefeated() ? "DEFEATED" : wolf == null
                ? bite == null ? "READY" : bite.phase == Phase.PREPARING ? "BITE" : bite.phase.name()
                : wolf.getPhase() == WolfPhase.PREPARING && wolf.isBite() ? "BITE" : wolf.getPhase().name();
            Long wUntil = creature.isDefeated() ? null : wolf == null
                ? bite == null || bite == BiteTiming.READY ? null : observedAt(bite.deadline)
                : wolf.getDeadline() == 0 ? null : wolf.getDeadline();
            Long contact = dead || creature.isDefeated() ? null : wolf == null
                ? bite != null && bite.phase == Phase.PREPARING ? wUntil : null
                : wolf.getLeap() == null ? null : wolf.getContact();
            return new CombatObservation(now, hunter.getHealth(), creature.getHealth(), hunter.getPosition(),
                creature.getPosition(), facing, braced, hPhase, hUntil,
                !dead && hunterRecovery > offset ? observedAt(hunterRecovery) : null, wPhase, wUntil, contact,
                observationCause);
        }

        private ClashTiming clashTiming() {
            return new ClashTiming(facing, braced, wolf, cursor, contactGuard);
        }

        private boolean breakoutEndSafe(boolean endpointDetected) {
            return !canEngage(hunter, creature, endpointDetected) && !canContact(hunter, creature);
        }

        private boolean breakoutReady() {
            return before.clash != null && spearConfig.getProfile().isV2()
                ? !commandActive() && hunterRecovery == 0 : offset == duration;
        }

        private SceneSnapshot finish() {
            SceneMode mode = before.mode;
            boolean detected = before.detected;
            boolean engaged = before.engaged;
            Outcome outcome = kind == Kind.ATTACK ? strike : interrupted ? Outcome.INTERRUPTED : Outcome.MOVE;
            boolean victory = !hunter.isDefeated() && creature.isDefeated()
                && (strike == Outcome.HIT || leapResolved || guardedApproachFinished);
            if (kind == Kind.BREAKOUT) {
                if (hunter.isDefeated() || interrupted) {
                    outcome = Outcome.INTERRUPTED;
                } else {
                    boolean endpointDetected = creature.canDetect(hunter.getPosition());
                    boolean safe = (before.clash == null || !spearConfig.getProfile().isV2() || breakoutReady())
                        && breakoutEndSafe(endpointDetected);
                    outcome = safe ? Outcome.ESCAPED : Outcome.MOVED_STILL_TACTICAL;
                    if (safe) detected = endpointDetected;
                }
            }
            if (victory || outcome == Outcome.ESCAPED) {
                mode = SceneMode.EXPLORATION;
                if (victory) detected = false;
                engaged = false;
                if (wolf != null) {
                    boolean cancelled = wolf.getLeap() != null;
                    wolf = wolf.afterExit();
                    braced = false;
                    if (cancelled) record(EventType.LEAP_CANCELLED);
                }
                record(EventType.TACTICAL_EXITED);
            }

            long now = Math.addExact(before.nowQuanta, offset);
            // При поражении охотника остаток фазы остаётся фактом результата, без будущего дедлайна.
            BiteTiming scheduled = bite == null || hunter.isDefeated() ? null : bite.rebase(before.nowQuanta);
            ClashTiming clash = before.clash == null ? null : clashTiming();
            ClashFacts facts = clash == null ? null : new ClashFacts(before.clashView(), clash.view(now, 0, spearConfig.getProfile().getId()),
                before.creature.getPosition(), creature.getPosition(), clashFacts, stopReason,
                directedBrace ? direction : null);
            TacticalAttackResult result = new TacticalAttackResult(outcome,
                before.hunter.getHealth(), hunter.getHealth(), before.creature.getHealth(), creature.getHealth(),
                offset, before.biteView(), bite == null ? null : bite.viewAt(offset), events,
                kind, lateBlock, duration, before.hunter.getPosition(), hunter.getPosition(),
                before.mode, mode, facts, before.nowQuanta, initialObservation);
            return new SceneSnapshot(hunter, creature, mode, now, scheduled, result, detected, engaged, clash);
        }
    }

    private static final class BiteTiming {
        private static final BiteTiming READY = new BiteTiming(Phase.READY, 0);

        private final Phase phase;
        private final long deadline;

        private BiteTiming(Phase phase, long deadline) {
            this.phase = phase;
            this.deadline = deadline;
        }

        private BiteTiming rebase(long origin) {
            return phase == Phase.READY ? this : new BiteTiming(phase, Math.addExact(origin, deadline));
        }

        private PrototypeBiteState viewAt(long now) {
            return new PrototypeBiteState(phase, phase == Phase.READY ? 0 : toResultUnits(deadline - now));
        }
    }

    @Value
    private static class ClashTiming {
        Facing facing;
        boolean braced;
        WolfTurn wolf;
        long cursor;
        long contactGuard;

        ClashTiming withWolf(WolfTurn replacement) {
            return new ClashTiming(facing, braced, replacement, cursor, contactGuard);
        }

        ClashTiming afterExit() {
            return new ClashTiming(facing, false, wolf.afterExit(), cursor, contactGuard);
        }

        SpearClashState view(long now, long hunterRemaining, ru.darvell.game.hhg.domain.tactical.SpearCombatProfile.Id profile) {
            return new SpearClashState(facing, braced, hunterRemaining, wolf.getPhase(),
                wolf.getDeadline() == 0 ? 0 : Math.max(0, wolf.getDeadline() - now),
                wolf.getLeap() == null ? null : wolf.getLeap().getTarget(),
                wolf.getStep() == null ? null : wolf.getStep().getTo(), wolf.isFlankUsed(), wolf.isNoRoute(), cursor, wolf.isBite(), contactGuard, profile);
        }
    }

    private final class SceneSnapshot {
        private final HunterState hunter;
        private final CreaturePatrolState creature;
        private final SceneMode mode;
        private final TacticalPlacement placement;
        private final long nowQuanta;
        private final BiteTiming biteTiming;
        private final TacticalAttackResult lastResolution;
        private final boolean detected;
        private final boolean engaged;
        private final ClashTiming clash;

        private SceneSnapshot(HunterState hunter, CreaturePatrolState creature, SceneMode mode,
                              long nowQuanta, BiteTiming biteTiming, TacticalAttackResult lastResolution,
                              boolean detected, boolean engaged, ClashTiming clash) {
            this.hunter = hunter;
            this.creature = creature;
            this.mode = mode;
            this.nowQuanta = nowQuanta;
            this.biteTiming = biteTiming;
            this.lastResolution = lastResolution;
            this.detected = detected;
            this.engaged = engaged;
            this.clash = clash;
            this.placement = mode == SceneMode.TACTICAL ? placementFromPositions() : null;
        }

        private TacticalPlacement placementFromPositions() {
            CellCoordinates hunterCell = grid.worldToCell(hunter.getPosition());
            return creature.isDefeated() ? TacticalPlacement.hunterOnly(hunterCell)
                : new TacticalPlacement(hunterCell, grid.worldToCell(creature.getPosition()));
        }

        private SpearClashState clashView() { return clash == null ? null : clash.view(nowQuanta, 0, spearConfig.getProfile().getId()); }

        private PrototypeBiteState biteView() {
            if (biteTiming != null) return biteTiming.viewAt(nowQuanta);
            return hunter.isDefeated() && lastResolution != null ? lastResolution.getBiteAfter() : null;
        }
    }

    public SceneMode getMode() { return state.mode; }
    public TacticalPlacement getPlacement() { return state.placement; }
    public WorldPosition getHunterPosition() { return state.hunter.getPosition(); }
    public WorldPosition getCreaturePosition() { return state.creature.getPosition(); }
    public double getHunterRadius() { return state.hunter.getRadius(); }
    public double getCreatureRadius() { return state.creature.getRadius(); }
    public WorldPosition getHunterBeforeEntry() { return hunterBeforeEntry; }
    public WorldPosition getCreatureBeforeEntry() { return creatureBeforeEntry; }
    public Behavior getCreatureBehavior() { return state.creature.getBehavior(); }
    public double getCreatureSearchRemaining() { return state.creature.getSearchRemaining(); }
    public boolean isCreatureReturnBlocked() { return state.creature.isReturnBlocked(); }
    public boolean isCreatureAlerted() { return state.creature.isAlerted(); }
    public WorldPosition getLastSeenHunterPosition() { return state.creature.getLastSeenHunterPosition(); }
}
