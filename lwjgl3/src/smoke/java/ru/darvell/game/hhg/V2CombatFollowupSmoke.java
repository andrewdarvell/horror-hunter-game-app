package ru.darvell.game.hhg;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.FitViewport;
import java.util.Arrays;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.scene.P5SmokeFixture;
import ru.darvell.game.hhg.domain.tactical.*;
import ru.darvell.game.hhg.domain.world.*;

/** F12 и F16 через production UI: полный seed replay, WAIT, log и input gate. */
public final class V2CombatFollowupSmoke extends ApplicationAdapter {
    private static final long P5_SEED = -4026542528460249369L;
    private static final long SEED = 2831069550922993898L;
    private static final long[] TRACE_ENDS = {8, 10, 12, 14, 16, 25, 27, 29, 33, 35, 37, 51, 54};
    private static final int[][] MOVES = {{1, -1}, {2, -2}, {3, -3}, {4, -4}, {5, -5}, {4, -4}, {5, -5}, {6, -6}};
    private FirstScreen screen;
    private WorldSceneState scene;
    private FitViewport viewport;
    private final StringBuilder transcript = new StringBuilder();
    private int frames, blocks, command, scenario;
    private boolean held;
    private boolean changingScenario;
    private final java.util.Set<String> captured = new java.util.HashSet<>();
    private static boolean failed;
    private static boolean manualWait;

    @Override public void create() { start(manualWait); }

