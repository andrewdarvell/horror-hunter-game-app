# P6: промежуточный отчёт реализации

Ветка `feat/p6-combat-playtest-observability`, база `d1f6fd9` (merge #68). Изменение ещё не готово к игровой приёмке. Checklist остаётся открытым: полное покрытие H01–H25 не заявляется.

Реализованы read-only `CombatObservation` и `CombatIntent`, формат COMPACT с дельтами HP, прежняя точка TRACE, Desktop writer с уникальными файлами, cursor равных q, ограниченная история, pause/step/скорости и экспериментальная модель дорожек. `CombatTimeline` не изменён. Добавлен production smoke `combatPlaytestObservabilitySmoke`.

## Выполненные проверки

- JUnit: 274 domain, 78 core, ошибок нет. Новые проверки охватывают cursor/paused step/повторный render, compact formatter, 64 пары Facing, общий масштаб трёх дорожек, границу Long.MAX_VALUE и ограничение истории.
- Семь прежних Desktop smoke прошли через X11: combatRhythm, tacticalBreakout, creaturePursuit, boarSpearWolfClash, spearWolfV2, v2Melee, v2CombatFollowup. Их лог — `evidence/desktop-check.log`.
- Новый Desktop smoke прошёл через X11: реальный pointer выбора и подтверждения BRACE N, пауза/step, неизменность времени и cursor домена, resize 800×600 → 480×800, TRACE-файл.
- APK собран: `android/build/outputs/apk/debug/android-debug.apk`. Проверка touch на физическом Android не выполнялась.
- OpenSpec 1.17.0: change и все четыре active changes проходят strict validation. `--all`: 7 passed / 9 failed, прежние предупреждения длины требований main specs.
- `git diff --check` прошёл.

## Артефакты

- `evidence/p6-compact-example.log`, `evidence/p6-trace-example.log`.
- `evidence/p6-scale-landscape.png`, `evidence/p6-step-history.png`, `evidence/p6-journal-portrait.png`.
- Изображения показывают текущую версию presentation; после последних правок прокрутки необходим повторный visual smoke.

## Незакрытая приёмка

Нужны полные P6 replay F12/G10 на всех сочетаниях скорости, pause/step, COMPACT/TRACE и шкалы; сравнение с зафиксированной базой #67 по всем значениям. Существующий regression smoke сам по себе не доказывает H15/H25.

Нужны автоматические fault-injection проверки create/open/write/flush/close/collision Desktop writer, проверка полного начального снимка и жизненного цикла файлов при restart/re-entry. Текущий writer использует случайное уникальное имя с CREATE_NEW; искусственные отказы ещё не покрыты.

Нужны проверка длинного журнала после победы/поражения, всех вариантов pointer ownership в portrait и исправление возможного пересечения выбора ATTACK с постоянным HUD. Проверка 200 пакетов модели не заменяет эти UI-сценарии.

Нужны окончательные отметки готовности/границ на шкале, проверка текстовой доступности всех стадий и устранение любого clipping длинных пакетов. Текущая прокрутка проходит по строкам событий; wrapped строки ещё требуют отдельной проверки.

Ни одна задача не отмечается полностью выполненной, пока относящиеся к ней сценарии не подтверждены. Changes не архивированы, main specs не синхронизированы. P3/P4 и вопрос пешего укуса остаются в backlog.

## Команды

```sh
env -u WAYLAND_DISPLAY XDG_SESSION_TYPE=x11 ./gradlew \
  :domain:test :core:test :lwjgl3:combatRhythmSmoke \
  :lwjgl3:tacticalBreakoutSmoke :lwjgl3:creaturePursuitSmoke \
  :lwjgl3:boarSpearWolfClashSmoke :lwjgl3:spearWolfV2Smoke \
  :lwjgl3:v2MeleeSmoke :lwjgl3:v2CombatFollowupSmoke \
  :lwjgl3:combatPlaytestObservabilitySmoke :android:assembleDebug
./gradlew :lwjgl3:boarSpearWolfClashSmoke --args='-4026542528460249369 --log=compact --playback-debug'
./gradlew :lwjgl3:boarSpearWolfClashSmoke --args='-4026542528460249369 --log=trace --trace-dir=/tmp/hhg-traces'
OPENSPEC_TELEMETRY=0 /tmp/hhg-p5-openspec/node_modules/.bin/openspec validate --changes --strict --no-interactive
OPENSPEC_TELEMETRY=0 /tmp/hhg-p5-openspec/node_modules/.bin/openspec validate --all --strict --no-interactive
```
