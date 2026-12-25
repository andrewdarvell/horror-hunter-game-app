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
import java.util.Collections;
import java.util.stream.Collectors;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.scene.GuardedApproachSmokeFixture;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.SpearClashState.Result;
import ru.darvell.game.hhg.domain.tactical.SpearClashState.StopReason;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.world.StaticAabb;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

public final class BoarSpearWolfClashSmoke extends ApplicationAdapter {
    private enum Scenario {
        REPEL("3", 3, 3, 0, Result.REPELLED, 6, 3, 0),
        PASS("1", 1, 3, 0, Result.GRAZED_PAST, 8, -1, 1),
        PASS_NORTH("p3-north", 7, 3, 0, Result.GRAZED_PAST, 8, -1, 1),
        CLOSE("0", 0, 3, 0, Result.BROKE_THROUGH, 10, 1, 0),
        SIDE("side", 3, 0, 3, Result.HIT, 6, 0, 1),
        APPROACH("approach", 3, 5, 0, Result.REPELLED, 10, 3, 0),
        FLANK("flank", 3, 2, 1, null, 4, 0, 2),
        REPEAT("repeat", 0, 3, 0, Result.BROKE_THROUGH, 10, 1, 0),
        LETHAL_REPEL("lethal-3", 3, 3, 0, Result.REPELLED, 4, 3, 0),
        LETHAL_PASS("lethal-1", 1, 3, 0, Result.GRAZED_PAST, 4, -1, 1),
        LETHAL_SIDE("lethal-side", 3, 0, 3, Result.HIT, 4, 0, 1),
        MUTUAL("mutual", 1, 3, 0, Result.GRAZED_PAST, 4, -1, 1);

        private final String argument;
        private final long seed;
        private final WorldPosition start;
        private final Result contact;
        private final long decision;
        private final WorldPosition endpoint;

        Scenario(String argument, long seed, int x, int y, Result contact, long decision, int endX, int endY) {
            this.argument = argument;
            this.seed = seed;
            this.start = new WorldPosition(x, y);
            this.contact = contact;
            this.decision = decision;
            this.endpoint = new WorldPosition(endX, endY);
        }
    }

    private DesktopCombatTrace trace;
    private CombatDebugLog.Mode logMode=CombatDebugLog.Mode.COMPACT;
    private boolean playbackDebug;
    private double quantumSeconds=.25;
    private java.nio.file.Path traceDirectory=java.nio.file.Paths.get(System.getProperty("user.home"),".horror-hunter","playtest","traces");

    private final boolean manual;
    private FirstScreen screen;
    private FitViewport viewport;
    private WorldSceneState scene;
    private Scenario scenario;
    private int stage;
    private int frames;
    private boolean randomSeed;
    private boolean manualV2;
    private boolean sideEvidence;
    private boolean manualMelee;
    private boolean manualIntercept;
    private boolean guardedFixture;
    private boolean guardedOnce;
    private int guardedSelection;
    private boolean guardedSawApproach, guardedSawImpact, guardedSawReaction;
    private boolean changingScenario;
    private boolean biteCaptured;
    private long launchSeed;
    private boolean flightCaptured, contactCaptured, motionCaptured;
    private static boolean failed;

    private BoarSpearWolfClashSmoke(Scenario scenario, boolean manual) {
        this.scenario = scenario;
        this.manual = manual;
    }

    @Override public void create() { reset(); }

