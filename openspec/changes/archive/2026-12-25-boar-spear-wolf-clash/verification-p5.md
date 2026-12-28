# Проверки P5 — направленная постановка рогатины

База реализации — main `e884a2b` с объединённым PR #66. Ветка `feat/v2-p5-directed-brace`. Реализованы разделы 11–13 и сценарии G01–G15. Игровая приёмка владельца ожидается. Активные changes остаются открытыми.

## Реализация

- Domain v2 принимает направленный BRACE из свободного решения, включая смену готовой стойки. Один TacticalTransition использует одну CombatTimeline и проходит поворот, ожидание recovery, подготовку и существующий интервал P2.
- Нелетальный укус и незащищённый прыжок сохраняют поворот. При совпавшем сроке поворот или готовность предшествуют контакту, затем заканчиваются непродлённые recovery и начинается доступная подготовка. Начатая подготовка прерывается по прежним правилам. Смерть отменяет будущие стадии.
- Стоимость рассчитывает domain. Смена готовой стойки снимает старую стойку при приёме и оплачивает только поворот и подготовку. Проверка бокового окна использует доступность и цену того же BRACE. Профили, HP, веса и длительности атак, геометрия исходов и P3/P4 сохраняются.
- ClashFacts содержат цель, стадии, события и состояния на точных q. FirstScreen отображает выбор направления, цену и будущий сектор отдельно от фактического. WAIT и снятие доступны в готовой стойке. Основной UI v2 заменяет TURN направленным BRACE.
- CombatDebugLog выдаёт один блок на опубликованный результат. SpearPlayback и HUD показывают причинные стадии, а presentation gate сохраняется до завершения фактов и recovery.

## JUnit

На исходном main два новых теста `g02LeapDoesNotInterruptTurn` и `g10SavedSeedTurnAndDirectedBrace` завершились ожидаемым отказом (2 failures). В финальной реализации **274 domain + 73 core = 347 тестов**, failures/errors/skipped = 0. Прежние эталоны ordinary/regression и значения конфигурации не переписывались.

| Сценарий | Проверка |
| --- | --- |
| G01, G13 | Все 64 пары направлений из опущенной и готовой стойки, отдельный TURN, запрет того же направления и null в стойке, сроки и сохранение RNG/плана. |
| G02–G05 | Незащищённый прыжок, укус и совпадающие сроки, задержка подготовки до конца recovery, прерывание после состоявшегося поворота. Повтор с исходной готовой стойкой. |
| G06–G08 | Укусы q1/q4/q7/q10, смерть до/на/после поворота, BRACE_READY перед контактом. Искусственное совпадение старого recovery и нового попадания изолировано через тестовый пакет перехода, без изменения warning. |
| G09 | Long.MAX_VALUE, переполнение цены и позднего срока, guard, недопустимый отсчёт RNG, rollback в том числе из готовой стойки. Preview сравнивается с apply и опубликованным снимком. |
| G10 | Независимый replay seed -4026542528460249369 из плана. TURN q43→q47, попадание q45 сохраняет исходный дедлайн. Через UI один BRACE q43→q50 с поворотом q47, готовностью q49, терминальным укусом q50. |
| G11 | Pointer, все направления, текущая сторона без дополнительного касания, занятая и дальняя клетка, stale preview, отмена, pause/resize, удержание и свежее нажатие после gate. |
| G12 | Domain F12 сохраняет 14 команд, production Desktop проходит 13 команд до победы q55 HP 4/0. BRACE q37 включает промах q39 и контакт q47, решение q49. |
| G14–G15 | F15 SIDE_THREAT q4, BRACE NE с ценой 4q даёт REPELLED на q8 и решение q10. Вариант N за 6q получает попадание и задержку подготовки. Изолированная граница 3/4/5/6q, доступный MOVE, представимость срока и regression. |

## Desktop

Полный набор из #65 и P5 выполнен на реальном Desktop. Первый запуск под Wayland завершился в существующем `combatRhythmSmoke` при синхронном callback изменения размера окна. Повтор через X11/XWayland прошёл, включая 800×600/480×800, resize, pause, различный render delta и удерживаемый ввод. После уточнения portrait-надписи и дополнительных тестов повторены JUnit, P5 smoke и сборка APK.

Отметки полного прогона:

