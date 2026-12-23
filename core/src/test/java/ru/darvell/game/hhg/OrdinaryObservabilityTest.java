package ru.darvell.game.hhg;

import com.badlogic.gdx.math.Rectangle;
import java.util.*;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.*;
import ru.darvell.game.hhg.domain.scene.*;
import ru.darvell.game.hhg.domain.tactical.*;
import ru.darvell.game.hhg.domain.world.*;
import static org.junit.jupiter.api.Assertions.*;

class OrdinaryObservabilityTest extends TacticalPointerTest {
    @Test void ordinaryWdcPointerReplayMatrixPreservesEveryPublishedValue() {
        Map<Integer,List<String>> reference=new HashMap<>();
        for(int[] size:new int[][]{{800,600},{480,800}}) for(boolean scale:new boolean[]{false,true})
            for(boolean debug:new boolean[]{false,true}) for(double quantum:new double[]{.09,.25})
                for(double speed:new double[]{1,.5,.25}) for(boolean stepping:new boolean[]{false,true})
                    for(int scenario=0;scenario<3;scenario++) {
                        bounds(size[0],size[1]);
                        WorldGeometry geometry=WorldGeometry.empty();
                        WorldSceneState scene=new WorldSceneState(new HunterState(new WorldPosition(scenario==0?2.5:1.5,.5),1,.4),
                            new CreaturePatrolState(Arrays.asList(new WorldPosition(.5,.5),new WorldPosition(.5,1.5)),
                                new CreatureBehaviorConfig(1,4,3,2,2,3,1.5,.5),.4,geometry),grid,geometry);
                        scene.enterTactical();FirstScreen screen=screen(scene);
                        screen.configurePlaytest(debug,scale);screen.setVisualQuantumSeconds(quantum);
                        List<String> actual=new ArrayList<>();int[] blocks={0};
                        screen.setCombatDebugSink(r->blocks[0]++);screen.show();ready(screen);screen.configureWorldViewport(width,height);
                        List<int[]> commands=new ArrayList<>();
                        if(scenario==0) Collections.addAll(commands,new int[]{1,0},new int[]{2,0},new int[]{1,0},new int[]{0,0},new int[]{2,0},new int[]{1,0},new int[]{0,0});
                        else if(scenario==1) { for(int i=1;i<=12;i++) commands.add(new int[]{1,i%2});commands.add(new int[]{0,0}); }
                        else Collections.addAll(commands,new int[]{1,1},new int[]{1,0},new int[]{1,1},new int[]{0,0});
                        try {
                            for(int[] move:commands) {
                                if(move[0]==0&&move[1]==0) {
                                    down(0,0);up();assertTrue(screen.hasSelectedTarget());
                                    Rectangle action=screen.combatLayout().action(0,0,3);
                                    handler.touchDown((int)action.x+10,height-1-(int)action.y-10,0,0);up();
                                } else { down(move[0],move[1]);up(); }
                                TacticalAttackResult result=scene.getLastResolution();assertNotNull(result);assertTrue(screen.isBusy());
                                String trace=CombatDebugLog.format("ordinary",0,result);
                                screen.combatPlayback().speed=speed;
                                int guard=0;
                                while(screen.isBusy() && guard++<1000) {
                                    if(stepping) screen.stepPlayback(); else tick(screen,.047);
                                    CombatTimeScale.from(screen.combatPlayback().visible(),screen.combatPlayback().now(),null);
                                }
                                assertFalse(screen.isBusy());assertSame(result,scene.getLastResolution());
                                assertEquals(trace,CombatDebugLog.format("ordinary",0,result));
                                TacticalPlacement p=scene.getPlacement();
                                actual.add(trace+" H="+scene.getHunterPosition()+" W="+scene.getCreaturePosition()
                                    +" occupancy="+(p==null?"none":p.getHunterCell()+"/"+p.creatureCell()));
                            }
                            assertEquals(commands.size(),blocks[0]);
                            if(!reference.containsKey(scenario)) reference.put(scenario,actual);else assertEquals(reference.get(scenario),actual);
                            assertEquals(scenario==0?0:scenario==1?2:1,scene.getCreatureHealth());
                            assertEquals(scenario==0?4:scenario==1?0:2,scene.getHunterHealth());
                            if(scenario==0) {
                                assertEquals(SceneMode.EXPLORATION,scene.getMode());
                                int count=screen.combatHistory().size();screen.combatHistory().scroll(-1);screen.combatHistory().latest();
                                tick(screen,0);assertEquals(count,screen.combatHistory().size());
                            }
                        } finally { screen.hide(); }
                    }
    }
}
