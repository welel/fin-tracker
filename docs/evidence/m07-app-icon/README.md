# M07-02 · Выбор значка приложения

Задача #37 закрыта. Ветка начата от `main` с объединённым PR #85 (`c64dec7`). [Темы приложения](https://github.com/welel/fin-tracker/pull/85)

## Установленный референс

3 декабря 2026 года, Android 17 (API 37), Windows AVD `Medium_Phone_API_37.0`, 1080 × 2400, English (US), портрет. Пакет `ru.innim.my_finance`, версия 1.16.0+4249_gp, пустой журнал. Использована временная сессия AVD в режиме чтения.

Исходный Settings показывает вход в Appearance, а на экране приветствия видна исходная пиктограмма. [Settings](https://github.com/welel/fin-tracker/blob/f5131a8542802c48fd42bea1fe0de8b145cd65df/docs/source/screenshots/settings.webp) · [Приветствие](https://github.com/welel/fin-tracker/blob/f5131a8542802c48fd42bea1fe0de8b145cd65df/docs/source/screenshots/investigation/r06/01-welcome.webp)

Под `Language` и `Select theme` находится `App icon`. Четыре пиктограммы в одном ряду, без видимых подписей. Активная обведена рамкой. Нажатие на другую пиктограмму открывает подтверждение с кнопками `CANCEL` и `OK` и предупреждением о повторном запуске. [Appearance](reference/appearance.webp) · [Подтверждение](reference/confirm.webp) · [Новый выбор](reference/selected.webp)

После подтверждения второй пиктограммы Android показал один launcher-компонент пакета. Значок добавили из списка приложений на рабочий стол. Нажатие на него снова открыло приложение. [Рабочий стол](reference/desktop.webp)

## Реализация fin-tracker

- Разместить четыре собственных адаптивных значка под `Select theme`. У каждого есть подпись для TalkBack, у активного есть рамка и признак выбора.
- После подтверждения атомарно переключить launcher-компоненты и закрыть текущую задачу Android. Состояние компонентов хранит Android. У альтернативных входов есть постоянно включённая целевая активность с той же реализацией, базой и настройкой темы, что у Default.
- Проверить каждый launcher-компонент, отмену, повторный выбор, запуск с сохранённой темой и балансом и возврат Default. Сценарий с рабочим столом на общей сборке входит в [M07 E2E](https://github.com/welel/fin-tracker/issues/41).
