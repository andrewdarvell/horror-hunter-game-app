package ru.darvell.game.hhg;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Rectangle;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.actor.CreatureBehaviorConfig;
import ru.darvell.game.hhg.domain.actor.CreaturePatrolState;
import ru.darvell.game.hhg.domain.actor.HunterState;
import ru.darvell.game.hhg.domain.scene.SceneMode;
import ru.darvell.game.hhg.domain.scene.WorldSceneState;
import ru.darvell.game.hhg.domain.tactical.CellCoordinates;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.SpearClashConfig;
import ru.darvell.game.hhg.domain.tactical.SpearCombatProfile;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Kind;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;
import ru.darvell.game.hhg.domain.world.WorldGeometry;
import ru.darvell.game.hhg.domain.world.WorldPosition;

import static org.junit.jupiter.api.Assertions.*;

class SpearClashPointerTest extends TacticalPointerTest {
    @Test void longWaitFightKeepsBoundedHistoryAndAcceptsOnlyFreshCommands() {
        WorldGeometry geometry=WorldGeometry.empty(); WorldPosition wolf=new WorldPosition(12.5,.5);
        WorldSceneState scene=new WorldSceneState(new HunterState(new WorldPosition(.5,.5),1,.4,6),
            new CreaturePatrolState(Arrays.asList(wolf,wolf.translate(1,0)),
                new CreatureBehaviorConfig(1,1,1,1,1,2,1.2,10),.4,geometry,4),grid,geometry,
            new SpearClashConfig(Facing.E,3,2,100000,2,100000,35,35,30,SpearCombatProfile.v2()));
        scene.enterTactical(); scene.trySpearAction(Kind.BRACE,null);
        FirstScreen screen=screen(scene); final int[] blocks={0};
        screen.setCombatDebugSink(r->blocks[0]++); screen.show(); ready(screen);
        try {
            for(int i=0;i<250;i++) {
                long before=scene.getTacticalTimeQuanta();
                click(screen,0); assertEquals(before,scene.getTacticalTimeQuanta());
                click(screen,0); assertTrue(screen.isBusy());
                assertTrue(scene.getLastResolution().getClash().getTimeline().isEmpty());
                while(!screen.combatPlayback().complete()) screen.stepPlayback();
                assertEquals(before+8,scene.getTacticalTimeQuanta());
            }
            assertEquals(250,blocks[0]);
            assertEquals(200,screen.combatHistory().size());
            assertTrue(screen.combatHistory().removed()>0);
            assertEquals(6,scene.getHunterHealth()); assertEquals(0,scene.getSpearClashState().getRandomCursor());
            screen.combatHistory().scroll(-1); screen.combatHistory().latest();
            assertEquals(0,screen.combatHistory().unread());
        } finally { screen.hide(); }
    }
    private WorldSceneState clash(int wolfHp) {
        WorldGeometry geometry = WorldGeometry.empty();
        WorldPosition wolf = new WorldPosition(3.5, .5);
        WorldSceneState scene = new WorldSceneState(new HunterState(new WorldPosition(.5, .5), 1, .4),
            new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry).withDamage(2 - wolfHp),
            grid, geometry, new SpearClashConfig(Facing.E, wolfHp == 1 ? 3 : 0));
        scene.enterTactical();
        return scene;
    }

    private void button(FirstScreen screen, int column, int pointer) {
        Rectangle bounds = screen.spearButtonBounds(column);
        assertNotNull(bounds);
        press(bounds, pointer);
    }

    private void press(Rectangle bounds, int pointer) {
        handler.touchDown((int) (bounds.x + bounds.width / 2),
            height - 1 - (int) (bounds.y + bounds.height / 2), pointer, Input.Buttons.LEFT);
    }

    private void click(FirstScreen screen, int column) {
        button(screen, column, 0);
        up();
    }

    private void play(FirstScreen screen, double delta) {
        tick(screen, 0);
        for (int i = 0; i < 200 && screen.isBusy(); i++) tick(screen, delta);
        assertFalse(screen.isBusy());
    }

    @Test
    void selectAndConfirmAreSeparateAndTheFinalFrameDoesNotReleaseHeldInput() {
        WorldSceneState scene = clash(2);
        FirstScreen screen = screen(scene);
        screen.show();
        ready(screen);
        button(screen, 0, 1);
        assertEquals("", screen.spearPreviewText());
        button(screen, 0, 0);
        assertTrue(screen.spearPreviewText().contains("Прорвался вплотную"));
        assertEquals(0, scene.getSpearClashState().getRandomCursor());
        button(screen, 0, 0);
        assertEquals(0, scene.getTacticalTimeQuanta());
        up();
        click(screen, 0);
        assertEquals(10, scene.getTacticalTimeQuanta());
        assertTrue(screen.isBusy());
        TacticalAttackResult result = scene.getLastResolution();
        button(screen, 0, 0);
        play(screen, .12);
        button(screen, 0, 0);
        assertEquals("", screen.spearPreviewText());
        up();
        bounds(480, 800);
        assertSame(result, scene.getLastResolution());
        assertEquals(1, scene.getSpearClashState().getRandomCursor());
        screen.hide();
    }

    @Test
    void samePreviewAndContactAtDifferentRenderDeltas() {
        TacticalAttackResult slow = runContact(.08);
        TacticalAttackResult fast = runContact(.01);
        assertEquals(slow.getClash(), fast.getClash());
        assertEquals(slow.getHunterAfter(), fast.getHunterAfter());
        assertEquals(slow.getCreatureAfter(), fast.getCreatureAfter());
        assertEquals(slow.getDuration(), fast.getDuration());
        assertEquals(trace(slow), trace(fast));
    }

    private TacticalAttackResult runContact(double delta) {
        WorldSceneState scene = clash(2);
        FirstScreen screen = screen(scene);
        screen.show();
        ready(screen);
        try {
            click(screen, 0);
            assertTrue(screen.spearPreviewText().contains("Прорвался вплотную"));
            for (int i = 0; i < 40; i++) tick(screen, delta);
            assertEquals(0, scene.getTacticalTimeQuanta());
            assertEquals(0, scene.getSpearClashState().getRandomCursor());
            click(screen, 0);
            play(screen, delta);
            assertEquals(10, scene.getTacticalTimeQuanta());
            assertEquals(1, scene.getSpearClashState().getRandomCursor());
            return scene.getLastResolution();
        } finally {
            screen.hide();
        }
    }

    private static String trace(TacticalAttackResult result) {
        return result.getEvents().stream().map(event -> event.getType() + "@" + event.getOffset())
            .collect(Collectors.joining(","));
    }

    @Test
    void approachInterpolatesPublishedStepsAndPauseKeepsTheDecisionFrozen() {
        WorldGeometry geometry = WorldGeometry.empty();
        WorldPosition wolf = new WorldPosition(5.5, .5);
        WorldSceneState scene = new WorldSceneState(new HunterState(new WorldPosition(.5, .5), 1, .4),
            new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)),
                new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry),
            grid, geometry, new SpearClashConfig(Facing.E, 3));
        scene.enterTactical();
        FirstScreen screen = screen(scene);
        screen.show();
        ready(screen);
        click(screen, 0);
        click(screen, 0);
        TacticalAttackResult result = scene.getLastResolution();
        assertEquals(new WorldPosition(3.5, .5), scene.getCreaturePosition());
        assertEquals(wolf, screen.getVisualCreaturePosition());
        tick(screen, 0);
        tick(screen, .09);
        assertEquals(5, screen.getVisualCreaturePosition().getX(), 1e-9);
        assertEquals(new WorldPosition(3.5, .5), scene.getCreaturePosition());
        play(screen, .08);
        assertEquals(scene.getCreaturePosition(), screen.getVisualCreaturePosition());
        screen.pause();
        bounds(480, 800);
        tick(screen, 100);
        assertSame(result, scene.getLastResolution());
        assertEquals(10, scene.getTacticalTimeQuanta());
        assertEquals(1, scene.getSpearClashState().getRandomCursor());
        screen.hide();
    }

    @Test
    void turnPickRejectionPauseHideAndStalePreview() {
        WorldSceneState scene = clash(2);
        FirstScreen screen = screen(scene);
        screen.show();
        ready(screen);
        click(screen, 1);
        down(1, 0);
        up();
        assertEquals("Действие недоступно", screen.spearPreviewText());
        click(screen, 1);
        assertEquals(0, scene.getTacticalTimeQuanta());
        down(0, 1);
        up();
        assertTrue(screen.spearPreviewText().contains("4 кв."));
        screen.pause();
        assertEquals("", screen.spearPreviewText());
        click(screen, 0);
        assertTrue(screen.spearPreviewText().contains("Прорвался вплотную"));
        scene.tryMoveHunterTo(new CellCoordinates(0, 1));
        click(screen, 0);
        assertEquals(2, scene.getTacticalTimeQuanta());
        assertEquals(0, scene.getSpearClashState().getRandomCursor());
        assertEquals("", screen.spearPreviewText());
        screen.hide();
        assertEquals("", screen.spearPreviewText());
    }

    @Test
    void lethalOutcomeUsesExistingVictoryGateAndOrdinaryHudHasNoSpearControls() {
        WorldSceneState scene = clash(1);
        FirstScreen screen = screen(scene);
        screen.show();
        ready(screen);
        click(screen, 0);
        click(screen, 0);
        assertEquals(SceneMode.EXPLORATION, scene.getMode());
        assertTrue(screen.isShowingVictory());
        down(1, 0);
        screen.updateScene(1, 0, .50, true);
        screen.updateScene(1, 0, .50, true);
        play(screen, .12);
        assertFalse(screen.isBusy());
        assertEquals(SceneMode.EXPLORATION, scene.getMode());
        assertEquals(new WorldPosition(.5, .5), scene.getHunterPosition());
        up();
        screen.updateScene(0, 0, 0, true);
        assertEquals(SceneMode.TACTICAL, scene.getMode());
        screen.hide();

        WorldSceneState ordinary = scene();
        ordinary.enterTactical();
        FirstScreen ordinaryScreen = screen(ordinary);
        ready(ordinaryScreen);
        assertNull(ordinaryScreen.spearButtonBounds(0));
        ordinaryScreen.hide();
    }
    @Test
    void v2OddBiteKeepsInputGateAcrossPauseResizeAndHeldPress() {
        for (double delta : new double[]{.013, .047, .2}) {
            WorldGeometry geometry = WorldGeometry.empty();
            WorldPosition wolf = new WorldPosition(1.5, 1.5);
            WorldSceneState scene = new WorldSceneState(new HunterState(new WorldPosition(.5, .5), 1, .4, 6),
                new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)),
                    new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, 4),
                grid, geometry, SpearClashConfig.v2(Facing.E, 3));
            scene.enterTactical();
            FirstScreen screen = screen(scene);
            screen.show(); ready(screen);
            click(screen, 0);
            assertTrue(screen.spearPreviewText().contains("0q + 2q = 2q"));
            assertFalse(screen.spearPreviewText().contains("Укус"));
            click(screen, 0);
            assertTrue(screen.isBusy());
            TacticalAttackResult result = scene.getLastResolution();
            assertEquals(3, scene.getTacticalTimeQuanta());
            tick(screen, 0); tick(screen, Double.NaN);
            button(screen, 0, 0);
            bounds(480, 800);
            play(screen, delta);
            button(screen, 0, 0);
            assertSame(result, scene.getLastResolution());
            assertEquals("", screen.spearPreviewText());
            assertEquals(5, scene.getHunterHealth());
            assertEquals(6, scene.getHunterMaxHealth());
            assertEquals(4, scene.getCreatureMaxHealth());
            assertEquals(3, scene.getTacticalTimeQuanta());
            up(); screen.hide(); bounds(800, 600);
        }
    }

    @Test
    void g11OccupiedDirectionAndStaleConfirmation() {
        WorldGeometry geometry = WorldGeometry.empty();
        WorldPosition wolf = new WorldPosition(1.5,.5);
        WorldSceneState scene = new WorldSceneState(new HunterState(new WorldPosition(.5,.5),1,.4,6),
            new CreaturePatrolState(Arrays.asList(wolf,wolf.translate(1,0)),
                new CreatureBehaviorConfig(1,1,1,1,1,2,1.2,10),.4,geometry,4),grid,geometry,
            SpearClashConfig.v2(Facing.E,3));
        scene.enterTactical();
        FirstScreen screen = screen(scene);
        screen.show(); ready(screen);
        try {
            click(screen,0); down(1,0); up();
            assertTrue(screen.spearPreviewText().contains("= 2q"));
            assertEquals(0,scene.getTacticalTimeQuanta());
            down(0,3); up();
            assertTrue(screen.spearPreviewText().contains("= 2q"));
            scene.tryMoveHunterTo(new CellCoordinates(0,1));
            TacticalAttackResult latest = scene.getLastResolution();
            click(screen,0);
            assertSame(latest,scene.getLastResolution());
            assertEquals("",screen.spearPreviewText());
        } finally { screen.hide(); }
    }

    @Test
    void g11g13DirectedBraceSelectionAndReadyStanceChange() {
        for (int[] size : new int[][]{{800,600},{480,800}}) {
            bounds(size[0],size[1]);
            WorldGeometry geometry = WorldGeometry.empty();
            WorldPosition wolf = new WorldPosition(12.5,.5);
            WorldSceneState scene = new WorldSceneState(new HunterState(new WorldPosition(.5,.5),1,.4,6),
                new CreaturePatrolState(Arrays.asList(wolf,wolf.translate(1,0)),
                    new CreatureBehaviorConfig(1,1,1,1,1,2,1.2,10),.4,geometry,4),grid,geometry,
                new SpearClashConfig(Facing.E,3,2,2,2,100,35,35,30,SpearCombatProfile.v2()));
            scene.enterTactical();
            FirstScreen screen = screen(scene);
            java.util.List<String> log = new java.util.ArrayList<>();
            screen.setCombatDebugSink(r -> log.add(CombatDebugLog.format("V2",3,r)));
            screen.show(); ready(screen);
            try {
                assertNull(screen.spearButtonBounds(1));
                click(screen,0);
                assertTrue(screen.spearPreviewText().contains("0q + 2q = 2q"));
                for (Facing f : Facing.values()) {
                    down(f.getDx(),f.getDy()); up();
                    assertTrue(screen.spearPreviewText().contains("= " + (Facing.E.stepsTo(f)*2+2) + "q"));
                    assertEquals(0,scene.getTacticalTimeQuanta());
                    assertEquals(Facing.E,scene.getSpearClashState().getFacing());
                }
                down(0,0); up();
                assertEquals("",screen.spearPreviewText());
                click(screen,0); click(screen,0);
                play(screen,.013);
                assertEquals(2,scene.getTacticalTimeQuanta());
                assertTrue(scene.getSpearClashState().isBraced());
                assertNotNull(screen.spearButtonBounds(0));
                assertNotNull(screen.spearButtonBounds(1));
                assertNotNull(screen.spearButtonBounds(2));
                click(screen,1);
                assertTrue(screen.spearPreviewText().contains("Выберите другое направление"));
                click(screen,1);
                assertEquals(2,scene.getTacticalTimeQuanta());
                down(1,1); up();
                assertTrue(screen.spearPreviewText().contains("= 4q"));
                down(0,0); up();
                assertTrue(scene.getSpearClashState().isBraced());
                click(screen,1); down(1,1); up(); click(screen,1);
                assertTrue(screen.isBusy());
                assertEquals(6,scene.getTacticalTimeQuanta());
                assertEquals(Facing.NE,scene.getSpearClashState().getFacing());
                assertEquals(2,log.size());
                assertTrue(log.get(1).contains("targetFacing=NE"));
                assertTrue(log.get(1).contains("q=2 STANCE_RELEASED"));
                assertTrue(log.get(1).contains("q=4 TURN_COMPLETED"));
                assertTrue(log.get(1).contains("q=6 BRACE_READY"));
                screen.pause();
                play(screen,.047);
                click(screen,2); click(screen,2);
                assertFalse(scene.getSpearClashState().isBraced());
                assertEquals(3,log.size());
            } finally { screen.hide(); }
        }
        bounds(800,600);
    }

    @Test
    void v2WaitPaysTimeWithoutWolfEventsAndRequiresFreshInputAfterPlayback() {
        for (double delta : new double[]{.013, .2}) {
            WorldGeometry geometry = WorldGeometry.empty();
            WorldPosition wolf = new WorldPosition(12.5, .5);
            // Далёкий дедлайн — fixture; параметры production-профиля не меняются.
            SpearClashConfig config = new SpearClashConfig(Facing.E, 3, 2, 2, 2, 100,
                35, 35, 30, SpearCombatProfile.v2());
            WorldSceneState scene = new WorldSceneState(new HunterState(new WorldPosition(.5, .5), 1, .4, 6),
                new CreaturePatrolState(Arrays.asList(wolf, wolf.translate(1, 0)),
                    new CreatureBehaviorConfig(1, 1, 1, 1, 1, 2, 1.2, 10), .4, geometry, 4), grid, geometry, config);
            scene.enterTactical();
            scene.trySpearAction(Kind.BRACE, null);
            assertEquals(2, scene.getTacticalTimeQuanta());
            java.util.List<String> log = new java.util.ArrayList<>();
            FirstScreen screen = screen(scene);
            screen.setCombatDebugSink(result -> log.add(CombatDebugLog.format("V2", 3, result)));
            screen.show(); ready(screen);
            try {
                button(screen, 0, 1);
                assertEquals("", screen.spearPreviewText());
                click(screen, 0);
                assertTrue(screen.spearPreviewText().contains("Ожидание завершено"));
                assertEquals(2, scene.getTacticalTimeQuanta());
                assertTrue(log.isEmpty());
                click(screen, 0);
                TacticalAttackResult wait = scene.getLastResolution();
                assertEquals(Kind.WAIT, wait.getKind());
                assertEquals(10, wait.getEndQuanta());
                assertTrue(wait.getClash().getTimeline().isEmpty());
                assertTrue(scene.getSpearClashState().isBraced());
                assertTrue(screen.isBusy());
                screen.pause();
                button(screen, 0, 0);
                bounds(480, 800);
                play(screen, delta);
                button(screen, 0, 0);
                assertSame(wait, scene.getLastResolution());
                assertEquals("", screen.spearPreviewText());
                assertEquals(1, log.size());
                assertTrue(log.get(0).contains("command=WAIT planned=8q"));
                assertTrue(log.get(0).contains("elapsed=8q"));
                assertTrue(log.get(0).contains("wolfRemaining=90"));
                assertTrue(log.get(0).contains("stop=GUARD_LIMIT control=AFTER_PLAYBACK"));
                assertEquals(wolf, screen.getVisualCreaturePosition());
                assertEquals(6, screen.visualHealth(true));
                assertEquals(4, screen.visualHealth(false));
                up();
                click(screen, 0);
                assertEquals(1, log.size());
                click(screen, 0);
                assertEquals(18, scene.getTacticalTimeQuanta());
                assertEquals(2, log.size());
                assertEquals(82, scene.getSpearClashState().getWolfRemaining());
            } finally {
                up(); screen.hide(); bounds(800, 600);
            }
        }
    }
}
