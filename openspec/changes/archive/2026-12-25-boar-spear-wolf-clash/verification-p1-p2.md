# Проверка P1/P2 после planning PR #64

База — main `9495bd5` с объединённым PR #64; implementation-ветка `feat/v2-p1-p2-combat`, [PR #65](https://github.com/andrewdarvell/horror-hunter-game-app/pull/65). Реализованы только P1/P2. Игровая приёмка владельца ожидается; sync в main specs и archive не выполнялись. P3–P5 остаются в исходном [playtest-followup.md](playtest-followup.md), побайтно совпадающем с коммитом `9399b21`.

## Результат реализации

- Обычный нелетальный укус v2 сохраняет ATTACK, TURN и BREAKOUT на прежних дедлайнах. Урон, recovery, contactGuard и прерывание BRACE сохранены. Смерть явно отменяет будущий эффект; состоявшийся поворот/смещение не откатываются.
- Прорыв повторно проверяет жизнь, полный путь и endpoint после контакта на q2. Успешное смещение не обходит длительность команды или recovery: решение/выход ждут готовности и актуальной проверки безопасности. HP, время, профиль, cursor и релевантный guard сохраняются через exit/re-entry.
- MISS/BLOCKED при сохранённой стойке v2 больше не открывают отдельного решения. Факты сохраняются; автоматический BRACE использует исходный лимит 8q без продления и останавливается на последней реальной отметке, если следующий срок за пределом.
- WAIT доступен только в готовой стойке v2. При далёком будущем дедлайне платит до своей границы решения 8q, не создавая событий волка. Сохраняет позиции, направление, стойку и абсолютные сроки; остатки уменьшаются на elapsed. Без будущих событий отклоняется без времени/RNG. Полный пакет на границе и обязательный recovery имеют прежний приоритет.
- «Ждать» занимает свободное место кнопки «Выставить» в готовой стойке v2, использует прежние preview/confirm, точку публикации и input gate. Ordinary/regression UI не меняется. Повторный BRACE в стойке остаётся отклонённым.

`domain` остаётся чистой Java 8. `core` только отправляет принятую команду и показывает результат; второго боевого состояния, logger в domain, нового RNG и зависимостей нет. Числовые `SpearClashConfig` и `SpearCombatProfile` не менялись.

## JUnit и воспроизведение до исправления

Два regression-теста до правки production-кода упали на ожидаемых признаках: отсутствовал TURN_COMPLETED q2 и прорыв оставлял H=(0,0) вместо (0,−2). Локальный before-log: `/tmp/hhg-p1-before.log`. Прежние совмещённые тесты разделены: TURN/BREAKOUT проверяют P1, BRACE и rollback сохраняют прежние требования.

```sh
./gradlew :domain:test :core:test :core:classes :lwjgl3:classes --console=plain
```

Итог: **264 domain + 70 core тестов**, failures/errors/skipped = 0. JDK 21, исходная совместимость Java 8. Обычная эталонная трасса `TacticalTimelineTraceTest` из 112 строк сохранена; ожидания ordinary/regression и профильные балансные fixtures не переписывались под v2.

| Сценарии | Проверенные признаки |
| --- | --- |
| F01–F02 | TURN 2/4/8q после укуса, исходный дедлайн, facing в фактах, ранний recovery и повторные укусы; сдвиг абсолютного начала +100q |
| F03–F05 | Укус q1/q2 перед смещением, контакт в origin до движения; смерть до эффекта, повторная смерть, сохранение уже завершённого поворота/смещения |
| F06–F08 | Safe exit/угроза, re-entry, HP/часы/guard; recovery за концом breakout, проверка безопасности; позднее тело на пути и статическая стена |
| F09–F11 | BRACE по-прежнему прерывается, обычный HIT #62 сохраняется, летальный HIT предшествует укусу, immutable результаты, свежий preview, atomic rollback после локального ущерба/overflow |
| F12 | Полный seed и префикс команд из tasks, один переход q37→q49, победа q55 |
| F13–F15 | Исходный лимит, контакт ровно на лимите BRACE, блокировка без сброса бюджета, новая SIDE_THREAT и NO_ROUTE |
| F16–F18 | WAIT preview/apply, длительное ожидание без событий, совпадение recovery/нового плана и контакта с границей, отказ вне стойки/regression и без событий, overflow; один log-блок, pause/resize/held input, точные HP и playback |

Новые доменные проверки находятся в `V2CombatFollowupTest`, дополнены прежние `BoarSpearWolfClashTest`; UI и журнал без событий проверяет `SpearClashPointerTest`. Обычная атака и log из #62 сохраняют свои regression-тесты.

F17: BRACE при wolf recovery до q100 останавливается q2; два WAIT дают q10/q18 с elapsed 8q, остатками 90q/82q и пустой timeline волка. Для recovery до q18 на границе обрабатываются конец recovery и новый план с запуском q20/контактом q22. Для recovery до q14 следующий WAIT получает контакт q18 и возвращает управление q20 после hunter recovery. Overflow проверен в достижимом fixture SIDE_THREAT на `Long.MAX_VALUE−4` с будущим планом: непредставимая граница WAIT не публикуется частично.

