package ru.darvell.game.hhg.domain.scene;

import java.util.Arrays;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

/** Доменный снимок для проверки presentation без Desktop runtime. */
public final class GuardedApproachCoreFixture {
    private GuardedApproachCoreFixture() { }

    public static WorldSceneState create(double sample, boolean side) {
        return create(sample, side ? Facing.W : Facing.E, new WorldPosition(1, 0));
    }

    public static WorldSceneState create(double sample, Facing facing, WorldPosition target) {
        WorldPosition from = new WorldPosition(2, 0);
        WorldGeometry geometry = WorldGeometry.empty();
        WorldSceneState scene = new WorldSceneState(new HunterState(new WorldPosition(0, 0), 1, .4, 6),
            new CreaturePatrolState(Arrays.asList(from, new WorldPosition(3, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, 4),
            new TacticalGrid(-.5, -.5, 1), geometry,
            SpearClashConfig.v2(facing, 3), 0,
            cursor -> sample, WolfTurn.stepping(new WolfTurn.Step(from, target, 0, false), 2, false), true);
        scene.enterTactical();
        return scene;
    }
}
