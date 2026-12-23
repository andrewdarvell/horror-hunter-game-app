package ru.darvell.game.hhg;

import java.util.Arrays;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import ru.darvell.game.hhg.domain.tactical.TacticalExitResult;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Kind;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearClashState;
import ru.darvell.game.hhg.domain.tactical.SpearCombatProfile;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState.Behavior;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.world.StaticAabb;
import ru.darvell.game.hhg.domain.tactical.TacticalGrid;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;
import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.scene.SceneMode;
import ru.darvell.game.hhg.domain.tactical.TacticalEntryResult;
import ru.darvell.game.hhg.domain.tactical.TacticalMoveResult;

/** First screen of the application. Displayed after the application is created. */
public class FirstScreen implements Screen {
    private static final int MODE_BUTTON_WIDTH = 220;
    private static final float VIRTUAL_WIDTH = 20.0f;
    private static final float VIRTUAL_HEIGHT = 15.0f;
    private static final double PROTOTYPE_MOVEMENT_SPEED = 5.0;
    private static final double PROTOTYPE_CELL_SIZE = 1.0;
    private static final double PROTOTYPE_HUNTER_RADIUS = 0.4;

    private final WorldSceneState scene;
    private final TacticalGrid tacticalGrid;
    private final WorldGeometry worldGeometry;
    private final OrthographicCamera camera;
    private final Viewport viewport;
    private final ShapeRenderer shapeRenderer;
    private TacticalEntryTransition transition;
    private WorldPosition visualHunterPosition;
    private WorldPosition visualCreaturePosition;
    private boolean transitionJustCreated;
    private boolean discardRenderDelta;
    private boolean pointerReady;
    private boolean active;
    private boolean primaryDown;
    private boolean pointerModeChanged;
    private CellCoordinates selectedTarget;
    private boolean breakoutSelecting;
    private CellCoordinates breakoutTarget;
    private WorldPosition breakoutStart;
    private double attackDisplay;
    private double attackDisplayDuration;
    private boolean attackJustCreated;
    private String message = "";
    private Kind selectedSpearAction;
    private Facing selectedFacing;
    private TacticalAttackResult spearPreview;
    private TacticalAttackResult spearPreviewBase;
    private SpearClashState spearPreviewState;
    private SpriteBatch hudBatch;
    private BitmapFont hudFont;
    private java.util.function.Consumer<TacticalAttackResult> combatDebugSink;
    private TacticalAttackResult lastLoggedResolution;

    void setCombatDebugSink(java.util.function.Consumer<TacticalAttackResult> sink) {
        combatDebugSink = sink;
    }

    private void logPublishedResolution(TacticalAttackResult result) {
        if (combatDebugSink != null && result.isAccepted() && result == scene.getLastResolution()
            && result != lastLoggedResolution) {
            lastLoggedResolution = result;
            combatDebugSink.accept(result);
        }
    }

    boolean isBusy() { return transition != null || attackDisplay > 0; }
    boolean isShowingVictory() {
        TacticalAttackResult result = scene.getLastResolution();
        return attackDisplay > 0 && result != null
            && (result.getKind() == Kind.ATTACK || result.getClash() != null)
            && result.getModeAfter() == SceneMode.EXPLORATION && result.isCreatureDefeated();
    }
    boolean hasSelectedTarget() { return selectedTarget != null; }

    private boolean insideViewport(int x, int y) {
        int top = Gdx.graphics.getHeight() - viewport.getScreenY() - viewport.getScreenHeight();
        return x >= viewport.getScreenX() && x < (long) viewport.getScreenX() + viewport.getScreenWidth()
            && y >= top && y < (long) top + viewport.getScreenHeight();
    }

    private boolean inAttackButton(int x, int y) {
        int left = viewport.getScreenX();
        int top = Gdx.graphics.getHeight() - viewport.getScreenY() - viewport.getScreenHeight();
        return selectedTarget != null && viewport.getScreenWidth() >= 48 && viewport.getScreenHeight() >= 48
            && x >= left && x < left + Math.min(220, viewport.getScreenWidth()) && y >= top && y < top + 48;
    }

    Rectangle breakoutButtonBounds() { return breakoutBounds(0, true); }
    Rectangle breakoutCancelBounds() { return breakoutSelecting ? breakoutBounds(54, false) : null; }
    Rectangle breakoutConfirmBounds() { return breakoutSelecting ? breakoutBounds(54, true) : null; }
    private Rectangle breakoutBounds(int offset, boolean right) {
        int width = viewport.getScreenWidth();
        if (!pointerReady || scene.getMode() != SceneMode.TACTICAL || width < 96
            || viewport.getScreenHeight() < offset + 48) return null;
        int half = width / 2;
        return new Rectangle(viewport.getScreenX() + (right ? half : 0), viewport.getScreenY() + offset,
            Math.min(220, right ? width - half : half), 48);
    }
    private boolean contains(Rectangle r, int x, int y) {
        int sy = Gdx.graphics.getHeight() - 1 - y;
        return r != null && x >= r.x && x < r.x+r.width && sy >= r.y && sy < r.y+r.height;
    }
    private void clearSelection() {
        selectedTarget = null;
        breakoutSelecting = false;
        breakoutTarget = null;
        clearSpearSelection();
    }

    private void clearSpearSelection() {
        selectedSpearAction = null;
        selectedFacing = null;
        spearPreview = null;
        spearPreviewBase = null;
        spearPreviewState = null;
    }

