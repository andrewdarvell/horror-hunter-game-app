package ru.darvell.game.hhg;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.world.WorldPosition;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import static org.junit.jupiter.api.Assertions.*;

class WorldFieldProjectionTest extends TacticalPointerTest {
    @Test void adaptiveSmallExpandedFieldShowsBodiesAndPickingRegion() {
        bounds(800,600);
        WorldGeometry geometry=WorldGeometry.empty();
        WorldPosition wolf=new WorldPosition(.5,3.5);
        WorldSceneState scene=new WorldSceneState(new HunterState(new WorldPosition(.5,.5),1,.4),
            new CreaturePatrolState(Arrays.asList(wolf,wolf.translate(1,0)),
                new CreatureBehaviorConfig(1,4,3,2,2,3,1.5,.5),.4,geometry),grid,geometry);
        scene.enterTactical();FirstScreen screen=screen(scene);screen.configurePlaytest(true,true);screen.show();ready(screen);
        try {
            com.badlogic.gdx.math.Rectangle button=screen.combatLayout().debug(0);
            handler.touchDown((int)button.x+10,height-1-(int)button.y-10,0,0);up();
            screen.configureWorldViewport(width,height);
            assertEquals(86,screen.combatLayout().field.height);
            for(float x:new float[]{.1f,.9f}) for(float y:new float[]{3.1f,3.9f}) {
                Vector3 side=viewport.project(new Vector3(x,y,0));
                assertTrue(screen.combatLayout().field.contains(side.x,side.y));
            }
            for(int[] cell:new int[][]{{0,1},{1,1},{-1,0},{0,-1},{0,4},{0,-4},{4,0},{-4,0}}) {
                Vector3 p=viewport.project(new Vector3(cell[0]+.5f,cell[1]+.5f,0));
                assertEquals(new CellCoordinates(cell[0],cell[1]),TacticalCellPicker.pick(viewport,grid,
                    Math.round(p.x),height-Math.round(p.y),width,height,true));
            }
            assertEquals(1,viewport.getWorldWidth()/viewport.getScreenWidth()/(viewport.getWorldHeight()/viewport.getScreenHeight()),.0001);
        } finally { screen.hide(); }
    }
    @Test void adaptiveZoomNeverTightensUntilLayoutChanges() {
        WorldFieldProjection.Adaptive scale=new WorldFieldProjection.Adaptive();
        com.badlogic.gdx.math.Rectangle small=new com.badlogic.gdx.math.Rectangle(0,0,800,86);
        WorldPosition h=new WorldPosition(0,0);
        float far=scale.width(small,20,1,h,.4,h.translate(0,8),.4);
        assertEquals(far,scale.width(small,20,1,h,.4,h.translate(0,1),.4));
        float reset=scale.width(new com.badlogic.gdx.math.Rectangle(0,0,800,400),20,1,h,.4,h.translate(0,1),.4);
        assertTrue(reset<far);
    }
    @Test void cellsRemainSquareAfterApplyAndAllLayoutChangesWithHidpi() {
        GL20 previous=Gdx.gl;
        int[] glBounds=new int[4];
        Gdx.gl=(GL20)Proxy.newProxyInstance(GL20.class.getClassLoader(),new Class<?>[]{GL20.class},
            (p,m,a)->{ if(m.getName().equals("glViewport")) for(int i=0;i<4;i++) glBounds[i]=(Integer)a[i];
                return defaultValue(m.getReturnType()); });
        try {
            WorldSceneState scene=scene(); FirstScreen screen=screen(scene); screen.show(); ready(screen);
            for(int[] size:new int[][]{{800,600},{800,800},{1280,720},{480,800}}) {
                bounds(size[0],size[1]);
                for(boolean tactical:new boolean[]{false,true}) {
                    if(tactical) scene.enterTactical();
                    for(boolean scale:new boolean[]{false,true}) {
                        screen.configurePlaytest(true,scale);
                        for(int journal=0;journal<2;journal++) {
                            screen.configureWorldViewport(width,height);
                            viewport.apply();
                            assertArrayEquals(new int[]{viewport.getScreenX()*2,viewport.getScreenY()*2,
                                viewport.getScreenWidth()*2,viewport.getScreenHeight()*2},glBounds);
                            Vector3 center=viewport.project(new Vector3(.5f,.5f,0));
                            Vector3 east=viewport.project(new Vector3(1.5f,.5f,0));
                            Vector3 north=viewport.project(new Vector3(.5f,1.5f,0));
                            assertEquals(east.x-center.x,north.y-center.y,.01f,"world cell must be square after apply");
                            assertEquals(viewport.getScreenX()+viewport.getScreenWidth()/2f,center.x,.01f);
                            assertEquals(viewport.getScreenY()+viewport.getScreenHeight()/2f,center.y,.01f);
                            Vector2 world=viewport.unproject(new Vector2(east.x,height-east.y));
                            assertEquals(1.5f,world.x,.001f); assertEquals(.5f,world.y,.001f);
                            assertEquals(new CellCoordinates(1,0),TacticalCellPicker.pick(viewport,grid,
                                Math.round(east.x),height-Math.round(east.y),width,height,true));
                            assertNull(TacticalCellPicker.pick(viewport,grid,-1,0,width,height,true));
                            if(tactical) {
                                com.badlogic.gdx.math.Rectangle button=screen.combatLayout().debug(0);
                                handler.touchDown((int)button.x+10,height-1-(int)button.y-10,0,0);up();
                                assertNull(TacticalCellPicker.pick(viewport,grid,10,10,width,height,true));
                            }
                        }
                    }
                    if(tactical) scene.tryExitTactical();
                }
            }
            screen.hide();
        } finally { Gdx.gl=previous; }
    }
}