    private void reset() {
        if (randomSeed) launchSeed = new java.util.Random().nextLong();
        System.out.println("SPEAR_SEED=" + (manual ? launchSeed : scenario.seed));
        if(trace!=null) trace.close();
        if (screen != null) screen.dispose();
        WorldGeometry geometry = scenario == Scenario.FLANK
            ? new WorldGeometry(Collections.singletonList(new StaticAabb(.9, -.1, .2, .2))) : WorldGeometry.empty();
        TacticalGrid grid = new TacticalGrid(-.5, -.5, 1);
        WorldPosition start = manualIntercept || guardedFixture ? new WorldPosition(2, 0)
            : manualMelee ? new WorldPosition(1, 0) : scenario.start;
        HunterState hunter = new HunterState(new WorldPosition(0, 0), 1, .4, manualV2 ? 6 : 4)
            .withDamage((scenario == Scenario.LETHAL_SIDE || scenario == Scenario.MUTUAL) ? (manualV2 ? 5 : 3) : 0);
        CreaturePatrolState wolf = new CreaturePatrolState(Arrays.asList(start, start.translate(1, 0)),
            new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, manualV2 ? 4 : 2).withDamage(scenario == Scenario.LETHAL_REPEL || (scenario == Scenario.LETHAL_PASS || scenario == Scenario.MUTUAL) ? (manualV2 ? 3 : 1) : 0);
        SpearClashConfig config = manualV2 ? SpearClashConfig.v2(
            guardedFixture && guardedSelection == 3 ? Facing.W : Facing.E, manual ? launchSeed : scenario.seed)
            : new SpearClashConfig(Facing.E, manual ? launchSeed : scenario.seed);
        if (guardedFixture) System.out.println("GUARDED_APPROACH=" + new String[] {
            "1 удержал", "2 прошёл", "3 прорвал", "4 боковой вход"}[guardedSelection]
            + " sample=" + new double[] {.1, .7, .95, .1}[guardedSelection]
            + " · «Ждать» дважды: контакт · 1/2/3/4: вариант · R: повтор");
        System.out.println("SPEAR_PROFILE=" + config.getProfile().getId() + " HP="
            + hunter.getHealth() + "/" + hunter.getMaxHealth() + "," + wolf.getHealth() + "/" + wolf.getMaxHealth()
            + " PREPARE_Q=" + config.getPreparationQuanta() + " FLIGHT_Q=" + config.getFlightQuanta()
            + " BITE_Q=" + config.getProfile().getBitePreparation() + " WARNING_Q=" + config.getProfile().getWarning());
        scene = guardedFixture ? GuardedApproachSmokeFixture.create(hunter, wolf, grid, geometry,
            config, guardedSelection) : new WorldSceneState(hunter, wolf, grid, geometry, config);
        viewport = new FitViewport(20, 15, new OrthographicCamera());
        screen = new FirstScreen(scene, grid, geometry, viewport, new ShapeRenderer());
        if (manual || logMode == CombatDebugLog.Mode.TRACE) {
            final long seed = manual ? launchSeed : scenario.seed;
            trace=new DesktopCombatTrace(traceDirectory,config.getProfile().getId().name(),seed,logMode,
                "H="+hunter.getPosition()+" HP="+hunter.getHealth()+"/"+hunter.getMaxHealth()
                +" W="+wolf.getPosition()+" HP="+wolf.getHealth()+"/"+wolf.getMaxHealth()
                +" geometry="+geometry.getObstacles().stream().map(o -> o.getX()+","+o.getY()+","+o.getWidth()+","+o.getHeight()).collect(Collectors.joining(";"))+" config="+config.getProfile().getId()
                +" turn="+config.getTurnQuanta()+" brace="+config.getBraceQuanta()
                +" prepare="+config.getPreparationQuanta()+" flight="+config.getFlightQuanta()
                +" warning="+config.getProfile().getWarning()+" wolfStep="+config.getWolfStepQuanta()
                +" lower="+config.getLowerQuanta()+" guard="+config.getGuardLimitQuanta()
                +" reach="+config.getMinReachCells()+"/"+config.getMaxReachCells()+" angle="+config.getHalfAngleDegrees()
                +" grid="+grid.getOriginX()+","+grid.getOriginY()+","+grid.getCellSize()
                +" weights="+config.getWeights().getOutcomes()
                +" consequences="+Arrays.stream(Result.values()).map(r -> r+"="+config.getProfile().consequence(r)).collect(Collectors.joining(";"))
                +" bite="+config.getProfile().bite(true)+"/"+config.getProfile().bite(false), System.out::print);
            screen.setCombatDebugSink(trace);
            screen.setCombatModeSink(trace::modeChanged);
            screen.configurePlaytest(playbackDebug,true);
            screen.setVisualQuantumSeconds(quantumSeconds);
        }
        screen.show();
        screen.resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        screen.updateScene(0, 0, 0, true);
        stage = 0;
        guardedSawApproach = guardedSawImpact = guardedSawReaction = false;
        frames = 0;
        flightCaptured = contactCaptured = motionCaptured = biteCaptured = false;
    }

