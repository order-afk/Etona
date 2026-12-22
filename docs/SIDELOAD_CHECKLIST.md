# Sideload and test checklist

## 1. Sign the release APK (once per computer)

1. Create the key in the project folder. It asks for a password:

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

The "Sade TV Release" workflow signs with the same key. Add these four under Settings > Secrets and
variables > Actions:

| Secret | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | `sade-tv-release.jks` as base64: `base64 < sade-tv-release.jks` |
| `RELEASE_KEYSTORE_PASSWORD` | `storePassword` from `keystore.properties` |
| `RELEASE_KEY_ALIAS` | `keyAlias`, normally `sadetv` |
| `RELEASE_KEY_PASSWORD` | `keyPassword` |

To release, raise `versionCode` and `versionName` in `app/build.gradle.kts`, merge to `main`, then push
the matching tag (`versionName` 1.1.0 is tag `v1.1.0`) or start the workflow by hand with that tag.
The release holds `SadeTV-v1.1.0.apk` and its `.sha256`.

## 2. Before testing

- [ ] `https://raw.githubusercontent.com/order-afk/sade-tv-data/main/channels.json` opens in a
      browser and holds real stream addresses. Until then every channel says
      "Bu kanal şu an yanıt vermiyor."; that is expected.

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
`adb -s DEVICE uninstall com.orderafk.sadetv` first (favorites and settings are lost).

## 4. Huawei MatePad T8 (Android 10, no Google services)

- [ ] Installs and starts with no message about Google services.
- [ ] Shows the tablet screen, not the TV screen. All category buttons can be reached.
- [ ] A channel starts, picture and sound stay in sync for 10 minutes.
- [ ] One tap on the picture shows the controls. Previous, next, the channel panel on the right, quality
      (nothing above 720p) and favorite all work.
- [ ] "Görüntü" switches between Sığdır, Doldur and Esnet, and is remembered after closing the app.
- [ ] Search icon: "cocuk" finds TRT Çocuk from any tab. X empties the field, the icon closes it, and
      the earlier tab is back.
- [ ] Rotate while playing: the picture continues.
- [ ] Home button, then back into the app: the live picture returns.
- [ ] Wi-Fi off: "Tekrar Dene" appears. Wi-Fi on: playback comes back.
- [ ] Favorites survive closing the app and restarting the tablet.
- [ ] **No trap:** Ayarlar > Arayüz Modu > TV Box. Then with a finger only: tap the right half of the
      picture > Ayarlar > "Otomatik". The tablet screen is back.

## 5. Next Start Pro 4K 2nd Gen (Android 12, G10 remote)

- [ ] "Sade TV" is on the home screen's app row, with its banner.
- [ ] Starts straight into fullscreen: TRT 1 the first time, later the channel watched last, also
      after pulling the power plug.
- [ ] Up / CH+ next and down / CH- previous channel. The bar at the bottom goes away after 4 seconds.
- [ ] OK and left open the channel list on the current channel; the picture keeps running.
- [ ] In the list: left goes to the tabs, down goes back to the channels, Geri closes it.
- [ ] Up from the tabs is "Ara". Type S, O, Z with the remote: Sözcü TV appears, right goes to it, OK plays
      it. The Google keyboard never opens. Geri first empties the text, then returns to the list.
- [ ] Right opens the menu: Kalite (nothing above 1080p), Görüntü, Favori, Tema, Ayarlar.
- [ ] Settings can be operated with the remote from the first to the last button. The address page can
      be left with down > Vazgeç, also after the on-screen keyboard was open.
- [ ] Geri twice within 2 seconds leaves the app, once only shows the hint.
- [ ] Network cable or Wi-Fi off and on: "Tekrar Dene" has the yellow or blue border, then playback returns.
- [ ] One hour on one channel, then 30 quick channel changes: no stutter, no crash.
- [ ] The home button, the box's standby and waking up: the picture returns, no sound in standby.

## 6. If something goes wrong

Memory in use (compare after start and after one hour):

```bash
adb -s DEVICE shell dumpsys meminfo com.orderafk.sadetv
```

Save the log right after the problem:

```bash
adb -s DEVICE logcat -d -b main,crash > sadetv-log.txt
```

Crash lines of a release build are shortened. Keep
`app/build/outputs/mapping/release/mapping.txt` of every APK you hand out to make them readable.
For a GitHub release it is in the workflow run, under Artifacts, for 90 days: download it before then.