    Rectangle spearButtonBounds(int column) {
        SpearClashState clash = scene.getSpearClashState();
        if (!pointerReady || clash == null || scene.getMode() != SceneMode.TACTICAL || scene.getHunterHealth() == 0
            || breakoutSelecting || viewport.getScreenHeight() < 170
            || column == 1 && clash.getProfile() == SpearCombatProfile.Id.V2 && !clash.isBraced()
            || column == 0 && clash.isBraced() && clash.getProfile() != SpearCombatProfile.Id.V2) return null;
        int width = viewport.getScreenWidth() / 3;
        if (width < 64) return null;
        return new Rectangle(viewport.getScreenX() + width * column, viewport.getScreenY() + 54, width, 48);
    }

    private Kind spearActionAt(int column) {
        if (column == 1) return isV2Spear() ? Kind.BRACE : Kind.TURN;
        if (column == 2) return Kind.LOWER_SPEAR;
        if (scene.getSpearClashState().isBraced()) return Kind.WAIT;
        return Kind.BRACE;
    }

    private boolean isV2Spear() {
        return scene.getSpearClashState() != null && scene.getSpearClashState().getProfile() == SpearCombatProfile.Id.V2;
    }

    private boolean choosingDirection() {
        return selectedSpearAction == Kind.TURN || selectedSpearAction == Kind.BRACE && isV2Spear();
    }

    private boolean staleSpearPreview() {
        return spearPreviewBase != scene.getLastResolution() || !spearPreviewState.equals(scene.getSpearClashState());
    }

    private void selectSpearPreview() {
        spearPreview = scene.previewSpearAction(selectedSpearAction, selectedFacing);
        spearPreviewBase = scene.getLastResolution();
        spearPreviewState = scene.getSpearClashState();
    }

    String spearPreviewText() {
        if (selectedSpearAction == Kind.TURN && selectedFacing == null) return "Выберите сторону в соседней клетке";
        if (selectedSpearAction == Kind.BRACE && isV2Spear()) {
            if (spearPreview == null || !spearPreview.isAccepted()) return "Выберите другое направление · Отмена: клетка охотника";
            if (staleSpearPreview()) return "Сцена изменилась · выберите действие заново";
            long price = spearPreview.getPlannedDurationQuanta();
            return CombatHud.directedBrace(selectedFacing, scene.spearActionQuanta(Kind.TURN, selectedFacing), price);
        }
        if (spearPreview == null) return "";
        return (spearPreview.isAccepted() ? "Прогноз · " : "") + CombatHud.spearResult(spearPreview);
    }

    private void spearButton(int column) {
        Kind action = spearActionAt(column);
        if (selectedSpearAction != action) {
            clearSelection();
            selectedSpearAction = action;
            if (action == Kind.BRACE && isV2Spear()) selectedFacing = scene.getSpearClashState().getFacing();
            if (action != Kind.TURN) selectSpearPreview();
            return;
        }
        if (spearPreview == null) {
            clearSpearSelection();
            return;
        }
        if (staleSpearPreview()) {
            clearSpearSelection();
            message = "Сцена изменилась · выберите действие заново";
            return;
        }
        if (!spearPreview.isAccepted()) return;
        TacticalAttackResult result = scene.trySpearAction(action, selectedFacing);
        if (result.isAccepted()) {
            clearSelection();
            playResolution(result, .24);
        }
    }

    private void selectFacing(CellCoordinates target) {
        CellCoordinates hunter = scene.getPlacement().getHunterCell();
        long dx = (long) target.getX() - hunter.getX(), dy = (long) target.getY() - hunter.getY();
        if (dx == 0 && dy == 0 && selectedSpearAction == Kind.BRACE && isV2Spear()) {
            clearSpearSelection();
            return;
        }
        if (Math.max(Math.abs(dx), Math.abs(dy)) != 1) return;
        if (spearPreview != null && staleSpearPreview()) {
            clearSpearSelection();
            message = "Сцена изменилась · выберите действие заново";
            return;
        }
        selectedFacing = Facing.along((int) dx, (int) dy);
        selectSpearPreview();
    }
    boolean isBreakoutSelecting() { return breakoutSelecting; }
    String breakoutPreviewText() {
        return breakoutTarget == null ? "Выберите конечную клетку · дальность 2–4"
            : CombatHud.breakout(scene.previewBreakoutTo(breakoutTarget));
    }

    private String reason(TacticalAttackResult.Outcome outcome) {
        switch (outcome) {
            case OUT_OF_RANGE: return "Цель далеко";
            case BLOCKED: return "Препятствие";
            case HUNTER_DEFEATED: return "Охотник повержен";
            case TARGET_DEFEATED: return "Цель повержена";
            default: return "Нет доступной цели";
        }
    }

    private void playResolution(TacticalAttackResult result, double minimumSeconds) {
        logPublishedResolution(result);
        if (result.getClash() == null) showResolution(result);
        else message = "";
        attackDisplayDuration = result.getClash() == null ? minimumSeconds
            : Math.max(minimumSeconds, SpearPlayback.duration(result));
        attackDisplay = attackDisplayDuration;
        attackJustCreated = true;
        selectVisualPositions();
    }

    private double playbackQuanta(TacticalAttackResult result) {
        return SpearPlayback.combatQuanta(result.getClash(), playbackSeconds());
    }

    double playbackSeconds() { return attackDisplayDuration - attackDisplay; }

    int visualHealth(boolean hunter) {
        TacticalAttackResult result = scene.getLastResolution();
        if (attackDisplay > 0 && result != null && result.getClash() != null) {
            return SpearPlayback.health(result, playbackSeconds(), hunter);
        }
        return hunter ? scene.getHunterHealth() : scene.getCreatureHealth();
    }

