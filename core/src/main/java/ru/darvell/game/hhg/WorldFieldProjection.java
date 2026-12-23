package ru.darvell.game.hhg;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.viewport.Viewport;
import ru.darvell.game.hhg.domain.world.WorldPosition;

/** Изотропная проекция в logical screen coordinates, общая для drawing и picking. */
final class WorldFieldProjection {
    private WorldFieldProjection() { }

    /** Масштаб только отдаляется в пределах одного layout; новые bounds начинают новый интервал. */
    static final class Adaptive {
        private Rectangle previous;
        private float width;
        float width(Rectangle area,float baseWidth,double cellSize,WorldPosition hunter,double hunterRadius,
                    WorldPosition creature,double creatureRadius) {
            if(previous==null || !previous.equals(area)) { previous=new Rectangle(area);width=baseWidth; }
            double margin=cellSize*.5;
            // Presentation minimum: место для выбора клеток вокруг охотника, не проверка допустимости команды.
            double halfX=Math.max(cellSize*4.5,hunterRadius+margin);
            double halfY=halfX;
            if(creature!=null) {
                halfX=Math.max(halfX,Math.abs(creature.getX()-hunter.getX())+creatureRadius+margin);
                halfY=Math.max(halfY,Math.abs(creature.getY()-hunter.getY())+creatureRadius+margin);
            }
            double needed=Math.max(halfX*2,halfY*2*Math.max(1,area.width)/Math.max(1,area.height));
            width=Math.max(width,(float)needed);
            return width;
        }
    }

    static void configure(Viewport viewport, Rectangle area, float worldWidth) {
        int width=Math.max(1,Math.round(area.width));
        int height=Math.max(1,Math.round(area.height));
        viewport.setScreenBounds(Math.round(area.x),Math.round(area.y),width,height);
        viewport.setWorldSize(worldWidth,worldWidth*height/width);
        // То же присваивание выполняет apply(); update здесь нужен для input до следующего render.
        viewport.getCamera().viewportWidth=viewport.getWorldWidth();
        viewport.getCamera().viewportHeight=viewport.getWorldHeight();
        viewport.getCamera().update();
    }
}
