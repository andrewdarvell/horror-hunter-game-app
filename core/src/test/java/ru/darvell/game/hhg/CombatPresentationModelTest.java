package ru.darvell.game.hhg;

import java.util.ArrayList;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import ru.darvell.game.hhg.domain.tactical.CombatIntent;
import ru.darvell.game.hhg.domain.tactical.CombatObservation;
import ru.darvell.game.hhg.domain.tactical.Facing;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult.Kind;
import ru.darvell.game.hhg.domain.world.WorldPosition;

import static org.junit.jupiter.api.Assertions.*;

class CombatPresentationModelTest {
    @Test void wrappedPacketScrollKeepsAnchorAndDistinctIdsAtEqualTime() {
        CombatHistory h=new CombatHistory();h.add("q1 same");h.add("q1 same");h.add("q2 end");
        assertEquals(3,new java.util.HashSet<>(h.packetIds()).size());
        h.packetHeight(0,600);
        for(int i=0;i<20;i++) h.scroll(1);
        assertEquals(360,h.lineOffset());assertEquals("q1 same",h.visible(true).get(0));
        long anchor=h.packetIds().get(0);h.add("q3 new");
        assertEquals(anchor,h.packetIds().get(0));assertEquals(360,h.lineOffset());assertEquals(1,h.unread());
        for(int i=0;i<200;i++) h.add("q4 same");
        assertEquals(200,h.size());assertEquals(0,h.lineOffset());
        h.latest();assertEquals(0,h.unread());
    }
    @Test void windowDoesNotSlideWithCursorAndBoundsNeverOverlap() {
        CombatTimeScale.Window window=new CombatTimeScale.Window();
        CombatObservation state=state(10,14L,"PREPARING",12L);
        CombatTimeScale first=window.update(state,10,null);
        CombatTimeScale next=window.update(state,11,null);
        assertEquals(first.now,next.now); assertEquals(first.end,next.end);
        assertEquals(10,next.tracks.get(1).segments.get(0).start);
        for(int[] size:new int[][]{{800,600},{1280,720},{480,800}}) {
            CombatUiLayout ui=new CombatUiLayout(size[0],size[1],true,true);
            com.badlogic.gdx.math.Rectangle[] panels={ui.status,ui.timeline,ui.field,ui.actions,ui.journal,ui.debug};
            for(int i=0;i<panels.length;i++) {
                assertTrue(panels[i].height>0);
                for(int j=i+1;j<panels.length;j++) assertFalse(panels[i].overlaps(panels[j]));
            }
            for(int row=0;row<2;row++) for(int col=0;col<3;col++) {
                com.badlogic.gdx.math.Rectangle button=ui.action(col,row,3);
                assertTrue(button.x>=ui.actions.x && button.x+button.width<=ui.actions.width+.001f);
                assertTrue(button.y>=ui.actions.y && button.y+button.height<=ui.actions.y+ui.actions.height);
                assertTrue(ui.action(col,row,3).height>=48);
            }
        }
    }
    @Test void allFacingPairsPreserveBaseStagesAndTrackListCanGrow() {
        for(Facing from:Facing.values()) for(Facing to:Facing.values()) {
            long turn=from.stepsTo(to)*2;
            CombatTimeScale scale=CombatTimeScale.from(state(100,null,"READY",null),100,
                new CombatIntent(Kind.BRACE,to,turn,turn+2));
            java.util.List<CombatTimeScale.Segment> stages=scale.tracks.get(0).segments;
            assertEquals(turn==0?1:2,stages.size());
            assertEquals(102+turn,stages.get(stages.size()-1).end);
        }
        java.util.List<CombatTimeScale.Track> tracks=new ArrayList<>();
        for(int i=0;i<3;i++) tracks.add(new CombatTimeScale.Track("actor"+i,"Actor "+i,
            Collections.singletonList(new CombatTimeScale.Segment("Recovery",10,12+i*2,false,false))));
        CombatTimeScale scale=new CombatTimeScale(10,null,tracks);
        assertEquals(3,scale.tracks.size());
        assertEquals(2*scale.position(12),scale.position(14),1e-10);
    }
    private CombatObservation state(long now, Long contact, String wolf, Long wolfUntil) {
        return new CombatObservation(now, 6, 4, new WorldPosition(0, 0), new WorldPosition(3, 0),
            Facing.E, false, "READY", null, null, wolf, wolfUntil, contact, "");
    }

    @Test void selectedBraceUsesSharedAxisAndShowsOnlyKnownWolfContact() {
        CombatTimeScale scale = CombatTimeScale.from(state(10, 13L, "PREPARING", 11L), 10,
            new CombatIntent(Kind.BRACE, Facing.NE, 2, 4));
        assertEquals(18, scale.end);
        assertEquals(2, scale.tracks.size());
        assertEquals(2, scale.tracks.get(0).segments.size());
        assertEquals(10, scale.tracks.get(0).segments.get(0).start);
        assertEquals(12, scale.tracks.get(0).segments.get(0).end);
        assertEquals(12, scale.tracks.get(0).segments.get(1).start);
        assertEquals(14, scale.tracks.get(0).segments.get(1).end);
        assertEquals(13, scale.contact);
        assertEquals(2, scale.tracks.get(1).segments.size());
        assertEquals(11, scale.tracks.get(1).segments.get(0).end);
        assertEquals(13, scale.tracks.get(1).segments.get(1).end);
    }

    @Test void unknownFutureAndEqualContactAreNeutralAndOverflowSafe() {
        CombatTimeScale scale = CombatTimeScale.from(state(Long.MAX_VALUE - 4, Long.MAX_VALUE - 1,
            "RECOVERING", Long.MAX_VALUE - 2), Long.MAX_VALUE - 4,
            new CombatIntent(Kind.BRACE, Facing.E, 0, 4));
        assertEquals(Long.MAX_VALUE, scale.end);
        assertTrue(Double.isFinite(scale.position(Long.MAX_VALUE - 1)));
        CombatTimeScale unknown = CombatTimeScale.from(state(20, null, "RECOVERING", 22L), 20, null);
        assertEquals(1, unknown.tracks.get(1).segments.size());
        assertEquals(22, unknown.tracks.get(1).segments.get(0).end);
    }

    @Test void historyKeepsWholeBoundedPacketsAndCanFollowAgain() {
        CombatHistory history = new CombatHistory();
        for (int i = 0; i < 205; i++) history.add("q" + i + " event");
        assertEquals(200, history.size());
        assertEquals(5, history.removed());
        assertEquals("q202 event", history.visible(false).get(0));
        history.scroll(-10);
        history.add("q205 event");
        assertEquals(1, history.unread());
        history.latest();
        assertEquals(0, history.unread());
        assertTrue(history.visible(false).get(2).startsWith("q205"));
    }
}
