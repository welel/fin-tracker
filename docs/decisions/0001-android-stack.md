# M01-01. Стек Android-приложения fin-tracker

Исследование от 25 ноября 2026. Цель первого APK — английское приветствие на смартфоне, переход по Start на Home и возврат системным Back. За ним появится форма с незавершённым вводом суммы, клавиатурой и выбором категории. Именно этот путь определяет требования к состоянию и навигации. [Решения владельца](../source/app-owner-answers.md) · [Наблюдения R06](../source/scenarios/r06-first-launch.md) · [Критерии bootstrap](https://github.com/welel/fin-tracker/issues/3)

## Язык реализации

| Критерий | Kotlin | Java |
| --- | --- | --- |
| Экран и ввод | Compose отображает состояние формы и передаёт события владельцу состояния. Корутины позволяют отменять работу при выходе с экрана. | Views/XML, ViewModel и наблюдатели LiveData. Потребуются явные обработчики ввода, обновления списка и снятия подписок на внешние события. |
| Доступность и Back | Семантика стандартных компонентов Compose даёт кнопкам роль и действие. Для сетки категорий нужны названия, признак выбора и порядок обхода. Стек экранов участвует в системном Back. | Стандартные Button/EditText дают платформенные роли, для собственных ячеек нужны подписи и порядок фокуса. FragmentManager ведёт стек и обрабатывает Back. |
| Локальные данные и тесты | JVM, Android SDK, SQLite, десятичная арифметика и часы доступны напрямую. Асинхронные запросы можно выражать через suspend/Flow. | Те же средства транзакций, дат и денег. Для фоновой работы нужны executor и доставка результата владельцу экрана. |

Рекомендация владельцу — Kotlin. Для одной Android-платформы и растущего числа форм он позволяет держать ввод, выбор категории и ошибку в одной модели экрана. Java подходит команде с готовой кодовой базой на Views. В этом репозитории исходников приложения пока нет. [Матрица поддержки языков Google](https://developer.android.com/kotlin/first) · [Направление развития Android UI](https://developer.android.com/develop/ui/compose/first)

**Решение от 26 ноября 2026.** После сравнения Kotlin и Java владелец подтвердил в переписке по #2: «Окей, котлин». Язык приложения и тестов — Kotlin. Версии ниже выбраны исполнителем после согласования. [Соглашения разработки](../development.md)

## Платформа и сборка

| Параметр | Выбор | Основание |
| --- | --- | --- |
| minSdk | 37 | Совпадает с минимальной версией устройства для проверок. Снижение, например до 26, расширило бы установочную базу и сохранило java.time, но потребовало бы второго AVD, проверки нижних границ библиотек, IME, Back и восстановления состояния на обеих версиях. Для M01 владелец требует только Android 17+. |
| compileSdk, targetSdk | 37, 37 | Компилируем против базовых API Android 17 и включаем поведение платформы 17. Верхнюю границу установки не задаём. [Настройка SDK 17](https://developer.android.com/about/versions/17/setup-sdk) |
| AGP, Gradle Wrapper, JVM сборки | 9.2.0, 9.4.1, JDK 17 | Официальная матрица AGP указывает максимум API 37.0, Gradle 9.4.1 и JDK 17. Build Tools 36.0.0 — штатная версия этой связки. Версии AGP и библиотек закрепить в каталоге версий, дистрибутив Gradle и его SHA-256 — в wrapper. [Матрица AGP](https://developer.android.com/build/releases/agp-9-2-0-release-notes) · [Gradle Wrapper](https://docs.gradle.org/9.4.1/userguide/gradle_wrapper.html) |

### Kotlin и зависимости

| Когда подключать | Версии и координаты | Применение |
| --- | --- | --- |
| M01, компиляция | Встроенный в AGP Kotlin 2.2.10, плагин `org.jetbrains.kotlin.plugin.compose` 2.2.10 | Включить `buildFeatures.compose`, задать Java/Kotlin JVM target 17. AGP сам подключает Kotlin. Версию Compose Compiler менять вместе с Kotlin. [POM AGP](https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.2.0/gradle-9.2.0.pom) · [Встроенный Kotlin](https://developer.android.com/build/migrate-to-built-in-kotlin) · [Compose Compiler](https://developer.android.com/develop/ui/compose/compiler) |
| M01, интерфейс | `androidx.activity:activity-compose:1.11.0`, `androidx.navigation:navigation-compose:2.9.5`, `androidx.compose:compose-bom:2025.10.01` | Одна ComponentActivity, setContent, NavHost с маршрутами welcome и home. BOM согласует UI 1.9.4, Material 3 1.4.0 и ui-test-junit4 1.9.4. Импортировать BOM через platform в implementation и androidTestImplementation. Для статических экранов достаточно состояния NavHost. [POM BOM](https://dl.google.com/dl/android/maven2/androidx/compose/compose-bom/2025.10.01/compose-bom-2025.10.01.pom) · [Activity](https://developer.android.com/jetpack/androidx/releases/activity) · [Navigation](https://developer.android.com/jetpack/androidx/releases/navigation) |
| M01, тесты и стиль | JUnit 4.13.2, AndroidX Test Runner 1.7.0 и ext:junit 1.3.0, Compose ui-test-junit4, Android Lint из AGP, Spotless 8.0.0 с ktfmt 0.58 | Указать AndroidJUnitRunner, использовать createAndroidComposeRule для MainActivity. Spotless подключить в корне, настроить ktfmt("0.58").kotlinlangStyle() для исходников .kt и скриптов .gradle.kts, исключить каталоги сборки. [AndroidX Test](https://developer.android.com/jetpack/androidx/releases/test) · [Тестирование Compose](https://developer.android.com/develop/ui/compose/testing) · [Spotless](https://github.com/diffplug/spotless/blob/gradle/8.0.0/plugin-gradle/README.md) · [ktfmt](https://github.com/facebook/ktfmt/releases/tag/v0.58) |
| С первой формой и хранилищем | Lifecycle runtime-compose и viewmodel-compose 2.9.4, Room runtime/compiler/testing 2.8.3, KSP2 2.3.4 | ViewModel переживает смену конфигурации. Room генерирует DAO через KSP. Для экспорта схем применить плагин androidx.room той же версии и задать schemaDirectory, включить JSON в Git. [Lifecycle](https://developer.android.com/jetpack/androidx/releases/lifecycle) · [Room 2.8.3](https://developer.android.com/jetpack/androidx/releases/room#2.8.3) · [KSP](https://github.com/google/ksp/releases/tag/2.3.4) |

Smoke на Android 17 использует `androidx.test.espresso:espresso-core:3.7.0`. Espresso из зависимостей Compose UI Test 1.9.4 обращается к удалённому `InputManager.getInstance`. Версия 3.7.0 получает сервис через публичный API. [Изменения Espresso 3.7.0](https://developer.android.com/jetpack/androidx/releases/test#espresso-3.7.0)

Это закреплённые версии для воспроизводимой сборки. При смене версии проверять всю связку командами bootstrap. Для первого экрана не нужны обработка аннотаций, БД и доступ в интернет.

## Модули, даты и деньги

Один устанавливаемый модуль `:app`, собственный applicationId `io.github.welel.fintracker`, versionCode с последовательным увеличением при выпуске, читаемый versionName. Внутри — пакеты по экранам, `domain` для правил без зависимости от Android, `data` для доступа к диску и сети. Корневой объект приложения передаёт часы, хранилище и источник курсов через конструкторы. В M01 нужны только приветствие и Home. Хранилище подключается с журналом, сеть — с котировками M05.

- Дата проводки — календарная LocalDate, на диске INTEGER epochDay. Для периода строить диапазон от включительного первого дня до исключительного первого дня следующего периода. «Сегодня» вычислять из переданных Clock и ZoneId. Время получения котировки — Instant в UTC с точностью до миллисекунд. В тесте зафиксировать полночь в Europe/Moscow и проверить обе соседние даты. [API времени Java](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/package-summary.html)
- Деньги — пара из кода валюты и целого количества минимальных единиц (SQLite INTEGER, JVM long). Разбирать строку через BigDecimal после нормализации разделителя. При записи проверять шкалу через UNNECESSARY и диапазон через longValueExact; при суммировании контролировать переполнение. RUB/EUR/USD — 2 знака, USDT — 6. Суммы внутри перевода хранить отдельно. Для валютной пары сохранить обе введённые суммы, чтобы правка рыночной котировки не меняла историю. [Денежные правила M05](https://github.com/welel/fin-tracker/issues/25) · [Переводы](https://github.com/welel/fin-tracker/issues/27) · [BigDecimal](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/math/BigDecimal.html)
- Курсы читать из десятичных строк и хранить точный текст. При пересчёте умножить до деления и округлить HALF_UP на целевой шкале один раз при выводе. Переключение десятичного разделителя и округления сохраняет исходные проводки. Для тестов использовать подменяемый источник, который возвращает фиксированный снимок или ошибку. Последний успешный снимок со временем получения записывать целиком. [Кэш и граница 24 ч](https://github.com/welel/fin-tracker/issues/26) · [Правила отображения](https://github.com/welel/fin-tracker/issues/30)

## Хранилище и настройки

Для журнала нужны внешние ключи, запросы по счёту и периоду, транзакции и миграции с сохранением истории. SQLiteOpenHelper даёт эти возможности через SQL и требует вручную поддерживать маппинг строк и проверки схемы. Room добавляет проверку запросов при компиляции и экспорт версий схемы для тестов миграции. В обоих вариантах обе стороны перевода и их правку проводить в одной транзакции. При ошибке миграции сохранить базу и завершить открытие с ошибкой. [SQLiteOpenHelper](https://developer.android.com/reference/android/database/sqlite/SQLiteOpenHelper) · [Room](https://developer.android.com/training/data-storage/room) · [Проверка миграций](https://developer.android.com/reference/androidx/room/testing/MigrationTestHelper)

Для темы и десятичного разделителя подходят отдельная таблица настроек или Preferences DataStore. Таблица переиспользует базу и допускает одну транзакцию с созданием Main при завершении мастера. DataStore даёт асинхронный поток пользовательских предпочтений, но требует отдельного файла и собственной границы транзакции. Выбираем Room для журнала и таблицу настроек в той же базе. Создание Main и отметку о завершении мастера записывать атомарно. Для единственного HTTP-запроса M05 использовать платформенные HttpsURLConnection с тайм-аутами и JSONObject за интерфейсом источника курсов, выполнять запрос вне главного потока. [DataStore](https://developer.android.com/topic/libraries/architecture/datastore)

## Передача в bootstrap

Для локального запуска smoke нужны Android Command-line Tools 22.0, принятые лицензии SDK, ANDROID_HOME и команды sdkmanager, avdmanager, emulator и adb в PATH. Для Gradle установить JAVA_HOME на JDK 17. Пакеты ниже найдены в официальных индексах Google. Команды ниже рассчитаны на Linux x86_64 и отдельный тестовый AVD fin37, который запускается с очисткой данных. Для ARM-хоста выбрать arm64-v8a той же версии образа. [Пакеты SDK](https://dl.google.com/android/repository/repository2-3.xml) · [Образы Google APIs](https://dl.google.com/android/repository/sys-img/google_apis/sys-img2-3.xml)

```sh
set -eu
sdkmanager "platform-tools" "emulator" "platforms;android-37.0" "build-tools;36.0.0"
image='system-images;android-37.0;google_apis;x86_64'
sdkmanager "$image"
echo no | avdmanager create avd --name fin37 --package "$image" --device pixel_6
emulator -accel-check
emulator -avd fin37 -no-window -no-audio -no-snapshot -wipe-data &
# Дожидаемся загрузки эмулятора и проверяем целевой API.
timeout 180 adb wait-for-device
timeout 300 sh -c 'until adb shell getprop sys.boot_completed | grep -q "^1"; do sleep 2; done'
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 37
```

В #3 из чистой копии проверить следующие условия. Приведённые Gradle-команды относятся к проекту, который создаст bootstrap.

| Риск | Проверка | Ожидаемый результат |
| --- | --- | --- |
| Несовместимость JVM, SDK и сборщика | `./gradlew --version`, затем `./gradlew clean :app:assembleDebug` | Gradle 9.4.1, JVM 17, файл `app/build/outputs/apk/debug/app-debug.apk`. |
| Установка и запуск на минимальной версии | Проверить SDK устройства = 37, выполнить `adb install -r app/build/outputs/apk/debug/app-debug.apk` и `adb shell am start -W -n io.github.welel.fintracker/.MainActivity` | Установка возвращает Success, открывается английское приветствие. |
| Стартовое состояние зависит от устройства | `./gradlew :app:testDebugUnitTest` | Локальный JVM-тест подтверждает Welcome как начальный экран. Позднее на этом уровне проверять даты, деньги, переполнение, кэш и ошибки сети с фиксированными входами. |
| Системный Back и доступность Start | `./gradlew :app:connectedDebugAndroidTest` с единственным загруженным AVD | Инструментальный тест находит кнопку по английской подписи, нажимает Start, видит Home, посылает системный Back и снова видит Welcome. |
| Формат исходников расходится между IDE и CI | `./gradlew spotlessCheck`, для исправления локально `./gradlew spotlessApply` | На изменённом отступе проверка падает, после форматирования проходит. |
| Анализатор формально присутствует, но пропускает ошибку | `./gradlew :app:lintDebug`; временно добавить строковый литерал в android:text XML-разметки и сделать HardcodedText ошибкой в конфигурации lint | На временном изменении задача падает с HardcodedText. После удаления примера тот же запуск зелёный. |
| Локальная среда скрывает пропуск файла или зависимость от кэша | GitHub Actions на push в рабочую ветку и pull_request в main, свежий checkout на Linux x86_64 и команды `./gradlew clean :app:assembleDebug`, `./gradlew --continue spotlessCheck :app:lintDebug :app:testDebugUnitTest` | В PR указать SHA, команды и статус сборки, форматирования, анализа и JVM-тестов. Опубликовать debug APK, отчёты lint и JUnit. Инструментальный smoke проходит локально. [Запуск smoke в CI](https://github.com/welel/fin-tracker/issues/44) запланирован отдельно. |

С появлением журнала добавить тесты Room с SQLite на устройстве: успешный перевод, откат при ошибке второй записи, открытие старой файловой БД с проводками, проверка ID, связей, сумм и количества строк после миграции и повторного открытия. На первом экране база ещё не нужна.

Ручная приёмка M01 проводится после интеграции по APK из CI. На чистом профиле API 37 с en-US в портрете сверить подписи и расположение, пройти Welcome → Start → Home → Back, повторить после остановки процесса и запуска с иконки. Записать SHA, версию APK, устройство, дату, зону, фактический результат и снимки. Для следующих форм вручную проверить клавиатуру, крупный шрифт и порядок фокуса TalkBack. [Сценарий E2E M01](https://github.com/welel/fin-tracker/issues/4) · [Команды сборки Android](https://developer.android.com/build/building-cmdline) · [Запуск эмулятора](https://developer.android.com/studio/run/emulator-commandline)
