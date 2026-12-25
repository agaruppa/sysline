[English](README.md) | Русский

<p align="center">
  <img src="res/mipmap-xxhdpi/ic_launcher.png" width="96" height="96" alt="Иконка SysLine" />
</p>

<h1 align="center">SysLine</h1>

<p align="center">
  Крошечный виджет на главный экран с живыми системными цифрами — память, накопитель, процессор, батарея, аптайм, трафик<br />
  <sub>Шесть встроенных шрифтов · без Gradle, без AndroidX, без зависимостей, без разрешений</sub>
</p>

<p align="center">
  <a href="https://github.com/agaruppa/sysline/releases/latest"><img src="https://img.shields.io/github/v/release/agaruppa/sysline?label=Release&color=111111" alt="Последний релиз" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue.svg" alt="Лицензия: GPL-3.0" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0+" />
</p>

> **Не в официальном каталоге F-Droid**
>
> Приложения бесплатные, сделаны не для заработка — я просто хотел ими поделиться. В официальный каталог F-Droid они не попали: там требуют минимум полгода публичной разработки, а в эти игры я не играю. Подавать туда снова не буду. Приложения распространяются только из моего репозитория: кто хочет — ставит оттуда, кому не подходит — проходит мимо.
>
> Репозиторий: https://agaruppa.github.io/fdroid/

Крошечный виджет на главный экран: несколько строк с живыми системными числами — оперативная
память, свободная память, накопитель, загрузка и частота процессора, батарея, аптайм, следующий
будильник, трафик — тем шрифтом и с тем выравниванием, которые вам нравятся. Ни Gradle, ни
AndroidX, ни зависимостей, ни разрешений.

- Пакет: `com.minis.sysline`
- Версия: 4.1 (versionCode 5)
- Минимальный Android: 8.0 (API 26), targetSdk 34
- Лицензия: GPL-3.0-only
- Размер: ~1,3 МБ (шесть встроенных шрифтов)

![Виджет SysLine на главном экране](docs/screenshot-home.png)

## Что он умеет

Виджет — это компактный текстовый блок (по умолчанию 250×56 dp, размер изменяется). Каждая
строка — одно поле, которое можно включить или выключить, нажав на него в настройках:

| Группа | Поля |
|---|---|
| Память | Занято / всего ОЗУ, свободно ОЗУ, свободно в памяти телефона, свободно на карте памяти |
| Процессор | Загрузка ЦП, частота ЦП |
| Батарея | Уровень заряда, температура батареи |
| Сеть и время | Трафик с момента загрузки (↓/↑), аптайм, текущее время, следующий будильник |

Всё берётся из значений, которые система отдаёт без дополнительных разрешений — приложение
**не запрашивает ни одного разрешения** и не имеет доступа в интернет.

### Экран настроек

- **Что показывать** — сгруппированный список полей с переключателями и живой предпросмотр.
- **Внешний вид** — шрифт (**Inter** по умолчанию; Nunito, Jost, Poppins, Literata,
  Atkinson Hyperlegible), каждая строка в списке выбора показывает собственный шрифт, размер
  текста (12–20 sp), выравнивание (слева / по центру / справа),
  горизонтальный сдвиг (−24…+24 dp, 0 = по умолчанию), тема (системная / светлая / тёмная).
- **По нажатию** — действие одиночного нажатия: обновить значения, открыть настройки или открыть
  выбранное приложение (с выбором приложения и поиском). Двойное нажатие всегда открывает
  настройки; правый край виджета тоже открывает настройки.
- **О программе** — версия, ссылка на исходники, лицензия, атрибуция шрифтов и «Сбросить настройки».

Значения обновляются раз в минуту, пока экран включён.

## Установка