    @Override public void render() {
        if (changingScenario) return;
        try {
            screen.render(scenario.ordinal() % 2 == 1 ? .037f : 1f / 60);
            if (manual) {
                if (guardedOnce) { verifyGuardedOnce(); return; }
                if (guardedFixture) {
                    int selection = Gdx.input.isKeyJustPressed(Input.Keys.NUM_1) ? 0
                        : Gdx.input.isKeyJustPressed(Input.Keys.NUM_2) ? 1
                        : Gdx.input.isKeyJustPressed(Input.Keys.NUM_3) ? 2
                        : Gdx.input.isKeyJustPressed(Input.Keys.NUM_4) ? 3 : -1;
                    if (selection >= 0) { guardedSelection = selection; reset(); return; }
                }
                if (Gdx.input.isKeyJustPressed(Input.Keys.R)) reset();
                return;
            }
            check(++frames < 2000, "Timed out");
            if (screen.isBusy()) {
                TacticalAttackResult playing = scene.getLastResolution();
                if (playing != null && playing.getClash() != null && playing.getClash().getLastContact() != null) {
                    WorldPosition visual = screen.getVisualCreaturePosition();
                    TacticalAttackResult.ClashFact contact = playing.getClash().getLastContact();
                    if (!biteCaptured && contact.getType() == TacticalAttackResult.EventType.BITE
                        && screen.visualHealth(true) < playing.getHunterBefore()) {
                        capture("bite-" + scenario.name());
                        biteCaptured = true;
                    }
                    WorldPosition node = contact.getRoute().get(contact.getContactIndex());
                    if (!flightCaptured && !visual.equals(playing.getClash().getWolfBefore()) && !visual.equals(node)) {
                        capture("flight-" + scenario.name());
                        flightCaptured = true;
                    }
                    if (!contactCaptured && visual.equals(node)) {
                        capture("contact-" + scenario.name());
                        contactCaptured = true;
                    }
                    if (contactCaptured && !motionCaptured && !visual.equals(node)
                        && !visual.equals(playing.getClash().getWolfAfter())) {
                        capture("aftermath-" + scenario.name());
                        motionCaptured = true;
                    }
                }
                return;
            }
            switch (stage++) {
                case 0:
                    clickSpear();
                    check(scene.getTacticalTimeQuanta() == 0 && !screen.spearPreviewText().isEmpty(), "Brace preview");
                    break;
                case 1:
                    check(scene.getSpearClashState().getRandomCursor() == 0, "Preview consumed RNG");
                    capture("preview-" + scenario.name());
                    clickSpear();
                    check(screen.isBusy(), "Input gate did not close");
                    break;
                case 2:
                    verifyOutcome(scenario.contact, scenario.decision, scenario.endpoint);
                    capture("result-" + scenario.name());
                    if (scenario != Scenario.FLANK) check(flightCaptured && contactCaptured, "Missing flight/contact frames");
                    if (scenario == Scenario.REPEL || scenario == Scenario.PASS || scenario == Scenario.PASS_NORTH
                        || scenario == Scenario.CLOSE
                        || scenario == Scenario.LETHAL_REPEL || scenario == Scenario.LETHAL_PASS || scenario == Scenario.MUTUAL) {
                        check(motionCaptured, "Missing aftermath frames");
                    }
                    if (scenario == Scenario.REPEAT) selectWolf();
                    else nextScenario();
                    break;
                case 3:
                    confirmAttack();
                    check(screen.isBusy(), "Second contact has no presentation");
                    break;
                default:
                    verifyOutcome(Result.HIT, manualV2 ? 14 : 16, scenario.endpoint);
                    check(scene.getHunterHealth() == 3 && scene.getCreatureHealth() == (manualV2 ? 3 : 1), "Second exchange HP");
                    capture("result-REPEAT-SECOND");
                    nextScenario();
            }
        } catch (Throwable failure) {
            failed = true;
            failure.printStackTrace();
            Gdx.app.exit();
        }
    }

