# Проверка planning P4

## Основа и воспроизведение

- Локальный `main`: `9f4ffe7`, merge PR #71. Изменения рабочего дерева до задачи: только неотслеживаемая `.run/`, оставлена без изменений.
- Источник F12: [f12-p3.trace](../p3-grazed-past-geometry/evidence/f12-p3.trace), seed `2831069550922993898`: q29 H=(4,-4), W=(3,-3), `IN_FLIGHT` к (5,-5), `ATTACK` 4q; q31 `LEAP_BLOCKED` без ущерба, q33 гарантированный `HIT`.
- Осуществимость короткого fixture проверена на скомпилированном domain через `jshell --execution local` без изменения Java: H=(0,0), W=(2,0), радиусы 0,4, пустая геометрия, v2. `enterTactical()` → `PREPARING/2q` к (0,0); `MOVE` H→(1,0) → q2, `IN_FLIGHT/2q`, W=(2,0), `attackAvailability((2,0))=HIT`. Следовательно, Desktop selector может получить фазу реальными действиями. Сам перехват пока не реализован.

## OpenSpec 1.17.0

Проверены `p4-leap-interception`, `boar-spear-wolf-clash`, `combat-playtest-observability`, `p3-grazed-past-geometry`, `v2-melee-interruptions-log`, `tactical-timeline-integration`: каждый `validate <name> --strict --no-interactive` проходит.

`validate --all --strict --no-interactive` запущен на текущей ветке и на чистом snapshot `main`, полученном `git archive main`. В обоих случаях одинаковые 9 невалидных main specs и 51 предупреждение о прежней длине требований. На `main`: 8 passed / 9 failed (17 items); на ветке: 9 passed / 9 failed (18 items). Единственный новый item P4 проходит; добавленных предупреждений и ошибок нет. Эти старые main specs вне P4 и не изменялись.

Java, Gradle tests, Desktop smoke и APK на стадии planning не запускались: их полный запуск и отчёт включены в [tasks.md](tasks.md). Игровая приёмка, sync и archive не выполнены.
