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
        return scene(config, hunter, wolf, health, now, turn, false, null, walls);
    }

    private WorldSceneState scene(SpearClashConfig config, WorldPosition hunter, WorldPosition wolf,
                                  int health, long now, WolfTurn turn, boolean braced,
                                  java.util.function.LongToDoubleFunction sample, StaticAabb... walls) {
        WorldGeometry geometry = new WorldGeometry(Arrays.asList(walls));
        int hunterMax = config.getProfile().isV2() ? 6 : 4;
        int wolfMax = config.getProfile().isV2() ? 4 : 2;
        WorldSceneState scene = new WorldSceneState(new HunterState(hunter, 1, .4, hunterMax).withDamage(hunterMax - health),
            new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)), BEHAVIOR, .4, geometry, wolfMax),
            GRID, geometry, config, now, sample, turn, braced);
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

    private static List<ClashFact> facts(TacticalAttackResult result, EventType event) {
        return result.getClash().getTimeline().stream().filter(f -> f.getType() == event)
            .collect(Collectors.toList());
    }

    private static void samePreview(TacticalAttackResult preview, TacticalAttackResult result) {
        assertEquals(preview.getClash(), result.getClash());
        assertEquals(preview.getEndQuanta(), result.getEndQuanta());
        assertEquals(preview.getOutcome(), result.getOutcome());
        assertEquals(preview.getPositionAfter(), result.getPositionAfter());
        assertEquals(preview.getHunterAfter(), result.getHunterAfter());
        assertEquals(preview.getCreatureAfter(), result.getCreatureAfter());
    }

    private TacticalAttackResult verified(WorldSceneState scene, Kind kind, Facing target) {
        SpearClashState original = scene.getSpearClashState();
        TacticalAttackResult previous = scene.getLastResolution();
        long now = scene.getTacticalTimeQuanta();
        WorldPosition h = scene.getHunterPosition(), w = scene.getCreaturePosition();
        int hh = scene.getHunterHealth(), wh = scene.getCreatureHealth();
        TacticalAttackResult preview = scene.previewSpearAction(kind, target);
        samePreview(preview, scene.previewSpearAction(kind, target));
        assertEquals(original, scene.getSpearClashState());
        assertSame(previous, scene.getLastResolution());
        assertEquals(now, scene.getTacticalTimeQuanta());
        assertEquals(h, scene.getHunterPosition());
        assertEquals(w, scene.getCreaturePosition());
        assertEquals(hh, scene.getHunterHealth());
        assertEquals(wh, scene.getCreatureHealth());
        TacticalAttackResult actual = scene.trySpearAction(kind, target);
        samePreview(preview, actual);
        assertEquals(preview.getPlannedDurationQuanta(), actual.getPlannedDurationQuanta());
        assertEquals(preview.getModeAfter(), actual.getModeAfter());
        if (actual.isAccepted()) assertSame(actual, scene.getLastResolution());
        else {
            assertSame(previous, scene.getLastResolution());
            assertEquals(original, scene.getSpearClashState());
            assertEquals(now, scene.getTacticalTimeQuanta());
        }
        return actual;
    }

    @Test
    void g01g13AllFacingPairsAndReadyStance() {
        for (Facing from : Facing.values()) for (Facing to : Facing.values()) {
            for (boolean ready : new boolean[]{false, true}) {
                WorldSceneState scene = scene(SpearClashConfig.v2(from, 3), at(0,0), at(3,0),
                    6, 0, WolfTurn.recovering(100, false));
                if (ready) verified(scene, Kind.BRACE, null);
                long start = scene.getTacticalTimeQuanta();
                long turn = from.stepsTo(to) * 2L;
                TacticalAttackResult r = verified(scene, Kind.BRACE, to);
                if (ready && from == to) {
                    assertFalse(r.isAccepted());
                    assertFalse(verified(scene, Kind.BRACE, null).isAccepted());
                    continue;
                }
                assertEquals(turn + 2, r.getPlannedDurationQuanta());
                assertEquals(start + turn + 2, r.getEndQuanta());
                assertEquals(to, r.getClash().getTargetFacing());
                assertEquals(turn == 0 ? Arrays.asList() : Arrays.asList(turn), times(r, TURN_COMPLETED));
                assertEquals(Arrays.asList(turn), times(r, BRACE_PREPARATION_STARTED));
                assertEquals(Arrays.asList(turn + 2), times(r, BRACE_READY));
                assertEquals(ready ? Arrays.asList(0L) : Arrays.asList(), times(r, STANCE_RELEASED));
                assertEquals(100 - r.getEndQuanta(), scene.getSpearClashState().getWolfRemaining());
                assertEquals(0, scene.getSpearClashState().getRandomCursor());
                assertEquals(to, scene.getSpearClashState().getFacing());
                assertTrue(scene.getSpearClashState().isBraced());
                assertEquals(SpearClashState.StopReason.GUARD_LIMIT, r.getClash().getStopReason());
            }
            WorldSceneState turnScene = scene(SpearClashConfig.v2(from, 3), at(0,0), at(3,0),
                6, 0, WolfTurn.recovering(100, false));
            TacticalAttackResult turn = verified(turnScene, Kind.TURN, to);
            assertEquals(from != to, turn.isAccepted());
            assertEquals(from.stepsTo(to) * 2L, turnScene.getTacticalTimeQuanta());
            assertFalse(turnScene.getSpearClashState().isBraced());
            assertFalse(verified(turnScene,Kind.TURN,null).isAccepted());
        }
    }

    private TacticalAttackResult directedContact(boolean braced, boolean bite, long contact, int hp, Facing target) {
        WorldPosition w = bite ? at(1,0) : at(0,3);
        WorldSceneState scene = scene(SpearClashConfig.v2(Facing.E, 3), at(0,0), w, hp, 0,
            bite ? bite(w, at(0,0), contact) : leap(0,3,contact), braced, null);
        return verified(scene, Kind.BRACE, target);
    }

    @Test
    void g02ToG05AndG13StagesAndRecovery() {
        for (boolean braced : new boolean[]{false,true}) {
            TacticalAttackResult r = directedContact(braced, false, 4, 6, Facing.W);
            assertEquals(Arrays.asList(8L), times(r, TURN_COMPLETED));
            assertEquals(Arrays.asList(8L), times(r, BRACE_PREPARATION_STARTED));
            assertEquals(Arrays.asList(9L), times(r, ACTION_INTERRUPTED));
            assertEquals(11, r.getEndQuanta());
            assertEquals(4, r.getHunterAfter());
            r = directedContact(braced, false, 3, 6, Facing.N);
            assertEquals(Arrays.asList(4L), times(r, TURN_COMPLETED));
            assertEquals(Arrays.asList(4L), times(r, BRACE_WAITING_RECOVERY));
            assertEquals(Arrays.asList(5L), times(r, BRACE_PREPARATION_STARTED));
            assertEquals(Arrays.asList(7L), times(r, BRACE_READY));
            assertEquals(10, r.getEndQuanta());
            assertEquals(6, r.getPlannedDurationQuanta());
            for (boolean bite : new boolean[]{false,true}) {
                r = directedContact(braced, bite, 4, 6, Facing.N);
                assertEquals(Arrays.asList(4L), times(r, TURN_COMPLETED));
                assertEquals(Arrays.asList(6L), times(r, BRACE_PREPARATION_STARTED));
                assertEquals(bite ? 9 : 11, r.getEndQuanta());
                assertEquals(4, r.getHunterAfter());
                assertEquals(bite ? Arrays.asList(7L) : Arrays.asList(), times(r, ACTION_INTERRUPTED));
                r = directedContact(braced, bite, 5, 6, Facing.N);
                assertEquals(Arrays.asList(4L), times(r, BRACE_PREPARATION_STARTED));
                assertEquals(Arrays.asList(5L), times(r, ACTION_INTERRUPTED));
                assertTrue(times(r, BRACE_READY).isEmpty());
                assertEquals(7, r.getEndQuanta());
                assertEquals(Facing.N, r.getClash().getAfter().getFacing());
                assertFalse(r.getClash().getAfter().isBraced());
            }
        }
        for (boolean bite : new boolean[]{false,true}) {
            TacticalAttackResult r = directedContact(false, bite, 1, 6, Facing.E);
            assertEquals(Arrays.asList(0L), times(r, BRACE_PREPARATION_STARTED));
            assertEquals(Arrays.asList(1L), times(r, ACTION_INTERRUPTED));
            assertEquals(3, r.getEndQuanta());
        }
    }

    @Test
    void g06RepeatedBitesAndG07DeathCancelOnlyFutureStages() {
        for (int hp : new int[]{6,2}) {
            WorldSceneState scene = scene(at(1,0), hp, 0, WolfTurn.ready(false,false));
            TacticalAttackResult r = verified(scene, Kind.BRACE, Facing.W);
            if (hp == 2) {
                assertEquals(4, r.getEndQuanta());
                assertEquals(0, r.getHunterAfter());
                assertTrue(times(r, TURN_COMPLETED).isEmpty());
            } else {
                assertEquals(Arrays.asList(1L,4L,7L,10L), times(r, BITE));
                assertEquals(Arrays.asList(8L), times(r, TURN_COMPLETED));
                assertEquals(Arrays.asList(9L), times(r, BRACE_PREPARATION_STARTED));
                assertEquals(12, r.getEndQuanta());
                assertEquals(2, r.getHunterAfter());
            }
        }
        for (boolean braced : new boolean[]{false,true}) for (boolean bite : new boolean[]{false,true})
            for (long contact : new long[]{3,4,5}) {
                TacticalAttackResult r = directedContact(braced, bite, contact, 1, Facing.N);
                assertEquals(contact, r.getEndQuanta());
                assertEquals(0, r.getHunterAfter());
                assertEquals(contact < 4 ? Facing.E : Facing.N, r.getClash().getAfter().getFacing());
                assertEquals(Arrays.asList(contact), times(r, ACTION_INTERRUPTED));
                assertTrue(times(r, BRACE_READY).isEmpty());
                assertTrue(times(r, HUNTER_RECOVERY_STARTED).isEmpty());
                assertEquals(SpearClashState.StopReason.TERMINAL, r.getClash().getStopReason());
            }
    }

    @Test
    void g08ReadyBeforeContact() {
        for (boolean bite : new boolean[]{false,true}) {
            WorldPosition w = bite ? at(1,0) : at(3,0);
            WorldSceneState scene = scene(SpearClashConfig.v2(Facing.E, 3), at(0,0), w, 6, 0,
                bite ? bite(w,at(0,0),4) : leap(3,0,4), false, n -> 0);
            TacticalAttackResult r = verified(scene, Kind.BRACE, Facing.NE);
            assertEquals(Arrays.asList(4L), times(r, BRACE_READY));
            assertTrue(times(r, ACTION_INTERRUPTED).isEmpty());
            assertEquals(6, r.getEndQuanta());
            assertEquals(bite ? 5 : 6, r.getHunterAfter());
            assertEquals(bite ? 4 : 3, r.getCreatureAfter());
            List<EventType> events = r.getClash().getTimeline().stream().map(ClashFact::getType).collect(Collectors.toList());
            assertTrue(events.indexOf(BRACE_READY) < events.indexOf(bite ? BITE : LEAP_CONTACT));
        }
    }

    @Test
    void g08SyntheticContactOnTurnAndRecoveryDeadlineExtendsRecovery() throws ReflectiveOperationException {
        // Эта комбинация не возникает при штатном contactGuard. Изолируем порядок пакета,
        // оставляя production-планировщик и настройки warning неизменными.
        WorldSceneState scene = scene(at(0,3),6,0,leap(0,3,4));
        java.lang.reflect.Field state = WorldSceneState.class.getDeclaredField("state");
        state.setAccessible(true);
        Object before = state.get(scene);
        Class<?> transitionType = Class.forName(WorldSceneState.class.getName()+"$TacticalTransition");
        java.lang.reflect.Constructor<?> constructor = transitionType.getDeclaredConstructor(WorldSceneState.class,
            before.getClass(),Kind.class,CellCoordinates.class,Facing.class,long.class);
        constructor.setAccessible(true);
        Object transition = constructor.newInstance(scene,before,Kind.BRACE,null,Facing.N,6L);
        java.lang.reflect.Field recovery = transitionType.getDeclaredField("hunterRecovery");
        recovery.setAccessible(true);
        recovery.setLong(transition,4);
        java.lang.reflect.Method batch = transitionType.getDeclaredMethod("resolveBatch",long.class);
        batch.setAccessible(true);
        batch.invoke(transition,4L);
        assertEquals(6,recovery.getLong(transition));
        batch.invoke(transition,6L);
        java.lang.reflect.Field factsField = transitionType.getDeclaredField("clashFacts");
        factsField.setAccessible(true);
        List<?> raw = (List<?>)factsField.get(transition);
        List<ClashFact> facts = raw.stream().map(ClashFact.class::cast).collect(Collectors.toList());
        assertEquals(Arrays.asList(6L),facts.stream().filter(f->f.getType()==HUNTER_RECOVERY_ENDED)
            .map(ClashFact::getOffset).collect(Collectors.toList()));
        assertEquals(Arrays.asList(6L),facts.stream().filter(f->f.getType()==BRACE_PREPARATION_STARTED)
            .map(ClashFact::getOffset).collect(Collectors.toList()));
        assertSame(before,state.get(scene));
    }

    private void assertRollback(WorldSceneState scene, Facing target, Class<? extends Throwable> error) {
        SpearClashState before = scene.getSpearClashState();
        TacticalAttackResult last = scene.getLastResolution();
        long now = scene.getTacticalTimeQuanta();
        int hp = scene.getHunterHealth(), wolfHp = scene.getCreatureHealth();
        WorldPosition h = scene.getHunterPosition(), w = scene.getCreaturePosition();
        for (boolean apply : new boolean[]{false,true,false}) {
            assertThrows(error, () -> {
                if (apply) scene.trySpearAction(Kind.BRACE, target);
                else scene.previewSpearAction(Kind.BRACE, target);
            });
            assertEquals(before, scene.getSpearClashState());
            assertSame(last, scene.getLastResolution());
            assertEquals(now, scene.getTacticalTimeQuanta());
            assertEquals(hp, scene.getHunterHealth());
            assertEquals(wolfHp, scene.getCreatureHealth());
            assertEquals(h, scene.getHunterPosition());
            assertEquals(w, scene.getCreaturePosition());
        }
    }

    @Test
    void g09CheckedTimesAndLateRollback() {
        long m = Long.MAX_VALUE;
        StaticAabb[] cage = {new StaticAabb(-1.5,-1.5,.1,3.1), new StaticAabb(1.5,-1.5,.1,3.1),
            new StaticAabb(-1.5,-1.5,3.1,.1), new StaticAabb(-1.5,1.5,3.1,.1)};
        for (long start : new long[]{m-3,m-5}) {
            WorldSceneState scene = scene(SpearClashConfig.v2(Facing.E,3), at(5,0), at(0,0),6,start,
                WolfTurn.ready(false,false), cage);
            assertRollback(scene, Facing.N, ArithmeticException.class);
        }
        WorldSceneState edge = scene(SpearClashConfig.v2(Facing.E,3), at(5,0), at(0,0),6,m-6,
            WolfTurn.ready(false,false), cage);
        assertEquals(m, verified(edge, Kind.BRACE, Facing.N).getEndQuanta());
        for (boolean ready : new boolean[]{false,true}) for (long start : new long[]{m-6,m-7}) {
            WorldSceneState scene = scene(SpearClashConfig.v2(Facing.E,3), at(0,0), at(1,0),6,start,
                bite(at(1,0),at(0,0),start+4), ready, null);
            assertRollback(scene, Facing.N, ArithmeticException.class);
        }
        for (Facing facing : new Facing[]{Facing.N, Facing.NE}) {
            SpearClashConfig overflow = new SpearClashConfig(Facing.E,3,2,2,2,2,35,35,30,
                SpearCombatProfile.v2(),Long.MAX_VALUE,2,8,1,2,45);
            assertRollback(scene(overflow,at(0,0),at(3,0),6,0,WolfTurn.recovering(100,false)),
                facing, ArithmeticException.class);
        }
        WorldSceneState badSample = scene(SpearClashConfig.v2(Facing.E,3),at(0,0),at(3,0),6,0,
            leap(3,0,4),false,n -> Double.NaN);
        assertRollback(badSample,Facing.NE,IllegalArgumentException.class);
    }

    @Test
    void g14SideThreatCanBeAnsweredByDirectedBraceOnContactBoundary() {
        for (Facing target : new Facing[]{Facing.NE, Facing.N}) {
            WorldSceneState flank = scene(at(1,1),6,0,WolfTurn.recovering(2,false),
                new StaticAabb(.45,.45,.1,.1));
            assertEquals(SpearClashState.StopReason.SIDE_THREAT, verified(flank,Kind.BRACE,null).getClash().getStopReason());
            TacticalAttackResult r = verified(flank,Kind.BRACE,target);
            assertEquals(4, r.getStartQuanta());
            assertEquals(Arrays.asList(0L),times(r,STANCE_RELEASED));
            assertEquals(Arrays.asList(4L),times(r,LEAP_CONTACT));
            if (target == Facing.NE) {
                assertEquals(Arrays.asList(4L),times(r,BRACE_READY));
                assertEquals(SpearClashState.Result.REPELLED,r.getClash().getLastContact().getContact());
            } else {
                assertEquals(Arrays.asList(4L),times(r,TURN_COMPLETED));
                assertEquals(Arrays.asList(6L),times(r,BRACE_PREPARATION_STARTED));
                assertEquals(SpearClashState.Result.HIT,r.getClash().getTimeline().stream()
                    .filter(f -> f.getType()==LEAP_CONTACT).findFirst().get().getContact());
            }
        }
    }

    @Test
    void g15NominalResponseUsesAvailablePriceAndRepresentableTime() {
        StaticAabb[] walls = {new StaticAabb(-.65,-.65,.1,1.3), new StaticAabb(.55,-.65,.1,1.3),
            new StaticAabb(-.65,-.65,1.3,.1), new StaticAabb(-.65,.55,1.3,.1)};
        WorldGeometry geometry = new WorldGeometry(Arrays.asList(walls));
        HunterState h = new HunterState(at(0,0),1,.4,6);
        CreaturePatrolState w = new CreaturePatrolState(Arrays.asList(at(0,3),at(1,3)), BEHAVIOR,.4,geometry,4);
        WorldSceneState scene = new WorldSceneState(h,w,GRID,geometry,SpearClashConfig.v2(Facing.E,3));
        for (long remaining : new long[]{3,4,5,6}) {
            assertEquals(remaining >= 4,scene.hasTimelySideResponse(h,w,Facing.E,true,Facing.N,0,remaining));
        }
        assertFalse(scene.hasTimelySideResponse(h,w,Facing.E,true,Facing.N,Long.MAX_VALUE-3,4));
        WorldSceneState open = new WorldSceneState(h,w,GRID,WorldGeometry.empty(),SpearClashConfig.v2(Facing.E,3));
        assertTrue(open.hasTimelySideResponse(h,w,Facing.E,true,Facing.N,0,3));
        WorldSceneState regression = new WorldSceneState(h,w,GRID,geometry,new SpearClashConfig(Facing.E,3));
        assertFalse(regression.hasTimelySideResponse(h,w,Facing.E,true,Facing.N,0,3));
        assertTrue(regression.hasTimelySideResponse(h,w,Facing.E,true,Facing.N,0,4));
        WorldSceneState flank = scene(at(1,1),6,0,WolfTurn.recovering(2,false),
            new StaticAabb(.45,.45,.1,.1));
        assertEquals(SpearClashState.StopReason.SIDE_THREAT, verified(flank,Kind.BRACE,null).getClash().getStopReason());
        assertNotEquals(SpearClashState.StopReason.SIDE_THREAT, verified(flank,Kind.WAIT,null).getClash().getStopReason());
    }

    private WolfTurn leap(int x, int y, long contact) {
        SpearClash geometry = new SpearClash(GRID, WorldGeometry.empty(), SpearClashConfig.v2(Facing.E, 3));
        return WolfTurn.preparing(geometry.plan(at(0, 0), at(x, y)), contact - 2, contact, false).launch();
    }

    private WorldSceneState g10Prefix() {
        WorldSceneState scene = scene(SpearClashConfig.v2(Facing.E, -4026542528460249369L),
            at(0, 0), at(3, 0), 6, 0, WolfTurn.ready(false, false));
        scene.trySpearAction(Kind.BRACE, null);
        scene.tryMoveHunterTo(cell(0, 1));
        scene.trySpearAction(Kind.BRACE, null);
        for (int[] move : new int[][]{{0,0},{-1,1},{-2,1},{-2,0},{-1,0},{-2,-1}}) {
            assertEquals(TacticalMoveResult.SUCCESS, scene.tryMoveHunterTo(cell(move[0], move[1])));
        }
        TacticalAttackResult sideEntry = scene.trySpearAction(Kind.BRACE, null);
        // Раньше q29 WOLF_MOVED продолжался до BITE q30 и решения q32.
        // Теперь свободный охотник получает решение на q29 до укуса.
        assertEquals(29, sideEntry.getEndQuanta());
        assertEquals(SpearClashState.StopReason.SIDE_THREAT, sideEntry.getClash().getStopReason());
        assertEquals(Arrays.asList(3L), times(sideEntry, WOLF_MOVED));
        assertTrue(times(sideEntry, BITE).isEmpty());
        assertEquals(at(-2, -1), scene.getHunterPosition());
        assertEquals(at(-2, 0), scene.getCreaturePosition());
        assertEquals(4, scene.getHunterHealth());
        assertEquals(4, scene.getCreatureHealth());
        assertEquals(1, scene.getSpearClashState().getRandomCursor());
        scene.tryMoveHunterTo(cell(-3, -2));
        scene.tryMoveHunterTo(cell(-4, -2));
        scene.trySpearAction(Kind.BRACE, null);
        // Исторический префикс: q43, H/W=(-4,-2)/(-6,-2), HP 2/3, cursor 2.
        assertEquals(40, scene.getTacticalTimeQuanta());
        assertEquals(3, scene.getHunterHealth());
        assertEquals(3, scene.getCreatureHealth());
        assertEquals(at(-4, -2), scene.getHunterPosition());
        assertEquals(at(-5, -2), scene.getCreaturePosition());
        assertEquals(2, scene.getSpearClashState().getRandomCursor());
        return scene;
    }

    @Test
    void g02LeapDoesNotInterruptTurn() {
        WorldSceneState scene = scene(at(0, 3), 6, 0, leap(0, 3, 4));
        TacticalAttackResult r = verified(scene, Kind.TURN, Facing.W);
        assertEquals(Arrays.asList(4L), times(r, LEAP_CONTACT));
        assertEquals(Arrays.asList(8L), times(r, TURN_COMPLETED));
        assertTrue(times(r, ACTION_INTERRUPTED).isEmpty());
        assertEquals(8, r.getEndQuanta());
        assertEquals(Facing.W, scene.getSpearClashState().getFacing());
        assertEquals(5, scene.getHunterHealth());
    }

    @Test
    void g10SavedSeedTurnAndDirectedBrace() {
        WorldSceneState scene = g10Prefix();
        TacticalAttackResult r = verified(scene, Kind.TURN, Facing.N);
        // Нелетальный укус на q41 не прерывает TURN; q44 завершает поворот до второго укуса.
        assertEquals(Arrays.asList(1L, 4L), times(r, BITE));
        assertTrue(times(r, LEAP_CONTACT).isEmpty());
        assertEquals(Arrays.asList(4L), times(r, TURN_COMPLETED));
        assertTrue(times(r, ACTION_INTERRUPTED).isEmpty());
        assertTrue(r.getClash().getTimeline().indexOf(facts(r, TURN_COMPLETED).get(0))
            < r.getClash().getTimeline().indexOf(facts(r, BITE).get(1)));
        assertEquals(46, r.getEndQuanta());
        assertEquals(1, r.getHunterAfter());
        assertEquals(3, r.getCreatureAfter());
        assertEquals(SpearClashState.StopReason.HUNTER_READY, r.getClash().getStopReason());
        assertEquals(2, scene.getSpearClashState().getRandomCursor());
        assertEquals(Facing.N, scene.getSpearClashState().getFacing());
        scene = g10Prefix();
        r = verified(scene, Kind.BRACE, Facing.N);
        assertEquals(47, r.getEndQuanta());
        assertEquals(6, r.getPlannedDurationQuanta());
        assertEquals(Arrays.asList(4L), times(r, TURN_COMPLETED));
        assertEquals(Arrays.asList(1L, 4L, 7L), times(r, BITE));
        assertEquals(Arrays.asList(6L), times(r, BRACE_PREPARATION_STARTED));
        assertEquals(Arrays.asList(7L), times(r, ACTION_INTERRUPTED));
        assertTrue(times(r, BRACE_READY).isEmpty());
        assertEquals(0, r.getHunterAfter());
        assertEquals(3, r.getCreatureAfter());
        assertEquals(SpearClashState.StopReason.TERMINAL, r.getClash().getStopReason());
        assertEquals(2, scene.getSpearClashState().getRandomCursor());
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
    void f12SavedPlaytestSeedInterceptsAtFirstPhysicalContact() {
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
        assertEquals(Arrays.asList(2L), times(attack, LEAP_CONTACT));
        assertEquals(Outcome.INTERCEPT_SUCCESS, attack.getOutcome());
        assertTrue(times(attack, HIT).isEmpty());
        assertEquals(4, scene.getHunterHealth());
        assertEquals(2, scene.getCreatureHealth());
        assertEquals(at(3, -3), scene.getCreaturePosition());
        assertEquals(3, scene.getSpearClashState().getRandomCursor());
        assertEquals(.04868819122861501, SpearClash.sample(2831069550922993898L, 2));
        ClashFact intercept = attack.getClash().getLastContact();
        assertEquals(SpearClashState.Result.INTERCEPT_SUCCESS, intercept.getContact());
        assertEquals(2, intercept.getOffset());
        assertEquals(3, intercept.getRoute().size());
        assertEquals(at(3, -3), intercept.getRoute().get(0));
        assertEquals(3.4343145750507618, intercept.getRoute().get(1).getX(), 1e-14);
        assertEquals(-3.4343145750507618, intercept.getRoute().get(1).getY(), 1e-14);
        assertEquals(at(3, -3), intercept.getRoute().get(2));
        assertEquals(33, scene.getTacticalTimeQuanta());
        scene.tryMoveHunterTo(cell(5, -5));
        assertEquals(35, scene.getTacticalTimeQuanta());
        scene.tryMoveHunterTo(cell(6, -6));
        assertEquals(37, scene.getTacticalTimeQuanta());
        TacticalAttackResult followup = verified(scene, Kind.BRACE, null);
        assertEquals(Arrays.asList(2L), times(followup, LEAP_MISSED));
        assertEquals(Arrays.asList(10L), times(followup, LEAP_CONTACT));
        assertEquals(51, followup.getEndQuanta());
        assertEquals(3, scene.getHunterHealth());
        assertEquals(2, scene.getCreatureHealth());
        assertEquals(at(5, -5), scene.getCreaturePosition());
        assertEquals(4, scene.getSpearClashState().getRandomCursor());
        TacticalAttackResult bite = verified(scene, Kind.BRACE, null);
        assertEquals(Arrays.asList(1L), times(bite, BITE));
        assertEquals(54, bite.getEndQuanta());
        assertEquals(2, scene.getHunterHealth());
        assertEquals(2, scene.getCreatureHealth());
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
