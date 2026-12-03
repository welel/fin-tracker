# M07-01 · Темы приложения

Зависимость #36 закрыта после прохождения шести шагов на интеграционной сборке `7a8a1a3`. За основу взята `main` с этим коммитом. [Протокол приёмки M06](https://github.com/welel/fin-tracker/issues/36)

## Проверка установленного референса

3 декабря 2026 года, Android 17 (API 37), Windows AVD `Medium_Phone_API_37.0`, 1080 × 2400, English (US), портрет. Пакет `ru.innim.my_finance`, версия 1.16.0+4249_gp. Для проверки использована временная сессия AVD без сохранения снимка. На Home баланс 0 RUB, в форме синтетический расход 12 RUB с категорией Health. Каждый черновик закрыт через предупреждение о несохранённых изменениях.

В Settings пункты идут в порядке `Personalization`, `Appearance`, `Advanced customization`. Версия находится внизу. В Appearance сначала отображается `Language` со значением `English`, затем `Select theme` и блок `App icon`. Список тем открывается под строкой `Select theme`. [Settings](reference/settings.webp) · [Appearance](reference/appearance.webp) · [Список тем](reference/theme-picker.webp)

| Пункт | Наблюдение | Снимки |
| --- | --- | --- |
| Default | Следует системной теме Android. На Android в светлом режиме совпадает с Light theme, в тёмном режиме — с Dark theme. | [Home](reference/default-home.webp) · [Форма](reference/default-form.webp) · [Предупреждение](reference/default-dialog.webp) · [Appearance при тёмном Android](reference/appearance-default-system-dark.webp) |
| Light theme | Зелёная шапка, светлый фон, жёлтая основная кнопка, светлый диалог. | [Appearance](reference/appearance-light.webp) · [Home](reference/light-home.webp) · [Форма](reference/light-form.webp) · [Предупреждение](reference/light-dialog.webp) |
| Dark theme | Тёмно-зелёная шапка, тёмные поверхности, светлый текст, жёлтая основная кнопка. | [Appearance](reference/appearance-dark.webp) · [Home](reference/dark-home.webp) · [Форма](reference/dark-form.webp) · [Предупреждение](reference/dark-dialog.webp) |

## Реализация

- Добавить Appearance между Personalization и Advanced customization, разместить строку `App icon` под настройкой темы и строку версии внизу Settings.
- Хранить выбор в Room и применять палитру на уровне приложения. Для Default использовать текущий ночной режим Android. Добавить настройку в миграции с версии 17 на 18.
- Проверить выбор тем, суммы, выделение вкладки и категории, пустой экран, предупреждение и доступность формы при увеличенном шрифте. Проверить сохранение выбора и данных при новом запуске.

Интеграционный прогон выполняется по [M07 E2E](https://github.com/welel/fin-tracker/issues/41).
