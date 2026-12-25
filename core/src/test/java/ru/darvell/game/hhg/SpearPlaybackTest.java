package ru.darvell.game.hhg;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.*;
import ru.darvell.game.hhg.domain.scene.*;
import ru.darvell.game.hhg.domain.tactical.*;
import ru.darvell.game.hhg.domain.world.*;

import static org.junit.jupiter.api.Assertions.*;

class SpearPlaybackTest {
    private WorldSceneState p4Scene(long seed, int hunterHp, int wolfHp) {
        WorldGeometry geometry = WorldGeometry.empty();
        TacticalGrid grid = new TacticalGrid(-.5, -.5, 1);
        WorldSceneState scene = new WorldSceneState(
            new HunterState(new WorldPosition(0, 0), 1, .4, 6).withDamage(6 - hunterHp),
            new CreaturePatrolState(Arrays.asList(new WorldPosition(2, 0), new WorldPosition(3, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, 4)
                .withDamage(4 - wolfHp), grid, geometry, SpearClashConfig.v2(Facing.E, seed));
        scene.enterTactical();
        scene.tryMoveHunterTo(new CellCoordinates(1, 0));
        return scene;
    }

    private TacticalAttackResult p4Result(long seed, int hunterHp, int wolfHp) {
        WorldSceneState scene = p4Scene(seed, hunterHp, wolfHp);
        TacticalAttackResult preview = scene.previewAttackCreature(new CellCoordinates(2, 0));
        assertFalse(CombatHud.risk(preview).contains("INTERCEPT_"));
        return scene.tryAttackCreature(new CellCoordinates(2, 0));
    }

    @Test void firstScreenAcceptsAllP4OutcomesWithoutEarlyReveal() throws Exception {
        for (long seed : new long[] {3, 4, 2831069550922993898L}) {
            WorldSceneState scene = p4Scene(seed, 6, 4);
            TacticalAttackResult result = scene.tryAttackCreature(new CellCoordinates(2, 0));
            TacticalGrid grid = new TacticalGrid(-.5, -.5, 1);
            FirstScreen screen = new FirstScreen(scene, grid, WorldGeometry.empty(),
                new com.badlogic.gdx.utils.viewport.FitViewport(20, 15, new com.badlogic.gdx.graphics.OrthographicCamera()), null);
            java.util.concurrent.atomic.AtomicInteger published = new java.util.concurrent.atomic.AtomicInteger();
            screen.setCombatDebugSink(r -> published.incrementAndGet());
            java.lang.reflect.Method play = FirstScreen.class.getDeclaredMethod("playResolution",
                TacticalAttackResult.class, double.class);
            play.setAccessible(true);
            play.invoke(screen, result, .24);
            assertEquals(1, published.get());
            assertTrue(screen.isBusy());
            assertEquals(6, screen.visualHealth(true));
            assertEquals(4, screen.visualHealth(false));
            java.lang.reflect.Method gate = FirstScreen.class.getDeclaredMethod("inputLocked");
            gate.setAccessible(true);
            assertTrue((Boolean) gate.invoke(screen));
            screen.pausePlayback();
            double before = screen.playbackSeconds();
            screen.combatPlayback().advance(1, screen.combatHistory());
            assertEquals(before, screen.playbackSeconds());
            screen.stepPlayback();
            assertEquals(1, published.get());
        }
    }

    @Test void p4PlaybackShowsContactReboundSpentAttackAndTerminal() {
        for (long seed : new long[] {3, 4, 2831069550922993898L}) {
            TacticalAttackResult result = p4Result(seed, 6, 4);
            TacticalAttackResult.ClashFact contact = result.getClash().getLastContact();
            assertEquals(2, contact.getOffset());
            assertEquals(new WorldPosition(2, 0), SpearPlayback.wolfPosition(result.getClash(), 0));
            assertEquals(new WorldPosition(1.8, 0), SpearPlayback.wolfPosition(result.getClash(),
                2 * SpearPlayback.QUANTUM_SECONDS));
            assertEquals(new WorldPosition(2, 0), SpearPlayback.wolfPosition(result.getClash(),
                2 * SpearPlayback.QUANTUM_SECONDS + SpearPlayback.CONTACT_SECONDS + SpearPlayback.SEGMENT_SECONDS));
            assertEquals(result.getHunterBefore(), SpearPlayback.health(result, .1, true));
            assertEquals(result.getHunterAfter(), SpearPlayback.health(result, SpearPlayback.duration(result), true));
            assertEquals(result.getCreatureAfter(), SpearPlayback.health(result, SpearPlayback.duration(result), false));
            assertTrue(SpearPlayback.phase(result, .2).startsWith("Контакт"));
            assertEquals("Отскок", SpearPlayback.phase(result, .4));
            assertEquals("ATTACK_SPENT", contact.getObservation().getHunterPhase());
            assertEquals(TacticalAttackResult.ContactCause.HUNTER_BODY, contact.getContactCause());
            assertEquals(result.getOutcome(), contact.getAttackOutcome());
            assertEquals(result.getHunterDamage(), contact.getHunterDamage());
            assertEquals(result.getCreatureDamage(), contact.getWolfDamage());
            assertEquals(Long.valueOf(6), contact.getOccupiedUntil());
            assertEquals(result.getClash().getAfter().getContactGuard(), contact.getContactGuard());
            CombatTimeScale scale = CombatTimeScale.from(contact.getObservation(), 4, null);
            assertTrue(scale.tracks.get(0).segments.stream().anyMatch(s ->
                s.phase.equals("Атака израсходована") && s.end == 6));
            String trace = CombatDebugLog.format("V2", seed, result, CombatDebugLog.Mode.TRACE);
            assertTrue(trace.contains("ATTACK_CONSUMED"));
            assertTrue(trace.contains("contact=INTERCEPT_"));
            assertFalse(trace.contains(" q=6 HIT "));
            CombatPlayback playback = new CombatPlayback(result, SpearPlayback.duration(result));
            CombatHistory history = new CombatHistory();
            playback.paused = true;
            playback.advance(10, history);
            assertEquals(result.getHunterBefore(), playback.visible().getHunterHealth());
            playback.step(history);
            while (!playback.complete()) playback.step(history);
            assertEquals(result.getHunterAfter(), playback.visible().getHunterHealth());
        }
        TacticalAttackResult success = p4Result(3, 6, 1);
        TacticalAttackResult trade = p4Result(4, 1, 1);
        TacticalAttackResult failed = p4Result(2831069550922993898L, 1, 4);
        for (TacticalAttackResult terminal : Arrays.asList(success, trade, failed)) {
            assertTrue(terminal.isAccepted());
            assertEquals(4, terminal.getEndQuanta());
            assertEquals(new WorldPosition(2, 0), terminal.getClash().getWolfAfter());
            assertTrue(CombatDebugLog.format("V2", 0, terminal, CombatDebugLog.Mode.COMPACT)
                .contains(terminal.getOutcome().name()));
        }
    }
    @Test void savedPlaytestsF12AndG10KeepPublishedResultsAcrossPresentationModes() {
        for(boolean f12:new boolean[]{true,false}) {
            WorldSceneState scene=v2(f12?2831069550922993898L:-4026542528460249369L,new WorldPosition(3,0),6,4);
            java.util.List<TacticalAttackResult> trace=new java.util.ArrayList<>();
            trace.add(scene.trySpearAction(TacticalAttackResult.Kind.BRACE,null));
            if(f12) {
                for(int[] move:new int[][]{{1,-1},{2,-2},{3,-3},{4,-4}}) {
                    scene.tryMoveHunterTo(new CellCoordinates(move[0],move[1])); trace.add(scene.getLastResolution());
                }
                trace.add(scene.trySpearAction(TacticalAttackResult.Kind.BRACE,Facing.NW));
                for(int[] move:new int[][]{{5,-5},{4,-4}}) { scene.tryMoveHunterTo(new CellCoordinates(move[0],move[1])); trace.add(scene.getLastResolution()); }
                trace.add(scene.tryAttackCreature(new CellCoordinates(3,-3)));
                for(int[] move:new int[][]{{5,-5},{6,-6}}) { scene.tryMoveHunterTo(new CellCoordinates(move[0],move[1])); trace.add(scene.getLastResolution()); }
                trace.add(scene.trySpearAction(TacticalAttackResult.Kind.BRACE,null));
                trace.add(scene.trySpearAction(TacticalAttackResult.Kind.BRACE,null));
                // P4 changes q31 to an intercept; the old commands now reach a later bite at q54.
                assertEquals(54,scene.getTacticalTimeQuanta()); assertEquals(2,scene.getHunterHealth()); assertEquals(2,scene.getCreatureHealth());
                assertEquals(SpearClashState.Result.HIT,
                    scene.getLastResolution().getClash().getLastContact().getContact());
            } else {
                scene.tryMoveHunterTo(new CellCoordinates(0,1)); trace.add(scene.getLastResolution());
                trace.add(scene.trySpearAction(TacticalAttackResult.Kind.BRACE,null));
                for(int[] move:new int[][]{{0,0},{-1,1},{-2,1},{-2,0},{-1,0},{-2,-1}}) { scene.tryMoveHunterTo(new CellCoordinates(move[0],move[1])); trace.add(scene.getLastResolution()); }
                trace.add(scene.trySpearAction(TacticalAttackResult.Kind.BRACE,null));
                for(int[] move:new int[][]{{-3,-2},{-4,-2}}) { scene.tryMoveHunterTo(new CellCoordinates(move[0],move[1])); trace.add(scene.getLastResolution()); }
                trace.add(scene.trySpearAction(TacticalAttackResult.Kind.BRACE,null));
                // Пеший боковой вход q29 теперь возвращает управление до укуса; префикс короче.
                assertEquals(40,scene.getTacticalTimeQuanta());
                trace.add(scene.trySpearAction(TacticalAttackResult.Kind.BRACE,Facing.N));
                // The earlier side landing makes the saved G10 continuation a normal bite.
                assertEquals(47,scene.getTacticalTimeQuanta()); assertEquals(0,scene.getHunterHealth()); assertEquals(3,scene.getCreatureHealth());
                assertEquals(SpearClashState.Result.HIT,
                    scene.getLastResolution().getClash().getLastContact().getContact());
            }
            TacticalAttackResult published=scene.getLastResolution();
            for(TacticalAttackResult r:trace) {
                java.util.List<String> expected=null;
                for(double speed:new double[]{1,.5,.25}) for(boolean stepping:new boolean[]{false,true}) {
                    CombatPlayback cursor=new CombatPlayback(r,SpearPlayback.duration(r)); cursor.speed=speed;
                    CombatHistory history=new CombatHistory(); cursor.advance(0,history);
                    int guard=0;
                    while(!cursor.complete() && guard++<20000) {
                        if(stepping) cursor.step(history); else cursor.advance(.03,history);
                        CombatTimeScale.from(cursor.visible(),cursor.now(),null);
                    }
                    assertTrue(cursor.complete());
                    if(expected==null) expected=history.snapshot(); else assertEquals(expected,history.snapshot());
                    for(CombatDebugLog.Mode mode:CombatDebugLog.Mode.values()) assertFalse(CombatDebugLog.format("V2",0,r,mode).isEmpty());
                }
            }
            assertSame(published,scene.getLastResolution());
        }
    }
    @Test void playbackMatrixProducesIdenticalPacketsAtEverySpeedAndStep() {
        java.util.List<TacticalAttackResult> results=new java.util.ArrayList<>();
        for(long seed:new long[]{3,1,0}) results.add(result(seed,2,false));
        results.add(result(3,2,true));
        results.add(v2(3,new WorldPosition(0,3),6,4).trySpearAction(TacticalAttackResult.Kind.BRACE,Facing.N));
        for(TacticalAttackResult r:results) {
            java.util.List<String> expected=null;
            for(double speed:new double[]{1,.5,.25}) for(boolean step:new boolean[]{false,true}) {
                CombatPlayback cursor=new CombatPlayback(r,SpearPlayback.duration(r));
                cursor.speed=speed;
                CombatHistory history=new CombatHistory();
                cursor.paused=true; cursor.advance(100,history);
                assertEquals(r.getStartQuanta(),cursor.now());
                cursor.paused=false;
                int guard=0;
                while(!cursor.complete() && guard++<10000) {
                    if(step) cursor.step(history); else cursor.advance(.013,history);
                }
                assertTrue(cursor.complete());
                java.util.List<String> actual=history.snapshot();
                if(expected==null) expected=actual; else assertEquals(expected,actual);
                assertEquals(r.getEndQuanta(),cursor.now());
            }
        }
    }
    private TacticalAttackResult result(long seed, int wolfHp, boolean side) {
        WorldGeometry geometry = WorldGeometry.empty();
        WorldPosition wolf = side ? new WorldPosition(0, 3) : new WorldPosition(3, 0);
        WorldSceneState scene = new WorldSceneState(
            new HunterState(new WorldPosition(0, 0), 1, .4).withDamage(side ? 3 : 0),
            new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry).withDamage(2 - wolfHp),
            new TacticalGrid(-.5, -.5, 1), geometry, new SpearClashConfig(Facing.E, seed));
        scene.enterTactical();
        return scene.trySpearAction(TacticalAttackResult.Kind.BRACE, null);
    }

    @Test
    void approachContactAftermathAndDeathAreSeparateForEveryRoute() {
        for (long seed : new long[] {3, 1, 0}) {
            for (int hp : new int[] {1, 2}) {
                TacticalAttackResult result = result(seed, hp, false);
                TacticalAttackResult.ClashFact fact = result.getClash().getLastContact();
                assertEquals(new WorldPosition(2.5, 0), SpearPlayback.wolfPosition(result.getClash(), .27));
                assertEquals(new WorldPosition(2, 0), SpearPlayback.wolfPosition(result.getClash(), .40));
                assertEquals(hp, SpearPlayback.health(result, .27, false));
                assertTrue(SpearPlayback.health(result, .4, false) > 0);
                double start = .36 + SpearPlayback.CONTACT_SECONDS;
                for (int i = fact.getContactIndex(); i < fact.getRoute().size(); i++) {
                    double seconds = start + (i - fact.getContactIndex()) * SpearPlayback.SEGMENT_SECONDS;
                    WorldPosition actual = SpearPlayback.wolfPosition(result.getClash(), seconds);
                    assertEquals(fact.getRoute().get(i).getX(), actual.getX(), 1e-8);
                    assertEquals(fact.getRoute().get(i).getY(), actual.getY(), 1e-8);
                }
                double end = SpearPlayback.duration(result);
                assertEquals(result.getCreatureAfter(), SpearPlayback.health(result, end, false));
                assertEquals(result.getClash().getWolfAfter(), SpearPlayback.wolfPosition(result.getClash(), end));
                assertEquals(4, SpearPlayback.combatQuanta(result.getClash(), .4), 1e-8);
            }
        }
    }

    @Test
    void lethalUnprotectedContactShowsApproachBeforeHunterDeath() {
        TacticalAttackResult result = result(3, 2, true);
        assertEquals(0, result.getHunterAfter());
        assertEquals(1, SpearPlayback.health(result, .35, true));
        assertEquals(new WorldPosition(0, 1), SpearPlayback.wolfPosition(result.getClash(), .4));
        assertEquals(1, SpearPlayback.health(result, .4, true));
        assertEquals(0, SpearPlayback.health(result, SpearPlayback.duration(result), true));
    }
    private WorldSceneState v2(long seed, WorldPosition wolf, int hunterHp, int wolfHp) {
        WorldGeometry geometry = WorldGeometry.empty();
        WorldSceneState scene = new WorldSceneState(
            new HunterState(new WorldPosition(0, 0), 1, .4, 6).withDamage(6 - hunterHp),
            new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, 4).withDamage(4 - wolfHp),
            new TacticalGrid(-.5, -.5, 1), geometry, SpearClashConfig.v2(Facing.E, seed));
        scene.enterTactical();
        return scene;
    }