**APK** — возьмите свежий файл на странице [Releases](https://github.com/agaruppa/sysline/releases/latest):

```
https://github.com/agaruppa/sysline/releases/latest
```

На странице релиза указана и контрольная сумма SHA-256.

**F-Droid** — добавьте репозиторий автора (F-Droid → Настройки → Репозитории → +):

```
https://agaruppa.github.io/fdroid/repo
```

Репозиторий подписан ключом с отпечатком SHA-256
`5E:EE:D6:29:49:82:2A:EE:D2:70:74:DF:33:27:EC:41:A0:D9:03:10:59:EF:56:C8:E2:16:B6:88:A7:E1:0D:EF`.
SysLine также отправлен в официальный репозиторий F-Droid.

## Сборка

Gradle не нужен. Сборка — это shell-скрипт вокруг утилит командной строки Android SDK
(`aapt2` → `javac` → `d8` → `zipalign` → `apksigner`):

```sh
SDK=/opt/android-sdk sh build.sh
```

Требования:

- Android SDK с `build-tools` и одной платформой (`android.jar`); скрипт берёт самые новые из
  установленных, либо задайте `BT=` / `PLATFORM=` вручную.
- JDK 11+ (рекомендуется JDK 17). `javac -source 8 -target 8 -bootclasspath android.jar`.
- `zip` в `PATH`.

Скрипт пишет `SysLine-4.1.apk` (без подписи). Чтобы подписать в том же запуске:

```sh
KS=/path/sysline-release.p12 KS_PASS_FILE=/path/.keypass KS_ALIAS=sysline \
  NAME=sysline-4.1.apk sh build.sh
```

Вместо `KS_PASS_FILE` можно задать `KS_PASS` (переменная окружения). Подпись — по схемам APK
Signature Scheme v1 + v2 + v3. Никогда не коммитьте keystore и его пароль — см. `.gitignore`.

Версия 4.0 собрана и подписана с build-tools 37.0.0 / платформой android-37.0 / OpenJDK 21.
Версия 4.1 собрана с build-tools 35.0.0 / платформой android-37.0 / OpenJDK 21.
В исходниках 4.1 иконка приложения — из набора владельца v2: адаптивная (фон сплошной `#13262D`,
слой monochrome для тематических иконок Android 13+) и legacy PNG во всех пяти плотностях.

### Файлы

```
AndroidManifest.xml            манифест (versionCode 5, versionName 4.1, minSdk 26, targetSdk 34)
build.sh                       aapt2 + javac + d8 + zipalign (+ необязательный apksigner)
res/                           разметки, values (en + ru + night), шрифты, провайдер виджета
res/mipmap-anydpi-v26/         адаптивная иконка (фон @color/ic_launcher_background #13262D,
                               foreground и monochrome из набора иконок владельца v2)
res/mipmap-{m,h,xh,xxh,xxxh}dpi/  legacy ic_launcher.png / ic_launcher_round.png (48..192 px)
licenses/                      тексты SIL OFL 1.1 для каждого встроенного шрифта
src/com/minis/sysline/
  Widget.java                  AppWidgetProvider: отрисовка, поля, форматирование, действия по нажатию
  SettingsActivity.java        экран настроек
  M3Slider.java, M3Switch.java, SegmentedControl.java, PrefsOverlay.java, Ui.java
                               небольшие самодельные контролы в духе Material 3 (без AndroidX)
fastlane/metadata/android/     карточка в магазине F-Droid (en-US, ru-RU)
```

## Сертификат подписи

Релизные APK подписаны релизным ключом SysLine (RSA 4096, SHA256withRSA, срок 10000 дней):

```
Certificate DN:      CN=SysLine, OU=agaruppa, O=agaruppa, C=US
Certificate SHA-256: c617a62f787b63f2c9d8608613649d006132b0164a3fc93a64f569ba5f294cff
```

Keystore **не** лежит в этом репозитории. Проверить скачанный APK:

```sh
apksigner verify --print-certs sysline-4.1.apk
```

## История

Версия 4.1 — актуальный источник правды: выбор шрифта переписан вокруг шести встроенных
семейств с Inter по умолчанию, и выбранный шрифт применяется и к виджету, и к самому экрану
настроек. Версия 4.0 была предыдущим релизом. Исходники 1.x–3.x были утеряны; проект
восстановлен декомпиляцией собственного установленного APK автора (jadx), а затем расширен
новым экраном настроек и этой публикацией. APK версии 3.0 были подписаны отладочным ключом,
поэтому переход на релизный ключ выше требует одной переустановки.

## Лицензия

SysLine — свободное программное обеспечение: вы можете распространять его и/или изменять на
условиях GNU General Public License, опубликованной Free Software Foundation, версии 3 или
(по вашему выбору) любой более поздней — см. [LICENSE](LICENSE) (GPL-3.0-only).

## Благодарности

Встроенные шрифты, все под SIL Open Font License 1.1 (см. [OFL.txt](OFL.txt) и файлы по
семействам в [licenses/](licenses/)):

| Шрифт | Copyright | Источник |
|---|---|---|
| **Inter** (по умолчанию) | © 2020 The Inter Project Authors | <https://github.com/rsms/inter> |
| **Nunito** | © 2014 The Nunito Project Authors | <https://github.com/googlefonts/nunito> |
| **Jost** | © 2020 The Jost Project Authors | <https://github.com/indestructible-type/Jost> |
| **Poppins** | © 2020 The Poppins Project Authors | <https://github.com/itfoundry/Poppins> |
| **Literata** | © 2017 The Literata Project Authors | <https://github.com/googlefonts/literata> |
| **Atkinson Hyperlegible** | © 2020 Braille Institute of America, Inc. | <https://www.brailleinstitute.org/freefont> |

Примечание: в Poppins и Atkinson Hyperlegible нет кириллических глифов, поэтому для русского
текста виджета Android подставит системный шрифт. Inter, Nunito, Jost и Literata кириллицу
поддерживают.

Сторонних библиотек нет.