    private void verifyGuardedOnce() {
        if (screen.isBusy()) {
            if (stage == 2) {
                double seconds = screen.playbackSeconds();
                double x = screen.getVisualCreaturePosition().getX();
                if (guardedSelection == 0) check(x >= 1.35 - 1e-6, "Held wolf entered adjacent cell visually");
                if (seconds > 0 && seconds < 2 * SpearPlayback.QUANTUM_SECONDS && x < 2)
                    guardedSawApproach = true;
                if (SpearPlayback.guardedImpact(scene.getLastResolution().getClash(), seconds))
                    guardedSawImpact = true;
                if (seconds > 2 * SpearPlayback.QUANTUM_SECONDS + .24
                    && seconds < SpearPlayback.duration(scene.getLastResolution()) - .2)
                    guardedSawReaction = true;
            }
            return;
        }
        if (stage == 0) {
            clickSpear();
            check(scene.getTacticalTimeQuanta() == 0, "Preview advanced time");
            check(!screen.spearPreviewText().contains("APPROACH_"), "Preview revealed outcome");
            stage = 1;
            return;
        }
        if (stage == 1) {
            clickSpear();
            check(screen.isBusy(), "Playback gate did not close");
            stage = 2;
            return;
        }
        TacticalAttackResult result = scene.getLastResolution();
        SpearClashState state = scene.getSpearClashState();
        check(result != null && result.getEndQuanta() == 2, "Contact deadline");
        if (guardedSelection != 3)
            check(guardedSawApproach && guardedSawImpact && guardedSawReaction,
                "Missing approach, impact or reaction frames");
        check(result.getClash().getTimeline().stream().noneMatch(f -> f.getType() == TacticalAttackResult.EventType.BITE),
            "Unexpected bite");
        check(scene.getHunterPosition().equals(new WorldPosition(0, 0)), "Hunter position");
        check(scene.getCreaturePosition().equals(new WorldPosition(guardedSelection == 0 ? 2 : 1, 0)), "Wolf position");
        check(scene.getHunterHealth() == (guardedSelection == 2 ? 5 : 6), "Hunter HP");
        check(scene.getCreatureHealth() == (guardedSelection == 1 ? 3 : 4), "Wolf HP");
        check(state.isBraced() == (guardedSelection == 0 || guardedSelection == 3), "Stance");
        check(state.getRandomCursor() == (guardedSelection == 3 ? 0 : 1), "RNG cursor");
        check(result.getClash().getStopReason() == (guardedSelection == 3 ? StopReason.SIDE_THREAT
            : StopReason.GUARDED_APPROACH), "Return of control");
        System.out.println("GUARDED_FIXTURE_OK variant=" + guardedSelection + " q=2 HP="
            + scene.getHunterHealth() + "/" + scene.getCreatureHealth() + " W="
            + scene.getCreaturePosition() + " recovery=" + state.getWolfRemaining()
            + " cursor=" + state.getRandomCursor());
        if (++guardedSelection == 4) {
            System.out.println("GUARDED_APPROACH_SMOKE_OK");
            Gdx.app.exit();
        } else reset();
    }

