> Актуальный итог: [technical-acceptance.md](technical-acceptance.md), 14/14 задач и H01–H25 технически приняты. PR ready for review; игровая приёмка владельца отдельно. Ниже сохранена история предыдущих проверок.

# P6: промежуточный отчёт реализации

Ветка `feat/p6-combat-playtest-observability`, база `d1f6fd9` (merge #68). Изменение ещё не готово к игровой приёмке. Checklist остаётся открытым: полное покрытие H01–H25 не заявляется.

Реализованы read-only `CombatObservation` и `CombatIntent`, формат COMPACT с дельтами HP, прежняя точка TRACE, Desktop writer с уникальными файлами, cursor равных q, ограниченная история, pause/step/скорости и экспериментальная модель дорожек. `CombatTimeline` не изменён. Добавлен production smoke `combatPlaytestObservabilitySmoke`.

## Выполненные проверки

- JUnit: 274 domain, 82 core, ошибок нет. Новые проверки охватывают cursor/paused step/повторный render, compact formatter, 64 пары Facing, общий масштаб трёх дорожек, границу Long.MAX_VALUE и ограничение истории.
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

Полные F12 и G10 проверены в core replay-матрице ×1/×0.5/×0.25 и step: опубликованные результаты и история пакетов совпадают, F12 завершается q55 HP 4/0, G10 — q50 HP 0/3. Остаётся расширенная ordinary-матрица с теми же UI-переключателями и отдельная сверка всех наблюдаемых полей с базой #67.

Fault-injection create/open/write/flush/close/collision проверен production smoke; каждый accepted result даёт один console-блок, отказ не меняет опубликованный результат. Два реальных файла с одним seed имеют разные пути; предыдущий файл не изменяется. Exit/re-entry пишет маркеры в текущий файл. Заголовок manual launcher дополнен геометрией, grid, весами и последствиями профиля.

Общий CombatUiLayout разделяет статусы, ось, поле, actions, journal и debug; ATTACK вынесен из HUD, bounds используются для pointer/clipping. Реальный smoke проверяет поражение и прокрутку после него в portrait. Ещё нужны длинная история с wrapped строками, отдельная UI-проверка победы с раскрытым журналом и полный набор ATTACK/BREAKOUT на всех размерах.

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


## Уточнение по ручному playtest владельца

Добавлены стабильное начало временного окна и сохранение начала сегментов между раскрытыми пакетами, дробный cursor, пройденная часть, деления q, маркеры контакта/базовой готовности. Следующий план AI по-прежнему не поступает в модель шкалы. Параллельное recovery имеет отдельную полосу. Показ HP v2/ordinary привязан к пакету для устранения расхождения из-за округления секунд на контакте.

Manual Desktop: 250 мс/q по умолчанию, `--visual-quantum-ms=90` для прежнего темпа. Множители playback сохраняются. Результаты симуляции не используют этот параметр.

Новые кадры: `evidence/layout-01-scale-selected.png`, `layout-02-step-history.png`, `layout-03-portrait-journal.png`, `layout-04-contact-landscape.png`, `layout-05-completed-portrait.png`, `layout-06-completed-wide.png`, `layout-07-terminal-wide.png`, `layout-08-terminal-portrait-scrolled.png`.

Checklist: 2/14 полностью закрыты (debug playback и Desktop writer). Остальные задачи не считаются выполненными только на основании компиляции или частичных сценариев. Техническая приёмка H01–H25 не завершена, PR остаётся draft.

Проверен длинный бой через production pointer: 250 подтверждённых WAIT, один console sink на команду, 200 пакетов в памяти, счётчик удалённых, неизменные HP и RNG cursor. Прогон после layout: `evidence/p6-checked-current.log`; отдельные terminal/long-history проверки — соответствующие логи evidence.


## Исправление пропорций игрового поля

Причина: viewport.apply восстанавливал camera viewport из прежнего world size FitViewport. Исправлен источник размеров, а не геометрия сетки или участников: WorldFieldProjection задаёт screen bounds и world size с одинаковым pixels/world-unit по обеим осям. Resize и переключатели layout используют тот же расчёт; followHunter сохраняет центр, TacticalCellPicker использует тот же viewport. Resize не требует OpenGL: реальные framebuffer bounds применяются в render через HdpiUtils.

Основные сегменты шкалы увеличены до 18 logical pixels; recovery занимает отдельную полосу. Цвета нейтральные, сроки и combat domain не изменены.

WorldFieldProjectionTest проверяет реальный viewport.apply с mock GL: 800×600, 800×800, 1280×720, 480×800, scale on/off, journal open/closed, tactical/exploration; равенство экранной клетки (0.01 logical pixel), центр, project/unproject (0.001 world unit), TacticalCellPicker и отсечение панелей. Отдельно проверяются framebuffer bounds HiDPI 2×. Production Desktop smoke проверяет изотропность и центр после настоящего render на каждом кадре.

Артефакты: `evidence/proportions/800x600-selected.png`, `800x800-terminal.png`, `1280x720-completed.png`, `480x800-contact.png`, `desktop-check.log`.

Команды:
```sh
./gradlew :core:test --console=plain
env -u WAYLAND_DISPLAY XDG_SESSION_TYPE=x11 ./gradlew :domain:test :core:test :lwjgl3:combatPlaytestObservabilitySmoke :android:assembleDebug --console=plain
```

Эта регрессия не закрывает оставшиеся задачи P6; PR остаётся draft, changes не архивируются.

Результат проверки регрессии: 274 domain + 88 core JUnit, 0 failures; production Desktop smoke четырёх размеров и debug APK прошли. OpenSpec 1.17.0: strict validation всех четырёх changes прошла.
