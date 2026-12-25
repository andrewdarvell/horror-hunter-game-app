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
    private boolean sideVisibility;
    private boolean changingScenario;

    @Override public void create() {
        try {
            Files.createDirectories(artifacts);
            WorldGeometry geometry=WorldGeometry.empty();
            TacticalGrid grid=new TacticalGrid(-.5,-.5,1);
            WorldPosition wolf=sideVisibility?new WorldPosition(0,3):new WorldPosition(3,0);
            scene=new WorldSceneState(new HunterState(new WorldPosition(0,0),1,.4,6),
                new CreaturePatrolState(Arrays.asList(wolf,wolf.translate(1,0)),
                    new CreatureBehaviorConfig(1,1,1,1,1,2,1.2,10),.4,geometry,4),grid,geometry,
                SpearClashConfig.v2(Facing.E, -4026542528460249369L));
            scene.enterTactical();
            viewport=new FitViewport(20,15);
            screen=new FirstScreen(scene,grid,geometry,viewport,new ShapeRenderer());
            screen.configurePlaytest(true,true);
            screen.setVisualQuantumSeconds(.25);
            trace=new DesktopCombatTrace(artifacts.resolve("traces"),"v2",-4026542528460249369L,
                CombatDebugLog.Mode.COMPACT,"fixture H=(0,0) W="+wolf+" seed=-4026542528460249369",System.out::print);
            screen.setCombatDebugSink(trace);
            screen.setCombatModeSink(trace::modeChanged);
            screen.show();
            screen.resize(Gdx.graphics.getWidth(),Gdx.graphics.getHeight());
        } catch(Exception failure) { fail(failure); }
    }

    @Override public void render() {
        if (changingScenario) return;
        try {
            screen.render(1f/60f);
            verifyProjection();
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
                    verifyWriterFailures(scene.getLastResolution());
                    capture("02-step-history.png");
                    while(screen.combatPlayback().now()<4 && !screen.combatPlayback().complete()) screen.stepPlayback();
                    break;
                case 3:
                    capture("04-contact-landscape.png");
                    Gdx.graphics.setWindowedMode(480,800);
                    screen.resize(480,800);
                    press(screen.combatLayout().debug(0));
                    break;
                case 4:
                    capture("03-portrait-journal.png");
                    while(!screen.combatPlayback().complete()) screen.stepPlayback();
                    break;
                case 5:
                    capture("05-completed-portrait.png");
                    Gdx.graphics.setWindowedMode(1280,720);
                    screen.resize(1280,720);
                    break;
                case 6:
                    capture("06-completed-wide.png");
                    int guard=0;
                    while(scene.getHunterHealth()>0 && scene.getCreatureHealth()>0 && guard++<10) {
                        WorldPosition wolf=scene.getCreaturePosition();
                        Vector3 target=viewport.project(new Vector3((float)wolf.getX(),(float)wolf.getY(),0));
                        InputProcessor input=Gdx.input.getInputProcessor();
                        int tx=Math.round(target.x),ty=Gdx.graphics.getHeight()-Math.round(target.y);
                        input.touchDown(tx,ty,0,Input.Buttons.LEFT); input.touchUp(tx,ty,0,Input.Buttons.LEFT);
                        check(screen.hasSelectedTarget(),"terminal replay target unavailable");
                        press(screen.combatLayout().action(0,0,3));
                        check(screen.isBusy(),"terminal replay command not accepted");
                        while(!screen.combatPlayback().complete()) screen.stepPlayback();
                    }
                    check(scene.getHunterHealth()==0 || scene.getCreatureHealth()==0,"terminal replay did not finish");
                    break;
                case 7:
                    capture("07-terminal-wide.png");
                    Gdx.graphics.setWindowedMode(480,800);
                    screen.resize(480,800);
                    screen.combatHistory().scroll(-1);
                    break;
                case 8:
                    capture("08-terminal-portrait-scrolled.png");
                    Gdx.graphics.setWindowedMode(800,800);
                    screen.resize(800,800);
                    break;
                case 9:
                    capture("09-square-window.png");
                    changingScenario=true;
                    try {
                        trace.close();screen.dispose();screen=null;sideVisibility=true;
                        Gdx.graphics.setWindowedMode(800,600);create();
                        press(screen.combatLayout().debug(0));
                    } finally { changingScenario=false; }
                    break;
                case 10:
                    WorldPosition visibleWolf=screen.getVisualCreaturePosition();
                    for(float dx:new float[]{-.4f,.4f}) for(float dy:new float[]{-.4f,.4f}) {
                        Vector3 body=viewport.project(new Vector3((float)visibleWolf.getX()+dx,(float)visibleWolf.getY()+dy,0));
                        check(screen.combatLayout().field.contains(body.x,body.y),"side body clipped");
                    }
                    capture("10-adaptive-side-open-800x600.png");
                    press(screen.spearButtonBounds(0));point(Facing.N);
                    check(screen.spearPreviewText().contains("N"),"direction unavailable at adaptive scale");
                    break;
                case 11:
                    capture("11-adaptive-direction-800x600.png");
                    press(screen.combatLayout().debug(1));
                    break;
                case 12:
                    capture("12-adaptive-scale-off-800x600.png");
                    press(screen.combatLayout().debug(0));
                    break;
                case 13:
                    capture("13-adaptive-journal-closed-800x600.png");
                    check(scene.getTacticalTimeQuanta()==0 && scene.getLastResolution()==null,"layout advanced combat");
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
    private void verifyProjection() {
        WorldPosition hunter=screen.getVisualHunterPosition();
        Vector3 p=viewport.project(new Vector3((float)hunter.getX(),(float)hunter.getY(),0));
        Vector3 x=viewport.project(new Vector3((float)hunter.getX()+1,(float)hunter.getY(),0));
        Vector3 y=viewport.project(new Vector3((float)hunter.getX(),(float)hunter.getY()+1,0));
        check(Math.abs((x.x-p.x)-(y.y-p.y))<.02,"cell distorted after actual render/apply");
        check(Math.abs(p.x-viewport.getScreenX()-viewport.getScreenWidth()/2f)<.02,"hunter not centered X");
        check(Math.abs(p.y-viewport.getScreenY()-viewport.getScreenHeight()/2f)<.02,"hunter not centered Y");
        com.badlogic.gdx.math.Vector2 world=viewport.unproject(new com.badlogic.gdx.math.Vector2(p.x,Gdx.graphics.getHeight()-p.y));
        check(Math.abs(world.x-hunter.getX())<.001 && Math.abs(world.y-hunter.getY())<.001,"projection round trip");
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
    private void verifyWriterFailures(ru.darvell.game.hhg.domain.tactical.TacticalAttackResult result) {
        try {
            DesktopCombatTrace first=new DesktopCombatTrace(artifacts.resolve("restart"),"V2",3,CombatDebugLog.Mode.COMPACT,"fixture",s->{});
            first.accept(result); first.close();
            byte[] original=Files.readAllBytes(first.getPath());
            DesktopCombatTrace second=new DesktopCombatTrace(artifacts.resolve("restart"),"V2",3,CombatDebugLog.Mode.TRACE,"fixture",s->{});
            second.modeChanged("exit"); second.modeChanged("re-entry"); second.accept(result); second.close();
            check(!first.getPath().equals(second.getPath()),"restart overwrote trace path");
            check(Arrays.equals(original,Files.readAllBytes(first.getPath())),"previous fight trace changed");
        } catch(java.io.IOException error) { throw new AssertionError(error); }
        for(final String fault:new String[]{"create","open","write","flush","close","collision"}) {
            final java.util.List<String> output=new java.util.ArrayList<>();
            DesktopCombatTrace.Storage storage=new DesktopCombatTrace.Storage() {
                int opens;
                public void createDirectories(Path directory) throws java.io.IOException {
                    if(fault.equals("create")) throw new java.io.IOException("injected create");
                }
                public java.io.BufferedWriter open(Path path) throws java.io.IOException {
                    if(fault.equals("open")) throw new java.io.IOException("injected open");
                    if(fault.equals("collision") && opens++==0) throw new java.nio.file.FileAlreadyExistsException(path.toString());
                    return new java.io.BufferedWriter(new java.io.StringWriter()) {
                        int writes,flushes;
                        @Override public void write(String value,int off,int len) throws java.io.IOException {
                            if(fault.equals("write") && writes++>0) throw new java.io.IOException("injected write");
                            super.write(value,off,len);
                        }
                        @Override public void flush() throws java.io.IOException {
                            if(fault.equals("flush") && flushes++>0) throw new java.io.IOException("injected flush");
                            super.flush();
                        }
                        @Override public void close() throws java.io.IOException {
                            if(fault.equals("close")) throw new java.io.IOException("injected close");
                            super.close();
                        }
                    };
                }
            };
            DesktopCombatTrace sink=new DesktopCombatTrace(artifacts,"V2",3,CombatDebugLog.Mode.COMPACT,"fixture",output::add,storage);
            sink.accept(result); sink.accept(result); sink.modeChanged("re-entry"); sink.close();
            check(output.stream().filter(s->s.startsWith("COMPACT ") || s.startsWith("COMBAT ")).count()==1,
                "duplicate/missing console result for "+fault);
            if(!fault.equals("collision")) check(output.stream().anyMatch(s->s.contains("неполон")),"missing error "+fault);
            check(scene.getLastResolution()==result,"writer changed publication");
        }
    }
    private void fail(Throwable error) { error.printStackTrace(); if(trace!=null) trace.close(); Gdx.app.exit(); throw new AssertionError(error); }
    @Override public void dispose() { if(trace!=null) trace.close(); if(screen!=null) screen.dispose(); }
    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config=new Lwjgl3ApplicationConfiguration();
        config.setTitle("Horror Hunter · P6 наблюдаемость"); config.setWindowedMode(800,600); config.disableAudio(true);
        new Lwjgl3Application(new CombatPlaytestObservabilitySmoke(),config);
    }
}
