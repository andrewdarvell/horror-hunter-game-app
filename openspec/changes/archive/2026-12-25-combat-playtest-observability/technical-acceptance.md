# Техническая приёмка P6

Текущий результат: **14/14 задач закрыты, техническая приёмка H01–H25 завершена**. PR #69 готов к review. Игровая приёмка владельца отдельно, changes не архивируются.

## Сравнение с #67

Изолированная копия commit `8fa34dc` собрана в `/tmp/hhg-p6-base67`. Один и тот же legacy-only `P6ReferenceTrace` компилируется против #67 и P6. Включены F12 (13 составных команд), G10, F17, G03, G05, G06, G14, три regression-исхода и ordinary W/D/C. Проверяются точные q, HP/max, позиции, occupancy, фазы/остатки, facing/стойка, планы/guard/cursor, outcome/stop, порядок фактов и identity опубликованного результата.

62 опубликованных блока, 731 строка. Нормализуются только JVM identity hash `PrototypeBiteState@...`; фазы и остатки дополнительно записаны явными значениями. Дополнительные строки новых read-only наблюдений P6 исключены из legacy-сравнения. Остальной текст совпал побайтно:

`SHA-256 751c4e744e9fe60b1f8f77a65716155b4a031dc141e641073fe02decc1e83331`

Файлы: `evidence/acceptance/base67-trace.log`, `p6-trace.log`, `reference.diff` (пустой), `reference.gradle`. Probe: `lwjgl3/src/smoke/java/ru/darvell/game/hhg/domain/scene/P6ReferenceTrace.java`.

Воспроизведение: `./gradlew -I openspec/changes/combat-playtest-observability/evidence/acceptance/reference.gradle :lwjgl3:p6ReferenceTrace --console=plain`. Для базы извлечь `git archive 8fa34dc` в отдельную папку, скопировать тот же probe в её smoke sources и запустить ту же команду с `-p <папка>`. Main и текущий workspace не переключаются.

## Матрицы и сценарии

- `OrdinaryObservabilityTest`: 288 production pointer replay W/D/C (два размера, scale/debug off/on, 90/250 мс, три скорости, continuous/step). Сравниваются все опубликованные TRACE и occupancy; победа, поражение, история, отсутствие повторных console-блоков.
- `CombatInputAcceptanceTest`: ATTACK/BREAKOUT в 32 конфигурациях четырёх размеров, scale и journal off/on. Панель не пропускает pointer, удержанное нажатие не повторяет команду после gate, журнал и debug не меняют результат.
- `SpearPlaybackTest`: F12/G10, три regression-исхода, recovery/turn, большие delta и step; одинаковая история пакетов.
- `CombatObservationTest`: фактические известные сроки, все 64 Facing pairs в опущенной/готовой стойке, отсутствие RNG-вызовов при наблюдении/описании намерения, G03/G05 с точными стадиями и причиной отмены.
- `CombatPresentationModelTest`: общий масштаб, три дорожки, Long.MAX_VALUE, стабильность окна, независимые ID на одинаковом q, scroll anchor и pixel-offset внутри длинного wrapped пакета.
- `SpearClashPointerTest`: 250 WAIT, bounded history 200, no wolf events, fresh pointer gate, pause/resize/stale, P1/P2/P5.
- Desktop `CombatRhythmSmoke`: ordinary W/D/C, журнал после победы, реальная длинная строка в portrait, прокрутка до `КОНЕЦ_СТРОКИ` без изменения результата.
- Desktop `V2CombatFollowupSmoke`: F12 13 команд, F17 WAIT, G03/G06/G10/G14, input gate и resize.
- Desktop `CombatPlaytestObservabilitySmoke`: scale/debug, q-пакеты, четыре размера, поражение/прокрутка, TRACE create/open/write/flush/close/collision и два уникальных файла одного seed, re-entry.

