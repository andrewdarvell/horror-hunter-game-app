package ru.darvell.game.hhg;

import com.badlogic.gdx.math.Rectangle;

/** Единый pixel layout. Эти же прямоугольники используются для pointer и clipping. */
final class CombatUiLayout {
    final Rectangle status, timeline, field, actions, journal, debug;
    CombatUiLayout(int width, int height, boolean scale, boolean expanded) {
        float statusHeight=88, scaleHeight=scale?112:0, debugHeight=48;
        float journalHeight=expanded?Math.min(180,height*.24f):48;
        float actionHeight=102;
        status=new Rectangle(0,height-statusHeight,width,statusHeight);
        timeline=new Rectangle(0,status.y-scaleHeight,width,scaleHeight);
        debug=new Rectangle(0,0,width,debugHeight);
        journal=new Rectangle(0,debugHeight,width,journalHeight);
        actions=new Rectangle(0,journal.y+journal.height,width,actionHeight);
        field=new Rectangle(0,actions.y+actions.height,width,
            Math.max(0,timeline.y-actions.y-actions.height));
    }
    Rectangle action(int column,int row,int columns) {
        return new Rectangle(actions.x+column*actions.width/columns,actions.y+row*51,
            actions.width/columns,48);
    }
    Rectangle debug(int column) {
        return new Rectangle(debug.x+column*debug.width/6,debug.y,debug.width/6,48);
    }
}
