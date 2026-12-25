package ru.darvell.game.hhg;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.scene.GuardedApproachCoreFixture;
import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Kind;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

import static org.junit.jupiter.api.Assertions.*;

class GuardedApproachPresentationTest {
    private static final WorldPosition ORIGIN = new WorldPosition(2, 0);
    private static final WorldPosition ADJACENT = new WorldPosition(1, 0);

    @Test void indirectStepPlaybackFollowsTheAttemptedSegmentForAllOutcomes() {
        WorldPosition target = new WorldPosition(1, 1);
        for (double sample : new double[] {.1, .7, .95}) {
            WorldSceneState scene = GuardedApproachCoreFixture.create(sample, Facing.NE, target);
            TacticalAttackResult result = scene.trySpearAction(Kind.WAIT, null);
            TacticalAttackResult.ClashFact contact = result.getClash().getLastContact();
            assertEquals(target, contact.getAttemptedStepTarget());
            WorldPosition approaching = SpearPlayback.wolfPosition(result.getClash(), .1);
            assertTrue(approaching.getX() < 2 && approaching.getY() > 0);
            assertEquals(2, approaching.getX() + approaching.getY(), 1e-8);
            WorldPosition impact = SpearPlayback.wolfPosition(result.getClash(), .18);
            assertEquals(1.35, impact.getX(), 1e-8);
            assertEquals(.65, impact.getY(), 1e-8);
            assertEquals(impact, SpearPlayback.wolfPosition(result.getClash(), .3));
            assertTrue(SpearPlayback.guardedImpact(result.getClash(), .3));
            assertEquals(sample == .1 ? ORIGIN : target,
                SpearPlayback.wolfPosition(result.getClash(), SpearPlayback.duration(result)));
            assertEquals(.42, SpearPlayback.aftermathSeconds(contact), 1e-8);
        }
    }

