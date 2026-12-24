package ru.darvell.game.hhg.domain.scene;

import java.util.Arrays;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

/** Новая трасса P4; старые эталоны не перезаписываются. */
public final class P4ReferenceTrace {
    private static final long SEED = 2831069550922993898L;

    public static void main(String[] args) {
        System.out.println("FIXTURE F12 P4 seed=" + SEED);
        WorldSceneState f12 = P6ReferenceTrace.create(SEED, true, new WorldPosition(3, 0),
            WolfTurn.ready(false, false));
        P6ReferenceTrace.brace(f12, null);
        for (int[] move : new int[][] {{1, -1}, {2, -2}, {3, -3}, {4, -4}})
            P6ReferenceTrace.move(f12, move[0], move[1]);
        P6ReferenceTrace.brace(f12, Facing.NW);
        P6ReferenceTrace.move(f12, 5, -5);
        P6ReferenceTrace.move(f12, 4, -4);
        P6ReferenceTrace.emit(f12, f12.tryAttackCreature(new CellCoordinates(3, -3)));
        P6ReferenceTrace.move(f12, 5, -5);
        P6ReferenceTrace.move(f12, 6, -6);
        P6ReferenceTrace.brace(f12, null);
        P6ReferenceTrace.brace(f12, null);

        System.out.println("FIXTURE P4-I seed=" + SEED);
        WorldGeometry empty = WorldGeometry.empty();
        WorldSceneState shortScene = new WorldSceneState(new HunterState(new WorldPosition(0, 0), 1, .4, 6),
            new CreaturePatrolState(Arrays.asList(new WorldPosition(2, 0), new WorldPosition(3, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, empty, 4),
            P6ReferenceTrace.GRID, empty, SpearClashConfig.v2(Facing.E, SEED));
        shortScene.enterTactical();
        P6ReferenceTrace.move(shortScene, 1, 0);
        P6ReferenceTrace.emit(shortScene, shortScene.tryAttackCreature(new CellCoordinates(2, 0)));
    }
}
