# fin-tracker

Приложение для учёта доходов и расходов на Android 17 (API 37) и выше.

Стабильный APK распространяется через [GitHub Releases](https://github.com/welel/fin-tracker/releases/latest). Release-сборка проверяет обновления и предлагает открыть системный установщик. Для подготовки выпуска см. [соглашения разработки](docs/development.md#публикация-android-релиза).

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

## Автоматические проверки

```sh
./gradlew spotlessApply
./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest
```

Для инструментальных тестов используйте `tools/test-android.sh`. [Настройка локального эмулятора](docs/development.md#локальный-android-эмулятор)

В GitHub Actions выполняются чистая сборка, Spotless, Android Lint и JVM unit-тесты. Workflow публикует `debug-apk-<SHA>` и `android-reports-<SHA>`. [Запуск smoke в CI](https://github.com/welel/fin-tracker/issues/44) запланирован отдельно.

- [Соглашения разработки](docs/development.md)
- [Исследование Android-приложения](docs/source/README.md)
