package ru.darvell.game.hhg;

import com.badlogic.gdx.math.Rectangle;
import java.util.*;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.*;
import ru.darvell.game.hhg.domain.scene.*;
import ru.darvell.game.hhg.domain.tactical.*;
import ru.darvell.game.hhg.domain.world.*;
import static org.junit.jupiter.api.Assertions.*;

class CombatInputAcceptanceTest extends TacticalPointerTest {
    private void press(Rectangle bounds,boolean release) {
        assertNotNull(bounds);handler.touchDown(Math.round(bounds.x+10),height-1-Math.round(bounds.y+10),0,0);
        if(release) up();
    }
    @Test void attackAndBreakoutRemainAccessibleWithPanelsAndNoClickThroughAtAllSizes() {
        for(int[] size:new int[][]{{800,600},{800,800},{1280,720},{480,800}})
            for(boolean scale:new boolean[]{false,true}) for(boolean expanded:new boolean[]{false,true})
                for(boolean breakout:new boolean[]{false,true}) {
                    bounds(size[0],size[1]);WorldGeometry geometry=WorldGeometry.empty();
                    WorldSceneState scene=new WorldSceneState(new HunterState(new WorldPosition(.5,.5),1,.4),
                        new CreaturePatrolState(Arrays.asList(new WorldPosition(1.5,.5),new WorldPosition(1.5,1.5)),
                            new CreatureBehaviorConfig(1,4,3,2,2,3,1.5,.5),.4,geometry),grid,geometry);
                    scene.enterTactical();FirstScreen screen=screen(scene);screen.configurePlaytest(true,scale);
                    int[] blocks={0};screen.setCombatDebugSink(r->blocks[0]++);screen.show();ready(screen);screen.configureWorldViewport(width,height);
                    try {
                        if(expanded) press(screen.combatLayout().debug(0),true);
                        if(breakout) { press(screen.breakoutButtonBounds(),true);down(-3,0);up(); }
                        else { down(1,0);up();assertTrue(screen.hasSelectedTarget()); }
                        handler.touchDown(10,10,0,0);up();assertNull(scene.getLastResolution());
                        assertEquals(0,scene.getTacticalTimeQuanta());
                        Rectangle confirm=breakout?screen.breakoutConfirmBounds():screen.combatLayout().action(0,0,3);
                        press(confirm,false);TacticalAttackResult result=scene.getLastResolution();assertNotNull(result);assertTrue(result.isAccepted());
                        assertTrue(screen.isBusy());long end=scene.getTacticalTimeQuanta();
                        while(!screen.combatPlayback().complete()) screen.stepPlayback();
                        // Удержанный игровой pointer не превращается в новую команду после финального пакета.
                        press(confirm,false);assertSame(result,scene.getLastResolution());assertEquals(1,blocks[0]);up();
                        int packets=screen.combatHistory().size();press(screen.combatLayout().debug(0),true);
                        handler.scrolled(0,-1);handler.touchDragged(10,200,0);up();
                        assertEquals(packets,screen.combatHistory().size());assertSame(result,scene.getLastResolution());
                        assertEquals(end,scene.getTacticalTimeQuanta());
                        assertEquals(breakout?SceneMode.EXPLORATION:SceneMode.TACTICAL,scene.getMode());
                    } finally { screen.hide(); }
                }
    }
}
