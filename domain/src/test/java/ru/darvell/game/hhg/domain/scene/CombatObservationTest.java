package ru.darvell.game.hhg.domain.scene;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.*;
import ru.darvell.game.hhg.domain.tactical.*;
import ru.darvell.game.hhg.domain.world.*;
import static org.junit.jupiter.api.Assertions.*;

class CombatObservationTest {
    private final TacticalGrid grid=new TacticalGrid(-.5,-.5,1);
    private final WorldGeometry geometry=WorldGeometry.empty();
    private final AtomicInteger samples=new AtomicInteger();
    private WorldSceneState scene(Facing facing,long now,WorldPosition wolf,WolfTurn turn,boolean braced) {
        WorldSceneState s=new WorldSceneState(new HunterState(new WorldPosition(0,0),1,.4,6),
            new CreaturePatrolState(Arrays.asList(wolf,wolf.translate(1,0)),new CreatureBehaviorConfig(1,1,1,1,1,2,1.2,10),.4,geometry,4),
            grid,geometry,SpearClashConfig.v2(facing,3),now,n->{samples.incrementAndGet();return 0;},turn,braced);
        s.enterTactical();return s;
    }
    private SpearClash.Plan plan(WorldPosition wolf) {
        return new SpearClash(grid,geometry,SpearClashConfig.v2(Facing.E,3)).plan(new WorldPosition(0,0),wolf);
    }
    @Test void allBaseAnglesReadOnlyAndNoSamplesIncludingReadyStance() {
        for(Facing from:Facing.values()) for(Facing to:Facing.values()) for(boolean braced:new boolean[]{false,true}) {
            WorldSceneState s=scene(from,100,new WorldPosition(3,0),WolfTurn.recovering(200,false),braced);
            SpearClashState before=s.getSpearClashState();
            CombatIntent intent=s.describeIntent(TacticalAttackResult.Kind.BRACE,to,null);
            if(braced && from==to) assertNull(intent);
            else { assertEquals(from.stepsTo(to)*2,intent.getTurnQuanta());assertEquals(from.stepsTo(to)*2+2,intent.getDurationQuanta()); }
            assertEquals(200,s.getCombatObservation().getWolfUntil());assertNull(s.getCombatObservation().getContactAt());
            assertEquals(before,s.getSpearClashState());assertNull(s.getLastResolution());assertEquals(100,s.getTacticalTimeQuanta());
        }
        assertEquals(0,samples.get());
    }
    @Test void currentKnownPlansDoNotIncludeNextAiAction() {
        WorldPosition w=new WorldPosition(3,0);
        for(WolfTurn turn:Arrays.asList(WolfTurn.recovering(12,false),
            WolfTurn.stepping(new WolfTurn.Step(w,new WorldPosition(2,0),10,false),12,false),
            WolfTurn.biting(plan(w),11,false),WolfTurn.preparing(plan(w),11,13,false))) {
            WorldSceneState s=scene(Facing.E,10,w,turn,false); CombatObservation o=s.getCombatObservation();
            assertEquals(turn.getDeadline(),o.getWolfUntil());
            assertEquals(turn.getLeap()==null?null:Long.valueOf(turn.getContact()),o.getContactAt());
            assertEquals(turn.isBite()?"BITE":turn.getPhase().name(),o.getWolfPhase());
        }
        assertEquals(0,samples.get());
    }
    private CombatObservation lastAt(TacticalAttackResult r,long q) {
        CombatObservation last=null;
        for(TacticalAttackResult.ClashFact f:r.getClash().getTimeline()) if(f.getOffset()==q) last=f.getObservation();
        assertNotNull(last);return last;
    }
    @Test void actualTurnRecoveryPreparationAndInterruptionFactsCarryExactKnownDeadlines() {
        WorldPosition w=new WorldPosition(0,3);
        WorldSceneState s=scene(Facing.E,0,w,WolfTurn.preparing(plan(w),1,3,false).launch(),false);
        TacticalAttackResult r=s.trySpearAction(TacticalAttackResult.Kind.BRACE,Facing.N);
        CombatObservation hit=lastAt(r,3);
        assertEquals(4,hit.getHunterUntil());assertEquals(5,hit.getRecoveryUntil());assertEquals("TURNING",hit.getHunterPhase());
        assertEquals("WAITING_RECOVERY",lastAt(r,4).getHunterPhase());assertEquals(5,lastAt(r,4).getHunterUntil());
        assertEquals("PREPARING",lastAt(r,5).getHunterPhase());assertEquals(7,lastAt(r,5).getHunterUntil());
        s=scene(Facing.E,0,w,WolfTurn.preparing(plan(w),3,5,false).launch(),false);
        r=s.trySpearAction(TacticalAttackResult.Kind.BRACE,Facing.N);
        assertEquals(Facing.N,lastAt(r,5).getFacing());
        assertNull(lastAt(r,5).getHunterUntil());
        assertTrue(lastAt(r,5).getCause().contains("PREPARING"));
    }
}
