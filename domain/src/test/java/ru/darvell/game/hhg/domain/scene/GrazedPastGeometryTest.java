package ru.darvell.game.hhg.domain.scene;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleSupplier;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearClashState.Result;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.tactical.SpearCombatProfile;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalEntryResult;
import ru.darvell.game.hhg.domain.world.StaticAabb;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

import static org.junit.jupiter.api.Assertions.*;

class GrazedPastGeometryTest {
    private static final TacticalGrid GRID = new TacticalGrid(-.5, -.5, 1);
    private static final CreatureBehaviorConfig BEHAVIOR = new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10);
    private static final Facing[] DIRECTIONS = Facing.values();
    private static final int[][] PLUS = {{-1,1},{-1,0},{-1,-1},{0,-1},{1,-1},{1,0},{1,1},{0,1}};
    private static final int[][] MINUS = {{-1,-1},{0,-1},{1,-1},{1,0},{1,1},{0,1},{-1,1},{-1,0}};

    private static WorldPosition at(int x, int y) { return new WorldPosition(x, y); }

    private static SpearClashConfig config(double repel, double pass, double close) {
        return new SpearClashConfig(Facing.E, 0, 2, 2, 2, 2,
            repel, pass, close, SpearCombatProfile.v2());
    }

    private static final class Fixture {
        final SpearClash clash;
        final HunterState hunter;
        final CreaturePatrolState wolf;
        final SpearClash.Plan plan;
        final SpearClashConfig config;
        Fixture(Facing lane, SpearClashConfig config, StaticAabb... walls) {
            this.config = config;
            WorldGeometry geometry = new WorldGeometry(Arrays.asList(walls));
            WorldPosition start = at(2 * lane.getDx(), 2 * lane.getDy());
            hunter = new HunterState(at(0, 0), 1, .4, 6);
            wolf = new CreaturePatrolState(Arrays.asList(start, start.translate(1, 0)),
                BEHAVIOR, .4, geometry, 4);
            clash = new SpearClash(GRID, geometry, config);
            plan = clash.plan(hunter.getPosition(), wolf.getPosition());
            assertNotNull(plan);
        }
        SpearClash.Impact resolve(Facing facing, DoubleSupplier random) {
            return clash.resolve(plan, hunter, wolf, facing, true, config.getWeights(), random);
        }
    }

    private static final class Samples implements DoubleSupplier {
        final double[] values;
        int calls;
        Samples(double... values) { this.values = values; }
        @Override public double getAsDouble() {
            if (calls >= values.length) throw new AssertionError("Unexpected draw " + calls);
            return values[calls++];
        }
    }

    @Test
    void p301AllEightDirectionsUseAdjacentLandingAndEveryRouteNode() {
        for (int i = 0; i < DIRECTIONS.length; i++) {
            Facing d = DIRECTIONS[i];
            Fixture fixture = new Fixture(d, SpearClashConfig.v2(d, 0));
            for (int side = 0; side < 2; side++) {
                Samples samples = new Samples(.5, side == 0 ? .25 : .75);
                SpearClash.Impact impact = fixture.resolve(d, samples);
                assertEquals(Result.GRAZED_PAST, impact.getResult(), d.toString());
                assertEquals(2, samples.calls);
                int px = side == 0 ? -d.getDy() : d.getDy();
                int py = side == 0 ? d.getDx() : -d.getDx();
                int[] end = side == 0 ? PLUS[i] : MINUS[i];
                List<WorldPosition> expected = new ArrayList<>();
                expected.add(at(2 * d.getDx(), 2 * d.getDy()));
                expected.add(at(d.getDx(), d.getDy()));
                expected.add(at(d.getDx() + px, d.getDy() + py));
                expected.add(at(px, py));
                expected.add(at(end[0], end[1]));
                List<WorldPosition> collapsed = new ArrayList<>();
                for (WorldPosition point : expected) if (collapsed.isEmpty() || !collapsed.get(collapsed.size() - 1).equals(point)) collapsed.add(point);
                assertEquals(collapsed, impact.getPath(), d + " side " + side);
                assertEquals(1, impact.getContactIndex());
                assertEquals(1, Math.max(Math.abs(end[0]), Math.abs(end[1])));
                assertTrue(end[0] * d.getDx() + end[1] * d.getDy() < 0);
            }
        }
    }

    @Test
    void p302SectorEdgesAdmitOnlySideBehindFacing() {
        for (Facing d : DIRECTIONS) {
            Fixture fixture = new Fixture(d, config(0, 35, 0));
            for (int turn : new int[]{-1, 1}) {
                Facing facing = DIRECTIONS[(d.ordinal() + turn + 8) % 8];
                Samples samples = new Samples();
                SpearClash.Impact impact = fixture.resolve(facing, samples);
                assertEquals(Result.GRAZED_PAST, impact.getResult());
                assertEquals(0, samples.calls);
                WorldPosition end = SpearClash.last(impact.getPath());
                assertTrue(end.getX() * facing.getDx() + end.getY() * facing.getDy() < 0);
                assertEquals(1, Math.max(Math.abs(end.getX()), Math.abs(end.getY())));
            }
            Facing outside = DIRECTIONS[(d.ordinal() + 2) % 8];
            assertNotEquals(Result.GRAZED_PAST, fixture.resolve(outside, new Samples()).getResult());
        }
    }

    @Test
    void p303AndP304IndependentWallsAndBlockedMiddle() {
        StaticAabb north = new StaticAabb(.95, .45, .1, .1);
        StaticAabb south = new StaticAabb(.95, -.55, .1, .1);
        Fixture open = new Fixture(Facing.E, config(0, 35, 0));
        assertEquals(at(-1, 1), SpearClash.last(open.resolve(Facing.E, new Samples(.25)).getPath()));
        assertEquals(at(-1, -1), SpearClash.last(open.resolve(Facing.E, new Samples(.75)).getPath()));
        Fixture noNorth = new Fixture(Facing.E, config(0, 35, 0), north);
        assertEquals(at(-1, -1), SpearClash.last(noNorth.resolve(Facing.E, new Samples()).getPath()));
        Fixture noSouth = new Fixture(Facing.E, config(0, 35, 0), south);
        assertEquals(at(-1, 1), SpearClash.last(noSouth.resolve(Facing.E, new Samples()).getPath()));
        Fixture neither = new Fixture(Facing.E, config(0, 35, 0), north, south);
        assertEquals(Result.STOPPED, neither.resolve(Facing.E, new Samples()).getResult());
        // Landing (-1,1) is free; the swept circle still intersects this interior wall.
        StaticAabb interior = new StaticAabb(.45, .95, .1, .1);
        Fixture blockedMiddle = new Fixture(Facing.E, config(0, 35, 0), interior);
        assertEquals(at(-1, -1), SpearClash.last(blockedMiddle.resolve(Facing.E, new Samples()).getPath()));
        assertEquals(Result.GRAZED_PAST, blockedMiddle.resolve(Facing.E, new Samples()).getResult());
    }

    @Test
    void p305CursorTableAndConfigurableWeight() {
        Fixture open = new Fixture(Facing.E, config(35, 35, 30));
        Samples two = new Samples(.5, .75);
        assertEquals(at(-1, -1), SpearClash.last(open.resolve(Facing.E, two).getPath()));
        assertEquals(2, two.calls);
        Samples other = new Samples(.1);
        assertEquals(Result.REPELLED, open.resolve(Facing.E, other).getResult());
        assertEquals(1, other.calls);
        Fixture oneOutcome = new Fixture(Facing.E, config(0, 17, 0));
        Samples one = new Samples(.5);
        assertEquals(Result.GRAZED_PAST, oneOutcome.resolve(Facing.E, one).getResult());
        assertEquals(1, one.calls);
        for (double sideSample : new double[]{0, Math.nextDown(.5), .5, Math.nextDown(1.0)}) {
            WorldPosition expected = sideSample < .5 ? at(-1, 1) : at(-1, -1);
            assertEquals(expected, SpearClash.last(oneOutcome.resolve(Facing.E,
                new Samples(sideSample)).getPath()));
        }
        Fixture oneSide = new Fixture(Facing.E, config(0, 17, 0), new StaticAabb(.95, .45, .1, .1));
        Samples none = new Samples();
        assertEquals(Result.GRAZED_PAST, oneSide.resolve(Facing.E, none).getResult());
        assertEquals(0, none.calls);
        Fixture oneSideManyOutcomes = new Fixture(Facing.E, config(35, 17, 30),
            new StaticAabb(.95, .45, .1, .1));
        Samples outcomeOnly = new Samples(.5);
        assertEquals(Result.GRAZED_PAST, oneSideManyOutcomes.resolve(Facing.E, outcomeOnly).getResult());
        assertEquals(1, outcomeOnly.calls);
        Fixture zero = new Fixture(Facing.E, config(0, 0, 0));
        assertEquals(Result.STOPPED, zero.resolve(Facing.E, new Samples()).getResult());
        Fixture custom = new Fixture(Facing.E, config(10, 70, 20));
        Samples weighted = new Samples(.1, .25);
        assertEquals(Result.GRAZED_PAST, custom.resolve(Facing.E, weighted).getResult());
        assertEquals(2, weighted.calls);
        assertEquals(70, custom.config.getWeights().getOutcomes().get(1).getWeight());
        assertEquals(Result.GRAZED_PAST, custom.resolve(Facing.E, new Samples(.79, .25)).getResult());
        assertEquals(Result.BROKE_THROUGH, custom.resolve(Facing.E, new Samples(.8)).getResult());
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, -1, 1}) {
            assertThrows(IllegalArgumentException.class,
                () -> open.resolve(Facing.E, new Samples(.5, invalid)));
        }
        int north = 0, south = 0;
        for (int i = 0; i < 1000; i++) {
            WorldPosition landing = SpearClash.last(oneOutcome.resolve(Facing.E,
                new Samples((i + .5) / 1000)).getPath());
            if (landing.equals(at(-1, 1))) north++;
            else if (landing.equals(at(-1, -1))) south++;
            else fail("Unexpected landing " + landing);
        }
        assertEquals(500, north);
        assertEquals(500, south);
    }

    @Test
    void p303RadiusAndOccupiedHunterCannotBeCrossed() {
        SpearClashConfig config = config(0, 35, 0);
        WorldGeometry empty = WorldGeometry.empty();
        HunterState largeHunter = new HunterState(at(0, 0), 1, .6, 6);
        CreaturePatrolState largeWolf = new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)),
            BEHAVIOR, .6, empty, 4);
        SpearClash clash = new SpearClash(GRID, empty, config);
        SpearClash.Plan plan = clash.plan(largeHunter.getPosition(), largeWolf.getPosition());
        assertEquals(Result.UNPROTECTED_BODY_CONTACT, clash.resolve(plan, largeHunter, largeWolf, Facing.E, true,
            config.getWeights(), new Samples()).getResult());

        // The side landing would leave the int grid, so no route may wrap around it.
        HunterState edgeHunter = new HunterState(at(Integer.MAX_VALUE, 0), 1, .4, 6);
        CreaturePatrolState edgeWolf = new CreaturePatrolState(Arrays.asList(
            at(Integer.MAX_VALUE - 2, 0), at(Integer.MAX_VALUE - 3, 0)), BEHAVIOR, .4, empty, 4);
        SpearClash.Plan edgePlan = clash.plan(edgeHunter.getPosition(), edgeWolf.getPosition());
        assertNotNull(edgePlan);
        assertEquals(Result.STOPPED, clash.resolve(edgePlan, edgeHunter, edgeWolf, Facing.W, true,
            config.getWeights(), new Samples()).getResult());
    }

    @Test
    void p305PreviewApplyPublishesOnlySelectedRouteAndCursor() {
        WorldGeometry geometry = WorldGeometry.empty();
        SpearClashConfig config = SpearClashConfig.v2(Facing.E, 42);
        WorldSceneState scene = new WorldSceneState(new HunterState(at(0, 0), 1, .4, 6),
            new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)), BEHAVIOR, .4, geometry, 4),
            GRID, geometry, config, 0, cursor -> cursor == 0 ? .5 : .75,
            WolfTurn.ready(false, false), false);
        assertEquals(TacticalEntryResult.Outcome.SUCCESS, scene.enterTactical());
        SpearClashState before = scene.getSpearClashState();
        TacticalAttackResult first = scene.previewSpearAction(TacticalAttackResult.Kind.BRACE, null);
        TacticalAttackResult again = scene.previewSpearAction(TacticalAttackResult.Kind.BRACE, null);
        assertEquals(first.getClash(), again.getClash());
        assertEquals(before, scene.getSpearClashState());
        assertEquals(0, scene.getTacticalTimeQuanta());
        TacticalAttackResult applied = scene.trySpearAction(TacticalAttackResult.Kind.BRACE, null);
        assertEquals(first.getClash(), applied.getClash());
        TacticalAttackResult.ClashFact contact = applied.getClash().getLastContact();
        assertEquals(Result.GRAZED_PAST, contact.getContact());
        assertEquals(at(-1, -1), SpearClash.last(contact.getRoute()));
        assertEquals(2, contact.getState().getRandomCursor());
        assertEquals(2, scene.getSpearClashState().getRandomCursor());
        assertTrue(applied.getClash().getTimeline().stream().noneMatch(f ->
            f.getType() == TacticalAttackResult.EventType.BITE && f.getOffset() == contact.getOffset()));
    }

    @Test
    void p305InvalidSideSampleRollsBackPreviewAndApply() {
        WorldGeometry geometry = WorldGeometry.empty();
        SpearClashConfig config = SpearClashConfig.v2(Facing.E, 42);
        WorldSceneState scene = new WorldSceneState(new HunterState(at(0, 0), 1, .4, 6),
            new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)), BEHAVIOR, .4, geometry, 4),
            GRID, geometry, config, 0, cursor -> cursor == 0 ? .5 : Double.NaN,
            WolfTurn.ready(false, false), false);
        scene.enterTactical();
        SpearClashState before = scene.getSpearClashState();
        for (int i = 0; i < 2; i++) {
            assertThrows(IllegalArgumentException.class, () ->
                scene.previewSpearAction(TacticalAttackResult.Kind.BRACE, null));
            assertThrows(IllegalArgumentException.class, () ->
                scene.trySpearAction(TacticalAttackResult.Kind.BRACE, null));
            assertEquals(before, scene.getSpearClashState());
            assertEquals(0, scene.getTacticalTimeQuanta());
            assertEquals(6, scene.getHunterHealth());
            assertEquals(4, scene.getCreatureHealth());
            assertNull(scene.getLastResolution());
        }
    }

    @Test
    void p306LethalAndMutualContactsKeepDamageBodyAndStop() {
        for (int[] health : new int[][]{{1, 4}, {6, 1}, {1, 1}}) {
            WorldGeometry geometry = WorldGeometry.empty();
            SpearClashConfig config = SpearClashConfig.v2(Facing.E, 42);
            HunterState hunter = new HunterState(at(0, 0), 1, .4, 6).withDamage(6 - health[0]);
            CreaturePatrolState wolf = new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)),
                BEHAVIOR, .4, geometry, 4).withDamage(4 - health[1]);
            WorldSceneState scene = new WorldSceneState(hunter, wolf, GRID, geometry, config, 0,
                cursor -> cursor == 0 ? .5 : .25, WolfTurn.ready(false, false), false);
            scene.enterTactical();
            TacticalAttackResult result = scene.trySpearAction(TacticalAttackResult.Kind.BRACE, null);
            TacticalAttackResult.ClashFact contact = result.getClash().getLastContact();
            assertEquals(Result.GRAZED_PAST, contact.getContact());
            assertEquals(Math.max(0, health[0] - 1), contact.getHunterHealth());
            assertEquals(Math.max(0, health[1] - 1), contact.getWolfHealth());
            assertEquals(at(-1, 1), scene.getCreaturePosition());
            assertEquals(2, scene.getSpearClashState().getRandomCursor());
            assertEquals(4, result.getEndQuanta());
            assertEquals(SpearClashState.StopReason.TERMINAL, result.getClash().getStopReason());
            assertTrue(result.getClash().getTimeline().stream().noneMatch(f ->
                f.getType() == TacticalAttackResult.EventType.BITE));
        }
    }

    @Test
    void p307AdjacentLandingUsesOrdinaryAiAndLosForLaterBite() {
        for (boolean blockedLos : new boolean[]{false, true}) {
            StaticAabb wall = new StaticAabb(-.55, .45, .1, .1);
            WorldGeometry geometry = blockedLos
                ? new WorldGeometry(Arrays.asList(wall)) : WorldGeometry.empty();
            SpearClashConfig config = SpearClashConfig.v2(Facing.E, 42);
            WorldSceneState scene = new WorldSceneState(new HunterState(at(0, 0), 1, .4, 6),
                new CreaturePatrolState(Arrays.asList(at(2, 0), at(3, 0)), BEHAVIOR, .4, geometry, 4),
                GRID, geometry, config, 0, cursor -> cursor == 0 ? .5 : .25,
                WolfTurn.ready(false, false), false);
            scene.enterTactical();
            TacticalAttackResult result = scene.trySpearAction(TacticalAttackResult.Kind.BRACE, null);
            TacticalAttackResult.ClashFact contact = result.getClash().getTimeline().stream()
                .filter(f -> f.getContact() == Result.GRAZED_PAST).findFirst().get();
            assertEquals(at(-1, 1), SpearClash.last(contact.getRoute()));
            assertEquals(blockedLos, !geometry.hasLineOfSight(at(-1, 1), at(0, 0)));
            TacticalAttackResult.ClashFact preparation = result.getClash().getTimeline().stream()
                .filter(f -> f.getType() == TacticalAttackResult.EventType.BITE_PREPARATION_STARTED)
                .findFirst().get();
            assertEquals(blockedLos ? 8 : 6, preparation.getOffset());
            assertEquals(blockedLos ? at(0, 1) : at(-1, 1),
                preparation.getObservation().getWolfPosition());
            assertEquals(blockedLos, result.getClash().getTimeline().stream().anyMatch(f ->
                f.getType() == TacticalAttackResult.EventType.WOLF_MOVED));
            assertTrue(result.getClash().getTimeline().stream().noneMatch(f ->
                f.getType() == TacticalAttackResult.EventType.BITE && f.getOffset() == contact.getOffset()));
        }
    }
}
