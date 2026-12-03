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
import ru.darvell.game.hhg.domain.tactical.*;
import ru.darvell.game.hhg.domain.world.*;

/** F12 и F16 через production UI: полный seed replay, WAIT, log и input gate. */
public final class V2CombatFollowupSmoke extends ApplicationAdapter {
    private static final long SEED = 2831069550922993898L;
    private static final long[] TRACE_ENDS = {8, 10, 12, 14, 16, 22, 25, 27, 29, 33, 35, 37, 49, 55};
    private static final int[][] MOVES = {{1, -1}, {2, -2}, {3, -3}, {4, -4}, {5, -5}, {4, -4}, {5, -5}, {6, -6}};
    private FirstScreen screen;
    private WorldSceneState scene;
    private FitViewport viewport;
    private final StringBuilder transcript = new StringBuilder();
    private int frames, blocks, command, scenario;
    private boolean held;
    private static boolean failed;
    private static boolean manualWait;

    @Override public void create() { start(manualWait); }

    private void start(boolean wait) {
        TacticalGrid grid = new TacticalGrid(-.5, -.5, 1);
        WorldGeometry geometry = WorldGeometry.empty();
        WorldPosition wolf = new WorldPosition(wait ? 12 : 3, 0);
        scene = new WorldSceneState(new HunterState(new WorldPosition(0, 0), 1, .4, 6),
            new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, 4),
            grid, geometry, SpearClashConfig.v2(Facing.E, wait ? 3 : SEED));
        viewport = new FitViewport(20, 15, new OrthographicCamera());
        screen = new FirstScreen(scene, grid, geometry, viewport, new ShapeRenderer());
        screen.setCombatDebugSink(result -> {
            check(result == scene.getLastResolution(), "Unpublished result");
            String log = CombatDebugLog.format("V2", wait ? 3 : SEED, result);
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
            if (scenario == 0) traceCommand(); else waitCommand();
        } catch (Throwable failure) {
            failed = true;
            failure.printStackTrace();
            Gdx.app.exit();
        }
    }

    private void traceCommand() {
        if (command == 13) {
            capture("f12-q49-portrait");
            check(scene.getHunterHealth() == 4 && scene.getCreatureHealth() == 1, "F12 HP q49");
        }
        if (command == TRACE_ENDS.length) {
            check(scene.getHunterHealth() == 4 && scene.getCreatureHealth() == 0, "F12 victory HP");
            check(blocks == 14, "F12 command count");
            check(transcript.indexOf("q=39 LEAP_MISSED") >= 0, "Missing miss");
            check(transcript.indexOf("q=43 WOLF_RECOVERY_ENDED") >= 0, "Missing recovery");
            check(transcript.indexOf("q=47 LEAP_CONTACT") >= 0, "Missing contact");
            check(transcript.indexOf("command=LOWER_SPEAR") < 0, "Unnecessary lowering");
            capture("f12-victory");
            Gdx.files.local("../lwjgl3/build/v2-followup-playtest.log").writeString(transcript.toString(), false, "UTF-8");
            System.out.println("V2_FOLLOWUP_TRACE_OK seed=" + SEED + " q=55 HP=4/0 commands=14");
            screen.dispose();
            scenario = 1;
            Gdx.graphics.setWindowedMode(800, 600);
            start(true);
            return;
        }
        int before = blocks;
        if (command == 0 || command == 6 || command == 12 || command == 13) spear(0);
        else if (command == 5) {
            pressSpear(1, true);
            WorldPosition h = scene.getHunterPosition();
            world(h.getX() - 1, h.getY() + 1);
            check(!screen.spearPreviewText().isEmpty(), "Turn preview");
            pressSpear(1, true);
        } else if (command == 9) {
            WorldPosition wolf = scene.getCreaturePosition();
            world(wolf.getX(), wolf.getY());
            check(screen.hasSelectedTarget(), "Attack target");
            click(viewport.getScreenX() + 10,
                Gdx.graphics.getHeight() - viewport.getScreenY() - viewport.getScreenHeight() + 10);
        } else {
            int moveIndex = command <= 4 ? command - 1 : command <= 8 ? command - 3 : command - 4;
            int[] move = MOVES[moveIndex];
            world(move[0], move[1]);
        }
        check(blocks == before + 1, "F12 publication count at command " + command);
        check(scene.getTacticalTimeQuanta() == TRACE_ENDS[command], "F12 q at command " + command);
        check(screen.isBusy(), "Missing playback gate");
        command++;
        if (command == 12) Gdx.graphics.setWindowedMode(480, 800);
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
            check(blocks == 17, "F16 publication count");
            Gdx.files.local("../lwjgl3/build/v2-followup-full.log").writeString(transcript.toString(), false, "UTF-8");
            System.out.println("V2_FOLLOWUP_SMOKE_OK trace/WAIT/log/input-gate/resize q=24 HP=6/3");
            Gdx.app.exit();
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

    private void pressBlockedInput() {
        Gdx.input.getInputProcessor().touchDown(viewport.getScreenX() + 10,
            Gdx.graphics.getHeight() - viewport.getScreenY() - viewport.getScreenHeight() + 10,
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
        config.setTitle(manualWait ? "Horror Hunter · Рогатина и волк" : "Horror Hunter · P1/P2 verification");
        config.setWindowedMode(800, 600);
        config.disableAudio(true);
        new Lwjgl3Application(new V2CombatFollowupSmoke(), config);
        if (failed) throw new AssertionError("V2 follow-up smoke failed");
    }
}
