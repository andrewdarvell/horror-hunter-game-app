package ru.darvell.game.hhg.domain.tactical;

import lombok.Value;

/** Базовые сроки выбранной команды без разрешения боя. */
@Value
public class CombatIntent {
    TacticalAttackResult.Kind kind;
    Facing direction;
    long turnQuanta;
    long durationQuanta;
}
