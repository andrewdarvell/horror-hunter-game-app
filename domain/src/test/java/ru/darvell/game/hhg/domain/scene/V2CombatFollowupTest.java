package ru.darvell.game.hhg.domain.scene;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.tactical.*;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.*;
import ru.darvell.game.hhg.domain.world.*;

import static org.junit.jupiter.api.Assertions.*;
import static ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.EventType.*;

class V2CombatFollowupTest {
    private static final TacticalGrid GRID = new TacticalGrid(-.5, -.5, 1);
    private static final CreatureBehaviorConfig BEHAVIOR = new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10);

    private WorldSceneState scene(WorldPosition wolf, int health, long now, WolfTurn turn, StaticAabb... walls) {
        return scene(SpearClashConfig.v2(Facing.E, 3), at(0, 0), wolf, health, now, turn, walls);
    }

    private WorldSceneState scene(SpearClashConfig config, WorldPosition hunter, WorldPosition wolf,
                                  int health, long now, WolfTurn turn, StaticAabb... walls) {
        WorldGeometry geometry = new WorldGeometry(Arrays.asList(walls));
        int hunterMax = config.getProfile().isV2() ? 6 : 4;
        int wolfMax = config.getProfile().isV2() ? 4 : 2;
        WorldSceneState scene = new WorldSceneState(new HunterState(hunter, 1, .4, hunterMax).withDamage(hunterMax - health),
            new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)), BEHAVIOR, .4, geometry, wolfMax),
            GRID, geometry, config, now, null, turn);
        assertEquals(TacticalEntryResult.Outcome.SUCCESS, scene.enterTactical());
        return scene;
    }

    private WolfTurn bite(WorldPosition wolf, WorldPosition target, long at) {
        SpearClash geometry = new SpearClash(GRID, WorldGeometry.empty(), SpearClashConfig.v2(Facing.E, 3));
        return WolfTurn.biting(geometry.plan(target, wolf), at, false);
    }

    private static WorldPosition at(int x, int y) { return new WorldPosition(x, y); }
    private static CellCoordinates cell(int x, int y) { return new CellCoordinates(x, y); }
    private static List<Long> times(TacticalAttackResult result, EventType event) {
        return result.getClash().getTimeline().stream().filter(f -> f.getType() == event)
            .map(ClashFact::getOffset).collect(Collectors.toList());
    }

    private static void samePreview(TacticalAttackResult preview, TacticalAttackResult result) {
        assertEquals(preview.getClash(), result.getClash());
        assertEquals(preview.getEndQuanta(), result.getEndQuanta());
        assertEquals(preview.getOutcome(), result.getOutcome());
        assertEquals(preview.getPositionAfter(), result.getPositionAfter());
        assertEquals(preview.getHunterAfter(), result.getHunterAfter());
        assertEquals(preview.getCreatureAfter(), result.getCreatureAfter());
    }

    @Test
    void f01f02TurnKeepsFacingUntilItsOriginalDeadlineIncludingShiftedTime() {
        for (long start : new long[]{0, 100}) {
            WorldSceneState scene = scene(at(1, 0), 6, start, WolfTurn.ready(false, false));
            TacticalAttackResult preview = scene.previewSpearAction(Kind.TURN, Facing.N);
            TacticalAttackResult result = scene.trySpearAction(Kind.TURN, Facing.N);
            samePreview(preview, result);
            assertEquals(start + 6, result.getEndQuanta());
            assertEquals(Arrays.asList(1L, 4L), times(result, BITE));
            assertEquals(Arrays.asList(4L), times(result, TURN_COMPLETED));
            List<ClashFact> facts = result.getClash().getTimeline();
            ClashFact firstBite = facts.stream().filter(f -> f.getType() == BITE).findFirst().get();
            assertEquals(Facing.E, firstBite.getState().getFacing());
            int turnIndex = facts.indexOf(facts.stream().filter(f -> f.getType() == TURN_COMPLETED).findFirst().get());
            assertTrue(turnIndex < facts.lastIndexOf(facts.stream().filter(f -> f.getType() == BITE).reduce((a, b) -> b).get()));
            assertEquals(Facing.N, scene.getSpearClashState().getFacing());
            assertEquals(4, scene.getHunterHealth());
            assertEquals(0, scene.getSpearClashState().getHunterRecovery());
        }
    }

    @Test
    void f03f04BreakoutChecksContactAtOriginThenMovesAndPaysItsFullPrice() {
        for (long contact : new long[]{1, 2}) {
            WorldSceneState scene = scene(at(1, 1), 6, 0, bite(at(1, 1), at(0, 0), contact));
            TacticalAttackResult preview = scene.previewBreakoutTo(cell(0, -2));
            TacticalAttackResult result = scene.tryBreakoutTo(cell(0, -2));
            samePreview(preview, result);
            assertEquals(Arrays.asList(contact), times(result, BITE));
            assertEquals(Arrays.asList(2L), times(result, BREAKOUT_MOVED));
            assertTrue(times(result, BREAKOUT_INTERRUPTED).isEmpty());
            assertEquals(at(0, -2), scene.getHunterPosition());
            assertEquals(4, result.getEndQuanta());
            assertEquals(4, result.getPlannedDurationQuanta());
            assertEquals(5, scene.getHunterHealth());
            assertEquals(0, scene.getSpearClashState().getHunterRecovery());
            assertEquals(Outcome.ESCAPED, result.getOutcome());
            assertEquals(SceneMode.EXPLORATION, scene.getMode());
        }
    }

    @Test
    void f05DeathCancelsOnlyFutureEffectsIncludingARepeatedBite() {
        for (Kind kind : new Kind[]{Kind.TURN, Kind.BREAKOUT}) {
            WorldSceneState scene = scene(at(1, 1), 1, 0, bite(at(1, 1), at(0, 0), 2));
            TacticalAttackResult result = kind == Kind.TURN ? scene.trySpearAction(kind, Facing.W)
                : scene.tryBreakoutTo(cell(0, -2));
            assertEquals(2, result.getEndQuanta());
            assertEquals(0, scene.getHunterHealth());
            assertEquals(at(0, 0), scene.getHunterPosition());
            assertTrue(times(result, TURN_COMPLETED).isEmpty());
            assertTrue(times(result, BREAKOUT_MOVED).isEmpty());
            assertEquals(Arrays.asList(2L), times(result, kind == Kind.TURN ? ACTION_INTERRUPTED : BREAKOUT_INTERRUPTED));
            assertEquals(SpearClashState.StopReason.TERMINAL, result.getClash().getStopReason());
        }
        WorldSceneState repeated = scene(at(1, 0), 2, 0, WolfTurn.ready(false, false));
        TacticalAttackResult result = repeated.trySpearAction(Kind.TURN, Facing.W);
        assertEquals(4, result.getEndQuanta());
        assertEquals(Arrays.asList(1L, 4L), times(result, BITE));
        assertEquals(Arrays.asList(4L), times(result, ACTION_INTERRUPTED));
        assertTrue(times(result, TURN_COMPLETED).isEmpty());
    }

    @Test
    void f05LethalContactOnCompletedTurnOrAfterBreakoutDoesNotUndoItsEffect() {
        WorldSceneState turn = scene(at(1, 0), 1, 0, bite(at(1, 0), at(0, 0), 2));
        TacticalAttackResult turned = turn.trySpearAction(Kind.TURN, Facing.NE);
        assertEquals(Arrays.asList(2L), times(turned, TURN_COMPLETED));
        assertEquals(Facing.NE, turn.getSpearClashState().getFacing());
        assertTrue(times(turned, ACTION_INTERRUPTED).isEmpty());
        WorldSceneState moved = scene(at(1, -2), 1, 0, bite(at(1, -2), at(0, -2), 4));
        TacticalAttackResult result = moved.tryBreakoutTo(cell(0, -2));
        assertEquals(Arrays.asList(2L), times(result, BREAKOUT_MOVED));
        assertEquals(at(0, -2), moved.getHunterPosition());
        assertEquals(0, moved.getHunterHealth());
        assertEquals(SceneMode.TACTICAL, moved.getMode());
        assertEquals(SpearClashState.StopReason.TERMINAL, result.getClash().getStopReason());
    }

    @Test
    void f06ExitReentryKeepsDamageClockProfileAndGuardWithoutRevivingCancelledPlan() {
        WorldSceneState scene = scene(at(1, 1), 6, 0, WolfTurn.ready(false, false));
        assertEquals(TacticalExitResult.ACTIVE_THREAT, scene.tryExitTactical());
        TacticalAttackResult result = scene.tryBreakoutTo(cell(0, -2));
        assertEquals(Outcome.ESCAPED, result.getOutcome());
        long guard = scene.getSpearClashState().getContactGuard();
        scene.update(0, 0, .1, false);
        assertEquals(TacticalEntryResult.Outcome.SUCCESS, scene.enterTactical());
        assertEquals(4, scene.getTacticalTimeQuanta());
        assertEquals(5, scene.getHunterHealth());
        assertEquals(guard, scene.getSpearClashState().getContactGuard());
        assertEquals(0, scene.getSpearClashState().getRandomCursor());
        assertFalse(scene.getSpearClashState().isBite());
        assertEquals(result.getClash().getAfter().getProfile(), scene.getSpearClashState().getProfile());
    }

    @Test
    void f07RecoveryOutlivingBreakoutDelaysDecisionAndRechecksEndpointSafety() {
        WorldSceneState scene = scene(at(1, -2), 6, 0, bite(at(1, -2), at(0, -2), 4));
        TacticalAttackResult preview = scene.previewBreakoutTo(cell(0, -2));
        TacticalAttackResult result = scene.tryBreakoutTo(cell(0, -2));
        samePreview(preview, result);
        assertEquals(Arrays.asList(2L), times(result, BREAKOUT_MOVED));
        assertEquals(Arrays.asList(4L), times(result, BITE));
        assertEquals(Arrays.asList(6L), times(result, HUNTER_RECOVERY_ENDED));
        assertEquals(6, result.getEndQuanta());
        assertEquals(4, result.getPlannedDurationQuanta());
        assertEquals(SceneMode.TACTICAL, scene.getMode());
        assertEquals(Outcome.MOVED_STILL_TACTICAL, result.getOutcome());
        assertEquals(5, scene.getHunterHealth());
        assertEquals(1, scene.getSpearClashState().getWolfRemaining());
    }

    @Test
    void f08LateBodyBlocksFullBreakoutPathAndStaticWallRejectsBeforeTime() {
        WorldSceneState scene = scene(at(1, 1), 6, 0,
            WolfTurn.stepping(new WolfTurn.Step(at(1, 1), at(0, 1), 0, false), 2, false));
        TacticalAttackResult result = scene.tryBreakoutTo(cell(0, 2));
        assertEquals(Arrays.asList(2L), times(result, WOLF_MOVED));
        assertEquals(Arrays.asList(2L), times(result, BREAKOUT_BLOCKED));
        assertTrue(times(result, BREAKOUT_MOVED).isEmpty());
        assertEquals(at(0, 0), scene.getHunterPosition());
        assertEquals(2, result.getEndQuanta());
        WorldSceneState blocked = scene(at(1, 1), 6, 0, WolfTurn.ready(false, false),
            new StaticAabb(-.2, -1.1, .4, .2));
        assertFalse(blocked.tryBreakoutTo(cell(0, -2)).isAccepted());
        assertEquals(0, blocked.getTacticalTimeQuanta());
        assertNull(blocked.getLastResolution());
    }

    @Test
    void f11PreviewIsFreshResultsStayImmutableAndOverflowRollsBackDamage() {
        WorldSceneState scene = scene(at(1, 0), 6, 0, WolfTurn.ready(false, false));
        TacticalAttackResult oldPreview = scene.previewSpearAction(Kind.TURN, Facing.N);
        TacticalAttackResult first = scene.trySpearAction(Kind.TURN, Facing.NE);
        SpearClashState firstState = first.getClash().getAfter();
        List<ClashFact> firstFacts = first.getClash().getTimeline();
        TacticalAttackResult fresh = scene.previewSpearAction(Kind.TURN, Facing.N);
        assertNotEquals(oldPreview.getStartQuanta(), fresh.getStartQuanta());
        assertSame(first, scene.getLastResolution());
        samePreview(fresh, scene.trySpearAction(Kind.TURN, Facing.N));
        assertEquals(firstState, first.getClash().getAfter());
        assertEquals(firstFacts, first.getClash().getTimeline());
        assertEquals(5, first.getHunterAfter());
        assertEquals(3, first.getEndQuanta());

        long start = Long.MAX_VALUE - 3;
        WorldSceneState overflow = scene(at(1, 1), 6, start, WolfTurn.ready(false, false));
        SpearClashState before = overflow.getSpearClashState();
        assertThrows(ArithmeticException.class, () -> overflow.previewBreakoutTo(cell(0, -2)));
        assertThrows(ArithmeticException.class, () -> overflow.tryBreakoutTo(cell(0, -2)));
        assertEquals(before, overflow.getSpearClashState());
        assertEquals(start, overflow.getTacticalTimeQuanta());
        assertEquals(at(0, 0), overflow.getHunterPosition());
        assertEquals(6, overflow.getHunterHealth());
        assertNull(overflow.getLastResolution());
    }
    @Test
    void f12SavedPlaytestSeedContinuesMissToContactWithoutLoweringTheSpear() {
        WorldSceneState scene = scene(SpearClashConfig.v2(Facing.E, 2831069550922993898L),
            at(0, 0), at(3, 0), 6, 0, WolfTurn.ready(false, false));
        scene.trySpearAction(Kind.BRACE, null);
        assertEquals(8, scene.getTacticalTimeQuanta());
        int[][] firstMoves = {{1, -1}, {2, -2}, {3, -3}, {4, -4}};
        for (int[] move : firstMoves) assertEquals(TacticalMoveResult.SUCCESS, scene.tryMoveHunterTo(cell(move[0], move[1])));
        assertEquals(16, scene.getTacticalTimeQuanta());
        scene.trySpearAction(Kind.TURN, Facing.NW);
        assertEquals(22, scene.getTacticalTimeQuanta());
        scene.trySpearAction(Kind.BRACE, null);
        assertEquals(25, scene.getTacticalTimeQuanta());
        scene.tryMoveHunterTo(cell(5, -5));
        scene.tryMoveHunterTo(cell(4, -4));
        TacticalAttackResult attack = scene.tryAttackCreature(cell(3, -3));
        assertEquals(Arrays.asList(2L), times(attack, LEAP_BLOCKED));
        assertEquals(33, scene.getTacticalTimeQuanta());
        scene.tryMoveHunterTo(cell(5, -5));
        scene.tryMoveHunterTo(cell(6, -6));
        assertEquals(37, scene.getTacticalTimeQuanta());
        TacticalAttackResult preview = scene.previewSpearAction(Kind.BRACE, null);
        TacticalAttackResult result = scene.trySpearAction(Kind.BRACE, null);
        samePreview(preview, result);
        assertEquals(Arrays.asList(2L), times(result, BRACE_READY));
        assertEquals(Arrays.asList(2L), times(result, LEAP_MISSED));
        assertEquals(Arrays.asList(6L), times(result, WOLF_RECOVERY_ENDED));
        assertEquals(Arrays.asList(8L), times(result, LEAP_LAUNCHED));
        assertEquals(Arrays.asList(10L), times(result, LEAP_CONTACT));
        assertEquals(49, result.getEndQuanta());
        assertEquals(4, scene.getHunterHealth());
        assertEquals(1, scene.getCreatureHealth());
        ClashFact miss = result.getClash().getTimeline().stream().filter(f -> f.getType() == LEAP_MISSED).findFirst().get();
        assertTrue(miss.getState().isBraced());
        assertEquals(at(4, -4), miss.getRoute().get(miss.getRoute().size() - 1));
        assertEquals(SpearClashState.StopReason.HUNTER_READY, result.getClash().getStopReason());
        scene.trySpearAction(Kind.BRACE, null);
        assertEquals(55, scene.getTacticalTimeQuanta());
        assertEquals(0, scene.getCreatureHealth());
        assertEquals(SceneMode.EXPLORATION, scene.getMode());
    }

    @Test
    void f13OriginalBraceLimitStopsBeforeDistantContactAndWaitKeepsItsPlan() {
        WorldSceneState scene = scene(at(3, 0), 6, 0, WolfTurn.recovering(7, false));
        TacticalAttackResult brace = scene.trySpearAction(Kind.BRACE, null);
        assertEquals(9, brace.getEndQuanta());
        assertEquals(SpearClashState.StopReason.GUARD_LIMIT, brace.getClash().getStopReason());
        assertEquals(2, scene.getSpearClashState().getWolfRemaining());
        assertTrue(scene.getSpearClashState().isBraced());
        TacticalAttackResult preview = scene.previewSpearAction(Kind.WAIT, null);
        assertSame(brace, scene.getLastResolution());
        TacticalAttackResult wait = scene.trySpearAction(Kind.WAIT, null);
        samePreview(preview, wait);
        assertEquals(Arrays.asList(2L), times(wait, LEAP_CONTACT));
        assertEquals(13, wait.getEndQuanta());
        assertTrue(times(wait, STANCE_RELEASED).isEmpty());
        assertTrue(times(wait, BRACE_READY).isEmpty());
        assertEquals(3, scene.getCreatureHealth());
        assertEquals(1, scene.getSpearClashState().getRandomCursor());

        WorldSceneState control = scene(at(3, 0), 6, 0, WolfTurn.recovering(6, false));
        TacticalAttackResult exactLimit = control.trySpearAction(Kind.BRACE, null);
        assertEquals(Arrays.asList(10L), times(exactLimit, LEAP_CONTACT));
        assertEquals(12, exactLimit.getEndQuanta());
    }

    @Test
    void f14BlockedLeapKeepsStanceAndTheOriginalBudget() {
        SpearClashConfig config = SpearClashConfig.v2(Facing.E, 3);
        SpearClash geometry = new SpearClash(GRID, WorldGeometry.empty(), config);
        WorldSceneState scene = scene(at(3, 0), 6, 0,
            WolfTurn.preparing(geometry.plan(at(0, 0), at(3, 0)), 2, 4, false),
            new StaticAabb(2.45, -.5, .1, 1));
        TacticalAttackResult result = scene.trySpearAction(Kind.BRACE, null);
        assertEquals(Arrays.asList(4L), times(result, LEAP_BLOCKED));
        assertEquals(Arrays.asList(8L), times(result, WOLF_RECOVERY_ENDED));
        assertTrue(result.getEndQuanta() > 4 && result.getEndQuanta() <= 10);
        assertTrue(scene.getSpearClashState().isBraced());
        assertEquals(0, scene.getSpearClashState().getRandomCursor());
    }

    @Test
    void f15NewSideThreatStillPausesAndNoRouteWaitDoesNotAdvanceTime() {
        WorldSceneState flank = scene(at(1, 1), 6, 0, WolfTurn.recovering(2, false),
            new StaticAabb(.45, .45, .1, .1));
        TacticalAttackResult result = flank.trySpearAction(Kind.BRACE, null);
        assertEquals(4, result.getEndQuanta());
        assertEquals(SpearClashState.StopReason.SIDE_THREAT, result.getClash().getStopReason());
        assertTrue(flank.getSpearClashState().isBraced());
        assertEquals(2, flank.getSpearClashState().getWolfRemaining());
        WorldSceneState noRoute = scene(SpearClashConfig.v2(Facing.E, 3), at(5, 0), at(0, 0), 6, 0,
            WolfTurn.ready(false, false), new StaticAabb(-1.5, -1.5, .1, 3.1),
            new StaticAabb(1.5, -1.5, .1, 3.1), new StaticAabb(-1.5, -1.5, 3.1, .1),
            new StaticAabb(-1.5, 1.5, 3.1, .1));
        TacticalAttackResult braced = noRoute.trySpearAction(Kind.BRACE, null);
        assertEquals(SpearClashState.StopReason.NO_ROUTE, braced.getClash().getStopReason());
        SpearClashState before = noRoute.getSpearClashState();
        assertFalse(noRoute.previewSpearAction(Kind.WAIT, null).isAccepted());
        assertFalse(noRoute.trySpearAction(Kind.WAIT, null).isAccepted());
        assertSame(braced, noRoute.getLastResolution());
        assertEquals(before, noRoute.getSpearClashState());
        assertEquals(2, noRoute.getTacticalTimeQuanta());
    }

    @Test
    void f17WaitPaysEightQuantaWithoutInventingWolfFactsOrChangingItsDeadline() {
        WorldSceneState scene = scene(at(3, 0), 6, 0, WolfTurn.recovering(100, false));
        assertEquals(0, scene.spearActionQuanta(Kind.WAIT, null));
        TacticalAttackResult brace = scene.trySpearAction(Kind.BRACE, null);
        assertEquals(2, brace.getEndQuanta());
        assertEquals(98, scene.getSpearClashState().getWolfRemaining());
        for (long end : new long[]{10, 18}) {
            SpearClashState before = scene.getSpearClashState();
            TacticalAttackResult previous = scene.getLastResolution();
            TacticalAttackResult preview = scene.previewSpearAction(Kind.WAIT, null);
            assertSame(previous, scene.getLastResolution());
            assertEquals(before, scene.getSpearClashState());
            TacticalAttackResult result = scene.trySpearAction(Kind.WAIT, null);
            samePreview(preview, result);
            assertEquals(end, result.getEndQuanta());
            assertEquals(8, result.getDurationQuanta());
            assertEquals(8, result.getPlannedDurationQuanta());
            assertTrue(result.getClash().getTimeline().isEmpty());
            assertEquals(SpearClashState.StopReason.GUARD_LIMIT, result.getClash().getStopReason());
            assertEquals(100 - end, scene.getSpearClashState().getWolfRemaining());
            assertTrue(scene.getSpearClashState().isBraced());
            assertEquals(Facing.E, scene.getSpearClashState().getFacing());
            assertEquals(at(0, 0), scene.getHunterPosition());
            assertEquals(at(3, 0), scene.getCreaturePosition());
            assertEquals(0, scene.getSpearClashState().getRandomCursor());
            assertFalse(scene.trySpearAction(Kind.BRACE, null).isAccepted());
        }
    }

    @Test
    void f17WaitBoundaryProcessesRecoveryPlanningAndContactBeforeReturningControl() {
        for (long recovery : new long[]{18, 14}) {
            WorldSceneState scene = scene(at(3, 0), 6, 0, WolfTurn.recovering(recovery, false));
            scene.trySpearAction(Kind.BRACE, null);
            assertEquals(10, scene.trySpearAction(Kind.WAIT, null).getEndQuanta());
            TacticalAttackResult result = scene.trySpearAction(Kind.WAIT, null);
            if (recovery == 18) {
                assertEquals(18, result.getEndQuanta());
                assertEquals(Arrays.asList(8L), times(result, WOLF_RECOVERY_ENDED));
                assertEquals(Arrays.asList(8L), times(result, LEAP_PREPARATION_STARTED));
                assertEquals(SpearClashState.WolfPhase.PREPARING, scene.getSpearClashState().getWolfPhase());
                assertEquals(2, scene.getSpearClashState().getWolfRemaining());
            } else {
                assertEquals(Arrays.asList(8L), times(result, LEAP_CONTACT));
                assertEquals(Arrays.asList(10L), times(result, HUNTER_RECOVERY_ENDED));
                assertEquals(20, result.getEndQuanta());
                assertEquals(6, scene.getHunterHealth());
                assertEquals(3, scene.getCreatureHealth());
            }
        }
    }

    @Test
    void f16f17WaitIsUnavailableForRegressionAndRollsBackAnUnrepresentableBoundary() {
        WorldSceneState legacy = scene(new SpearClashConfig(Facing.E, 3), at(0, 0), at(3, 0), 4, 0,
            WolfTurn.recovering(100, false));
        legacy.trySpearAction(Kind.BRACE, null);
        assertEquals(0, legacy.spearActionQuanta(Kind.WAIT, null));
        assertFalse(legacy.trySpearAction(Kind.WAIT, null).isAccepted());
        long start = Long.MAX_VALUE - 6;
        WorldSceneState overflow = scene(at(1, 1), 6, start,
            WolfTurn.stepping(new WolfTurn.Step(at(1, 1), at(0, 2), start, true), start + 2, false));
        TacticalAttackResult brace = overflow.trySpearAction(Kind.BRACE, null);
        assertEquals(Long.MAX_VALUE - 4, brace.getEndQuanta());
        assertEquals(SpearClashState.StopReason.SIDE_THREAT, brace.getClash().getStopReason());
        SpearClashState before = overflow.getSpearClashState();
        assertThrows(ArithmeticException.class, () -> overflow.previewSpearAction(Kind.WAIT, null));
        assertThrows(ArithmeticException.class, () -> overflow.trySpearAction(Kind.WAIT, null));
        assertSame(brace, overflow.getLastResolution());
        assertEquals(before, overflow.getSpearClashState());
        assertEquals(Long.MAX_VALUE - 4, overflow.getTacticalTimeQuanta());
    }

}