    private int visualBodyHealth(boolean hunter) {
        TacticalAttackResult result = scene.getLastResolution();
        if (attackDisplay > 0 && result != null && result.getClash() != null) {
            return SpearPlayback.bodyHealth(result, playbackSeconds(), hunter);
        }
        return visualHealth(hunter);
    }

    private void showResolution(TacticalAttackResult result) {
        if (result.getClash() != null) {
            String prefix = result.isCreatureDefeated() && result.getModeAfter() == SceneMode.EXPLORATION
                ? "Победа · " : "";
            message = prefix + (result.getKind() == Kind.BREAKOUT ? CombatHud.breakout(result) : CombatHud.spearResult(result));
            return;
        }
        StringBuilder text = new StringBuilder();
        for (TacticalAttackResult.Event event : result.getEvents()) {
            if (text.length() > 0) text.append(" → ");
            text.append(CombatHud.event(event.getType()));
        }
        if (result.getOutcome() == TacticalAttackResult.Outcome.INTERRUPTED) text.append(result.getKind() == TacticalAttackResult.Kind.BREAKOUT ? " · Прорыв прерван" : " · Удар прерван");
        if (result.isCreatureDefeated()) text.append(" · Цель повержена");
        if (result.isHunterDefeated()) text.append(" · Охотник повержен");
        message = result.getKind() == TacticalAttackResult.Kind.ATTACK
            && result.getModeAfter() == SceneMode.EXPLORATION ? "Победа · " + text : text.toString();
    }
    private InputProcessor previousInput;
    private final InputAdapter pointerInput = new InputAdapter() {
        @Override
        public boolean touchDown(int x, int y, int pointer, int button) {
            if (!active || pointer != 0 || button != Input.Buttons.LEFT) return false;
            if (primaryDown) return true;
            primaryDown = true;
            if (isBusy() || pointerModeChanged) return true;
            if (!pointerReady || !insideViewport(x, y)) return true;
            Rectangle modeBounds = modeButtonBounds();
            int screenY = Gdx.graphics.getHeight() - 1 - y;
            if (modeBounds != null && x >= modeBounds.x && x < modeBounds.x + modeBounds.width
                && screenY >= modeBounds.y && screenY < modeBounds.y + modeBounds.height) {
                SceneMode before = scene.getMode();
                updateScene(0, 0, 0, true);
                pointerModeChanged = before != scene.getMode();
                if (transition != null) transitionJustCreated = true;
                return true;
            }
            if (scene.getMode() != SceneMode.TACTICAL || scene.getHunterHealth() == 0) return true;
            if (contains(breakoutButtonBounds(), x, y)) {
                clearSpearSelection();
                selectedTarget = null; breakoutSelecting = !breakoutSelecting; breakoutTarget = null; return true;
            }
            if (contains(breakoutCancelBounds(), x, y)) { clearSelection(); return true; }
            if (contains(breakoutConfirmBounds(), x, y)) {
                TacticalAttackResult result = scene.tryBreakoutTo(breakoutTarget);
                if (result.isAccepted()) {
                    breakoutStart = result.getPositionBefore();
                    clearSelection();
                    playResolution(result, .24);
                } else message = CombatHud.breakout(result);
                return true;
            }
            for (int column = 0; column < 3; column++) {
                if (contains(spearButtonBounds(column), x, y)) {
                    spearButton(column);
                    return true;
                }
            }
            if (inAttackButton(x, y)) {
                TacticalAttackResult result = scene.tryAttackCreature(selectedTarget);
                if (result.isAccepted()) {
                    selectedTarget = null;
                    playResolution(result, .24);
                } else message = reason(result.getOutcome());
                return true;
            }
            CellCoordinates target = TacticalCellPicker.pick(viewport, tacticalGrid, x, y,
                Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), pointerReady);
            if (target == null) return true;
            if (breakoutSelecting) { breakoutTarget = target; return true; }
            if (choosingDirection()) { selectFacing(target); return true; }
            clearSpearSelection();
            if (scene.getPlacement().creatureCell().filter(target::equals).isPresent()) {
                selectedTarget = target.equals(selectedTarget) ? null : target;
                return true;
            }
            selectedTarget = null;
            WorldPosition start = scene.getHunterPosition();
            if (scene.tryMoveHunterTo(target) == TacticalMoveResult.SUCCESS) {
                TacticalAttackResult result = scene.getLastResolution();
                if (result.getClash() == null) logPublishedResolution(result);
                if (result.getClash() == null) showResolution(result);
                else playResolution(result, .18);
                transition = TacticalEntryTransition.forHunterMove(start, scene.getHunterPosition(),
                    scene.getCreaturePosition());
                transitionJustCreated = true;
                selectVisualPositions();
            }
            return true;
        }

        @Override
        public boolean touchCancelled(int x, int y, int pointer, int button) {
            return touchUp(x, y, pointer, button);
        }

