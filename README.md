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

Подключите устройство с Android 17+ или запустите эмулятор. APK версии 0.1.0 с `versionCode=1` устанавливается и запускается так.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n io.github.welel.fintracker/.MainActivity
```

## Автоматические проверки

```sh
./gradlew spotlessApply
./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest
```

Для smoke-теста используйте один подключённый эмулятор API 37. Для Linux x86_64 с доступом к KVM создайте AVD следующими командами. На ARM используйте образ `arm64-v8a`.

```sh
sdkmanager "emulator" "system-images;android-37.0;google_apis;x86_64"
echo no | avdmanager create avd --name fin37 \
  --package "system-images;android-37.0;google_apis;x86_64" --device pixel_6
emulator -avd fin37 -no-snapshot &
adb wait-for-device
adb shell getprop ro.build.version.sdk
```

После загрузки и разблокировки экрана выполните `./gradlew :app:connectedDebugAndroidTest`.

В GitHub Actions выполняются чистая сборка, Spotless, Android Lint и JVM unit-тесты. Workflow публикует `debug-apk-<SHA>` и `android-reports-<SHA>`. [Запуск smoke в CI](https://github.com/welel/fin-tracker/issues/44) запланирован отдельно.

- [Соглашения разработки](docs/development.md)
- [Стек Android и проверки первой сборки](docs/decisions/0001-android-stack.md)
- [Исследование Android-приложения](docs/source/README.md)
