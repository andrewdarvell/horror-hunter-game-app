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

/** Изолированные начальные планы G03 и G14 для проверки production UI. */
public final class P5SmokeFixture {
    private P5SmokeFixture() {}

    public static WorldSceneState create(TacticalGrid grid, WorldGeometry geometry, boolean flank) {
        WorldPosition h = new WorldPosition(0, 0);
        WorldPosition w = flank ? new WorldPosition(1, 1) : new WorldPosition(0, 3);
        SpearClashConfig config = SpearClashConfig.v2(Facing.E, 3);
        WolfTurn turn = flank ? WolfTurn.recovering(2, false)
            : WolfTurn.preparing(new SpearClash(grid, geometry, config).plan(h,w),1,3,false).launch();
        return new WorldSceneState(new HunterState(h,1,.4,6),
            new CreaturePatrolState(Arrays.asList(w,w.translate(1,0)),
                new CreatureBehaviorConfig(1,1,1,1,1,2,1.2,10),.4,geometry,4),
            grid,geometry,config,0,n -> 0,turn);
    }
}
