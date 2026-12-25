package ru.darvell.game.hhg.domain.scene;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.SpearCombatProfile;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Kind;
import ru.darvell.game.hhg.domain.tactical.TacticalEntryResult;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.tactical.TacticalMoveResult;
import ru.darvell.game.hhg.domain.world.StaticAabb;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

import static org.junit.jupiter.api.Assertions.*;
import static ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.EventType.*;

class GuardedApproachTest {
    private static final TacticalGrid GRID = new TacticalGrid(-.5, -.5, 1);
    private static final CreatureBehaviorConfig BEHAVIOR = new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10);

    private static WorldPosition at(int x, int y) { return new WorldPosition(x, y); }
    private static CellCoordinates cell(int x, int y) { return new CellCoordinates(x, y); }

    private WorldSceneState scene(SpearCombatProfile profile, Facing facing, WorldPosition from,
                                  WorldPosition to, boolean braced, double sample, int hunterHp,
                                  int wolfHp, StaticAabb... walls) {
        WorldGeometry geometry = new WorldGeometry(Arrays.asList(walls));
        SpearClashConfig config = new SpearClashConfig(facing, 3, 2, 2, 2, 2,
            35, 35, 30, profile);
        WorldSceneState scene = new WorldSceneState(
            new HunterState(at(0, 0), 1, .4, 6).withDamage(6 - hunterHp),
            new CreaturePatrolState(Arrays.asList(from, from.translate(1, 0)), BEHAVIOR,
                .4, geometry, 4).withDamage(4 - wolfHp), GRID, geometry, config, 0,
            cursor -> sample, WolfTurn.stepping(new WolfTurn.Step(from, to, 0, false), 2, false), braced);
        assertEquals(TacticalEntryResult.Outcome.SUCCESS, scene.enterTactical());
        return scene;
    }

    private WorldSceneState guarded(double sample) {
        return scene(SpearCombatProfile.v2(), Facing.E, at(2, 0), at(1, 0), true, sample, 6, 4);
    }

    private static List<TacticalAttackResult.ClashFact> facts(TacticalAttackResult result,
                                                               TacticalAttackResult.EventType type) {
        return result.getClash().getTimeline().stream().filter(f -> f.getType() == type)
            .collect(Collectors.toList());
    }

    @Test
    void threeSamplesHaveOneAtomicContactAndPreviewDoesNotPublish() {
        double[] samples = {0, Math.nextDown(.6), .6, Math.nextDown(.9), .9, Math.nextDown(1.0)};
        SpearClashState.Result[] expected = {SpearClashState.Result.APPROACH_HELD,
            SpearClashState.Result.APPROACH_HELD, SpearClashState.Result.APPROACH_PASSED,
            SpearClashState.Result.APPROACH_PASSED, SpearClashState.Result.APPROACH_BREACHED,
            SpearClashState.Result.APPROACH_BREACHED};
        for (int i = 0; i < samples.length; i++) {
            WorldSceneState scene = guarded(samples[i]);
            TacticalAttackResult preview = scene.previewSpearAction(Kind.WAIT, null);
            assertEquals(0, scene.getTacticalTimeQuanta());
            assertEquals(0, scene.getSpearClashState().getRandomCursor());
            assertNull(scene.getLastResolution());
            TacticalAttackResult applied = scene.trySpearAction(Kind.WAIT, null);
            assertEquals(preview.getClash(), applied.getClash());
            assertEquals(2, applied.getEndQuanta());
            assertEquals(SpearClashState.StopReason.GUARDED_APPROACH,
                applied.getClash().getStopReason());
            assertEquals(1, scene.getSpearClashState().getRandomCursor());
            assertEquals(1, facts(applied, GUARDED_APPROACH_CONTACT).size());
            assertEquals(expected[i], facts(applied, GUARDED_APPROACH_CONTACT).get(0).getContact());
            assertTrue(facts(applied, BITE).isEmpty());
            boolean held = expected[i] == SpearClashState.Result.APPROACH_HELD;
            assertEquals(held ? at(2, 0) : at(1, 0), scene.getCreaturePosition());
            assertEquals(held, scene.getSpearClashState().isBraced());
            assertEquals(expected[i] == SpearClashState.Result.APPROACH_BREACHED ? 5 : 6, scene.getHunterHealth());
            assertEquals(expected[i] == SpearClashState.Result.APPROACH_PASSED ? 3 : 4, scene.getCreatureHealth());
            assertEquals(held ? 6 : 2, scene.getSpearClashState().getWolfRemaining());
        }
        assertEquals(60, SpearCombatProfile.v2().getGuardedApproachWeights().getOutcomes().get(0).getWeight());
        assertEquals(30, SpearCombatProfile.v2().getGuardedApproachWeights().getOutcomes().get(1).getWeight());
        assertEquals(10, SpearCombatProfile.v2().getGuardedApproachWeights().getOutcomes().get(2).getWeight());
        assertNull(SpearCombatProfile.regression().getGuardedApproachWeights());
    }

    @Test
    void sourceProfileControlsImposedRecovery() {
        SpearCombatProfile custom = SpearCombatProfile.v2().withGuardedApproachConsequence(
            SpearClashState.Result.APPROACH_HELD, new SpearCombatProfile.Consequence(0, 0, 0, 9));
        WorldSceneState scene = scene(custom, Facing.E, at(2, 0), at(1, 0), true, 0, 6, 4);
        TacticalAttackResult result = scene.trySpearAction(Kind.WAIT, null);
        assertEquals(9, scene.getSpearClashState().getWolfRemaining());
        assertEquals(11, result.getClash().getAfter().getWolfRemaining() + result.getEndQuanta());
        assertEquals(9, facts(result, GUARDED_APPROACH_CONTACT).get(0).getWolfRecovery());
    }

    @Test
    void onlyLegalReadyFrontEntryConsumesRandom() {
        WorldSceneState[] excluded = {
            scene(SpearCombatProfile.v2(), Facing.W, at(2, 0), at(1, 0), true, 0, 6, 4),
            scene(SpearCombatProfile.v2(), Facing.E, at(2, 0), at(1, 0), false, 0, 6, 4),
            scene(SpearCombatProfile.v2(), Facing.E, at(1, 1), at(1, 0), true, 0, 6, 4),
            scene(SpearCombatProfile.v2(), Facing.E, at(2, 0), at(1, 0), true, 0, 6, 4,
                new StaticAabb(1.4, -.5, .2, 1))
        };
        for (WorldSceneState scene : excluded) {
            TacticalAttackResult result = scene.trySpearAction(Kind.TURN, Facing.N);
            assertTrue(facts(result, GUARDED_APPROACH_CONTACT).isEmpty());
            assertEquals(0, scene.getSpearClashState().getRandomCursor());
        }
    }

    @Test
    void entryFromOutsideSectorUsesProtectedDestination() {
        WorldSceneState scene = scene(SpearCombatProfile.v2(), Facing.NE,
            at(2, 0), at(1, 1), true, .1, 6, 4);
        TacticalAttackResult result = scene.trySpearAction(Kind.WAIT, null);
        TacticalAttackResult.ClashFact contact = facts(result, GUARDED_APPROACH_CONTACT).get(0);
        assertEquals(SpearClashState.Result.APPROACH_HELD, contact.getContact());
        assertEquals(at(1, 1), contact.getAttemptedStepTarget());
        assertEquals(Arrays.asList(at(2, 0)), contact.getRoute());
        assertEquals(at(2, 0), scene.getCreaturePosition());
        assertEquals(2, result.getEndQuanta());
        assertEquals(SpearClashState.StopReason.GUARDED_APPROACH, result.getClash().getStopReason());
        assertEquals(1, scene.getSpearClashState().getRandomCursor());
    }

    @Test
    void heldContactOpensMoveAndAttackWindowWithoutFreeBite() {
        WorldSceneState scene = guarded(0);
        scene.trySpearAction(Kind.WAIT, null);
        assertEquals(2, scene.getTacticalTimeQuanta());
        assertEquals(TacticalMoveResult.SUCCESS, scene.tryMoveHunterTo(cell(1, 0)));
        assertEquals(4, scene.getTacticalTimeQuanta());
        assertFalse(scene.getSpearClashState().isBraced());
        TacticalAttackResult attack = scene.tryAttackCreature(cell(2, 0));
        assertEquals(8, scene.getTacticalTimeQuanta());
        assertEquals(Arrays.asList(4L), facts(attack, WOLF_RECOVERY_ENDED).stream()
            .map(TacticalAttackResult.ClashFact::getOffset).collect(Collectors.toList()));
        assertTrue(facts(attack, BITE).isEmpty());
        assertEquals(6, scene.getHunterHealth());
        assertEquals(3, scene.getCreatureHealth());
    }

    @Test
    void terminalContactPrecedesDecision() {
        WorldSceneState scene = scene(SpearCombatProfile.v2(), Facing.E, at(2, 0), at(1, 0), true, .7, 6, 1);
        TacticalAttackResult result = scene.trySpearAction(Kind.WAIT, null);
        assertEquals(SpearClashState.StopReason.TERMINAL, result.getClash().getStopReason());
        assertEquals(SceneMode.EXPLORATION, scene.getMode());
    }

    @Test
    void sideEntryReturnsDecisionOnlyAfterHunterIsFree() {
        WorldSceneState free = scene(SpearCombatProfile.v2(), Facing.W, at(2, 0), at(1, 0), true, 0, 6, 4);
        TacticalAttackResult side = free.trySpearAction(Kind.WAIT, null);
        assertEquals(2, side.getEndQuanta());
        assertEquals(SpearClashState.StopReason.SIDE_THREAT, side.getClash().getStopReason());
        assertEquals(0, free.getSpearClashState().getRandomCursor());
        assertEquals(at(1, 0), free.getCreaturePosition());
        assertTrue(facts(side, BITE).isEmpty());

        WorldSceneState busy = scene(SpearCombatProfile.v2(), Facing.W, at(2, 0), at(1, 0), false, 0, 6, 4);
        TacticalAttackResult turn = busy.trySpearAction(Kind.TURN, Facing.E);
        assertTrue(turn.getEndQuanta() >= 4);
        assertTrue(facts(turn, WOLF_MOVED).size() == 1);
        assertEquals(0, busy.getSpearClashState().getRandomCursor());
    }

    @Test
    void blockedPathAndLineOfSightDoNotResolveContact() {
        WorldSceneState path = scene(SpearCombatProfile.v2(), Facing.E, at(2, 0), at(1, 0), true,
            0, 6, 4, new StaticAabb(1.4, -.5, .2, 1));
        TacticalAttackResult blocked = path.trySpearAction(Kind.WAIT, null);
        assertEquals(at(2, 0), path.getCreaturePosition());
        assertEquals(1, facts(blocked, WOLF_STEP_BLOCKED).size());
        assertTrue(facts(blocked, GUARDED_APPROACH_CONTACT).isEmpty());
        assertEquals(0, path.getSpearClashState().getRandomCursor());

        WorldSceneState sight = scene(SpearCombatProfile.v2(), Facing.E, at(2, 0), at(1, 0), true,
            0, 6, 4, new StaticAabb(.45, -.1, .1, .2));
        TacticalAttackResult unseen = sight.trySpearAction(Kind.WAIT, null);
        assertTrue(facts(unseen, GUARDED_APPROACH_CONTACT).isEmpty());
        assertEquals(0, sight.getSpearClashState().getRandomCursor());
    }
}