    private void start(boolean wait) {
        TacticalGrid grid = new TacticalGrid(-.5, -.5, 1);
        WorldGeometry geometry = scenario == 5
            ? new WorldGeometry(Arrays.asList(new StaticAabb(.45,.45,.1,.1))) : WorldGeometry.empty();
        WorldPosition wolf = scenario == 4 ? new WorldPosition(1,0) : new WorldPosition(wait ? 12 : 3, 0);
        long seed = scenario == 2 ? P5_SEED : scenario == 0 ? SEED : 3;
        scene = scenario == 3 || scenario == 5 ? P5SmokeFixture.create(grid,geometry,scenario == 5)
            : new WorldSceneState(new HunterState(new WorldPosition(0, 0), 1, .4, 6),
            new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, 4),
            grid, geometry, SpearClashConfig.v2(Facing.E, seed));
        viewport = new FitViewport(20, 15, new OrthographicCamera());
        screen = new FirstScreen(scene, grid, geometry, viewport, new ShapeRenderer());
        screen.setCombatDebugSink(result -> {
            check(result == scene.getLastResolution(), "Unpublished result");
            String log = CombatDebugLog.format("V2", seed, result);
            transcript.append(log);
            System.out.print(log);
            blocks++;
        });
        screen.show();
        resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        scene.enterTactical();
        command = 0;
    }

    @Override public void render() {
        if (changingScenario) return;
        try {
            if (manualWait) {
                screen.render(Gdx.graphics.getDeltaTime());
                return;
            }
            check(++frames < 6000, "Timed out");
            int before = blocks;
            screen.render(frames % 2 == 0 ? .047f : .013f);
            check(blocks == before, "Render logged a command");
            if (screen.isBusy()) {
                if (scenario >= 2 && scene.getLastResolution() != null
                    && scene.getLastResolution().getClash().getTargetFacing() != null) captureStages();
                if (!held && command > 0) {
                    pressBlockedInput();
                    held = true;
                }
                return;
            }
            if (held) {
                pressBlockedInput();
                check(blocks == before, "Held input escaped gate");
                release();
                held = false;
            }
            if (scenario == 0) traceCommand(); else if (scenario == 1) waitCommand(); else p5Command();
        } catch (Throwable failure) {
            failed = true;
            failure.printStackTrace();
            Gdx.app.exit();
        }
    }

    private void traceCommand() {
        if (command == 12) {
            capture("f12-p4-q51-portrait");
            check(scene.getHunterHealth() == 3 && scene.getCreatureHealth() == 2, "F12 HP q51");
        }
        if (command == TRACE_ENDS.length) {
            check(scene.getHunterHealth() == 2 && scene.getCreatureHealth() == 2, "F12 P4 HP");
            check(scene.getCreaturePosition().equals(new WorldPosition(5, -5)), "F12 P4 landing");
            check(scene.getLastResolution().getClash().getLastContact().getContact()
                == SpearClashState.Result.HIT, "F12 P4 continuation");
            check(blocks == 13, "F12 command count");
            check(transcript.indexOf("q=39 LEAP_MISSED") >= 0, "Missing miss");
            check(transcript.indexOf("q=43 WOLF_RECOVERY_ENDED") >= 0, "Missing recovery");
            check(transcript.indexOf("q=47 LEAP_CONTACT") >= 0, "Missing contact");
            check(transcript.indexOf("command=LOWER_SPEAR") < 0, "Unnecessary lowering");
            check(transcript.indexOf("contact=INTERCEPT_SUCCESS") >= 0, "Missing P4 intercept");
            capture("f12-p4-bite");
            Gdx.files.local("../lwjgl3/build/v2-followup-playtest.log").writeString(transcript.toString(), false, "UTF-8");
            System.out.println("V2_FOLLOWUP_TRACE_OK seed=" + SEED + " q=54 HP=2/2 commands=13 P4");
            nextScenario(true);
            return;
        }
        int before = blocks;
        if (command == 0 || command == 11 || command == 12) spear(0);
        else if (command == 5) {
            pressSpear(0, true);
            WorldPosition h = scene.getHunterPosition();
            world(h.getX() - 1, h.getY() + 1);
            check(!screen.spearPreviewText().isEmpty(), "Turn preview");
            pressSpear(0, true);
        } else if (command == 8) {
            WorldPosition wolf = scene.getCreaturePosition();
            world(wolf.getX(), wolf.getY());
            check(screen.hasSelectedTarget(), "Attack target");
            click(viewport.getScreenX() + 10,
                Gdx.graphics.getHeight()-1-(int)screen.combatLayout().action(0,0,3).y-10);
        } else {
            int moveIndex = command <= 4 ? command - 1 : command <= 7 ? command - 2 : command - 3;
            int[] move = MOVES[moveIndex];
            world(move[0], move[1]);
        }
        check(blocks == before + 1, "F12 publication count at command " + command);
        check(scene.getTacticalTimeQuanta() == TRACE_ENDS[command], "F12 q at command " + command);
        check(screen.isBusy(), "Missing playback gate");
        command++;
        if (command == 11) Gdx.graphics.setWindowedMode(480, 800);
    }

    private void waitCommand() {
        if (command == 1) {
            check(scene.getSpearClashState().isBraced(), "F16 stance before WAIT");
            capture("wait-ready-landscape");
        }
        if (command == 2) {
            check(scene.getTacticalTimeQuanta() == 18 && scene.getSpearClashState().isBraced(), "F16 first WAIT");
            capture("wait-ready-portrait");
        }
        if (command == 3) {
            check(scene.getTacticalTimeQuanta() == 24, "F16 second WAIT/contact");
            check(scene.getHunterHealth() == 6 && scene.getCreatureHealth() == 3, "F16 HP");
            check(blocks == 16, "F16 publication count");
            Gdx.files.local("../lwjgl3/build/v2-followup-full.log").writeString(transcript.toString(), false, "UTF-8");
            System.out.println("V2_FOLLOWUP_SMOKE_OK trace/WAIT/log/input-gate/resize q=24 HP=6/3");
            nextScenario();
            return;
        }
        int before = blocks;
        spear(0);
        check(blocks == before + 1, "WAIT publication count");
        check(scene.getLastResolution().getKind() == (command == 0 ? TacticalAttackResult.Kind.BRACE : TacticalAttackResult.Kind.WAIT), "WAIT kind");
        long[] ends = {10, 18, 24};
        check(scene.getTacticalTimeQuanta() == ends[command], "WAIT clock");
        command++;
        if (command == 2) Gdx.graphics.setWindowedMode(480, 800);
    }

    private void nextScenario() {
        nextScenario(false);
    }

    private void nextScenario(boolean wait) {
        changingScenario = true;
        try {
            screen.dispose();
            screen = null;
            scenario++;
            Gdx.graphics.setWindowedMode(scenario == 5 ? 480 : 800, scenario == 5 ? 800 : 600);
            start(wait);
        } finally {
            changingScenario = false;
        }
    }

    private void captureStages() {
        TacticalAttackResult r = scene.getLastResolution();
        double seconds = screen.playbackSeconds();
        double q = SpearPlayback.combatQuanta(r.getClash(), seconds);
        String phase = SpearPlayback.phase(r,seconds);
        String stage = phase.startsWith("Контакт") ? "contact"
            : SpearPlayback.visibleBraceStage(r.getClash(),q).name().toLowerCase(java.util.Locale.ROOT);
        if (!stage.equals("none") && captured.add(scenario + "-" + stage)) {
            capture("p5-" + scenario + "-" + stage);
            if (stage.equals("waiting_recovery")) screen.pause();
        }
    }

    private void directed(int column, Facing target) {
        long now = scene.getTacticalTimeQuanta();
        int before = blocks;
        pressSpear(column,true);
        WorldPosition h = scene.getHunterPosition();
        world(h.getX()+target.getDx(),h.getY()+target.getDy());
        check(screen.spearPreviewText().contains("q = "), "Missing deterministic price");
        check(scene.getTacticalTimeQuanta()==now && blocks==before, "Preview published");
        screen.render(0);
        capture("p5-" + scenario + "-selection");
        pressSpear(column,true);
        check(blocks==before+1 && scene.getLastResolution().getKind()==TacticalAttackResult.Kind.BRACE,
            "Expected one directed BRACE");
    }

    private void p5Command() {
        if (scenario == 2) {
            long[] ends = {8,10,14,16,18,20,22,24,26,29,31,33,40,47};
            if (command == ends.length) {
                check(scene.getHunterHealth()==0 && scene.getCreatureHealth()==3, "G10 terminal HP");
                check(scene.getSpearClashState().getFacing()==Facing.N, "G10 facing");
                check(scene.getLastResolution().getPlannedDurationQuanta()==6, "G10 price");
                nextScenario(); return;
            }
            int[][] moves = {{0,1},{0,0},{-1,1},{-2,1},{-2,0},{-1,0},{-2,-1},{-3,-2},{-4,-2}};
            if (command==0 || command==2 || command==9 || command==12) spear(0);
            else if (command==13) {
                check(scene.getTacticalTimeQuanta()==40 && scene.getHunterHealth()==3
                    && scene.getCreatureHealth()==3
                    && scene.getCreaturePosition().equals(new WorldPosition(-5,-2))
                    && scene.getSpearClashState().getRandomCursor()==2, "G10 prefix");
                directed(0,Facing.N);
            } else {
                int index = command==1 ? 0 : command<=8 ? command-2 : command-3;
                world(moves[index][0],moves[index][1]);
            }
            check(scene.getTacticalTimeQuanta()==ends[command], "G10 q at command " + command);
        } else if (scenario == 3 || scenario == 4) {
            if (command == 1) {
                check(scene.getTacticalTimeQuanta()==(scenario==3 ? 10 : 12), "G03/G06 arrival");
                nextScenario(); return;
            }
            directed(0,scenario==3 ? Facing.N : Facing.W);
        } else {
            if (command == 0) {
                spear(0);
                check(scene.getTacticalTimeQuanta()==4 && scene.getSpearClashState().isBraced(), "G14 side window");
            } else if (command == 1) {
                check(screen.spearButtonBounds(0)!=null && screen.spearButtonBounds(1)!=null
                    && screen.spearButtonBounds(2)!=null,"G14 controls");
                directed(1,Facing.NE);
                check(scene.getLastResolution().getClash().getLastContact().getContact()==SpearClashState.Result.REPELLED,
                    "G14 protected interception");
            } else {
                check(scene.getTacticalTimeQuanta()==10,"G14 recovery");
                check(captured.contains("3-waiting_recovery") && captured.contains("3-preparing")
                    && captured.contains("3-turning") && captured.contains("3-contact"),"Missing G03 frames");
                Gdx.files.local("../lwjgl3/build/v2-p5-full.log").writeString(transcript.toString(),false,"UTF-8");
                System.out.println("V2_P5_SMOKE_OK G03/G06/G10/G14 phases/log/input-gate/resize");
                Gdx.app.exit(); return;
            }
        }
        check(screen.isBusy(),"P5 missing gate");
        command++;
    }

    private void pressBlockedInput() {
        Gdx.input.getInputProcessor().touchDown(viewport.getScreenX() + 10,
            Gdx.graphics.getHeight()-1-(int)screen.combatLayout().action(0,0,3).y-10,
            0, Input.Buttons.LEFT);
    }

    private void spear(int column) {
        long now = scene.getTacticalTimeQuanta();
        int before = blocks;
        pressSpear(column, true);
        check(scene.getTacticalTimeQuanta() == now && blocks == before, "Preview changed state/log");
        pressSpear(column, true);
    }
    private void pressSpear(int column, boolean up) {
        Rectangle bounds = screen.spearButtonBounds(column);
        check(bounds != null, "Missing spear control");
        InputProcessor input = Gdx.input.getInputProcessor();
        input.touchDown(Math.round(bounds.x + bounds.width / 2),
            Gdx.graphics.getHeight() - 1 - Math.round(bounds.y + bounds.height / 2), 0, Input.Buttons.LEFT);
        if (up) release();
    }
    private void world(double x, double y) {
        Vector3 p = viewport.project(new Vector3((float) x, (float) y, 0));
        click(Math.round(p.x), Gdx.graphics.getHeight() - 1 - Math.round(p.y));
    }
    private void click(int x, int y) {
        Gdx.input.getInputProcessor().touchDown(x, y, 0, Input.Buttons.LEFT);
        release();
    }
    private void release() { Gdx.input.getInputProcessor().touchUp(0, 0, 0, Input.Buttons.LEFT); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private void capture(String name) {
        Pixmap image = new Pixmap(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight(), Pixmap.Format.RGBA8888);
        try {
            image.getPixels().put(ScreenUtils.getFrameBufferPixels(0, 0, image.getWidth(), image.getHeight(), true)).flip();
            PixmapIO.writePNG(Gdx.files.local("../lwjgl3/build/v2-followup-" + name + ".png"), image);
        } finally { image.dispose(); }
    }
    @Override public void resize(int width, int height) { if (screen != null) screen.resize(width, height); }
    @Override public void dispose() { if (screen != null) screen.dispose(); }
    public static void main(String[] args) {
        if (args.length > 1 || args.length == 1 && !args[0].equals("manual-wait")) {
            throw new IllegalArgumentException("Use no arguments or manual-wait");
        }
        manualWait = args.length == 1;
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle(manualWait ? "Horror Hunter · Рогатина и волк" : "Horror Hunter · P5 verification");
        config.setWindowedMode(800, 600);
        config.disableAudio(true);
        new Lwjgl3Application(new V2CombatFollowupSmoke(), config);
        if (failed) throw new AssertionError("V2 follow-up smoke failed");
    }
}