- COMBAT_RHYTHM_SMOKE_OK W/D/C
- TACTICAL_BREAKOUT_SMOKE_OK F1-F8/F6-death
- CREATURE_PURSUIT_SMOKE_OK
- BOAR_SPEAR_WOLF_CLASH_SMOKE_OK (regression и v2, два запуска)
- V2_MELEE_SMOKE_OK
- V2_FOLLOWUP_TRACE_OK seed=2831069550922993898 q=55 HP=4/0 commands=13
- V2_FOLLOWUP_SMOKE_OK q=24 HP=6/3
- V2_P5_SMOKE_OK G03/G06/G10/G14 phases/log/input-gate/resize

[Полный combat log](verification-p5/combat-example.log) включает опубликованные команды F12, WAIT, G10, G03, G06 и G14. Кадры сняты из production playback и выбора:

| Кадр | Что проверяет |
| --- | --- |
| [G10 выбор](verification-p5/p5-2-selection.png) | Цена и будущий сектор |
| [G10 поворот](verification-p5/p5-2-turning.png) | Прежний facing до срока |
| [G03 контакт](verification-p5/p5-3-contact.png) | Урон во время поворота |
| [G03 ожидание](verification-p5/p5-3-waiting_recovery.png) | Hunter recovery после поворота |
| [G03 подготовка](verification-p5/p5-3-preparing.png) | Начало подготовки после recovery |
| [G06 ожидание](verification-p5/p5-4-waiting_recovery.png) | Последовательные укусы |
| [G14 выбор в portrait](verification-p5/p5-5-selection.png) | Старый сектор и будущая защита |
| [G14 контакт](verification-p5/p5-5-contact.png) | Готовность на дедлайне контакта |
| [Готовая стойка](verification-p5/wait-ready-portrait.png) | WAIT, смена направления и снятие |
| [F12 q49](verification-p5/f12-q49-portrait.png) | Сохранение P2 |
| [F12 победа](verification-p5/f12-victory.png) | HP 4/0 |

## Воспроизведение

Из корня проекта через Gradle Wrapper, JDK 21 (Gradle toolchain):

```sh
./gradlew :domain:test :core:test :core:classes :lwjgl3:classes
env -u WAYLAND_DISPLAY XDG_SESSION_TYPE=x11 ./gradlew \
  :lwjgl3:combatRhythmSmoke :lwjgl3:tacticalBreakoutSmoke \
  :lwjgl3:creaturePursuitSmoke :lwjgl3:boarSpearWolfClashSmoke \
  :lwjgl3:spearWolfV2Smoke :lwjgl3:v2MeleeSmoke \
  :lwjgl3:v2CombatFollowupSmoke :android:assembleDebug
./gradlew :domain:test --tests '*V2CombatFollowupTest'
./gradlew :lwjgl3:boarSpearWolfClashSmoke --args=-4026542528460249369
```

Последняя команда — ручной playtest. Последовательность G10 приведена в tasks.md. Автоматический replay использует ту же последовательность через UI. APK находится в `android/build/outputs/apk/debug/android-debug.apk` (SHA-256 `cb025b127a7bc83633c6b9419db7a2740b9be21077e8a4f92a6a98b1cfd948a2`).

Android runtime, touch и поворот экрана остаются непроверенными на устройстве. ADB показал пустой список устройств. Запуск Medium_Phone с `-read-only -no-snapshot -no-window -gpu swiftshader_indirect -accel off` завершился ошибкой `No initial system image for this configuration!`. Сборка APK прошла, pointer и изменение размеров окна проверены на Desktop.

## OpenSpec

Использована CLI **1.17.0**. Команды:

```sh
openspec --version
openspec validate boar-spear-wolf-clash --strict --no-interactive
openspec validate v2-melee-interruptions-log --strict --no-interactive
openspec validate --all --strict --no-interactive --json
git diff --check
```

Оба активных change проходят strict без issues. Все три changes валидны. Полная проверка — 6 passed / 9 failed. JSON issues идентичны результату согласованного planning PR #66: прежние предупреждения о длине требований в девяти main specs. Main specs не изменялись. `git diff --check` проходит.

P3/P4 остаются в backlog. Sync/archive и игровая приёмка владельца выполняются после review implementation PR и ручной игры.
