# MTV Launcher

Минималистичный лаунчер для Android TV: строго чёрно-белый, без библиотек и без настроек.
Написан под слабые приставки вроде Xiaomi Mi TV Stick (Android 9, Mali-G31).

![screenshot](docs/screenshot.png)

## Что умеет

- Крупные часы `ЧЧ:MM` по центру сверху и дата `ДД.ММ.ГГГГ` под ними.
- Ряд приложений от края до края: прямоугольные плитки с монохромными иконками.
- Иконки рисуются векторно (белая рамка + белый глиф) — ничего не мылится и не весит.
- Названия приложений не показываются.
- Фокус — белая полоска под плиткой; плитка чуть увеличивается.
- Плавные анимации: появление со стаггером, сдвиг фокуса, прокрутка.
- Шестерёнка в правом верхнем углу открывает системные настройки.
- Список приложений подтягивается автоматически (leanback-приложения, при их отсутствии — обычные).
  Другие лаунчеры и сам себя из списка исключает.
- Back не закрывает лаунчер (он же Home).

## Требования

- Android 5.0+ (целевая версия — 9 / API 28, проверено на Mi TV Stick `MiTV-AESP0`).
- Для сборки: JDK 11+ (проверено на 21) и Android SDK с:
  - `platforms;android-28`
  - `build-tools;35.0.0` (важно: d8 из build-tools 34 падает на классах, собранных JDK 21)
  - `platform-tools` (для установки)

## Сборка

```bash
git clone <repo-url> mtv-launcher
cd mtv-launcher

export JAVA_HOME=$HOME/.local/opt/jdk-21      # или свой JDK
export ANDROID_SDK=$HOME/android-sdk          # путь к Android SDK

./build.sh
```

На выходе — `launcher.apk` (~21 КБ). Скрипт собирает APK без Gradle:
`aapt2 → javac → d8 → zipalign → apksigner` и сам создаёт `debug.keystore` при первом запуске.

Установка SDK (если ещё нет):

```bash
sdkmanager --sdk_root=$HOME/android-sdk "platform-tools" "platforms;android-28" "build-tools;35.0.0"
```

## Установка на приставку

ADB по Wi-Fi (на стике включить «Отладка по USB»):

```bash
adb connect 192.168.0.106:5555
adb install -r launcher.apk

# назначить домашним экраном
adb shell cmd package set-home-activity tv.min.launcher/.MainActivity
```

Проверить, что Home ведёт в лаунчер:

```bash
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Вернуть штатный лаунчер:

```bash
adb shell cmd package set-home-activity com.google.android.tvlauncher/.MainActivity
# или, если он отключён:
adb shell pm enable com.google.android.tvlauncher
```

Удалить:

```bash
adb uninstall tv.min.launcher
```

## Настройка внешнего вида

Всё считается от высоты экрана, поэтому одинаково выглядит на 720p и 1080p.
Основные параметры — в `LauncherView.layoutMetrics()`:

| Параметр | Что задаёт |
|---|---|
| `sidePad = w * 0.043f` | безопасные поля по краям (у ТВ бывает overscan) |
| `MAX_COLS = 5` | максимум плиток в ряду |
| `iconW / iconH` | размер и вытянутость плитки |
| `pClock.setTextSize(h * 0.190f)` | размер часов |
| `pDate.setTextSize(h * 0.0285f)` | размер даты |
| `focusAnim.setDuration(200)` | скорость анимации фокуса |

### Иконки

Иконки рисуются в `drawGlyph()`. Сейчас так:

- `*youtube*` → треугольник Play
- `com.vk.tv` → `VK`
- `ru.kinopoisk*` → `К`
- `su.happ*` → `H`
- всё остальное → первая буква названия

Добавить своё приложение:

```java
} else if (pkg.equals("com.example.app")) {
    text = "EX";                       // или своя отрисовка через Canvas
}
```

Цвета — только `#000000` и `#FFFFFF`. Никаких скруглений: всё рисуется прямоугольниками.

## Как это устроено

Один `View`, который целиком рисуется на `Canvas`: часы, дата, шестерёнка и плитки.
Никаких `RecyclerView`, фрагментов и сторонних зависимостей — поэтому 21 КБ и
стабильные ~5 мс на кадр на Mali-G31 (0% jank, 0 пропущенных vsync).

- Список приложений и иконки меток грузятся в фоновом потоке, результат кэшируется.
- Анимации — `ValueAnimator` с `DecelerateInterpolator`, интерполяция «от текущего значения».
- Прокрутка появляется сама, если рядов больше, чем влезает в экран.
- Часы обновляются раз в минуту по будильнику на ближайшую минуту, а не каждый кадр.

## Структура

```
.
├── app/src/main/
│   ├── AndroidManifest.xml            # HOME + LEANBACK_LAUNCHER
│   ├── java/tv/min/launcher/
│   │   └── MainActivity.java          # весь лаунчер (~600 строк)
│   └── res/                           # тема, строки, иконка приложения
└── build.sh                           # сборка без Gradle
```

## Известные ограничения

- Нет настройки порядка и скрытия приложений — список чисто алфавитный.
- Нет виджетов, погоды и обоев (осознанно: они стоят FPS на слабом GPU).
- Иконки монохромные по дизайну; оригинальные цветные логотипы не используются.
- `debug.keystore` создаётся локально и в репозиторий не попадает.
