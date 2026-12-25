# P4 — техническая проверка реализации

Implementation PR: [horror-hunter-game-app#73](https://github.com/andrewdarvell/horror-hunter-game-app/pull/73).
План согласован в PR #72. Change остаётся активным до ручной игровой приёмки.

## Воспроизведение

Короткий fixture: H=(0,0), W=(2,0), seed `2831069550922993898`.
`enterTactical` даёт `PREPARING` на q0. Настоящий `MOVE` в (1,0) приводит к
`IN_FLIGHT` на q2; `ATTACK` по (2,0) доступен. На q4 волк касается H в
(1,8;0), отскакивает в (2,0), sample cursor 0 = `0.5584766335706095` даёт
`INTERCEPT_FAILED`, HP 5/4, cursor 1. Занятость атаки до q6 и recovery H до
q8 дают первое решение q8 без повторного `HIT`.

Ручной Desktop selector из корня репозитория:

```bash
./gradlew :lwjgl3:boarSpearWolfClashSmoke --args='p4-intercept --intercept-outcome=failed --log=trace --playback-debug'
```

В окне после входа в tactical нажать клетку (1,0), дождаться завершения
показа `MOVE` (q2), выбрать волка в (2,0) и нажать кнопку атаки. На q4
проверить касание и отскок; кнопками «Пауза» и «Пакет» просмотреть кадры,
изменить размер окна 800×600 → 480×800, дождаться q8. Для остальных исходов
запустить ту же команду с `--intercept-outcome=success` (seed 3, q6) и
`--intercept-outcome=trade` (seed 4, q6). Клавиша `R` сбрасывает fixture.
TRACE сохраняется в `~/.horror-hunter/playtest/traces/`; каталог можно задать
через `--trace-dir=<путь>`.

## F12: первое расхождение с историческим эталоном P3

Исторический файл `../p3-grazed-past-geometry/evidence/f12-p3.trace` не менялся.
Новая доменная трасса — [f12-p4.trace](f12-p4.trace).

| Граница | P3 | P4 |
| --- | --- | --- |
| q29 | H=(4,-4)/4 HP, W=(3,-3)/3 HP, cursor 2, `ATTACK` до q33 | То же начальное состояние |
| q31 | `LEAP_BLOCKED`, HP 4/3, W=(3,-3), cursor 2 | Контакт B≈(3,434314575;-3,434314575), `INTERCEPT_SUCCESS`, HP 4/2, W отскакивает в (3,-3), cursor 3 |
| RNG | На q31 draw нет | sample(cursor 2)=`0.04868819122861501` |
| q33 | Обычный `HIT`, HP 4/2, cursor 2 | `ATTACK_CONSUMED`, второго `HIT` нет, HP 4/2, cursor 3; первое решение q33 |
| Продолжение тех же команд | q47 `REPELLED`, q49 HP 4/1 и W=(4,-4), q59 HP 3/1 и W=(5,-5), cursor 4 | q47 `BROKE_THROUGH`, q51 HP 3/2 и W=(5,-5), q52 обычный укус, q54 HP 2/2 и W=(5,-5), cursor 4 |

Поздний `BROKE_THROUGH` выбран новым sample(cursor 3)=`0.8295561970911194`:
ранний перехват расходует дополнительный draw. AI, стоимость поворота,
таблицы прежних исходов и обычный укус не менялись.

## Автоматические проверки

`./gradlew :lwjgl3:p4InterceptSmoke --offline` прошёл через реальный
`FirstScreen`: три нетерминальных и три терминальных исхода, q0→q2→q4→q6/q8,
log, input gate, pause/step, resize 800×600/480×800. Сохранены
[TRACE UI](intercept-ui.trace) и кадры контакта:
[успех](contact-INTERCEPT_SUCCESS.png),
[взаимное попадание](contact-INTERCEPT_TRADE.png),
[неудача](contact-INTERCEPT_FAILED.png).
Дополнительно сохранены portrait/result и терминальные кадры каждого исхода.

Из восьми Desktop smoke из `tasks.md` через X11 backend успешно прошли:
`combatRhythmSmoke`, `tacticalBreakoutSmoke`, `creaturePursuitSmoke`,
`boarSpearWolfClashSmoke`, `spearWolfV2Smoke`, `v2MeleeSmoke`,
`v2CombatFollowupSmoke`, `combatPlaytestObservabilitySmoke`.
В том же полном прогоне прошли `domain:test`, `core:test`, `core:classes` и
`lwjgl3:classes`; это покрывает регрессию P1/P2/P3/P5/P6 в имеющихся тестах.
Android проверки, включая `assembleDebug` и runtime, пропущены по указанию
владельца. Ручная игровая приёмка владельца ещё не проводилась.

Прежний P4-TIE заменён согласованным дискретным правилом: отрезки маршрута
обрабатываются по порядку, внутри каждого приоритет имеют стена, готовая
рогатина, затем живое тело. Дробные параметры разных контактов не сравниваются;
swept-circle проверки и безопасная точка отскока сохранены. До этого изменения
целевой тест P4-TIE и `:domain:test` проходили. После архитектурного
упрощения и уточнения физической допустимости рогатины прошли оба целевых
класса `LeapInterceptionTest` и `GrazedPastGeometryTest`, затем полный
Desktop набор выше. F12 TRACE, UI TRACE и кадры пересозданы; исторические
traces не менялись.

## OpenSpec

OpenSpec `1.17.0`: strict validation нового и всех остальных активных changes
проходит. `validate --all --strict --no-interactive` на implementation-ветке
и в чистом `main` даёт [одинаковый вывод](openspec-p4.log): 9 давно
невалидных main specs, 51 предупреждение о длине требований, новых ошибок
нет. Сравнение сохранено в [логе main](openspec-main.log).

`openspec/specs/` не синхронизирован, change не архивирован. Игровую приёмку
не отмечать до ручной проверки владельцем.
