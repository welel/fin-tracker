# Соглашения разработки fin-tracker

## Старт задачи

1. Прочитай описание issue и критерии. Для зависимости проверь статус и связанный PR. Открой комментарии и референсы, когда они уточняют требование. [Порядок работ](https://github.com/welel/fin-tracker/issues/1)
2. Выбери точку входа по карте ниже. Сначала найди определения через `rg -n` в нужном пакете, затем прочитай связанную функцию и её ближайших вызывающих или один похожий тест. Расширяй поиск, когда появился конкретный вопрос. Например, для фильтров истории начни с `TransactionsRoute` и `TransactionSelections`.
3. Открывай разделы руководства по теме задачи и используй уже прочитанные фрагменты. Для Git начни с `git status --short --branch` и `git diff --stat`, затем смотри diff нужного файла. Длинные логи сохраняй в файл. В контекст выводи итог и строки вокруг ошибки.

## Карта проекта

Основной Kotlin-код находится в `app/src/main/java/io/github/welel/fintracker`.

| Задача | Где начать |
| --- | --- |
| Запуск, маршрут, системный Back | `MainActivity.kt` и `LedgerNavigation.kt`. В большом графе ищи имя маршрута или экрана. |
| Форма и история операций | `feature/transactions`. `TransactionScreen` и `TransactionViewModel` отвечают за форму, `TransactionsDestination.kt` и `TransactionsScreen.kt` — за вход в историю и список. |
| Home, счета, категории, настройки | Соответственно `feature/home`, `feature/accounts`, `feature/categories`, `feature/settings`. |
| Публичные котировки и оценка | `data/rates` для источника и кэша, `domain/ExchangeRates.kt` для пересчёта. Основные точки входа — `HomeRoute.kt`, `AccountsScreen.kt`, `BalanceCurrencySheets.kt` и `TransactionsDestination.kt`. [Тестовые котировки](../README.md#фиксированные-курсы-для-ручной-проверки) |
| Деньги, даты, фильтры | `domain`. Начни с `Money.kt` для сумм и `DateRange.kt` для периодов. Фильтры истории описаны в `TransactionSelections.kt`, фильтр Home — в `CategorySummary.kt`. |
| Запись данных, запрос, миграция | `data/TrackerRepository.kt` задаёт границы операций. `data/TrackerDatabase.kt` содержит Room, DAO и миграции. Снимки схем лежат в `app/schemas`. |
| UI-строка или существующая проверка | `app/src/main/res/values/strings.xml`, `app/src/test` для JVM, `app/src/androidTest` для Compose и Room на Android. |

При изменении границ ответственности обнови соответствующую строку карты в том же PR.

## Ветка и PR

Одна issue — одна ветка `<тип>/<номер-issue>-<тема>`, например `feat/21-transaction-tags`. Типы `feat`, `fix`, `test`, `docs` и `research`, тема строчными буквами на английском. После слияния зависимости начни от актуальной `main`. Пока ветка зависимости открыта, используй её как базу PR, затем проверь diff относительно `main`.

Один коммит — одна цель. В заголовке PR укажи код задачи и результат. В описании укажи, что изменилось для пользователя, команды, результаты проверок и ссылки на CI и APK нужного SHA. Для закрытия issue используй `Closes #N`. Скриншоты необязательны.

Для ожидания CI запусти `gh run watch <run-id> --compact --exit-status --interval 30` один раз. При сбое смотри лог упавшей проверки через `gh run view <run-id> --log-failed`.

## Стек и правила кода

Один модуль `:app`, Android SDK 37 для `minSdk`, `compileSdk` и `targetSdk`, JDK и JVM target 17. UI на Material 3 и Navigation Compose, данные на Room с KSP. Compose Compiler согласовывай с Kotlin. Espresso 3.7 использует публичный API ввода Android 17. [Версии зависимостей](../gradle/libs.versions.toml) · [Gradle Wrapper](../gradle/wrapper/gradle-wrapper.properties) · [Конфигурация приложения](../app/build.gradle.kts)

- Четыре пробела и ktfmt Kotlinlang через Spotless. Пакеты и ресурсы строчными. Типы и Composable в PascalCase, функции и свойства в lowerCamelCase, константы в UPPER_SNAKE_CASE, ресурсы в snake_case. Имена показывают смысл и единицу, например `amountMinor`.
- Экран получает неизменяемое состояние и обработчики действий. ViewModel публикует состояние через `StateFlow`, Compose подписывается через `collectAsStateWithLifecycle`. Ввод суммы храни строкой до подтверждения. Малый черновик и ID сохраняй через `SavedStateHandle`, локальное состояние компонента через `rememberSaveable`.
- В маршруте редактирования передавай ID и загружай актуальную запись из репозитория. В формах проверяй порядок Back при открытой клавиатуре и выходе из изменённого черновика. Видимый текст и подписи иконок бери из английских ресурсов. У декоративной иконки рядом с текстом используй `contentDescription = null`.
- Правила денег, балансов и периодов держи в `domain` на чистом Kotlin. UI наблюдает локальную БД. Репозиторий задаёт атомарность записи, включая обе стороны перевода и завершение мастера с созданием первого счёта. Настройки храни в Room. Подменяемые зависимости передавай через конструкторы. Добавляй слой при появлении первого потребителя.

## Деньги, даты и миграции

- Сумма хранится как код валюты и `Long` в минимальных единицах. RUB, EUR и USD используют 2 знака, USDT использует 6. Разбирай ввод через `BigDecimal` после нормализации разделителя, проверяй точность через `UNNECESSARY` и диапазон через `longValueExact`. При суммировании контролируй переполнение. Обе введённые суммы валютного перевода сохраняй отдельно.
- Дата операции — `LocalDate`, в SQLite хранится `epochDay`. Граница календарного периода начинается в первый день и заканчивается перед первым днём следующего периода. Для `DateRange.endInclusive` используй последний включённый день. Сегодня вычисляй через переданные `Clock` и `ZoneId`. В тестах используй `Clock.fixed` и явную зону, в том числе для сценария у полуночи.
- Храни последний успешный снимок котировок целиком с исходными десятичными строками и `Instant` в UTC до миллисекунд. Умножай до деления и округляй `HALF_UP` один раз на целевой шкале при показе. Смена формата влияет только на отображение. Подменяй источник в тестах. Для HTTP в M05 предусмотрены `HttpsURLConnection` с тайм-аутами и `JSONObject` вне главного потока. [Курсы и кэш](https://github.com/welel/fin-tracker/issues/26) · [Точность отображения](https://github.com/welel/fin-tracker/issues/30)
- При изменении Room сохраняй экспортированную схему в Git. Проверь открытие старой файловой базы, ID и связи, суммы и число строк после миграции и повторного открытия. При ошибке открытия сохрани базу и верни ошибку. Для атомарных изменений проверь откат при ошибке одной из записей.

## Проверки

Перед PR запусти проверки по задаче через wrapper. Сборка APK — `./gradlew :app:assembleDebug`. Форматирование и локальные проверки:

```sh
./gradlew spotlessApply
./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest
```

CI из чистой копии собирает APK, запускает Spotless, lint и JVM-тесты, публикует APK и отчёты для SHA. Ручной E2E майлстоуна выполняется отдельно на интеграционном APK.

## Локальный Android-эмулятор

Один раз создай профиль `fin-checks-api37` с Android SDK Command-line Tools 22.0, JDK 17 и аппаратным ускорением. На ARM замени `x86_64` на `arm64-v8a`.

```sh
export ANDROID_HOME="$HOME/Android/Sdk"
sdk_tools="$ANDROID_HOME/cmdline-tools/22.0/bin"
image='system-images;android-37.0;google_apis;x86_64'
"$sdk_tools/sdkmanager" "platform-tools" "emulator" "platforms;android-37.0" "build-tools;36.0.0" "$image"
printf 'no\n' | "$sdk_tools/avdmanager" create avd --name fin-checks-api37 --package "$image" --device pixel_2
```

Скрипт проверяет `target=android-37.0` до сборки. Для старого `target=android-0` перенеси `fin-checks-api37.ini` и `fin-checks-api37.avd` из каталога AVD (обычно `~/.android/avd`) в резервную папку и создай профиль заново.

Освободи порт 5556 и отключи другие устройства от `adb`. Без аргумента запускается весь набор. Для выбора классов передай полные имена через запятую.

```sh
tools/test-android.sh io.github.welel.fintracker.TransactionActionsTest
```

На WSL с доступом через `sudo` запусти `sudo -n -u "$(id -un)" -g kvm tools/test-android.sh` с тем же фильтром. Скрипт собирает оба APK, запускает отдельный AVD (2 vCPU, 4 ГБ RAM, 720×1600 при 320 dpi, авиарежим), очищает данные приложения на нём и останавливает эмулятор после проверки. Итог и пути к отчёту и логам выводятся в терминал.

## Публикация Android-релиза

После явного запроса на выпуск используй [релизный скилл](../.agents/skills/fin-tracker-release/SKILL.md). Приложение предлагает последний стабильный выпуск через GitHub Releases. Интервал проверки во время работы — 6 часов. `Later` откладывает предложение той же версии на 24 часа. Для обновления с сохранением данных Android требует тот же пакет и сертификат подписи.

Для подписи используй постоянный ключ с alias `fin-tracker` и храни зашифрованную резервную копию. GitHub Actions читает `FIN_TRACKER_KEYSTORE_BASE64`, `FIN_TRACKER_STORE_PASSWORD` и `FIN_TRACKER_KEY_PASSWORD`. Увеличь `finTrackerVersionCode`, обнови `finTrackerVersionName` в `gradle.properties`, после слияния поставь и отправь тег `v<versionName>`. Workflow сверяет код и сертификат, подписывает APK и публикует `fin-tracker.apk` и `fin-tracker-update.json`. При прерванной загрузке повтори workflow того же тега.

Проверяй обновление с предыдущего стабильного APK на новом, сверяя версию, счета, остатки, операции и настройки.
