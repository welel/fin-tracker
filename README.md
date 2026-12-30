# fin-tracker

Приложение для учёта доходов и расходов на Android 17 (API 37) и выше.

Стабильный APK распространяется через [GitHub Releases](https://github.com/welel/fin-tracker/releases/latest). Release-сборка проверяет обновления и предлагает открыть системный установщик. Для подготовки выпуска см. [соглашения разработки](docs/development.md#публикация-android-релиза).

## Резервные копии и перенос данных

В разделе **Settings → Data** можно сохранить учёт в ZIP-архиве с файлом `data.json`, схемой и инструкциями по формату. Для восстановления выберите ZIP или `data.json`. Ранее перенесённые из MoneyManager записи также входят в этот экспорт.

Импорт после подтверждения заменяет текущий учёт целиком. Если в приложении уже есть нужные записи, сначала сохраните экспорт. [Формат архива](app/src/main/assets/ledger-exchange/README.md)

## Сборка и запуск

Установите JDK 17 и Android SDK Command-line Tools 22.0. Укажите `JAVA_HOME` и `ANDROID_HOME`, добавьте `cmdline-tools/22.0/bin` (или путь установки версии 22.0), `platform-tools` и `emulator` из SDK в `PATH`. Команды ниже рассчитаны на Linux. На Windows используйте `gradlew.bat`.

```sh
sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-37.0" "build-tools;36.0.0"
./gradlew --version
./gradlew clean :app:assembleDebug
```

Подключите устройство с Android 17+ или запустите эмулятор. Собранный APK устанавливается и запускается так.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n io.github.welel.fintracker/.MainActivity
```

### Фиксированные курсы для ручной проверки

В debug-сборке можно задать источник и часы снимка. Команды ниже записывают настройки в данные установленного приложения. После записи откройте Home заново, например вернувшись с другого экрана.

```sh
set_exchange_rates() {
    adb shell "run-as io.github.welel.fintracker sh -c 'mkdir -p files && printf \"%s\\n\" \"mode=$1\" \"now=$2\" > files/exchange-rate-fixture.tmp && mv files/exchange-rate-fixture.tmp files/exchange-rate-fixture.properties'"
}

set_exchange_rates first 2026-01-15T12:00:00Z
```

Часы котировок фиксируются на переданном времени в UTC. Режимы:

- `first` — USD = 1, RUB = 90, EUR = 0.9, USDT = 1.01.
- `second` — тот же набор с RUB = 95.
- `offline` — ошибка подключения, работает в том числе в авиарежиме.
- `invalid` — ответ без USDT.

Для пустого кэша возьмите чистую тестовую установку и задайте `offline` до первого открытия Home. Чтобы сохранить набор, выберите `first` и откройте Home. После этого задайте `offline`, `invalid` или `second` со временем `2026-01-16T12:00:00Z` и вернитесь на Home. Перезапуск сохраняет снимок. Для перехода с одного успешного набора на другой сдвиньте часы минимум на 24 часа от времени последнего успешного снимка.

Удаление файла настройки возвращает часы устройства и источник Coinbase. Для обновления снимка продолжает действовать интервал 24 часа.

```sh
adb shell run-as io.github.welel.fintracker rm -f files/exchange-rate-fixture.properties
```

## Автоматические проверки

```sh
./gradlew spotlessApply
./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest
```

Для инструментальных тестов используйте `tools/test-android.sh`. [Настройка локального эмулятора](docs/development.md#локальный-android-эмулятор)

В GitHub Actions выполняются чистая сборка, Spotless, Android Lint и JVM unit-тесты. Workflow публикует `debug-apk-<SHA>` и `android-reports-<SHA>`. [Запуск smoke в CI](https://github.com/welel/fin-tracker/issues/44) запланирован отдельно.

- [Соглашения разработки](docs/development.md)
- [Исследование Android-приложения](docs/source/README.md)