## Desktop smoke и APK

```sh
./gradlew :lwjgl3:v2CombatFollowupSmoke --console=plain
./gradlew :lwjgl3:combatRhythmSmoke :lwjgl3:tacticalBreakoutSmoke :lwjgl3:creaturePursuitSmoke :lwjgl3:boarSpearWolfClashSmoke :lwjgl3:spearWolfV2Smoke :lwjgl3:v2MeleeSmoke :android:assembleDebug --console=plain
```

Обе команды завершились с exit code 0. Использованы настоящий `FirstScreen`, OpenGL и существующий UI ввода. Прежние smoke подтвердили W/D/C, F1–F8, victory/hunter-only entry, pursuit/LOS, ordinary/regression и v2. `V2MeleeSmoke` сохраняет три HIT, терминальное q16 и HP 0/1.

Новый smoke выводит:

```text
V2_FOLLOWUP_TRACE_OK seed=2831069550922993898 q=55 HP=4/0 commands=14
V2_FOLLOWUP_SMOKE_OK trace/WAIT/log/input-gate/resize q=24 HP=6/3
```

Полный [combat log](verification-p1-p2/combat-example.log) содержит 17 блоков: 14 команд F12 и отдельный BRACE + два WAIT. Для BRACE q37 один блок включает BRACE_READY/LEAP_MISSED q39, WOLF_RECOVERY_ENDED q43, запуск q45, REPELLED q47 и готовность q49. HP q49 — 4/1; BRACE q49 завершает бой q55 с HP 4/0. LOWER_SPEAR и повторной постановки q41 нет. Preview/render не добавляют блоков; ввод во время playback не применяется и не буферизуется.

## Ручная проверка в интерактивных окнах

Отдельно от автоматического smoke выполнены реальные mouse-события X11 и снимки интерактивных окон:

1. `./gradlew :lwjgl3:boarSpearWolfClashSmoke --args=2831069550922993898` — весь F12 с контролем журнала после каждой команды: q8/10/12/14/16/22/25/27/29/33/35/37/49/55. Одно подтверждение BRACE q37 прошло промах до следующего контакта; victory q55, HP 4/0. [Ручной кадр q49](verification-p1-p2/manual-f12-q49.png).
2. `./gradlew :lwjgl3:v2CombatFollowupSmoke --args=manual-wait` — интерактивный fixture с обычными параметрами v2, W=(12,0). BRACE вернул q10 с готовой стойкой и кнопкой «Ждать». Пауза без команды не двигала часы. После физического resize 800×600→480×800 WAIT дал q18, сохранил стойку и подготовку; второй WAIT разрешил контакт q22 и вернул q24 с HP 6/3. [Landscape](verification-p1-p2/manual-wait-landscape.png), [portrait после WAIT](verification-p1-p2/manual-wait-portrait.png).

Автоматические кадры также просмотрены: [F12 q49 portrait](verification-p1-p2/f12-q49-portrait.png), [победа](verification-p1-p2/f12-victory.png), [готовая стойка с WAIT landscape](verification-p1-p2/wait-ready-landscape.png), [после WAIT portrait](verification-p1-p2/wait-ready-portrait.png). HP, клетки и фазовые остатки соответствуют журналу; кнопки и текст помещаются в обоих размерах. Это техническая проверка поведения, а не субъективная игровая приёмка владельца.

## OpenSpec и ограничения

Использована **OpenSpec 1.17.0**, `OPENSPEC_TELEMETRY=0`, CLI `/tmp/hhg-openspec-cli/node_modules/.bin/openspec`:

```sh
openspec validate boar-spear-wolf-clash --strict --no-interactive
openspec validate v2-melee-interruptions-log --strict --no-interactive
openspec validate --all --strict --no-interactive
```

Оба активных change проходят strict без ошибок и warnings. Полная проверка выполнена и по-прежнему даёт **6 passed / 9 failed** из-за прежних warnings `Requirement text is very long (>500 characters)` в неизменённых main specs: creature-detection, creature-patrol, creature-pursuit, tactical-attack, tactical-breakout, tactical-mode-entry, tactical-mode-exit, tactical-movement, world-navigation. Эти же отказы зафиксированы planning PR #64; массовая правка main specs вне P1/P2 не выполнялась. `git diff --check` проходит.

Debug APK собран в `android/build/outputs/apk/debug/android-debug.apk`. `adb devices -l` вернул пустой список. Android runtime, touch и смена ориентации на устройстве **не проверены**; Desktop resize/pointer и успешная сборка APK не выдаются за проверку устройства.

Все 13 технических задач P1/P2 выполнены (46/46 вместе с историческими задачами change). PR #65 содержит реализацию, результаты проверок, журнал и кадры. Дальше владелец отдельно принимает P1/P2 в игре по F12/F16/F17 и оценивает управление. До этой приёмки changes остаются активными, main specs не синхронизируются и archive не выполняется.