    private void nextScenario() {
        if (sideEvidence && scenario == Scenario.PASS_NORTH) {
            System.out.println("P3_SIDE_EVIDENCE_OK north/south");
            Gdx.app.exit();
            return;
        }
        int next = scenario.ordinal() + 1;
        if (!manualV2 && next < Scenario.values().length && Scenario.values()[next] == Scenario.PASS_NORTH) next++;
        if (next == Scenario.values().length) {
            System.out.println("BOAR_SPEAR_WOLF_CLASH_SMOKE_OK contacts/approach/flank/repeat/resize");
            Gdx.app.exit();
            return;
        }
        scenario = Scenario.values()[next];
        boolean portrait = scenario == Scenario.PASS || scenario == Scenario.PASS_NORTH
            || scenario == Scenario.FLANK || scenario == Scenario.MUTUAL;
        changingScenario = true;
        try {
            Gdx.graphics.setWindowedMode(portrait ? 480 : 800, portrait ? 800 : 600);
            reset();
        } finally {
            changingScenario = false;
        }
    }

    private void verifyOutcome(Result expected, long decision, WorldPosition endpoint) {
        // This diagonal step is inside the sector and now resolves a guarded approach before the old bite.
        if (manualV2 && scenario == Scenario.FLANK) {
            TacticalAttackResult side = scene.getLastResolution();
            SpearClashState state = scene.getSpearClashState();
            check(side.getClash().getLastContact() != null
                && side.getClash().getLastContact().getContact() == Result.APPROACH_HELD,
                "Diagonal guarded outcome");
            check(scene.getTacticalTimeQuanta() == 2, "Diagonal contact decision time");
            check(scene.getCreaturePosition().equals(new WorldPosition(2, 1)), "Held wolf position");
            check(scene.getHunterHealth() == 6 && scene.getCreatureHealth() == 4, "Held contact HP");
            check(state.getRandomCursor() == 1, "Diagonal contact RNG cursor");
            check(state.isBraced() && state.getWolfRemaining() == 6, "Diagonal contact stance and recovery");
            check(side.getClash().getStopReason() == StopReason.GUARDED_APPROACH,
                "Diagonal contact did not return control");
            check(side.getClash().getTimeline().stream().noneMatch(fact ->
                fact.getType() == TacticalAttackResult.EventType.BITE), "Diagonal contact included a bite");
            System.out.println("SPEAR FLANK/APPROACH_HELD q2 W=" + scene.getCreaturePosition()
                + " HP=" + scene.getHunterHealth() + "/" + scene.getCreatureHealth()
                + " cursor=" + state.getRandomCursor());
            return;
        }
        if (manualV2 && expected == Result.GRAZED_PAST && scenario != Scenario.PASS_NORTH) {
            // Seed 1 spends a second draw on the southern P3 route.
            endpoint = new WorldPosition(-1, -1);
        }
        if (manualV2 && (scenario == Scenario.CLOSE || scenario == Scenario.REPEAT) && decision == 10) decision = 8;
        TacticalAttackResult result = scene.getLastResolution();
        SpearClashState clash = scene.getSpearClashState();
        TacticalAttackResult.ClashFact contact = result.getClash().getLastContact();
        check((contact == null ? null : contact.getContact()) == expected, "Contact");
        check(scene.getTacticalTimeQuanta() == decision, "Decision time");
        check(scene.getCreaturePosition().equals(endpoint), "Landing");
        check(clash.getRandomCursor() == (scenario == Scenario.SIDE || scenario == Scenario.LETHAL_SIDE || scenario == Scenario.FLANK
            ? 0 : manualV2 && expected == Result.GRAZED_PAST ? 2 : 1), "Cursor");
        check(scene.getBiteState() == null, "Bite was armed");
        if (scenario == Scenario.FLANK && !manualV2) {
            check(clash.isBraced() && clash.isFlankUsed(), "Flank cleared the stance");
            check(screen.spearButtonBounds(0) == null, "The stance requires extra confirmation");
            check(result.getClash().getStopReason() == StopReason.SIDE_THREAT, "Side threat did not open a decision");
        }
        if (scenario == Scenario.APPROACH) {
            long moves = result.getClash().getTimeline().stream()
                .filter(fact -> fact.getType() == TacticalAttackResult.EventType.WOLF_MOVED).count();
            check(moves == 2, "Approach moves");
        }
        if (manualV2 && scenario == Scenario.MUTUAL) {
            check(scene.getHunterHealth() == 0 && scene.getCreatureHealth() == 0, "Mutual damage");
            check(scene.getMode() == ru.darvell.game.hhg.domain.scene.SceneMode.TACTICAL, "Mutual defeat must not exit");
        }
        long start = result.getStartQuanta();
        System.out.println("SPEAR " + scenario + "/" + expected + " q=" + decision
            + " HP=" + scene.getHunterHealth() + "/" + scene.getCreatureHealth()
            + " cells=" + scene.getHunterPosition() + "/" + scene.getCreaturePosition()
            + " phase=" + clash.getWolfPhase() + "/" + clash.getWolfRemaining()
            + " stop=" + result.getClash().getStopReason() + " cursor=" + clash.getRandomCursor()
            + " events=" + result.getClash().getTimeline().stream()
                .map(fact -> (start + fact.getOffset()) + ":" + fact.getType()).collect(Collectors.joining(",")));
    }

