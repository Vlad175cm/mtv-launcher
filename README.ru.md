# MTV Launcher

[English](README.md) | **Русский**

Строго чёрно-белый лаунчер для **Xiaomi Mi TV Stick 1080p (MDZ-24-AA / `MiTV-AESP0`)** — Android 9, ARMv7, Mali-G31.
Без библиотек, без настроек, без обоев: один `Canvas`, крупные часы, прямоугольные плитки приложений.

Сделан под слабые ТВ-приставки, где штатный лаунчер тормозит.

![screenshot](docs/screenshot.png)

## Что умеет

- Крупные часы `ЧЧ:MM` по центру сверху, дата `ДД.ММ.ГГГГ` под ними.
- Ряд плиток от края до края, иконки монохромные и векторные (белая рамка + белый глиф).
- Названий приложений на экране нет.
- Фокус — белая полоска под плиткой; плитка чуть увеличивается.
- Быстрые анимации: появление со стаггером, переход фокуса, плавная прокрутка.
- Шестерёнка в правом верхнем углу открывает системные настройки.
- Список приложений собирается автоматически (`LEANBACK_LAUNCHER`, при отсутствии — `LAUNCHER`).
  Другие лаунчеры и сам себя из списка исключает.
- Back не закрывает лаунчер (он же Home).

## Проверенное устройство

| | |
|---|---|
| Устройство | Xiaomi Mi TV Stick 1080p |
| Модель | MDZ-24-AA |
| Кодовое имя | `MiTV-AESP0` |
| ОС | Android 9 (API 28) |
| CPU/GPU | ARMv7, Mali-G31 |

Должно работать на любом Android TV 5.0+, но вёрстка и безопасные поля подогнаны под 1080p с учётом overscan.

## Требования

- Android 5.0+ (target SDK 28, проверено на устройстве выше).
- Для сборки: JDK 11+ (проверено на 21) и Android SDK с:
  - `platforms;android-28`
  - `build-tools;35.0.0` — важно: `d8` из build-tools 34 падает на классах, собранных JDK 21
  - `platform-tools` (для установки)

## Сборка

```bash
git clone https://github.com/Vlad175cm/mtv-launcher.git
cd mtv-launcher

export JAVA_HOME=$HOME/.local/opt/jdk-21   # или свой JDK
export ANDROID_SDK=$HOME/android-sdk       # путь к Android SDK

./build.sh
```

На выходе — `launcher.apk` (~21 КБ). Скрипт собирает APK без Gradle:
`aapt2 → javac → d8 → zipalign → apksigner` и создаёт локальный `debug.keystore` при первом запуске.

Установка пакетов SDK:

```bash
sdkmanager --sdk_root=$HOME/android-sdk "platform-tools" "platforms;android-28" "build-tools;35.0.0"
```

## Установка

Включи отладку по ADB на стике и подключись по Wi-Fi:

```bash
adb connect 192.168.0.106:5555
adb install -r launcher.apk

# назначить домашним экраном
adb shell cmd package set-home-activity tv.min.launcher/.MainActivity
```

Проверить, какая activity обрабатывает Home:

```bash
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Вернуть штатный лаунчер:

```bash
adb shell cmd package set-home-activity com.google.android.tvlauncher/.MainActivity
# если он отключён:
adb shell pm enable com.google.android.tvlauncher
```

Удалить:

```bash
adb uninstall tv.min.launcher
```

Готовый APK лежит в [последнем релизе](https://github.com/Vlad175cm/mtv-launcher/releases).

## Подготовка устройства (кратко)

1. Включи на стике **Для разработчиков → Отладка по USB**, запомни IP.
2. `adb connect <ip>:5555`, подтверди запрос RSA на телевизоре.
3. Установи лаунчер и назначь его Home (команды выше).
4. По желанию — ускорить анимации системы:

```bash
adb shell settings put global window_animation_scale 0.5
adb shell settings put global transition_animation_scale 0.5
adb shell settings put global animator_duration_scale 0.5
```

Всё обратимо, root не нужен.

## Настройка внешнего вида

Все размеры считаются от высоты экрана, поэтому вёрстка масштабируется между 720p и 1080p.
Параметры — в `LauncherView.layoutMetrics()`:

| Параметр | Что задаёт |
|---|---|
| `sidePad = w * 0.043f` | безопасные поля (overscan на ТВ) |
| `MAX_COLS = 5` | максимум плиток в ряду |
| `iconW / iconH` | размер и вытянутость плитки |
| `pClock.setTextSize(h * 0.190f)` | размер часов |
| `pDate.setTextSize(h * 0.0285f)` | размер даты |
| `focusAnim.setDuration(200)` | скорость анимации фокуса |

### Иконки

Иконки рисуются в `drawGlyph()`:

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

Используются только `#000000` и `#FFFFFF`. Никаких скруглений — всё рисуется прямоугольниками.

## Как это устроено

Один `View` рисует всё на `Canvas`: часы, дату, шестерёнку и плитки.
Никаких `RecyclerView`, фрагментов и сторонних зависимостей — отсюда 21 КБ и
стабильные ~5 мс на кадр на Mali-G31 (0% jank, 0 пропущенных vsync).

- Список приложений и иконки грузятся в фоновом потоке и кэшируются.
- Анимации — `ValueAnimator` + `DecelerateInterpolator`, интерполяция от текущего значения.
- Прокрутка появляется сама, если рядов больше, чем влезает в экран.
- Часы обновляются раз в минуту, на границе минуты, а не каждый кадр.

## Структура проекта

```
.
├── app/src/main/
│   ├── AndroidManifest.xml            # HOME + LEANBACK_LAUNCHER
│   ├── java/tv/min/launcher/
│   │   └── MainActivity.java          # весь лаунчер (~600 строк)
│   └── res/                           # тема, строки, иконка приложения
└── build.sh                           # сборка без Gradle
```

## Ограничения

- Нет настройки порядка и скрытия приложений — строго по алфавиту.
- Нет виджетов, погоды и обоев (осознанно: они стоят FPS на слабом GPU).
- Иконки монохромные по дизайну; оригинальные цветные логотипы не используются.
- `debug.keystore` создаётся локально и в репозиторий не попадает.

## Лицензия

[MIT](LICENSE) © 2026 Vlad175cm

Проект не связан с Xiaomi, не одобрен и не спонсируется ею.
«Mi TV Stick» — товарный знак соответствующих правообладателей.

Нашёл баг или хочешь изменение? Открой [issue](https://github.com/Vlad175cm/mtv-launcher/issues).