    @Test
    void directedBraceShowsOldFacingContactWaitingAndPreparationCausally() {
        WorldSceneState scene = v2(3, new WorldPosition(0,3),6,4);
        TacticalAttackResult r = scene.trySpearAction(TacticalAttackResult.Kind.BRACE,Facing.N);
        assertEquals(11,r.getEndQuanta());
        assertEquals(Facing.E,SpearPlayback.visibleState(r.getClash(),3.9).getFacing());
        assertEquals(TacticalAttackResult.BraceStage.TURNING,SpearPlayback.visibleBraceStage(r.getClash(),3.9));
        assertEquals(Facing.N,SpearPlayback.visibleState(r.getClash(),4).getFacing());
        assertEquals(TacticalAttackResult.BraceStage.WAITING_RECOVERY,SpearPlayback.visibleBraceStage(r.getClash(),4));
        assertFalse(SpearPlayback.visibleState(r.getClash(),5.9).isBraced());
        assertEquals(TacticalAttackResult.BraceStage.PREPARING,SpearPlayback.visibleBraceStage(r.getClash(),6));
        assertFalse(SpearPlayback.visibleState(r.getClash(),7.9).isBraced());
        assertTrue(SpearPlayback.visibleState(r.getClash(),8).isBraced());
        assertEquals(6,SpearPlayback.health(r,.35,true));
        assertEquals(5,SpearPlayback.health(r,.37,true));
        assertTrue(SpearPlayback.phase(r,.37).contains("Контакт"));
        assertTrue(CombatHud.spearPlayback(r,5).contains("Ожидание восстановления"));
        assertTrue(CombatHud.spearPlayback(r,7).contains("Подготовка рогатины"));
        String log = CombatDebugLog.format("V2",3,r);
        assertTrue(log.contains("targetFacing=N"));
        assertTrue(log.indexOf("q=4 TURN_COMPLETED") < log.indexOf("q=4 LEAP_CONTACT"));
        assertTrue(log.indexOf("q=6 HUNTER_RECOVERY_ENDED") < log.indexOf("q=6 BRACE_PREPARATION_STARTED"));
    }

