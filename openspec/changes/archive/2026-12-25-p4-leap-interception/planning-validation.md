# Проверка planning P4

## Основа и воспроизведение

- Локальный `main`: `9f4ffe7`, merge PR #71. Изменения рабочего дерева до задачи: только неотслеживаемая `.run/`, оставлена без изменений.
- Источник F12: [f12-p3.trace](../2026-12-25-p3-grazed-past-geometry/evidence/f12-p3.trace), seed `2831069550922993898`: q29 H=(4,-4), W=(3,-3), `IN_FLIGHT` к (5,-5), `ATTACK` 4q; q31 `LEAP_BLOCKED` без ущерба, q33 гарантированный `HIT`.
- Осуществимость короткого fixture проверена на скомпилированном domain через `jshell --execution local` без изменения Java: H=(0,0), W=(2,0), радиусы 0,4, пустая геометрия, v2. `enterTactical()` → `PREPARING/2q` к (0,0); `MOVE` H→(1,0) → q2, `IN_FLIGHT/2q`, W=(2,0), `attackAvailability((2,0))=HIT`. Следовательно, Desktop selector может получить фазу реальными действиями. Сам перехват пока не реализован.
- Для уточнения границы стенки проверен текущий `WorldGeometry`: при W=(2,0), H=(1,0), радиусах 0,4 касательная `StaticAabb(1.85,0.4,0.1,0.1)` оставляет префикс W→B=(1.8,0) допустимым. Прежняя проверка P4-TIE по точным параметрам контактов заменена согласованным дискретным правилом P4: маршрут проверяется по соседним сеточным отрезкам, а в пределах одного отрезка статическая блокировка предшествует физически допустимой рогатине и телу. Новые fixtures P4-SEG-W/SAME/B/S приведены в `tasks.md`; swept-circle предикат и строгий запрет проникновения сохраняются.

## OpenSpec 1.17.0

Проверены `p4-leap-interception`, `boar-spear-wolf-clash`, `combat-playtest-observability`, `p3-grazed-past-geometry`, `v2-melee-interruptions-log`, `tactical-timeline-integration`: каждый `validate <name> --strict --no-interactive` проходит.

`validate --all --strict --no-interactive` запущен на текущей ветке и на чистом snapshot `main`, полученном `git archive main`. В обоих случаях одинаковые 9 невалидных main specs и 51 предупреждение о прежней длине требований. На `main`: 8 passed / 9 failed (17 items); на ветке: 9 passed / 9 failed (18 items). Единственный новый item P4 проходит; добавленных предупреждений и ошибок нет. Эти старые main specs вне P4 и не изменялись.

После уточнения PR #72 проверка OpenSpec 1.17.0 повторена: те же шесть индивидуальных strict validations проходят; повторный `--all` снова даёт 8/9 на чистом `main` и 9/9 на ветке, одинаковые 9 невалидных main specs и 51 предупреждение, без новых ошибок или предупреждений.

Java, Gradle tests, Desktop smoke и APK на стадии planning не запускались: их полный запуск и отчёт включены в [tasks.md](tasks.md). Игровая приёмка, sync и archive не выполнены.
