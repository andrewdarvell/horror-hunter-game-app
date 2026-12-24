package ru.darvell.game.hhg.domain.scene;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.DoubleSupplier;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.combat.outcome.OutcomeTable;
import ru.darvell.game.hhg.domain.combat.outcome.WeightedOutcomeResolver;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.SpearCombatProfile;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalEntryResult;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.world.StaticAabb;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

import static org.junit.jupiter.api.Assertions.*;

class LeapInterceptionTest {
    private static final TacticalGrid GRID = new TacticalGrid(-.5, -.5, 1);
    private static final CreatureBehaviorConfig BEHAVIOR = new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10);
    private static final long SEED = 2831069550922993898L;

    private static WorldPosition at(double x, double y) { return new WorldPosition(x, y); }

    private static SpearClash.Impact impact(WorldPosition oldHunter, WorldPosition hunterPosition,
                                             WorldPosition wolfPosition, boolean attack, double sample,
                                             StaticAabb... walls) {
        return impact(oldHunter, hunterPosition, wolfPosition, .4, .4, attack, sample, walls);
    }

    private static SpearClash.Impact impact(WorldPosition oldHunter, WorldPosition hunterPosition,
                                             WorldPosition wolfPosition, double hunterRadius, double wolfRadius,
                                             boolean attack, double sample, StaticAabb... walls) {
        WorldGeometry geometry = new WorldGeometry(Arrays.asList(walls));
        SpearClashConfig config = SpearClashConfig.v2(Facing.E, SEED);
        SpearClash clash = new SpearClash(GRID, geometry, config);
        HunterState hunter = new HunterState(hunterPosition, 1, hunterRadius, 6);
        CreaturePatrolState wolf = new CreaturePatrolState(Arrays.asList(wolfPosition,
            wolfPosition.translate(1, 0)), BEHAVIOR, wolfRadius, geometry, 4);
        SpearClash.Plan plan = clash.plan(oldHunter, wolfPosition);
        assertNotNull(plan);
        return clash.resolve(plan, hunter, wolf, Facing.E, false, attack, config.getWeights(), () -> sample);
    }

    @Test
    void axisAndDiagonalReboundStayOutsideBodies() {
        SpearClash.Impact axis = impact(at(0, 0), at(1, 0), at(2, 0), true, 0);
        assertEquals(SpearClashState.Result.INTERCEPT_SUCCESS, axis.getResult());
        assertEquals(Arrays.asList(at(2, 0), at(1.8, 0), at(2, 0)), axis.getPath());
        assertEquals(1, axis.getContactIndex());
        SpearClash.Impact diagonal = impact(at(0, 0), at(1, 1), at(2, 2), true, .2);
        WorldPosition point = diagonal.getPath().get(1);
        assertEquals(SpearClashState.Result.INTERCEPT_TRADE, diagonal.getResult());
        assertEquals(1 + .8 / Math.sqrt(2), point.getX(), 1e-14);
        assertEquals(point.getX(), point.getY());
        assertTrue(Math.hypot(point.getX() - 1, point.getY() - 1) >= .8);
        assertTrue(WorldGeometry.empty().isCirclePathValid(at(2, 2), point, .4, at(1, 1), .4));
        assertTrue(WorldGeometry.empty().isCirclePathValid(point, at(2, 2), .4, at(1, 1), .4));
    }

    @Test
    void staticObstacleHasPriorityAndTangencyIsAllowed() {
        // A wall on the first grid segment wins over a body on the second.
        assertEquals(SpearClashState.Result.BLOCKED,
            impact(at(0, 0), at(1, 0), at(3, 0), true, 0,
                new StaticAabb(2.4, -.05, .1, .1)).getResult());
        // On one segment, static geometry wins even when the body is touched first.
        assertEquals(SpearClashState.Result.BLOCKED,
            impact(at(0, 0), at(1, 0), at(2, 0), true, 0,
                new StaticAabb(1.5, -.05, .05, .1)).getResult());
        assertEquals(SpearClashState.Result.INTERCEPT_SUCCESS,
            impact(at(0, 0), at(1, 0), at(2, 0), true, 0,
                new StaticAabb(1.85, .4, .1, .1)).getResult());
        assertEquals(SpearClashState.Result.INTERCEPT_FAILED,
            impact(at(0, 0), at(2, 0), at(3, 0), true, .5,
                new StaticAabb(.7, -.05, .05, .1)).getResult());
        StaticAabb tieWall = new StaticAabb(1.1875, .25, .125, .125);
        WorldPosition touch = at(1.5, 0);
        WorldGeometry tieGeometry = new WorldGeometry(Collections.singletonList(tieWall));
        assertEquals(.5, (2 - touch.getX()) / (2 - 1));
        assertEquals(.1875 + .3125, Math.hypot(touch.getX() - 1, touch.getY()));
        assertEquals(.3125, Math.hypot(touch.getX() - tieWall.getMaxX(),
            touch.getY() - tieWall.getY()));
        assertTrue(tieGeometry.isCirclePathValid(at(2, 0), touch, .3125));
        assertFalse(tieGeometry.isCirclePathValid(at(2, 0), at(1.4375, 0), .3125));
        assertEquals(SpearClashState.Result.BLOCKED,
            impact(at(0, 0), at(1, 0), at(2, 0), .1875, .3125, true, 0, tieWall).getResult());
    }

    @Test
    void readySpearAndMapEdgeKeepExistingGeometry() {
        WorldGeometry empty = WorldGeometry.empty();
        SpearClashConfig config = SpearClashConfig.v2(Facing.E, SEED);
        SpearClash clash = new SpearClash(GRID, empty, config);
        HunterState hunter = new HunterState(at(0, 0), 1, .4, 6);
        CreaturePatrolState wolf = new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)),
            BEHAVIOR, .4, empty, 4);
        SpearClash.Impact protectedHit = clash.resolve(clash.plan(at(0, 0), at(2, 0)),
            hunter, wolf, Facing.E, true, true, config.getWeights(), () -> 0);
        assertEquals(SpearClashState.Result.REPELLED, protectedHit.getResult());
        assertEquals(1, protectedHit.getContactIndex());

        HunterState touchingHunter = new HunterState(at(0, 0), 1, .5, 6);
        CreaturePatrolState touchingWolf = new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)),
            BEHAVIOR, .5, empty, 4);
        assertEquals(SpearClashState.Result.REPELLED,
            clash.resolve(clash.plan(at(0, 0), at(2, 0)), touchingHunter, touchingWolf,
                Facing.E, true, true, config.getWeights(), () -> 0).getResult());

        WorldPosition old = at(Integer.MAX_VALUE - 2, 0);
        WorldPosition moved = at(Integer.MAX_VALUE - 1, 0);
        WorldPosition start = at(Integer.MAX_VALUE, 0);
        SpearClash.Impact boundary = impact(old, moved, start, true, 0);
        assertEquals(SpearClashState.Result.INTERCEPT_SUCCESS, boundary.getResult());
        assertEquals(start, SpearClash.last(boundary.getPath()));
    }

    @Test
    void contradictoryBodyRouteFailsBeforeDrawAndLeavesActorsUntouched() {
        WorldGeometry empty = WorldGeometry.empty();
        SpearClashConfig config = SpearClashConfig.v2(Facing.E, SEED);
        SpearClash clash = new SpearClash(GRID, empty, config);
        HunterState hunter = new HunterState(at(1.4, 0), 1, .4, 6);
        CreaturePatrolState wolf = new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)),
            BEHAVIOR, .4, empty, 4);
        SpearClash.Plan plan = clash.plan(at(0, 0), at(2, 0));
        assertThrows(IllegalStateException.class, () -> clash.resolve(plan, hunter, wolf, Facing.E,
            false, true, config.getWeights(), () -> { throw new AssertionError("No draw"); }));
        assertEquals(at(1.4, 0), hunter.getPosition());
        assertEquals(at(2, 0), wolf.getPosition());
        assertEquals(6, hunter.getHealth());
        assertEquals(4, wolf.getHealth());
    }

    @Test
    void unprotectedBodyAndOldTargetKeepDistinctRules() {
        SpearClash.Impact body = impact(at(0, 0), at(1, 0), at(2, 0), false, 0);
        assertEquals(SpearClashState.Result.UNPROTECTED_BODY_CONTACT, body.getResult());
        assertEquals(1, body.getHunterDamage());
        assertEquals(2, body.getHunterRecovery());
        assertEquals(4, body.getWolfRecovery());
        SpearClash.Impact old = impact(at(0, 0), at(0, 0), at(2, 0), false, 0);
        assertEquals(SpearClashState.Result.HIT, old.getResult());
        assertEquals(at(1, 0), SpearClash.last(old.getPath()));
        assertEquals(SpearClashState.Result.MISS,
            impact(at(0, 0), at(1, 1), at(2, 0), false, 0).getResult());
    }

    @Test
    void profileBoundariesAndSingleton() {
        OutcomeTable table = SpearCombatProfile.v2().getInterceptionWeights();
        double[] samples = {0, Math.nextDown(.2), .2, Math.nextDown(.5), .5, Math.nextDown(1d)};
        String[] outcomes = {"INTERCEPT_SUCCESS", "INTERCEPT_SUCCESS", "INTERCEPT_TRADE",
            "INTERCEPT_TRADE", "INTERCEPT_FAILED", "INTERCEPT_FAILED"};
        for (int i = 0; i < samples.length; i++) {
            double sample = samples[i];
            assertEquals(outcomes[i], WeightedOutcomeResolver.resolve(table, () -> sample));
        }
        OutcomeTable singleton = SpearCombatProfile.interceptionTable(20, 0, 0);
        assertEquals("INTERCEPT_SUCCESS", WeightedOutcomeResolver.resolve(singleton,
            () -> { throw new AssertionError("No draw expected"); }));
        assertThrows(IllegalArgumentException.class, () -> new SpearCombatProfile(
            SpearCombatProfile.Id.V2, consequences(), new SpearCombatProfile.Consequence(1, 0, 2, 2),
            new SpearCombatProfile.Consequence(0, 0, 0, 2), 1, 1,
            SpearCombatProfile.interceptionTable(0, 0, 0)));
    }

    private static java.util.Map<SpearClashState.Result, SpearCombatProfile.Consequence> consequences() {
        java.util.EnumMap<SpearClashState.Result, SpearCombatProfile.Consequence> values =
            new java.util.EnumMap<>(SpearClashState.Result.class);
        for (SpearClashState.Result result : SpearClashState.Result.values())
            values.put(result, SpearCombatProfile.v2().consequence(result));
        return values;
    }

    private static WorldSceneState controlled(WorldPosition hunterPosition, int hunterHp, int wolfHp,
                                               long now, long contactAt, double sample,
                                               SpearClashConfig config) {
        WorldGeometry geometry = WorldGeometry.empty();
        WorldPosition wolfPosition = at(2, 0);
        SpearClash.Plan plan = new SpearClash(GRID, geometry, config).plan(at(0, 0), wolfPosition);
        WorldSceneState scene = new WorldSceneState(new HunterState(hunterPosition, 1, .4, 6)
            .withDamage(6 - hunterHp),
            new CreaturePatrolState(Arrays.asList(wolfPosition, at(3, 0)), BEHAVIOR, .4, geometry, 4)
                .withDamage(4 - wolfHp), GRID, geometry, config, now, cursor -> sample,
            WolfTurn.preparing(plan, contactAt - 2, contactAt, false).launch());
        assertEquals(TacticalEntryResult.Outcome.SUCCESS, scene.enterTactical());
        return scene;
    }

    @Test
    void allOutcomesKeepOriginalDeadlineAndRecoverySeparate() {
        double[] samples = {0, .2, .5};
        TacticalAttackResult.Outcome[] outcomes = {TacticalAttackResult.Outcome.INTERCEPT_SUCCESS,
            TacticalAttackResult.Outcome.INTERCEPT_TRADE, TacticalAttackResult.Outcome.INTERCEPT_FAILED};
        int[] hunterHp = {6, 5, 5};
        int[] wolfHp = {3, 3, 4};
        long[] end = {6, 6, 8};
        for (int i = 0; i < samples.length; i++) {
            WorldSceneState scene = controlled(at(1, 0), 6, 4, 2, 4, samples[i],
                SpearClashConfig.v2(Facing.E, SEED));
            TacticalAttackResult preview = scene.previewAttackCreature(new CellCoordinates(2, 0));
            assertEquals(2, scene.getTacticalTimeQuanta());
            TacticalAttackResult result = scene.tryAttackCreature(new CellCoordinates(2, 0));
            assertEquals(preview.getClash(), result.getClash());
            assertEquals(outcomes[i], result.getOutcome());
            assertTrue(result.isAccepted());
            assertEquals(hunterHp[i], result.getHunterAfter());
            assertEquals(wolfHp[i], result.getCreatureAfter());
            assertEquals(end[i], result.getEndQuanta());
            assertEquals(1, result.getClash().getAfter().getRandomCursor());
            assertEquals(at(2, 0), result.getClash().getWolfAfter());
            assertEquals(1, result.getClash().getTimeline().stream().filter(f ->
                f.getType() == TacticalAttackResult.EventType.LEAP_CONTACT).count());
            assertEquals(0, result.getClash().getTimeline().stream().filter(f ->
                f.getType() == TacticalAttackResult.EventType.HIT).count());
            TacticalAttackResult.ClashFact contact = result.getClash().getLastContact();
            assertEquals("ATTACK_SPENT", contact.getObservation().getHunterPhase());
            assertEquals(Long.valueOf(6), contact.getObservation().getHunterUntil());
            assertEquals(i == 2 ? 9 : 7, result.getClash().getAfter().getContactGuard());
        }
    }

    @Test
    void tieConsumesAttackAndTerminalPacketsAreAccepted() {
        WorldSceneState tie = controlled(at(1, 0), 6, 4, 0, 4, .2,
            SpearClashConfig.v2(Facing.E, SEED));
        TacticalAttackResult tied = tie.tryAttackCreature(new CellCoordinates(2, 0));
        assertEquals(6, tied.getEndQuanta());
        assertEquals(4, tied.getClash().getLastContact().getOffset());
        assertEquals(TacticalAttackResult.Outcome.INTERCEPT_TRADE, tied.getOutcome());
        assertEquals(0, tied.getClash().getTimeline().stream().filter(f ->
            f.getType() == TacticalAttackResult.EventType.HIT).count());

        WorldSceneState noBody = controlled(at(1, 1), 6, 1, 0, 4, .2,
            SpearClashConfig.v2(Facing.E, SEED));
        TacticalAttackResult ordinary = noBody.tryAttackCreature(new CellCoordinates(2, 0));
        assertEquals(TacticalAttackResult.Outcome.HIT, ordinary.getOutcome());
        assertTrue(ordinary.isCreatureDefeated());
        assertEquals(0, ordinary.getClash().getAfter().getRandomCursor());

        int[][] health = {{6, 1}, {1, 1}, {1, 4}};
        double[] samples = {0, .2, .5};
        for (int i = 0; i < samples.length; i++) {
            WorldSceneState scene = controlled(at(1, 0), health[i][0], health[i][1], 2, 4,
                samples[i], SpearClashConfig.v2(Facing.E, SEED));
            TacticalAttackResult result = scene.tryAttackCreature(new CellCoordinates(2, 0));
            assertTrue(result.isAccepted());
            assertEquals(4, result.getEndQuanta());
            assertEquals(at(2, 0), scene.getCreaturePosition());
            if (scene.getPlacement() != null) {
                if (result.isCreatureDefeated()) assertFalse(scene.getPlacement().creatureCell().isPresent());
                else assertEquals(new CellCoordinates(2, 0), scene.getPlacement().getCreatureCell());
            }
            assertEquals(i < 2, result.isCreatureDefeated());
            assertEquals(i != 0, result.isHunterDefeated());
        }
    }

    @Test
    void guardUsesActualReadinessAndInvalidSampleRollsBack() {
        java.util.Map<SpearClashState.Result, SpearCombatProfile.Consequence> effects = consequences();
        effects.put(SpearClashState.Result.INTERCEPT_SUCCESS, new SpearCombatProfile.Consequence(0, 1, 0, 1));
        SpearCombatProfile profile = new SpearCombatProfile(SpearCombatProfile.Id.V2, effects,
            SpearCombatProfile.v2().bite(true), SpearCombatProfile.v2().bite(false), 1, 1);
        SpearClashConfig config = new SpearClashConfig(Facing.E, SEED, 2, 2, 2, 2,
            35, 35, 30, profile);
        WorldSceneState quick = controlled(at(1, 0), 6, 4, 2, 4, 0, config);
        quick.tryAttackCreature(new CellCoordinates(2, 0));
        assertEquals(6, quick.getTacticalTimeQuanta());
        assertEquals(7, quick.getSpearClashState().getContactGuard());
        WorldSceneState delayed = controlled(at(1, 0), 6, 4, 2, 4, .5,
            SpearClashConfig.v2(Facing.E, SEED));
        delayed.tryAttackCreature(new CellCoordinates(2, 0));
        assertEquals(9, delayed.getSpearClashState().getContactGuard());

        for (double sample : new double[] {Double.NaN, -.1, 1, Double.POSITIVE_INFINITY}) {
            WorldSceneState invalid = controlled(at(1, 0), 6, 4, 2, 4, sample,
                SpearClashConfig.v2(Facing.E, SEED));
            assertThrows(IllegalArgumentException.class,
                () -> invalid.previewAttackCreature(new CellCoordinates(2, 0)));
            assertThrows(IllegalArgumentException.class,
                () -> invalid.tryAttackCreature(new CellCoordinates(2, 0)));
            assertEquals(2, invalid.getTacticalTimeQuanta());
            assertEquals(6, invalid.getHunterHealth());
            assertEquals(4, invalid.getCreatureHealth());
            assertEquals(0, invalid.getSpearClashState().getRandomCursor());
            assertNull(invalid.getLastResolution());
        }
        WorldSceneState overflow = controlled(at(1, 0), 6, 4, Long.MAX_VALUE - 5,
            Long.MAX_VALUE - 1, .5, SpearClashConfig.v2(Facing.E, SEED));
        assertThrows(ArithmeticException.class,
            () -> overflow.previewAttackCreature(new CellCoordinates(2, 0)));
        assertThrows(ArithmeticException.class,
            () -> overflow.tryAttackCreature(new CellCoordinates(2, 0)));
        assertEquals(Long.MAX_VALUE - 5, overflow.getTacticalTimeQuanta());
        assertEquals(6, overflow.getHunterHealth());
        assertEquals(4, overflow.getCreatureHealth());
        assertEquals(0, overflow.getSpearClashState().getRandomCursor());
        assertNull(overflow.getLastResolution());
        assertEquals(.5584766335706095, SpearClash.sample(SEED, 0));
        assertEquals(.01831380818604056, SpearClash.sample(SEED, 1));
        assertEquals(.04868819122861501, SpearClash.sample(SEED, 2));
    }

    @Test
    void realMoveThenAttackSpendsStrikeAtContact() {
        WorldGeometry geometry = WorldGeometry.empty();
        WorldSceneState scene = new WorldSceneState(new HunterState(at(0, 0), 1, .4, 6),
            new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)), BEHAVIOR, .4, geometry, 4),
            GRID, geometry, SpearClashConfig.v2(Facing.E, SEED));
        assertEquals(TacticalEntryResult.Outcome.SUCCESS, scene.enterTactical());
        assertEquals(SpearClashState.WolfPhase.PREPARING, scene.getSpearClashState().getWolfPhase());
        scene.tryMoveHunterTo(new CellCoordinates(1, 0));
        assertEquals(2, scene.getTacticalTimeQuanta());
        assertEquals(SpearClashState.WolfPhase.IN_FLIGHT, scene.getSpearClashState().getWolfPhase());
        assertEquals(TacticalAttackResult.Outcome.HIT, scene.attackAvailability(new CellCoordinates(2, 0)));
        TacticalAttackResult preview = scene.previewAttackCreature(new CellCoordinates(2, 0));
        TacticalAttackResult result = scene.tryAttackCreature(new CellCoordinates(2, 0));
        assertEquals(preview.getClash(), result.getClash());
        assertEquals(TacticalAttackResult.Outcome.INTERCEPT_FAILED, result.getOutcome());
        assertTrue(result.isAccepted());
        assertEquals(8, scene.getTacticalTimeQuanta());
        assertEquals(5, result.getHunterAfter());
        assertEquals(4, result.getCreatureAfter());
        assertEquals(at(2, 0), result.getClash().getWolfAfter());
        assertEquals(1, result.getClash().getAfter().getRandomCursor());
        List<TacticalAttackResult.ClashFact> facts = result.getClash().getTimeline();
        assertTrue(facts.stream().anyMatch(f -> f.getType() == TacticalAttackResult.EventType.ATTACK_CONSUMED));
        assertFalse(facts.stream().anyMatch(f -> f.getType() == TacticalAttackResult.EventType.HIT));
        assertEquals("ATTACK_SPENT", facts.stream().filter(f -> f.getContact() == SpearClashState.Result.INTERCEPT_FAILED)
            .findFirst().get().getObservation().getHunterPhase());
    }
}
