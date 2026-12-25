package ru.darvell.game.hhg.domain.scene;

import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

/** Один пеший вход на одинаковой сетке; sample выбирается только для ручного playtest. */
public final class GuardedApproachSmokeFixture {
    private GuardedApproachSmokeFixture() { }

    public static WorldSceneState create(HunterState hunter, CreaturePatrolState wolf,
                                         TacticalGrid grid, WorldGeometry geometry,
                                         SpearClashConfig config, int selection) {
        double sample = selection == 0 ? .1 : selection == 1 ? .7 : .95;
        WorldPosition from = wolf.getPosition();
        WolfTurn step = WolfTurn.stepping(new WolfTurn.Step(from, new WorldPosition(1, 0), 0, false), 2, false);
        return new WorldSceneState(hunter, wolf, grid, geometry, config, 0,
            cursor -> sample, step, true);
    }
}
