package ru.darvell.game.hhg;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import static org.junit.jupiter.api.Assertions.*;

class WorldFieldProjectionTest extends TacticalPointerTest {
    @Test void documentSmallExpandedFieldVisibilityBlocker() {
        bounds(800,600);
        WorldSceneState scene=scene();scene.enterTactical();FirstScreen screen=screen(scene);
        screen.configurePlaytest(true,true);screen.show();ready(screen);
        try {
            com.badlogic.gdx.math.Rectangle button=screen.combatLayout().debug(0);
            handler.touchDown((int)button.x+10,height-1-(int)button.y-10,0,0);up();
            screen.configureWorldViewport(width,height);
            assertEquals(86,screen.combatLayout().field.height);
            Vector3 side=viewport.project(new Vector3(.5f,3.5f,0));
            assertFalse(screen.combatLayout().field.contains(side.x,side.y),
                "Блокер H13/H24: боковой участник в 3 клетках вне поля при фиксированной ширине 20");
        } finally { screen.hide(); }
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