    private void clickSpear() {
        Rectangle bounds = screen.spearButtonBounds(0);
        check(bounds != null, "Spear control unavailable");
        click((int) (bounds.x + bounds.width / 2), Gdx.graphics.getHeight() - 1 - (int) (bounds.y + bounds.height / 2));
    }

    private void selectWolf() {
        WorldPosition position = scene.getCreaturePosition();
        Vector3 projected = viewport.project(new Vector3((float) position.getX(), (float) position.getY(), 0));
        click(Math.round(projected.x), Gdx.graphics.getHeight() - 1 - Math.round(projected.y));
        check(screen.hasSelectedTarget(), "Wolf not targetable after recovery");
    }

    private void confirmAttack() {
        click(viewport.getScreenX() + 10, Gdx.graphics.getHeight()-1-(int)screen.combatLayout().action(0,0,3).y-10);
    }

    private void click(int x, int y) {
        InputProcessor input = Gdx.input.getInputProcessor();
        input.touchDown(x, y, 0, Input.Buttons.LEFT);
        input.touchUp(x, y, 0, Input.Buttons.LEFT);
    }

    private void capture(String name) {
        int width = Gdx.graphics.getBackBufferWidth();
        int height = Gdx.graphics.getBackBufferHeight();
        Pixmap image = new Pixmap(width, height, Pixmap.Format.RGBA8888);
        try {
            image.getPixels().put(ScreenUtils.getFrameBufferPixels(0, 0, width, height, true)).flip();
            PixmapIO.writePNG(Gdx.files.local("../lwjgl3/build/boar-wolf-loop-" + (manualV2 ? "v2-" : "") + name + ".png"), image);
        } finally {
            image.dispose();
        }
    }

    private void check(boolean condition, String requirement) {
        if (!condition) throw new AssertionError(scenario + ", stage " + stage + ": " + requirement);
    }

    @Override public void resize(int width, int height) { if (screen != null) screen.resize(width, height); }
    @Override public void dispose() { if(trace!=null) trace.close(); if (screen != null) screen.dispose(); }

