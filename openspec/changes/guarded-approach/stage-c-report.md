# Этап C — интеграционная проверка

## Соответствие delta-spec

В v2 допустимый пеший вход в сектор готовой рогатины выбирает один из трёх исходов одним indexed RNG sample. Удержание оставляет волка на исходной клетке, сохраняет стойку и назначает 6q recovery. Проход с ранением и прорыв помещают волка вплотную, снимают стойку и назначают 2q recovery; урон получает соответственно волк или охотник. Контакт публикует один пакет и возвращает управление свободному охотнику без дополнительного укуса. Базовое навязанное recovery хранится в профиле источника; domain-тест с 9q проверяет зависимость фактического deadline от профиля. Окно MOVE 2q → ATTACK 4q после удержания и совпадающие deadlines проверены в этапе A.

Presentation показывает подход, паузу с impact и результатом в тактическом HUD, затем отдёргивание либо занятие соседней клетки. Журнал, COMPACT, TRACE, временная шкала и playback используют опубликованные факты. На просмотренных кадрах контакта и реакции всех трёх вариантов результат читается без раскрытия до контакта. Ввод возвращается после playback, включая сохранённую стойку. Боковой вход вне сектора возвращает решение до укуса.

Веса 60/30/10 и recovery 6/2/2q — пробный баланс из delta-spec; балансировка и AI волка не выполнялись. Старые таблицы исходов, прыжки, P3/P4 и обычные укусы в production-коде этим проходом не менялись.

## Выполненные проверки

- `./gradlew :domain:test :core:test :core:classes :lwjgl3:classes` — успешно; 303 domain-теста и 107 core-тестов, ошибок и пропусков нет.
- `./gradlew :lwjgl3:boarSpearWolfClashSmoke --args='guarded-approach --guarded-once --trace-dir=/tmp/guarded-approach-final --log=compact'` — `GUARDED_APPROACH_SMOKE_OK`. Три исхода и боковой вход: q2, HP 6/4, 6/3, 5/4, 6/4; позиции W=(2,0), (1,0), (1,0), (1,0); cursor 1, 1, 1, 0. Проверены кадры подхода, impact и реакции, сохранение дистанции при удержании и отсутствие `BITE` в пакете.
- `./gradlew :lwjgl3:spearWolfV2Smoke` — `BOAR_SPEAR_WOLF_CLASH_SMOKE_OK`: прыжки, укусы, P3, терминалы и resize. Исторический диагональный `FLANK` теперь заканчивается `APPROACH_HELD` на q2 внутри сектора: W=(2,1), HP 6/4, стойка сохранена, recovery 6q, cursor 1, `BITE` отсутствует. Это согласованное изменение, проверка fixture обновлена без ослабления остальных ожиданий.
- `./gradlew :lwjgl3:v2CombatFollowupSmoke` — `V2_FOLLOWUP_TRACE_OK`, `V2_FOLLOWUP_SMOKE_OK`, `V2_P5_SMOKE_OK`. Для G10 ранний возврат на q29 сдвигает последующий префикс к q40, HP 3/3, W=(−5,−2), cursor 2. Проверки TURN, directed BRACE, порядка, терминала, P4, WAIT, журнала и input gate пройдены; исторический TRACE не менялся.
- `./gradlew :lwjgl3:p4InterceptSmoke` — `P4_INTERCEPT_SMOKE_OK`, все три исхода, терминалы, pause/step, resize и gate.
- `./gradlew :lwjgl3:combatPlaytestObservabilitySmoke` — `COMBAT_PLAYTEST_OBSERVABILITY_SMOKE_OK`, P6 журнал, TRACE, шкала, playback и layout.
- `./gradlew :lwjgl3:boarSpearWolfClashSmoke --args='p3-sides'` — `P3_SIDE_EVIDENCE_OK north/south`.
- `git diff --check` — успешно.

На Wayland `setWindowedMode` вызывал вложенный `render` в старых Desktop launchers. Защита переключения сценариев устранила сбои smoke, включая один нативный `SIGABRT`; боевые правила не затронуты. Оставшиеся сообщения `GLFW_FEATURE_UNAVAILABLE` о позиции окна не нарушили проверки. P4 smoke перезаписал отслеживаемые PNG; они восстановлены из Git. Временные кадры визуального осмотра удалены. Новые evidence не добавлены. Android не запускался.

## Ручной просмотр

Из корня проекта: `./gradlew :lwjgl3:boarSpearWolfClashSmoke --args='guarded-approach --log=compact'`. Клавиши `1`/`2`/`3` выбирают исходы, `4` — боковой вход, `R` повторяет вариант; «Ждать» нажимается дважды для preview и подтверждения. Проверены видимые контакт и реакция каждого исхода, HP, стойка и recovery в HUD/шкале. Отдельная графическая полировка и проверка Android вне scope.