    @Test void logsScaleAndPlaybackShowOnlyPublishedConsequences() {
        double[] samples = {.1, .7, .95};
        SpearClashState.Result[] outcomes = {SpearClashState.Result.APPROACH_HELD,
            SpearClashState.Result.APPROACH_PASSED, SpearClashState.Result.APPROACH_BREACHED};
        String[] labels = {"Удержал дистанцию", "Напоролся и прошёл", "Прорвал защиту и атаковал"};
        for (int i = 0; i < samples.length; i++) {
            WorldSceneState scene = GuardedApproachCoreFixture.create(samples[i], false);
            TacticalAttackResult result = scene.trySpearAction(Kind.WAIT, null);
            TacticalAttackResult.ClashFact contact = result.getClash().getLastContact();
            assertEquals(outcomes[i], contact.getContact());
            assertEquals(0, contact.getContactIndex());
            assertEquals(1, result.getClash().getTimeline().stream()
                .filter(f -> f.getType() == TacticalAttackResult.EventType.GUARDED_APPROACH_CONTACT).count());
            assertEquals(0, result.getClash().getTimeline().stream()
                .filter(f -> f.getType() == TacticalAttackResult.EventType.BITE).count());
            double approachX = SpearPlayback.wolfPosition(result.getClash(), .1).getX();
            assertTrue(approachX < ORIGIN.getX() && approachX > 1.35);
            assertEquals(1.35, SpearPlayback.wolfPosition(result.getClash(), .18).getX(), 1e-8);
            assertEquals(1.35, SpearPlayback.wolfPosition(result.getClash(), .3).getX(), 1e-8);
            assertTrue(SpearPlayback.guardedImpact(result.getClash(), .3));
            assertFalse(SpearPlayback.guardedImpact(result.getClash(), .1));
            assertFalse(SpearPlayback.guardedImpact(result.getClash(), .5));
            double afterContactX = SpearPlayback.wolfPosition(result.getClash(), .5).getX();
            assertTrue(i == 0 ? afterContactX > 1.35 && afterContactX < 2
                : afterContactX > 1 && afterContactX < 1.35);
            assertEquals(i == 0 ? ORIGIN : ADJACENT,
                SpearPlayback.wolfPosition(result.getClash(), SpearPlayback.duration(result)));
            assertEquals(result.getHunterBefore(), SpearPlayback.health(result, .1, true));
            assertEquals(result.getCreatureBefore(), SpearPlayback.health(result, .1, false));
            assertEquals(result.getHunterAfter(), SpearPlayback.health(result, SpearPlayback.duration(result), true));
            assertEquals(result.getCreatureAfter(), SpearPlayback.health(result, SpearPlayback.duration(result), false));
            assertFalse(CombatHud.risk(result).contains(labels[i]));
            assertEquals("Волк приближается к рогатине", SpearPlayback.phase(result, .1));
            assertTrue(SpearPlayback.phase(result, .19).contains(labels[i]));
            assertTrue(SpearPlayback.phase(result, .5).contains(i == 0 ? "восстановление 6q"
                : i == 1 ? "Ранен" : "Защита прорвана"));
            String compact = CombatDebugLog.format("V2", 3, result, CombatDebugLog.Mode.COMPACT);
            String trace = CombatDebugLog.format("V2", 3, result, CombatDebugLog.Mode.TRACE);
            for (String log : Arrays.asList(compact, trace)) {
                assertTrue(log.contains("GUARDED_APPROACH_CONTACT"));
                assertTrue(log.contains(outcomes[i].name()));
                assertFalse(log.contains("[BITE]"));
                assertTrue(log.contains("WOLF_RECOVERY_STARTED"));
            }
            assertTrue(compact.contains(labels[i]));
            assertTrue(compact.contains("Волк ·"));
            assertEquals(i == 0, result.getClash().getAfter().isBraced());
            CombatTimeScale scale = CombatTimeScale.from(scene.getCombatObservation(),
                scene.getTacticalTimeQuanta(), null);
            long recoveryEnd = 2 + (i == 0 ? 6 : 2);
            assertTrue(scale.tracks.get(1).segments.stream().anyMatch(s ->
                s.phase.equals("RECOVERING") && s.end == recoveryEnd));
            CombatPlayback playback = new CombatPlayback(result, SpearPlayback.duration(result));
            CombatHistory history = new CombatHistory();
            playback.advance(.1, history);
            assertFalse(String.join(" ", history.snapshot()).contains(outcomes[i].name()));
            playback.advance(SpearPlayback.duration(result), history);
            assertTrue(playback.complete());
            assertTrue(String.join(" ", history.snapshot()).contains(outcomes[i].name()));
        }
    }

    @Test void inputRemainsClosedThroughPlaybackIncludingPreservedStance() throws Exception {
        Method play = FirstScreen.class.getDeclaredMethod("playResolution", TacticalAttackResult.class, double.class);
        Method locked = FirstScreen.class.getDeclaredMethod("inputLocked");
        play.setAccessible(true);
        locked.setAccessible(true);
        for (double sample : new double[] {.1, .7, .95}) {
            WorldSceneState scene = GuardedApproachCoreFixture.create(sample, false);
            TacticalAttackResult result = scene.trySpearAction(Kind.WAIT, null);
            FirstScreen screen = new FirstScreen(scene, new TacticalGrid(-.5, -.5, 1), WorldGeometry.empty(),
                new com.badlogic.gdx.utils.viewport.FitViewport(20, 15,
                    new com.badlogic.gdx.graphics.OrthographicCamera()), null);
            play.invoke(screen, result, .24);
            assertTrue((Boolean) locked.invoke(screen));
            assertEquals(ORIGIN, screen.getVisualCreaturePosition());
            while (screen.isBusy()) screen.stepPlayback();
            assertFalse((Boolean) locked.invoke(screen));
            assertEquals(iPosition(sample), screen.getVisualCreaturePosition());
            assertEquals(sample == .1, scene.getSpearClashState().isBraced());
        }
    }

    private static WorldPosition iPosition(double sample) { return sample == .1 ? ORIGIN : ADJACENT; }
}
