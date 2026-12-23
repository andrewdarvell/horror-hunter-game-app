package ru.darvell.game.hhg.domain.tactical;

import lombok.Value;
import ru.darvell.game.hhg.domain.world.WorldPosition;

/** Только известные на отметке записи сроки и состояния. */
@Value
public class CombatObservation {
    long time;
    int hunterHealth;
    int wolfHealth;
    WorldPosition hunterPosition;
    WorldPosition wolfPosition;
    Facing facing;
    boolean braced;
    String hunterPhase;
    Long hunterUntil;
    Long recoveryUntil;
    String wolfPhase;
    Long wolfUntil;
    Long contactAt;
    String cause;
}
