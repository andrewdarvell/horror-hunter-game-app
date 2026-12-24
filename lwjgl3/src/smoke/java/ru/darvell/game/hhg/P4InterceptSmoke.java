package ru.darvell.game.hhg;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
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
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

/** P4 через настоящий FirstScreen: MOVE навстречу прыжку, затем ATTACK. */
public final class P4InterceptSmoke extends ApplicationAdapter {
    private static final long[] SEEDS = {3, 4, 2831069550922993898L};
    private static final TacticalAttackResult.Outcome[] OUTCOMES = {
        TacticalAttackResult.Outcome.INTERCEPT_SUCCESS,
        TacticalAttackResult.Outcome.INTERCEPT_TRADE,
        TacticalAttackResult.Outcome.INTERCEPT_FAILED
    };
    private static boolean failed;
    private int scenario;
    private int stage;
    private int frames;
    private int published;
    private int publishedBefore;
    private boolean contactCaptured;
    private boolean resizing;
    private FirstScreen screen;
    private WorldSceneState scene;
    private FitViewport viewport;
    private final StringBuilder trace = new StringBuilder();
    private int variant() { return scenario % OUTCOMES.length; }
    private String label() { return (scenario >= OUTCOMES.length ? "terminal-" : "") + OUTCOMES[variant()]; }

    @Override public void create() { start(); }

