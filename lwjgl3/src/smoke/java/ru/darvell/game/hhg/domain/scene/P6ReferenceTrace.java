package ru.darvell.game.hhg.domain.scene;

import java.util.*;
import ru.darvell.game.hhg.CombatDebugLog;
import ru.darvell.game.hhg.domain.actor.*;
import ru.darvell.game.hhg.domain.tactical.*;
import ru.darvell.game.hhg.domain.world.*;

/** Одинаковый legacy-only probe компилируется против #67 и P6. */
public final class P6ReferenceTrace {
    static final TacticalGrid GRID=new TacticalGrid(-.5,-.5,1);
    static long seed;
    static WorldSceneState create(long value, boolean v2, WorldPosition wolf, WolfTurn turn, StaticAabb... walls) {
        seed=value; WorldGeometry geometry=new WorldGeometry(Arrays.asList(walls));
        SpearClashConfig config=v2?SpearClashConfig.v2(Facing.E,seed):new SpearClashConfig(Facing.E,seed);
        WorldSceneState scene=new WorldSceneState(new HunterState(new WorldPosition(0,0),1,.4,v2?6:4),
            new CreaturePatrolState(Arrays.asList(wolf,wolf.translate(1,0)),new CreatureBehaviorConfig(1,1,1,1,1,2,1.2,10),.4,geometry,v2?4:2),
            GRID,geometry,config,0,null,turn);
        scene.enterTactical(); return scene;
    }
    static void emit(WorldSceneState scene,TacticalAttackResult r) {
        if(!r.isAccepted() || scene.getLastResolution()!=r) throw new AssertionError("publication");
        System.out.print(CombatDebugLog.format("REFERENCE",seed,r));
        System.out.println("BITE_VALUES before="+bite(r.getBiteBefore())+" after="+bite(r.getBiteAfter())+" current="+bite(scene.getBiteState()));
        TacticalPlacement p=scene.getPlacement();
        System.out.println("OBS q="+scene.getTacticalTimeQuanta()+" max="+scene.getHunterMaxHealth()+"/"+scene.getCreatureMaxHealth()
            +" occupancy="+(p==null?"none":p.getHunterCell()+"/"+p.creatureCell())+" H="+scene.getHunterPosition()+" W="+scene.getCreaturePosition()
            +" mode="+scene.getMode()+" bite="+scene.getBiteState()+" clash="+scene.getSpearClashState());
    }
    static String bite(PrototypeBiteState b) { return b==null?"none":b.getPhase()+"/"+b.getRemainingUnits(); }
    static void brace(WorldSceneState s,Facing f) { emit(s,s.trySpearAction(TacticalAttackResult.Kind.BRACE,f)); }
    static void move(WorldSceneState s,int x,int y) { s.tryMoveHunterTo(new CellCoordinates(x,y)); emit(s,s.getLastResolution()); }
    public static void main(String[] args) {
        for(boolean f12:new boolean[]{true,false}) {
            System.out.println("FIXTURE "+(f12?"F12":"G10"));
            WorldSceneState s=create(f12?2831069550922993898L:-4026542528460249369L,true,new WorldPosition(3,0),WolfTurn.ready(false,false));
            brace(s,null);
            if(f12) {
                for(int[] m:new int[][]{{1,-1},{2,-2},{3,-3},{4,-4}}) move(s,m[0],m[1]);
                brace(s,Facing.NW);
                move(s,5,-5);move(s,4,-4); emit(s,s.tryAttackCreature(new CellCoordinates(3,-3)));
                move(s,5,-5);move(s,6,-6);brace(s,null);brace(s,null);
            } else {
                move(s,0,1);brace(s,null);
                for(int[] m:new int[][]{{0,0},{-1,1},{-2,1},{-2,0},{-1,0},{-2,-1}}) move(s,m[0],m[1]);
                brace(s,null);move(s,-3,-2);move(s,-4,-2);brace(s,null);brace(s,Facing.N);
            }
        }
        for(long sample:new long[]{3,1,0}) {
            System.out.println("FIXTURE REGRESSION "+sample);
            WorldSceneState s=create(sample,false,new WorldPosition(3,0),WolfTurn.ready(false,false));brace(s,null);
        }
        for(int contact:new int[]{3,5}) {
            System.out.println("FIXTURE G03/G05 "+contact);
            SpearClash g=new SpearClash(GRID,WorldGeometry.empty(),SpearClashConfig.v2(Facing.E,3));
            WorldSceneState s=create(3,true,new WorldPosition(0,3),WolfTurn.preparing(g.plan(new WorldPosition(0,0),new WorldPosition(0,3)),contact-2,contact,false).launch());
            brace(s,Facing.N);
        }
        System.out.println("FIXTURE G06");brace(create(3,true,new WorldPosition(1,0),WolfTurn.ready(false,false)),Facing.W);
        System.out.println("FIXTURE G14");
        WorldSceneState side=create(3,true,new WorldPosition(1,1),WolfTurn.recovering(2,false),new StaticAabb(.45,.45,.1,.1));
        brace(side,null);brace(side,Facing.NE);
        System.out.println("FIXTURE F17");
        WorldSceneState wait=create(3,true,new WorldPosition(3,0),WolfTurn.recovering(100,false));
        brace(wait,null);emit(wait,wait.trySpearAction(TacticalAttackResult.Kind.WAIT,null));emit(wait,wait.trySpearAction(TacticalAttackResult.Kind.WAIT,null));
        for(int scenario=0;scenario<3;scenario++) {
            System.out.println("FIXTURE ORDINARY "+scenario);seed=0;
            WorldGeometry geometry=WorldGeometry.empty();TacticalGrid grid=new TacticalGrid(0,0,1);
            WorldSceneState s=new WorldSceneState(new HunterState(new WorldPosition(scenario==0?2.5:1.5,.5),1,.4),
                new CreaturePatrolState(Arrays.asList(new WorldPosition(.5,.5),new WorldPosition(.5,1.5)),new CreatureBehaviorConfig(1,4,3,2,2,3,1.5,.5),.4,geometry),grid,geometry);
            s.enterTactical();List<int[]> commands=new ArrayList<>();
            if(scenario==0) Collections.addAll(commands,new int[]{1,0},new int[]{2,0},new int[]{1,0},new int[]{0,0},new int[]{2,0},new int[]{1,0},new int[]{0,0});
            else if(scenario==1) { for(int i=1;i<=12;i++) commands.add(new int[]{1,i%2});commands.add(new int[]{0,0}); }
            else Collections.addAll(commands,new int[]{1,1},new int[]{1,0},new int[]{1,1},new int[]{0,0});
            for(int[] m:commands) { if(m[0]==0&&m[1]==0) emit(s,s.tryAttackCreature(new CellCoordinates(0,0))); else move(s,m[0],m[1]); }
        }
    }
}
