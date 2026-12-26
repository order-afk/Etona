# Sideload and test checklist

## 1. Sign the release APK (once per computer)

1. Create the key in the project folder, unless you have it already: the key made under the app's former
   name stays in use, with its file name and alias. It asks for a password:

   ```bash
   keytool -genkeypair -v -keystore sade-tv-release.jks -alias sadetv -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Sade TV"
   ```

2. Copy `keystore.properties.example` to `keystore.properties` and enter that password twice.
3. Back up `sade-tv-release.jks` and the password outside this computer. Without them, an update
   only installs after uninstalling the app, which loses favorites and settings.
4. Build. The result is `app/build/outputs/apk/release/app-release.apk`; if it is called
   `app-release-unsigned.apk`, `keystore.properties` was not found.

   ```bash
   ./gradlew assembleRelease
   ```

Neither file is ever committed (`.gitignore`).

### Signed releases on GitHub (once per repository)

The "Etona Release" workflow signs with the same key. Add these four under Settings > Secrets and
variables > Actions:

| Secret | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | `sade-tv-release.jks` as base64: `base64 < sade-tv-release.jks` |
| `RELEASE_KEYSTORE_PASSWORD` | `storePassword` from `keystore.properties` |
| `RELEASE_KEY_ALIAS` | `keyAlias`, normally `sadetv` |
| `RELEASE_KEY_PASSWORD` | `keyPassword` |

To release, copy the published channel list into the app, so that the first start works even if GitHub
does not answer:

```bash
scripts/sync-channels.sh
```

Commit the change, raise `versionCode` and `versionName` in `app/build.gradle.kts`, merge to `main`, then push
the matching tag (`versionName` 1.3.0 is tag `v1.3.0`) or start the workflow by hand with that tag.
The release holds `Etona-v1.3.0.apk` and its `.sha256`.

## 2. Before testing

- [ ] `https://raw.githubusercontent.com/order-afk/etona-data/main/channels.json` opens in a
      browser and holds the channels you expect. The app fetches it at every start and otherwise uses
      its last download, or the copy inside the APK.
- [ ] The addresses work from Türkiye. Some broadcasters refuse other countries, so GitHub's daily
      check cannot tell. In a copy of `etona-data`:

      ```bash
      python3 scripts/check_streams.py
      ```

## 3. Install

**Tablet:** Settings > About tablet > tap "Build number" 7 times, then Developer options > USB
debugging. Connect by USB and accept the question on the tablet.

**TV box:** Settings > System > About > press OK on the build number 7 times, then Developer options >
USB debugging (or Wireless debugging). Find the IP address in the network settings, and accept the
question on the TV. With Wireless debugging, first run `adb pair` with the address and code it shows.

```bash
adb connect BOX_IP:5555
```

List the devices, then install on each with its name from that list:

```bash
adb devices -l
```

```bash
adb -s DEVICE install -r app/build/outputs/apk/release/app-release.apk
```

`INSTALL_FAILED_UPDATE_INCOMPATIBLE` means a build with another key is installed:
`adb -s DEVICE uninstall app.etona` first (favorites and settings are lost).

**From Sade TV (1.1.0 and older):** Etona is a separate app to Android. It installs next to the old one and
starts with default favorites and settings. Set those up again, then remove the old app:

```bash
adb -s DEVICE uninstall com.orderafk.sadetv
```

## 4. Huawei MatePad T8 (Android 10, no Google services)

- [ ] Installs and starts with no message about Google services.
- [ ] Shows the tablet screen, not the TV screen. All category buttons can be reached.
- [ ] A channel starts, picture and sound stay in sync for 10 minutes.
- [ ] One tap on the picture shows the controls. Previous, next, the channel panel on the right, quality
      (nothing above 720p) and favorite all work.
- [ ] "Görüntü" switches between Sığdır, Doldur and Esnet, and is remembered after closing the app.
- [ ] "Duraklat", wait 2 minutes, "Oynat": the live picture returns, not the old one.
- [ ] "Ses açık" silences only the app. The next channel is silent too, and "Ses kapalı" stays in the corner
      once the buttons hide.