    private void start() {
        System.out.println("P4_SCENARIO_START " + scenario + " seed=" + SEEDS[variant()]);
        if (screen != null) screen.dispose();
        WorldGeometry geometry = WorldGeometry.empty();
        TacticalGrid grid = new TacticalGrid(-.5, -.5, 1);
        WorldPosition wolf = new WorldPosition(2, 0);
        int hunterHp = scenario == 4 || scenario == 5 ? 1 : 6;
        int wolfHp = scenario == 3 || scenario == 4 ? 1 : 4;
        scene = new WorldSceneState(new HunterState(new WorldPosition(0, 0), 1, .4, 6)
            .withDamage(6 - hunterHp),
            new CreaturePatrolState(Arrays.asList(wolf, new WorldPosition(3, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, 4)
                .withDamage(4 - wolfHp),
            grid, geometry, SpearClashConfig.v2(Facing.E, SEEDS[variant()]));
        viewport = new FitViewport(20, 15, new OrthographicCamera());
        screen = new FirstScreen(scene, grid, geometry, viewport, new ShapeRenderer());
        screen.setCombatDebugSink(result -> {
            check(result == scene.getLastResolution(), "unpublished result");
            trace.append(CombatDebugLog.format("V2", SEEDS[variant()], result, CombatDebugLog.Mode.TRACE));
            published++;
        });
        screen.configurePlaytest(true, true);
        screen.show();
        screen.resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        scene.enterTactical();
        check(scene.getSpearClashState().getWolfPhase() == SpearClashState.WolfPhase.PREPARING,
            "q0 PREPARING");
        stage = 0;
        publishedBefore = published;
        contactCaptured = false;
    }

    @Override public void render() {
        try {
            if (resizing) return;
            check(++frames < 5000, "timeout");
            screen.render(.025f);
            if (stage == 0) {
                clickWorld(1, 0);
                check(scene.getTacticalTimeQuanta() == 2, "MOVE q2");
                check(scene.getSpearClashState().getWolfPhase() == SpearClashState.WolfPhase.IN_FLIGHT,
                    "q2 IN_FLIGHT");
                stage = 1;
                return;
            }
            if (stage == 1 && !screen.isBusy()) {
                clickWorld(2, 0);
                check(screen.hasSelectedTarget(), "attack target");
                Rectangle attack = screen.combatLayout().action(0, 0, 3);
                click(Math.round(attack.x + attack.width / 2),
                    Gdx.graphics.getHeight() - 1 - Math.round(attack.y + attack.height / 2));
                check(scene.getLastResolution().getOutcome() == OUTCOMES[variant()], "intercept outcome");
                check(scene.getLastResolution().isAccepted(), "accepted result");
                check(scene.getTacticalTimeQuanta() == (scenario >= 3 ? 4 : variant() == 2 ? 8 : 6),
                    "decision deadline");
                check(scene.getLastResolution().getClash().getLastContact().getRoute().get(1)
                    .equals(new WorldPosition(1.8, 0)), "fractional contact");
                check(scene.getCreaturePosition().equals(new WorldPosition(2, 0)), "rebound");
                check(scene.getLastResolution().getClash().getAfter().getRandomCursor() == 1, "cursor");
                check(published == publishedBefore + 2, "one publication per action: " + published);
                stage = 2;
                return;
            }
            if (stage == 2 && screen.isBusy()) {
                TacticalAttackResult result = scene.getLastResolution();
                String phase = SpearPlayback.phase(result, screen.playbackSeconds());
                if (!contactCaptured && phase.startsWith("Контакт")) {
                    capture("contact-" + label());
                    contactCaptured = true;
                    screen.pausePlayback();
                    double before = screen.playbackSeconds();
                    screen.render(1f);
                    check(screen.playbackSeconds() == before, "pause");
                    screen.stepPlayback();
                    check(screen.playbackSeconds() >= before, "step");
                    changeWindow(480, 800);
                    screen.render(0);
                    capture("portrait-" + label());
                    screen.pausePlayback();
                }
                int count = published;
                Rectangle attack = screen.combatLayout().action(0, 0, 3);
                click(Math.round(attack.x + attack.width / 2),
                    Gdx.graphics.getHeight() - 1 - Math.round(attack.y + attack.height / 2));
                check(published == count, "input gate");
                return;
            }
            if (stage == 2 && !screen.isBusy()) {
                check(contactCaptured, "contact frame");
                check(trace.indexOf("ATTACK_CONSUMED") >= 0, "trace consumption");
                check(trace.indexOf("seed=" + SEEDS[variant()]) >= 0, "scenario trace");
                System.out.println("P4_SCENARIO_END " + scenario + " outcome=" + OUTCOMES[variant()]);
                capture("result-" + label());
                if (++scenario == SEEDS.length * 2) {
                    Gdx.files.local("../openspec/changes/p4-leap-interception/evidence/intercept-ui.trace")
                        .writeString(trace.toString(), false, "UTF-8");
                    System.out.println("P4_INTERCEPT_SMOKE_OK q0->q2->q4->q6/q8, three outcomes and terminals, pause/step/resize/gate");
                    Gdx.app.exit();
                } else {
                    changeWindow(800, 600);
                    start();
                }
            }
        } catch (Throwable error) {
            failed = true;
            error.printStackTrace();
            Gdx.app.exit();
        }
    }

    private void changeWindow(int width, int height) {
        resizing = true;
        try { Gdx.graphics.setWindowedMode(width, height); }
        finally { resizing = false; }
    }

    private void clickWorld(double x, double y) {
        Vector3 point = viewport.project(new Vector3((float) x, (float) y, 0));
        click(Math.round(point.x), Gdx.graphics.getHeight() - 1 - Math.round(point.y));
    }

    private void click(int x, int y) {
        Gdx.input.getInputProcessor().touchDown(x, y, 0, Input.Buttons.LEFT);
        Gdx.input.getInputProcessor().touchUp(x, y, 0, Input.Buttons.LEFT);
    }

    private void capture(String label) {
        Pixmap pixmap = new Pixmap(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight(),
            Pixmap.Format.RGBA8888);
        try {
            pixmap.getPixels().put(ScreenUtils.getFrameBufferPixels(0, 0, pixmap.getWidth(), pixmap.getHeight(), true)).flip();
            PixmapIO.writePNG(Gdx.files.local("../openspec/changes/p4-leap-interception/evidence/" + label + ".png"), pixmap);
        } finally { pixmap.dispose(); }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError("P4 scenario " + message);
    }

    @Override public void resize(int width, int height) { if (screen != null) screen.resize(width, height); }
    @Override public void dispose() { if (screen != null) screen.dispose(); }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Horror Hunter · P4 interception verification");
        config.setWindowedMode(800, 600);
        config.disableAudio(true);
        new Lwjgl3Application(new P4InterceptSmoke(), config);
        if (failed) throw new AssertionError("P4 interception smoke failed");
    }
}
