package ru.darvell.game.hhg;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.viewport.Viewport;

/** Изотропная проекция в logical screen coordinates, общая для drawing и picking. */
final class WorldFieldProjection {
    private WorldFieldProjection() { }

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