- [ ] Search icon: "cocuk" finds TRT Çocuk from any tab. X empties the field, the icon closes it, and
      the earlier tab is back.
- [ ] Rotate while playing: the picture continues.
- [ ] Home button, then back into the app: the live picture returns.
- [ ] Next morning, without closing the app: "Şu an" shows today's programs within a minute.
- [ ] Wi-Fi off: "Tekrar Dene" appears. Wi-Fi on: playback comes back.
- [ ] Favorites survive closing the app and restarting the tablet.
- [ ] **No trap:** Ayarlar > Arayüz Modu > TV Box. Then with a finger only: tap the right half of the
      picture > Ayarlar > "Otomatik". The tablet screen is back.

### Phones and tablets with a sharper screen

The T8 stays at 720p on purpose. A Full HD phone or a tablet with 3 GB RAM or more gets a higher limit:

- [ ] Kalite shows "Otomatik (Maks. 1080p)" and "1080p" (up to 1440p on sharp tablets with 4 GB or more),
      and never 4K.
- [ ] TRT 1 on "1080p" for one hour: sharp, no stutter, the device does not get hot.
- [ ] On mobile data, "Otomatik" uses less data than on Wi-Fi: it stays at 720p there.
- [ ] Rotate, and Home and back, while 1080p plays: the picture continues.

## 5. Next Start Pro 4K 2nd Gen (Android 12, G10 remote)

- [ ] "Etona" is on the home screen's app row, with its banner.
- [ ] Starts straight into fullscreen: TRT 1 the first time, later the channel watched last, also
      after pulling the power plug.
- [ ] Up / CH+ next and down / CH- previous channel. The bar at the bottom goes away after 4 seconds.
- [ ] OK and left open the channel list on the current channel; the picture keeps running.
- [ ] In the list: left goes to the tabs, down goes back to the channels, **Geri closes it at the first
      press**. The same in the menu and in the settings (did nothing in 1.0.0).
- [ ] Up from the tabs is "Ara". Type S, O, Z with the remote: Sözcü TV appears, right goes to it, OK plays
      it. The Google keyboard never opens. Geri first empties the text, then returns to the list.
- [ ] Right opens the menu: Duraklat, Ses açık, Kalite (nothing above 1080p), Görüntü, Favori, Tema, Ayarlar.
- [ ] Right, OK pauses. OK again returns to the live picture, also after 10 minutes.
- [ ] With a remote that has them: the play/pause and mute keys do the same. Some boxes keep the mute key for
      themselves and mute the whole device; the menu still works there.
- [ ] Settings can be operated with the remote from the first to the last button. The address page can
      be left with down > Vazgeç, also after the on-screen keyboard was open.
- [ ] Geri twice within 2 seconds leaves the app, once only shows the hint.
- [ ] Network cable or Wi-Fi off and on: "Tekrar Dene" has the yellow or blue border, then playback returns.
- [ ] One hour on one channel, then 30 quick channel changes: no stutter, no crash.
- [ ] Press up 10 times quickly: the names run along, and only the last channel loads.
- [ ] The home button, the box's standby and waking up: the picture returns, no sound in standby.
- [ ] After a night in standby: the bar shows today's programs within a minute.
- [ ] Unplug the box and the router, plug both in: once the internet is back, the channel starts
      without pressing anything.

## 6. If something goes wrong

Memory in use (compare after start and after one hour):

```bash
adb -s DEVICE shell dumpsys meminfo app.etona
```

Start time, from the icon to the channel list (tablet) or the first picture (TV). Restart the app five
times and compare the middle value between two versions:

```bash
adb -s DEVICE shell am force-stop app.etona
```

```bash
adb -s DEVICE shell am start -W -n app.etona/com.orderafk.sadetv.MainActivity
```

```bash
adb -s DEVICE logcat -d -s ActivityTaskManager:I | grep "Fully drawn"
```

Save the log right after the problem:

```bash
adb -s DEVICE logcat -d -b main,crash > etona-log.txt
```

Crash lines of a release build are shortened. Keep
`app/build/outputs/mapping/release/mapping.txt` of every APK you hand out to make them readable.
For a GitHub release it is in the workflow run, under Artifacts, for 90 days: download it before then.
