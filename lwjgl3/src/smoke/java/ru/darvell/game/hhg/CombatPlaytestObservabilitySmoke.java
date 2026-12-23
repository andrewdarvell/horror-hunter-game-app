package ru.darvell.game.hhg;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.FitViewport;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.tactical.CombatIntent;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

/** Production FirstScreen smoke: real pointer route, history cursor and local trace. */
public final class CombatPlaytestObservabilitySmoke extends ApplicationAdapter {
    private final Path artifacts=Paths.get("../lwjgl3/build/p6-artifacts").toAbsolutePath();
    private FirstScreen screen;
    private FitViewport viewport;
    private WorldSceneState scene;
    private DesktopCombatTrace trace;
    private int stage,wait;
    private long committedTime,committedCursor;

    @Override public void create() {
        try {
            Files.createDirectories(artifacts);
            WorldGeometry geometry=WorldGeometry.empty();
            TacticalGrid grid=new TacticalGrid(-.5,-.5,1);
            WorldPosition wolf=new WorldPosition(3,0);
            scene=new WorldSceneState(new HunterState(new WorldPosition(0,0),1,.4,6),
                new CreaturePatrolState(Arrays.asList(wolf,wolf.translate(1,0)),
                    new CreatureBehaviorConfig(1,1,1,1,1,2,1.2,10),.4,geometry,4),grid,geometry,
                SpearClashConfig.v2(Facing.E, -4026542528460249369L));
            scene.enterTactical();
            viewport=new FitViewport(20,15);
            screen=new FirstScreen(scene,grid,geometry,viewport,new ShapeRenderer());
            screen.configurePlaytest(true,true);
            trace=new DesktopCombatTrace(artifacts.resolve("traces"),"v2",-4026542528460249369L,
                CombatDebugLog.Mode.COMPACT,"fixture H=(0,0) W=(3,0) seed=-4026542528460249369",System.out::print);
            screen.setCombatDebugSink(trace);
            screen.setCombatModeSink(trace::modeChanged);
            screen.show();
            screen.resize(Gdx.graphics.getWidth(),Gdx.graphics.getHeight());
        } catch(Exception failure) { fail(failure); }
    }

    @Override public void render() {
        try {
            screen.render(1f/60f);
            if(++wait<2) return;
            wait=0;
            switch(stage++) {
                case 0:
                    press(screen.spearButtonBounds(0));
                    point(Facing.N);
                    check(screen.spearPreviewText().contains("N"),"direction preview did not update");
                    break;
                case 1:
                    check(scene.getLastResolution()==null,"selection applied before confirmation");
                    capture("01-scale-selected.png");
                    press(screen.spearButtonBounds(0));
                    check(screen.isBusy(),"published action did not close gate");
                    check(scene.getLastResolution().getClash().getTargetFacing()==Facing.N,"published direction changed");
                    committedTime=scene.getTacticalTimeQuanta();
                    committedCursor=scene.getSpearClashState().getRandomCursor();
                    screen.pausePlayback();
                    screen.stepPlayback();
                    check(scene.getTacticalTimeQuanta()==committedTime,"step advanced domain time");
                    check(scene.getSpearClashState().getRandomCursor()==committedCursor,"step consumed RNG");
                    capture("02-step-history.png");
                    break;
                case 2:
                    check(screen.combatHistory().size()>0,"no causal history package");
                    capture("02-step-history.png");
                    Gdx.graphics.setWindowedMode(480,800);
                    screen.resize(480,800);
                    screen.pausePlayback();
                    for(int i=0;i<80;i++) screen.render(1f/60f);
                    capture("03-portrait-journal.png");
                    System.out.println("COMBAT_PLAYTEST_OBSERVABILITY_SMOKE_OK screenshots="+artifacts);
                    trace.close();
                    Gdx.app.exit();
                    break;
                default: break;
            }
        } catch(Throwable failure) { fail(failure); }
    }
    private void press(Rectangle bounds) {
        check(bounds!=null,"control unavailable");
        int x=Math.round(bounds.x+bounds.width/2), y=Gdx.graphics.getHeight()-Math.round(bounds.y+bounds.height/2);
        InputProcessor p=Gdx.input.getInputProcessor();
        p.touchDown(x,y,0,Input.Buttons.LEFT); p.touchUp(x,y,0,Input.Buttons.LEFT);
    }
    private void point(Facing facing) {
        ru.darvell.game.hhg.domain.tactical.CellCoordinates cell=scene.getPlacement().getHunterCell();
        Vector3 p=viewport.project(new Vector3(cell.getX()+facing.getDx(),cell.getY()+facing.getDy(),0));
        int x=Math.round(p.x), y=Gdx.graphics.getHeight()-Math.round(p.y);
        InputProcessor input=Gdx.input.getInputProcessor();
        input.touchDown(x,y,0,Input.Buttons.LEFT); input.touchUp(x,y,0,Input.Buttons.LEFT);
    }
    private void capture(String name) {
        Pixmap pixmap=ScreenUtils.getFrameBufferPixmap(0,0,Gdx.graphics.getWidth(),Gdx.graphics.getHeight());
        Pixmap upright=new Pixmap(pixmap.getWidth(),pixmap.getHeight(),pixmap.getFormat());
        try {
            for(int y=0;y<pixmap.getHeight();y++) for(int x=0;x<pixmap.getWidth();x++)
                upright.drawPixel(x,pixmap.getHeight()-1-y,pixmap.getPixel(x,y));
            PixmapIO.writePNG(Gdx.files.absolute(artifacts.resolve(name).toString()),upright);
        } finally { upright.dispose(); pixmap.dispose(); }
    }
    private void check(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
    private void fail(Throwable error) { error.printStackTrace(); if(trace!=null) trace.close(); Gdx.app.exit(); throw new AssertionError(error); }
    @Override public void dispose() { if(trace!=null) trace.close(); if(screen!=null) screen.dispose(); }
    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config=new Lwjgl3ApplicationConfiguration();
        config.setTitle("Horror Hunter · P6 наблюдаемость"); config.setWindowedMode(800,600); config.disableAudio(true);
        new Lwjgl3Application(new CombatPlaytestObservabilitySmoke(),config);
    }
}