    @Test
    void oddBiteShowsItsOwnContactAndNoFlightOrBodyMotion() {
        WorldSceneState scene = v2(3, new WorldPosition(1, 1), 6, 4);
        assertTrue(CombatHud.phase(scene).contains("укус"));
        assertTrue(CombatHud.phase(scene).contains("0,5"));
        TacticalAttackResult result = scene.trySpearAction(TacticalAttackResult.Kind.BRACE, null);
        assertEquals(3, result.getDurationQuanta());
        assertEquals(3 * .09 + .18 + .2, SpearPlayback.duration(result), 1e-9);
        assertEquals(6, SpearPlayback.health(result, .08, true));
        assertEquals(5, SpearPlayback.health(result, .1, true));
        assertTrue(SpearPlayback.phase(result, .1).contains("Укус"));
        for (double delta : new double[]{.013, .047, .2}) {
            for (double t = 0; t < SpearPlayback.duration(result); t += delta) {
                assertEquals(new WorldPosition(1, 1), SpearPlayback.wolfPosition(result.getClash(), t));
            }
        }
        assertEquals(3, scene.getTacticalTimeQuanta());
        assertEquals(0, scene.getSpearClashState().getRandomCursor());
    }

    @Test
    void mutualDamageIsVisibleAtContactButBothDeathsFollowMotion() {
        for (long seed : new long[]{7, 1}) {
            WorldSceneState scene = v2(seed, new WorldPosition(3, 0), 1, 1);
            TacticalAttackResult result = scene.trySpearAction(TacticalAttackResult.Kind.BRACE, null);
            TacticalAttackResult.ClashFact contact = result.getClash().getLastContact();
            WorldPosition landing = seed == 7 ? new WorldPosition(-1, 1) : new WorldPosition(-1, -1);
            assertEquals(SpearClashState.Result.GRAZED_PAST, contact.getContact());
            assertEquals(landing, contact.getRoute().get(contact.getRoute().size() - 1));
            assertEquals(2, contact.getState().getRandomCursor());
            assertEquals(new WorldPosition(2.5, 0), SpearPlayback.wolfPosition(result.getClash(), .27));
            assertEquals(2, SpearPlayback.wolfPosition(result.getClash(), .40).getX(), 1e-8);
            double moving = .36 + SpearPlayback.CONTACT_SECONDS;
            for (int i = contact.getContactIndex(); i < contact.getRoute().size(); i++) {
                double t = moving + (i - contact.getContactIndex()) * SpearPlayback.SEGMENT_SECONDS;
                WorldPosition actual = SpearPlayback.wolfPosition(result.getClash(), t);
                assertEquals(contact.getRoute().get(i).getX(), actual.getX(), 1e-8);
                assertEquals(contact.getRoute().get(i).getY(), actual.getY(), 1e-8);
            }
            assertEquals(1, SpearPlayback.health(result, .35, true));
            assertEquals(1, SpearPlayback.health(result, .35, false));
            assertEquals(0, SpearPlayback.health(result, .4, true));
            assertEquals(0, SpearPlayback.health(result, .4, false));
            assertEquals(1, SpearPlayback.bodyHealth(result, .4, true));
            assertEquals(1, SpearPlayback.bodyHealth(result, .4, false));
            double end = SpearPlayback.duration(result);
            assertEquals(0, SpearPlayback.bodyHealth(result, end, true));
            assertEquals(0, SpearPlayback.bodyHealth(result, end, false));
            assertEquals(landing, SpearPlayback.wolfPosition(result.getClash(), end));
            assertEquals("Охотник повержен", SpearPlayback.phase(result, end));
        }
    }
}