| H | Основание проверки |
| --- | --- |
| H01–H05 | reference traces, F12/G10, SpearPlayback/CombatDebugLog tests, V2CombatFollowupSmoke и три исхода в BoarSpearWolfClashSmoke |
| H06–H07 | CombatObservationTest, all Facing, SpearClashPointer/CombatPresentationModel; прогноз случайного исхода профилей скрыт также при выключенной шкале |
| H08–H09 | playback-матрицы, causal packets, pause/step/input gate, F17 без волчьих событий |
| H10–H11 | victory/defeat Desktop screenshots, 250 WAIT, 200 пакетов, IDs и scroll anchor |
| H12 | stale/preview/render/resize tests, один sink на команду, read-only model API |
| H13 | pointer/HiDPI/layout/resize проходят; обзор боковой угрозы исправлен адаптивным изотропным масштабом и проверен положительной регрессией |
| H14 | fault-injection и реальные уникальные файлы, UTF-8/flush/close, fallback без второго блока |
| H15 | ordinary matrix, reference #67 и profile replay, исходные сроки/HP/occupancy/cursor совпадают |
| H16–H20 | domain observation tests + time scale model, фактически раскрытые deadlines, отдельное recovery и отмена будущей подготовки |
| H21–H23 | model принимает только наблюдение/intent; neutral previews, toggle не публикует команду, pause/resize/step tests |
| H24 | proportions/HiDPI/3 tracks/overflow проходят; обзор участников исправлен согласованным адаптивным масштабом |
| H25 | равенство reference traces и replay-матриц; H13/H24 закрыты положительными проверками обзора и picking |

## Проверка видимой области — устранённый блокер

800×600, timeline on, journal expanded: область поля 800×86 logical pixels. При фиксированной ширине 20 world units высота равна 2.15 world units. Центр на охотнике даёт вертикальную границу ±1.075. Волк в (0,3) радиусом .4 находится вне видимой области; доступная соседняя цель по вертикали помещается лишь частично. Изотропность верна, но обзор недостаточен.

Согласованное решение применено: равномерное отдаление по текущим visual positions, радиусам и половине клетки запаса, без обратного zoom в одном layout. Резерв 9×9 клеток позволяет выбирать соседей и breakout-цели. После изменения layout масштаб пересчитывается. Положительные тесты заменили прежний test блокера; Desktop кадры и логи — evidence/adaptive. В 800×600 с открытым журналом клетка около 9.56 logical pixels: touch остаётся точным и менее удобным, это UX-ограничение P6.

## Validation

OpenSpec 1.17.0: все active changes валидны. `--all` — 7 passed / 9 failed против 6 / 9 у #67; issues всех существовавших объектов совпали, добавлен валидный P6. Причины девяти прежних failures — длина требований main specs. JSON обеих версий в evidence/acceptance. Основные specs до игровой приёмки не синхронизируются.


## Последний прогон

277 domain + 103 core JUnit, 0 failures/errors. WorldFieldProjectionTest проверяет включение тел с радиусами, направления, соседние клетки и breakout-цели, отсутствие обратного zoom до смены layout, project/unproject и HiDPI. Desktop smoke добавляет реальные кадры бокового участника в малом поле, выбора направления, выключения шкалы и сворачивания журнала без изменения доменных q/результата.


Восемь Desktop smoke, `:core:classes`, `:lwjgl3:classes`, `:android:assembleDebug` прошли через X11. Лог — `evidence/acceptance/p6-acceptance-final.log`. APK: `android/build/outputs/apk/debug/android-debug.apk`. `adb devices -l` — устройств нет, Android runtime/touch не заявляется. Gradle 9.8.0, launcher JVM 25.0.5.1, daemon criteria Java 21 (gradle-daemon-jvm.properties), source/target Java 8. Версия сохранена в evidence.

```sh
env -u WAYLAND_DISPLAY XDG_SESSION_TYPE=x11 ./gradlew :domain:test :core:test :core:classes :lwjgl3:classes :lwjgl3:combatRhythmSmoke :lwjgl3:tacticalBreakoutSmoke :lwjgl3:creaturePursuitSmoke :lwjgl3:boarSpearWolfClashSmoke :lwjgl3:spearWolfV2Smoke :lwjgl3:v2MeleeSmoke :lwjgl3:v2CombatFollowupSmoke :lwjgl3:combatPlaytestObservabilitySmoke :android:assembleDebug --console=plain
```

Финальная полная регрессия адаптивной версии — evidence/adaptive/p6-ready-regression.log; расширенный production camera smoke и APK — p6-adaptive-final.log. Все восемь smoke прошли.