    public static void main(String[] args) {
        java.util.List<String> selectors=new java.util.ArrayList<>();
        CombatDebugLog.Mode logMode=CombatDebugLog.Mode.COMPACT;
        boolean debug=false;
        boolean guardedOnce=false;
        double quantum=.25;
        String interceptOutcome="failed";
        java.nio.file.Path directory=java.nio.file.Paths.get(System.getProperty("user.home"),".horror-hunter","playtest","traces");
        for(String arg:args) {
            if(arg.startsWith("--visual-quantum-ms=")) quantum=Double.parseDouble(arg.substring(20))/1000;
            else if(arg.equals("--playback-debug")) debug=true;
            else if(arg.equals("--guarded-once")) guardedOnce=true;
            else if(arg.equals("--log=compact")) logMode=CombatDebugLog.Mode.COMPACT;
            else if(arg.equals("--log=trace")) logMode=CombatDebugLog.Mode.TRACE;
            else if(arg.startsWith("--trace-dir=")) directory=java.nio.file.Paths.get(arg.substring(12));
            else if(arg.startsWith("--intercept-outcome=")) interceptOutcome=arg.substring(20);
            else if(arg.startsWith("--")) throw new IllegalArgumentException("Unknown option "+arg);
            else selectors.add(arg);
        }
        args=selectors.toArray(new String[0]);
        if(args.length>1) throw new IllegalArgumentException("Use one fixture selector");
        final String selector=args.length==0?"":args[0];
        boolean regression = args.length == 1 && args[0].startsWith("regression:");
        if (regression) args[0] = args[0].substring("regression:".length());
        Scenario scenario = Scenario.REPEL;
        boolean sideEvidence = args.length == 1 && args[0].equals("p3-sides");
        boolean automatedV2 = args.length == 1 && (args[0].equals("v2-smoke") || sideEvidence);
        boolean manual = args.length == 1 && !automatedV2;
        if (manual) {
            scenario = Arrays.stream(Scenario.values()).filter(value -> value.argument.equals(selector.startsWith("regression:")?selector.substring(11):selector)).findFirst()
                .orElse(Scenario.REPEL);
        } else if (args.length != 0 && !automatedV2) {
            throw new IllegalArgumentException("Use one fixture argument");
        }
        Lwjgl3ApplicationConfiguration configuration = new Lwjgl3ApplicationConfiguration();
        configuration.setTitle("Horror Hunter · Рогатина и волк");
        configuration.setWindowedMode(800, 600);
        configuration.disableAudio(true);
        BoarSpearWolfClashSmoke app = new BoarSpearWolfClashSmoke(scenario, manual);
        app.quantumSeconds=quantum; app.logMode=logMode; app.playbackDebug=debug; app.traceDirectory=directory;
        app.manualV2 = automatedV2 || (manual && !regression);
        app.sideEvidence = sideEvidence;
        app.manualMelee = manual && args[0].equals("melee");
        app.manualIntercept = manual && selector.equals("p4-intercept");
        app.guardedFixture = manual && selector.equals("guarded-approach");
        app.guardedOnce = app.guardedFixture && guardedOnce;
        if (guardedOnce && !app.guardedFixture) throw new IllegalArgumentException("--guarded-once requires guarded-approach");
        app.randomSeed = manual && args[0].equals("random");
        if (app.manualIntercept && !Arrays.asList("success", "trade", "failed").contains(interceptOutcome))
            throw new IllegalArgumentException("Use --intercept-outcome=success|trade|failed");
        app.launchSeed = app.manualIntercept ? (interceptOutcome.equals("success") ? 3
            : interceptOutcome.equals("trade") ? 4 : 2831069550922993898L)
            : app.manualMelee ? 0 : scenario.seed;
        if (manual && !app.randomSeed && !app.manualMelee && !app.manualIntercept && !app.guardedFixture
            && Arrays.stream(Scenario.values()).noneMatch(v -> v.argument.equals(selector.startsWith("regression:")?selector.substring(11):selector))) {
            app.launchSeed = Long.parseLong(args[0]);
        }
        new Lwjgl3Application(app, configuration);
        if (failed) throw new AssertionError("Spear clash smoke failed");
    }
}