        @Override
        public boolean touchUp(int x, int y, int pointer, int button) {
            if (pointer != 0 || button != Input.Buttons.LEFT) return false;
            primaryDown = false;
            return active;
        }
    };
    private boolean debugGridVisible = true;

    public FirstScreen() {
        worldGeometry = new WorldGeometry(Arrays.asList(
            new StaticAabb(3.0, -3.0, 1.0, 6.0),
            new StaticAabb(-5.0, 2.0, 4.0, 1.0),
            new StaticAabb(-3.0, -4.0, 2.0, 2.0)
        ));
        HunterState hunter = new HunterState(
            new WorldPosition(0.0, 0.0), PROTOTYPE_MOVEMENT_SPEED, PROTOTYPE_HUNTER_RADIUS);
        if (!worldGeometry.isCirclePositionValid(hunter.getPosition(), hunter.getRadius())) {
            throw new IllegalStateException("Initial hunter position must be valid");
        }
        CreaturePatrolState creaturePatrol = new CreaturePatrolState(Arrays.asList(
            new WorldPosition(5.0, 0.0),
            new WorldPosition(5.0, 1.0)
        ), new CreatureBehaviorConfig(2.0, 4.0, 3.0, 2.0, 2.0, 3.0, 1.5, 0.5), 0.3, worldGeometry);
        tacticalGrid = new TacticalGrid(0.0, 0.0, PROTOTYPE_CELL_SIZE);
        scene = new WorldSceneState(hunter, creaturePatrol, tacticalGrid, worldGeometry);
        camera = new OrthographicCamera();
        viewport = new FitViewport(VIRTUAL_WIDTH, VIRTUAL_HEIGHT, camera);
        shapeRenderer = new ShapeRenderer();
        selectVisualPositions();
    }

    /** Позволяет проверять обновления и resize без создания графических ресурсов. */
    FirstScreen(WorldSceneState scene, TacticalGrid tacticalGrid, WorldGeometry worldGeometry,
                Viewport viewport, ShapeRenderer shapeRenderer) {
        this.scene = scene;
        this.tacticalGrid = tacticalGrid;
        this.worldGeometry = worldGeometry;
        this.viewport = viewport;
        this.camera = (OrthographicCamera) viewport.getCamera();
        this.shapeRenderer = shapeRenderer;
        selectVisualPositions();
    }

    @Override
    public void show() {
        if (active) return;
        previousInput = Gdx.input.getInputProcessor();
        Gdx.input.setInputProcessor(pointerInput);
        primaryDown = false;
        active = true;
    }

    @Override
    public void render(float delta) {
        TacticalEntryResult.Outcome outcome = updateScene(axis(Input.Keys.A, Input.Keys.D),
            axis(Input.Keys.S, Input.Keys.W), discardRenderDelta ? 0 : delta, Gdx.input.isKeyJustPressed(Input.Keys.T));
        discardRenderDelta = false;
        if (outcome == TacticalEntryResult.Outcome.NO_VALID_PLACEMENT
            || outcome == TacticalEntryResult.Outcome.INVALID_INPUT) {
            Gdx.app.log("Tactical entry", "Entry rejected: " + outcome);
        }
        updateDebugControls();
        viewport.apply();
        followHunter();
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE) && !isBusy()) clearSelection();
        drawScene();
        drawHud();
    }

    TacticalEntryResult.Outcome updateScene(double x, double y, double delta, boolean manualEntry) {
        SceneMode previousMode = scene.getMode();
        double safeDelta = Double.isFinite(delta) && delta >= 0.0 ? delta : 0.0;
        TacticalEntryResult.Outcome outcome = null;
        if (pointerModeChanged) {
            pointerModeChanged = false;
        } else if (manualEntry && !isBusy() && previousMode == SceneMode.TACTICAL) {
            TacticalExitResult exit = scene.tryExitTactical();
            if (exit == TacticalExitResult.SUCCESS) {
                clearSelection();
                message = "";
                transition = null;
                transitionJustCreated = false;
                attackDisplay = 0;
                attackJustCreated = false;
            } else message = exitReason(exit);
        } else if (!isBusy()) {
            outcome = scene.update(x, y, safeDelta, manualEntry);
        }
        if (previousMode == SceneMode.EXPLORATION && scene.getMode() == SceneMode.TACTICAL
            && outcome == TacticalEntryResult.Outcome.SUCCESS) {
            message = "";
            transition = new TacticalEntryTransition(scene.getHunterBeforeEntry(), scene.getCreatureBeforeEntry(),
                scene.getHunterPosition(), scene.getCreaturePosition());
            transitionJustCreated = true;
        }
        if (transition != null) {
            // Интервал до создания transition не относится к его первому кадру.
            if (transitionJustCreated) transitionJustCreated = false;
            else transition.advance(safeDelta);
            if (transition.isComplete()) transition = null;
        }
        if (attackDisplay > 0) {
            if (attackJustCreated) attackJustCreated = false;
            else {
                attackDisplay = Math.max(0, attackDisplay - safeDelta);
                if (attackDisplay == 0) showResolution(scene.getLastResolution());
            }
        }
        selectVisualPositions();
        return outcome;
    }

    private void selectVisualPositions() {
        visualHunterPosition = transition == null
            ? scene.getHunterPosition() : transition.getHunterPosition();
        if (breakoutStart != null) {
            if (attackDisplay > 0 && !breakoutStart.equals(scene.getHunterPosition())) {
                double u = 1 - attackDisplay / attackDisplayDuration;
                visualHunterPosition = new WorldPosition(breakoutStart.getX() + u * (scene.getHunterPosition().getX()-breakoutStart.getX()),
                    breakoutStart.getY() + u * (scene.getHunterPosition().getY()-breakoutStart.getY()));
            } else if (attackDisplay == 0) breakoutStart = null;
        }
        visualCreaturePosition = transition == null
            ? scene.getCreaturePosition() : transition.getCreaturePosition();
        TacticalAttackResult last = scene.getLastResolution();
        if (attackDisplay > 0 && last != null && last.getClash() != null) {
            visualCreaturePosition = SpearPlayback.wolfPosition(last.getClash(), playbackSeconds());
        }
    }

    WorldPosition getVisualHunterPosition() {
        return visualHunterPosition;
    }

    WorldPosition getVisualCreaturePosition() {
        return visualCreaturePosition;
    }

    private boolean isCellPassable(int cellX, int cellY) {
        return tacticalGrid.isCellPassable(
            new CellCoordinates(cellX, cellY), scene.getHunterRadius(), worldGeometry);
    }

    private static int axis(int negativeKey, int positiveKey) {
        int value = 0;
        if (Gdx.input.isKeyPressed(negativeKey)) value--;
        if (Gdx.input.isKeyPressed(positiveKey)) value++;
        return value;
    }

    private void followHunter() {
        WorldPosition position = visualHunterPosition;
        camera.position.set((float) position.getX(), (float) position.getY(), 0.0f);
        camera.update();
    }

    private void updateDebugControls() {
        if (Gdx.input.isKeyJustPressed(Input.Keys.G)) {
            debugGridVisible = !debugGridVisible;
        }
    }

    private void drawScene() {
        ScreenUtils.clear(0.10f, 0.16f, 0.12f, 1.0f);
        shapeRenderer.setProjectionMatrix(camera.combined);
        if (debugGridVisible || scene.getMode() == SceneMode.TACTICAL || isShowingVictory()) {
            drawDebugGrid();
        }
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(Color.SLATE);
        for (StaticAabb obstacle : worldGeometry.getObstacles()) {
            shapeRenderer.rect(
                (float) obstacle.getX(),
                (float) obstacle.getY(),
                (float) obstacle.getWidth(),
                (float) obstacle.getHeight()
            );
        }
        shapeRenderer.setColor(visualBodyHealth(true) == 0 ? Color.DARK_GRAY : Color.GOLDENROD);
        WorldPosition position = visualHunterPosition;
        shapeRenderer.circle(
            (float) position.getX(),
            (float) position.getY(),
            (float) scene.getHunterRadius(),
            32
        );
        shapeRenderer.setColor(visualBodyHealth(false) == 0 ? Color.DARK_GRAY
            : selectedTarget != null ? Color.MAGENTA : scene.getCreatureBehavior() == Behavior.CHASE ? Color.RED : Color.CYAN);
        WorldPosition creaturePosition = visualCreaturePosition;
        shapeRenderer.circle(
            (float) creaturePosition.getX(),
            (float) creaturePosition.getY(),
            (float) scene.getCreatureRadius(),
            32
        );
        if (isShowingVictory() && visualBodyHealth(false) == 0) {
            shapeRenderer.setColor(Color.GOLD);
            float x = (float) creaturePosition.getX(), y = (float) creaturePosition.getY();
            float radius = (float) scene.getCreatureRadius();
            shapeRenderer.rectLine(x - radius, y - radius, x + radius, y + radius, .05f);
        }
        WorldPosition lastSeen = visibleLastSeen();
        if (lastSeen != null) {
            double dx = lastSeen.getX() - creaturePosition.getX();
            double dy = lastSeen.getY() - creaturePosition.getY();
            double length = Math.hypot(dx, dy);
            if (length > 0.0) {
                shapeRenderer.setColor(Color.WHITE);
                shapeRenderer.rectLine((float) creaturePosition.getX(), (float) creaturePosition.getY(),
                    (float) (creaturePosition.getX() + dx / length * 0.6),
                    (float) (creaturePosition.getY() + dy / length * 0.6), 0.08f);
            }
        }
        shapeRenderer.end();
        if (breakoutSelecting && scene.getPlacement() != null) {
            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            CellCoordinates origin = scene.getPlacement().getHunterCell();
            for (int dx=-4; dx<=4; dx++) for (int dy=-4; dy<=4; dy++) {
                int q=dx*dx+dy*dy;
                long cx=(long)origin.getX()+dx, cy=(long)origin.getY()+dy;
                if(q>=4 && q<=16 && cx>=Integer.MIN_VALUE && cx<=Integer.MAX_VALUE && cy>=Integer.MIN_VALUE && cy<=Integer.MAX_VALUE)
                    drawOccupiedCell(new CellCoordinates((int)cx,(int)cy),Color.OLIVE);
            }
            if(breakoutTarget != null) {
                TacticalAttackResult r=scene.previewBreakoutTo(breakoutTarget);
                Color color=r.isAccepted()?Color.YELLOW:Color.RED;
                drawOccupiedCell(breakoutTarget,color);
                WorldPosition a=scene.getHunterPosition(), b=tacticalGrid.cellToWorldCenter(breakoutTarget);
                shapeRenderer.setColor(color); shapeRenderer.line((float)a.getX(),(float)a.getY(),(float)b.getX(),(float)b.getY());
                for(StaticAabb obstacle:worldGeometry.getObstacles()) {
                    WorldGeometry one=new WorldGeometry(java.util.Collections.singletonList(obstacle));
                    if(!one.isCirclePathValid(a,b,scene.getHunterRadius())) {
                        shapeRenderer.setColor(Color.RED); shapeRenderer.rect((float)obstacle.getX(),(float)obstacle.getY(),(float)obstacle.getWidth(),(float)obstacle.getHeight());
                    }
                }
            }
            shapeRenderer.end();
        }
        if (scene.getPlacement() != null) {
            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            drawSpearOverlay();
            drawOccupiedCell(scene.getPlacement().getHunterCell(), Color.GOLDENROD);
            if (scene.getSpearClashState() == null || attackDisplay == 0) {
                scene.getPlacement().creatureCell().ifPresent(cell -> drawOccupiedCell(cell, Color.CYAN));
            }
            shapeRenderer.end();
        }
    }

    private void drawSpearOverlay() {
        SpearClashState clash = scene.getSpearClashState();
        if (clash == null || visualBodyHealth(true) == 0) return;
        TacticalAttackResult last = scene.getLastResolution();
        if (attackDisplay > 0 && last != null && last.getClash() != null) {
            clash = SpearPlayback.visibleState(last.getClash(), playbackQuanta(last));
        }
        boolean directedPreview = selectedSpearAction == Kind.BRACE && isV2Spear() && selectedFacing != null;
        Facing facing = directedPreview || selectedFacing == null ? clash.getFacing() : selectedFacing;
        float x = (float) visualHunterPosition.getX();
        float y = (float) visualHunterPosition.getY();
        float angle = facing.ordinal() * 45f;
        float cellSize = (float) tacticalGrid.getCellSize();
        float radians = angle * MathUtils.degreesToRadians;
        shapeRenderer.setColor(Color.GOLD);
        shapeRenderer.line(x, y, x + cellSize * MathUtils.cos(radians), y + cellSize * MathUtils.sin(radians));
        if (clash.isBraced()) {
            int halfAngle = SpearClashConfig.HALF_ANGLE_DEGREES;
            shapeRenderer.arc(x, y, SpearClashConfig.MAX_REACH_CELLS * cellSize, angle - halfAngle, 2 * halfAngle, 16);
            shapeRenderer.arc(x, y, SpearClashConfig.MIN_REACH_CELLS * cellSize, angle - halfAngle, 2 * halfAngle, 16);
        }
        if (directedPreview) {
            float futureAngle = selectedFacing.ordinal() * 45f;
            float futureRadians = futureAngle * MathUtils.degreesToRadians;
            int halfAngle = SpearClashConfig.HALF_ANGLE_DEGREES;
            shapeRenderer.setColor(Color.GREEN);
            shapeRenderer.line(x, y, x + cellSize * MathUtils.cos(futureRadians), y + cellSize * MathUtils.sin(futureRadians));
            shapeRenderer.arc(x, y, SpearClashConfig.MAX_REACH_CELLS * cellSize, futureAngle - halfAngle, 2 * halfAngle, 16);
            shapeRenderer.arc(x, y, SpearClashConfig.MIN_REACH_CELLS * cellSize, futureAngle - halfAngle, 2 * halfAngle, 16);
            for (float edge : new float[]{futureAngle - halfAngle, futureAngle + halfAngle}) {
                float dx = cellSize * MathUtils.cosDeg(edge), dy = cellSize * MathUtils.sinDeg(edge);
                shapeRenderer.line(x + dx * SpearClashConfig.MIN_REACH_CELLS, y + dy * SpearClashConfig.MIN_REACH_CELLS,
                    x + dx * SpearClashConfig.MAX_REACH_CELLS, y + dy * SpearClashConfig.MAX_REACH_CELLS);
            }
        }
        WorldPosition target = clash.getJumpTarget() == null ? clash.getStepTarget() : clash.getJumpTarget();
        if (target != null) {
            shapeRenderer.setColor(Color.CYAN);
            shapeRenderer.line((float) visualCreaturePosition.getX(), (float) visualCreaturePosition.getY(),
                (float) target.getX(), (float) target.getY());
        }
    }

    Rectangle modeButtonBounds() {
        int width = viewport.getScreenWidth(), height = viewport.getScreenHeight();
        if (isShowingVictory() || !pointerReady || width < 48 || height < (selectedTarget == null ? 48 : 108)) return null;
        return new Rectangle(viewport.getScreenX(), viewport.getScreenY(), Math.min(width, scene.getMode() == SceneMode.TACTICAL && width >= 96 ? Math.min(MODE_BUTTON_WIDTH, width / 2) : MODE_BUTTON_WIDTH), 48);
    }

    private String exitReason(TacticalExitResult result) {
        switch (result) {
            case ACTIVE_THREAT: return "Рядом угроза";
            case HUNTER_DEFEATED: return "Охотник повержен";
            default: return "";
        }
    }

    WorldPosition visibleLastSeen() {
        if (scene.getCreatureHealth() == 0) return null;
        Behavior behavior = scene.getCreatureBehavior();
        return scene.getMode() == SceneMode.TACTICAL || behavior == Behavior.CHASE || behavior == Behavior.SEARCH
            ? scene.getLastSeenHunterPosition() : null;
    }

    String creatureBehaviorText() {
        if (scene.getCreatureHealth() == 0) return "";
        switch (scene.getCreatureBehavior()) {
            case PATROL: return "Патрулирует";
            case CHASE: return "Преследует";
            case SEARCH: return "Ищет";
            case RETURN: return scene.isCreatureReturnBlocked()
                ? "Путь к патрулю перекрыт" : "Возвращается к патрулю";
            default: throw new IllegalStateException("Unknown creature behavior");
        }
    }

    private void drawHud() {
        if (hudBatch == null) {
            hudBatch = new SpriteBatch();
            FreeTypeFontGenerator generator = new FreeTypeFontGenerator(Gdx.files.internal("fonts/DejaVuSans.ttf"));
            try {
                FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
                parameter.size = 16;
                parameter.characters = FreeTypeFontGenerator.DEFAULT_CHARS
                    + "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя→−·–";
                hudFont = generator.generateFont(parameter);
            } finally { generator.dispose(); }
        }
        int width = Gdx.graphics.getWidth(), height = Gdx.graphics.getHeight();
        com.badlogic.gdx.graphics.glutils.HdpiUtils.glViewport(0, 0, width, height);
        hudBatch.setProjectionMatrix(new Matrix4().setToOrtho2D(0, 0, width, height));
        float left = viewport.getScreenX() + 4;
        float top = viewport.getScreenY() + viewport.getScreenHeight() - 4;
        hudBatch.begin();
        float textWidth = Math.max(1, viewport.getScreenWidth() - 8);
        Rectangle modeBounds = modeButtonBounds();
        if (modeBounds != null) {
            boolean tactical = scene.getMode() == SceneMode.TACTICAL;
            String restriction = tactical ? exitReason(scene.exitTacticalAvailability()) : "";
            hudFont.setColor(isBusy() || !restriction.isEmpty() ? Color.LIGHT_GRAY : Color.YELLOW);
            drawModeLine(tactical ? "[ Выйти из тактики · T ]" : "[ Войти в тактику · T ]",
                modeBounds, 44);
            if (!restriction.isEmpty()) drawModeLine(restriction, modeBounds, 22);
        }
        TacticalAttackResult playback = scene.getLastResolution();
        if (attackDisplay > 0 && playback != null && playback.getClash() != null) {
            hudFont.setColor(Color.CYAN);
            top = drawHudLine(SpearPlayback.phase(playback, playbackSeconds()), left, top, textWidth);
            hudFont.setColor(Color.WHITE);
            long start = scene.getTacticalTimeQuanta() - playback.getDurationQuanta();
            long visible = start + Math.min(playback.getDurationQuanta(), (long) playbackQuanta(playback));
            drawHudLine("HP: " + visualHealth(true) + "/" + scene.getHunterMaxHealth() + " · Цель: " + visualHealth(false)
                + "/" + scene.getCreatureMaxHealth() + " · Время: q" + visible, left, top, textWidth);
            hudBatch.end();
            return;
        }
        if (scene.getMode() != SceneMode.TACTICAL) {
            hudFont.setColor(Color.WHITE);
            String behavior = creatureBehaviorText();
            if (!behavior.isEmpty()) top = drawHudLine(behavior, left, top, textWidth);
            drawHudLine(message, left, top, textWidth);
            hudBatch.end();
            return;
        }
        Rectangle breakoutBounds=breakoutButtonBounds();
        if(breakoutBounds!=null) {
            hudFont.setColor(isBusy()?Color.LIGHT_GRAY:Color.YELLOW);
            drawModeLine("[ Прорыв · 2–3 ед. ]",breakoutBounds,32);
        }
        if(breakoutSelecting) {
            Rectangle cancel=breakoutCancelBounds(), confirm=breakoutConfirmBounds();
            if(cancel!=null) drawModeLine("[ Отмена ]",cancel,32);
            boolean allowed=breakoutTarget!=null && scene.previewBreakoutTo(breakoutTarget).isAccepted();
            hudFont.setColor(allowed?Color.YELLOW:Color.LIGHT_GRAY);
            if(confirm!=null) drawModeLine("[ Подтвердить прорыв ]",confirm,32);
            hudFont.setColor(Color.WHITE);
            float available = Math.max(16, top - viewport.getScreenY() - 114);
            String preview = breakoutPreviewText();
            float scale = 1;
            while (scale > .4f && new GlyphLayout(hudFont, preview, Color.WHITE, textWidth, 8, true).height > available) {
                scale -= .1f; hudFont.getData().setScale(scale);
            }
            top -= hudFont.draw(hudBatch, preview, left, top, textWidth, 8, true).height + 12;
            hudFont.getData().setScale(1);
        }
        if (selectedTarget != null) {
            TacticalAttackResult.Outcome available = scene.attackAvailability(selectedTarget);
            hudFont.setColor(available == TacticalAttackResult.Outcome.HIT ? Color.YELLOW : Color.LIGHT_GRAY);
            hudFont.draw(hudBatch, "[ Атаковать · 2 ед. ]", left, top, textWidth, 8, true);
            top -= 54; // Вся touch-область кнопки остаётся свободной от прочего текста.
            top = drawHudLine(available == TacticalAttackResult.Outcome.HIT
                ? CombatHud.risk(scene.previewAttackCreature(selectedTarget)) : reason(available), left, top, textWidth);
        }
        if (scene.getSpearClashState() != null) {
            drawSpearButtons();
            top = drawHudLine(spearPreviewText(), left, top, textWidth);
        }
        hudFont.setColor(scene.getBiteState() != null
            && scene.getBiteState().getPhase() == ru.darvell.game.hhg.domain.tactical.PrototypeBiteState.Phase.PREPARING
            ? Color.ORANGE : Color.CYAN);
        TacticalAttackResult latest = scene.getLastResolution();
        String phase = attackDisplay > 0 && latest != null && latest.getClash() != null
            ? SpearPlayback.phase(latest, playbackSeconds()) : CombatHud.phase(scene);
        top = drawHudLine(phase, left, top, textWidth);
        hudFont.setColor(Color.WHITE);
        top = drawHudLine("HP: " + visualHealth(true) + "/" + scene.getHunterMaxHealth() + " · Цель: " + visualHealth(false)
            + "/" + scene.getCreatureMaxHealth() + " · Время: " + CombatHud.ticks(scene.getTacticalTimeQuanta()), left, top, textWidth);
        if (attackDisplay == 0 || latest == null || latest.getClash() == null) {
            drawHudLine(message, left, top, textWidth);
        }
        hudBatch.end();
    }

    private void drawSpearButtons() {
        for (int column = 0; column < 3; column++) {
            Rectangle bounds = spearButtonBounds(column);
            if (bounds == null) continue;
            Kind action = spearActionAt(column);
            boolean selected = action == selectedSpearAction;
            boolean directed = action == Kind.BRACE && isV2Spear();
            boolean available = action == Kind.TURN || directed && !selected
                || scene.spearActionQuanta(action, selected ? selectedFacing : null) > 0;
            hudFont.setColor(!isBusy() && available ? Color.YELLOW : Color.LIGHT_GRAY);
            String label;
            if (selected && spearPreview != null && spearPreview.isAccepted()) label = "Подтвердить";
            else if (selected && (action == Kind.TURN || directed)) label = "Выбор стороны";
            else if (directed && column == 1 && bounds.width < 220) {
                drawModeLine("[ Сменить", bounds, 37);
                drawModeLine("направление ]", bounds, 18);
                continue;
            } else if (directed && column == 1) label = "Сменить направление";
            else if (action == Kind.TURN) label = "Повернуться";
            else if (action == Kind.LOWER_SPEAR) label = "Снять";
            else if (action == Kind.WAIT) label = "Ждать";
            else label = "Выставить";
            drawModeLine("[ " + label + " ]", bounds, 32);
        }
    }

    private void drawModeLine(String text, Rectangle bounds, float offset) {
        hudFont.draw(hudBatch, text, bounds.x + 4, bounds.y + offset,
            0, text.length(), bounds.width - 8, 8, false, "...");
    }

    private float drawHudLine(String text, float left, float top, float width) {
        GlyphLayout layout = new GlyphLayout(hudFont, text, Color.WHITE, width, 8, true);
        if (top - layout.height < viewport.getScreenY() + (breakoutSelecting || spearButtonBounds(0) != null || spearButtonBounds(1) != null ? 114 : 60)) return top;
        return top - hudFont.draw(hudBatch, text, left, top, width, 8, true).height - 12;
    }

    private void drawOccupiedCell(CellCoordinates cell, Color color) {
        WorldPosition center = tacticalGrid.cellToWorldCenter(cell);
        double size = tacticalGrid.getCellSize();
        shapeRenderer.setColor(color);
        shapeRenderer.rect((float) (center.getX() - size / 2),
            (float) (center.getY() - size / 2), (float) size, (float) size);
    }

    private void drawDebugGrid() {
        float halfWidth = camera.viewportWidth * camera.zoom * 0.5f;
        float halfHeight = camera.viewportHeight * camera.zoom * 0.5f;
        double minX = camera.position.x - halfWidth;
        double maxX = camera.position.x + halfWidth;
        double minY = camera.position.y - halfHeight;
        double maxY = camera.position.y + halfHeight;
        double cellSize = tacticalGrid.getCellSize();
        int minCellX = (int) Math.floor(
            (minX - tacticalGrid.getOriginX()) / cellSize);
        int maxCellX = (int) Math.floor(
            (maxX - tacticalGrid.getOriginX()) / cellSize);
        int minCellY = (int) Math.floor(
            (minY - tacticalGrid.getOriginY()) / cellSize);
        int maxCellY = (int) Math.floor(
            (maxY - tacticalGrid.getOriginY()) / cellSize);

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0.32f, 0.08f, 0.08f, 1.0f);
        for (int cellX = minCellX; cellX <= maxCellX; cellX++) {
            for (int cellY = minCellY; cellY <= maxCellY; cellY++) {
                if (!isCellPassable(cellX, cellY)) {
                    double worldX = tacticalGrid.getOriginX() + cellX * cellSize;
                    double worldY = tacticalGrid.getOriginY() + cellY * cellSize;
                    shapeRenderer.rect(
                        (float) worldX,
                        (float) worldY,
                        (float) cellSize,
                        (float) cellSize
                    );
                }
            }
        }
        shapeRenderer.end();

        double firstX = firstGridLine(minX, tacticalGrid.getOriginX(), cellSize);
        double firstY = firstGridLine(minY, tacticalGrid.getOriginY(), cellSize);

        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(Color.DARK_GRAY);
        for (double x = firstX; x <= maxX; x += cellSize) {
            shapeRenderer.line((float) x, (float) minY, (float) x, (float) maxY);
        }
        for (double y = firstY; y <= maxY; y += cellSize) {
            shapeRenderer.line((float) minX, (float) y, (float) maxX, (float) y);
        }
        shapeRenderer.end();
    }

    private static double firstGridLine(double minimum, double origin, double cellSize) {
        return origin + Math.floor((minimum - origin) / cellSize) * cellSize;
    }

    @Override
    public void resize(int width, int height) {
        clearSelection();
        pointerReady = width > 0 && height > 0;
        if (!pointerReady) return;
        viewport.update(width, height, false);
        followHunter();
    }

    @Override
    public void pause() {
        clearSelection();
        primaryDown = false;
    }

    @Override
    public void resume() {
        discardRenderDelta = true;
    }

    @Override
    public void hide() {
        if (active && Gdx.input.getInputProcessor() == pointerInput) {
            Gdx.input.setInputProcessor(previousInput);
        }
        clearSelection();
        active = false;
        discardRenderDelta = true;
        primaryDown = false;
        previousInput = null;
    }

    @Override
    public void dispose() {
        hide();
        if (shapeRenderer != null) shapeRenderer.dispose();
        if (hudFont != null) hudFont.dispose();
        if (hudBatch != null) hudBatch.dispose();
    }
}
