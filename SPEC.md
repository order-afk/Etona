# Sade TV — Technical Specification

## 1. Overview & Target Hardware
**Sade TV** is a lightweight, ad-free, zero-GMS native Android IPTV app for elderly/family use, shipping Touch (phone/tablet) and TV Box (D-pad) UIs in a single APK.

- **App Name:** Sade TV | **Package:** `com.orderafk.sadetv`
- **SDK:** `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`
- **Primary Devices:**
  1. **Huawei MatePad T8:** Android 10 (API 29), EMUI 10, no GMS, no GPS, MT8768, **2 GB RAM**, 800×1280.
  2. **Next Start Pro 4K (2nd Gen):** Android 12 Google TV (API 31), RTD1325, **2 GB RAM**, Google G10 remote (D-Pad, OK, Back, Volume — no number pad or dedicated CH +/-).
- **Permissions (Strict):** Only `INTERNET` and `ACCESS_NETWORK_STATE`. No GMS, Firebase, location, storage, camera, or mic permissions.

## 2. Tech Stack & Architecture
- **UI:** Kotlin, Jetpack Compose (Material 3) + Compose for TV (`androidx.tv:tv-material`).
- **Player:** AndroidX Media3 (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-datasource-okhttp`, `media3-ui`). No WebView or external browser.
- **Data:** OkHttp, Kotlinx Serialization, Room (EPG cache), DataStore Preferences (settings, favorites, last watched channel, picture shape), Coil 3 (channel logos).
- **Structure:** Single-module clean MVVM + `StateFlow`: `data/`, `player/`, `ui/touch/`, `ui/tv/`, `ui/theme/`.

## 3. 2 GB RAM Performance Rules (Mandatory on All Devices)
1. **ExoPlayer `DefaultLoadControl`:**
   - `minBufferMs = 10_000`, `maxBufferMs = 25_000`, `bufferForPlaybackMs = 2_000`, `bufferForPlaybackAfterRebufferMs = 4_000`.
   - `targetBufferBytes`: `24 MB` (Touch mode), `40 MB` (TV mode).
2. **Hard Resolution Caps (`TrackSelectionParameters`):**
   - **Touch Mode:** Hard cap `1280×720` (`Otomatik (Maks. 720p)`, `720p`, `480p`, `360p`). Hide 1080p/4K tracks.
   - **TV Mode:** Hard cap `1920×1080` (`Otomatik (Maks. 1080p)`, `1080p`, `720p`, `480p`).
3. **Coil Limits:** `MemoryCache` max `10%` of heap; `DiskCache` max `32 MB`.
4. **Compose & Build:** Enable R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) in `release`. No blur, heavy elevation shadows, or continuous animations on channel cards. Host `PlayerView` as a single stable instance inside `AndroidView` without resetting playback on recomposition.

## 4. Dual UI Routing & Manifest
- Declare both `LAUNCHER` and `LEANBACK_LAUNCHER` intent filters, plus a `320×180dp` `android:banner`.
- Set `android.hardware.touchscreen` and `android.software.leanback` to `required="false"`.
- **Auto-detect:** Default to TV UI if `UI_MODE_TYPE_TELEVISION` or `FEATURE_LEANBACK`; otherwise Touch UI.
- **Manual Override:** Settings → `Arayüz Modu` (`Otomatik` / `Tablet ve Telefon` / `TV Box`).

### 4.1 Touch UI (`ui/touch` — Phone & Tablet)
- Launches directly to channel grid (`Favoriler` or category tabs: `Ulusal`, `Haber`, `Belgesel & Yaşam`, `Çocuk`, optional `Harici`).
- Responsive grid: 2 columns (phone), 3 portrait / 4 landscape (tablet).
- Cards: min `56dp` touch target, clear logo, `18sp` bold channel name, 1-line `Şu an: <title>` EPG text.
- Fullscreen player (`FLAG_KEEP_SCREEN_ON`, immersive mode): single tap toggles large 4-second auto-hide controls (`Önceki`, `Sonraki`, `Görüntü`, `Kanal Listesi`, `Kalite`, `Favori`, `Geri`).
- Channel search: icon in the home top bar toggles a large search field with a one-tap clear button. Filters all channels live (§4.3); clearing or closing it restores the category tab.

### 4.2 TV UI (`ui/tv` — Next Start Pro / G10 Remote)
- **Startup:** Launches directly into **last watched channel fullscreen** (falls back to first default favorite on first run).
- **G10 Key Map (Player Overlay Closed):**
  - `DPAD_UP` / `CHANNEL_UP`: Next channel + 4s bottom info bar (channel, current/next EPG).
  - `DPAD_DOWN` / `CHANNEL_DOWN`: Previous channel + 4s bottom info bar.
  - `DPAD_CENTER` / `ENTER` / `DPAD_LEFT`: Open translucent left **Channel Drawer** (video keeps playing).
  - `DPAD_RIGHT`: Open right **Quick Menu** (`Kalite`, `Görüntü`, `Favori`, `Tema`, `Ayarlar`).
  - `BACK`: Close open drawer/menu; when closed, require double-Back within 2s (`Çıkmak için tekrar Geri tuşuna basın`).
- **Drawer Focus:** High-contrast `3dp` focus border + `1.04f` scale; rows show logo, `20sp` bold name, current & next program.
- **Search:** `Ara` at the top of the drawer opens a two-column panel: 6-column keypad (`A–Z`, `0–9`, `Boşluk`, `Sil`, `Temizle`) and live results. Never opens the system keyboard. `DPAD_RIGHT` at the keypad's edge goes to the first result, `DPAD_LEFT` back to the keypad; `BACK` clears the text, then returns to the drawer.

### 4.3 Shared
- **Search matching:** Ignores case, Turkish accents (`ı/İ`, `ç`, `ğ`, `ö`, `ş`, `ü`), spaces and punctuation, across all categories. Names that start with the query come first.
- **Görüntü (picture shape):** One press cycles `Sığdır` (fit, default) → `Doldur` (zoom) → `Esnet` (fill). One stored choice for both UIs.

## 5. Accessibility, Theme & Turkish Copy
- High-contrast Light & Dark palettes (WCAG AAA target) + System follow.
- All user-facing UI strings must be plain, elderly-friendly **Turkish**. Never expose raw HTTP/ExoPlayer error codes:
  - Retrying fallback: `"Yayın bağlanıyor, yedek kaynak deneniyor..."`
  - All streams failed: `"Bu kanal şu an yanıt vermiyor."` + large `"Tekrar Dene"` & `"Sonraki Kanal"` buttons.
  - Offline: `"İnternet bağlantısı yok. Wi-Fi bağlantınızı kontrol edin."`
- Keep advanced options (external M3U URL, remote JSON URL, UI mode) isolated inside Settings.

## 6. Channel Sources, Fallback Engine & EPG
- **Remote Config:** Fetch `channels.json` from configurable GitHub raw URL on launch; cache locally; fall back to cached file, then bundled `assets/default_channels.json`.
- **Silent Fallback:** Each channel holds an ordered `streams` list with optional per-stream `userAgent` and `referer` applied via `OkHttpDataSource`. On HTTP 403/404/410, 8s timeout, or `SOURCE_ERROR`, silently advance to the next stream before showing an error.
- **External M3U (Optional):** Toggleable single M3U URL in Settings. Parse `#EXTINF` (`tvg-name`, `tvg-logo`, `tvg-id`, `group-title`) into an isolated `Harici` category.
- **EPG (XMLTV):** Stream-parse `.xml` / `.xml.gz` from `epgUrl` using `XmlPullParser` (never load full file into RAM). Persist only the next 24h for active `epgId`s in Room; purge expired entries; refresh silently every 12h; degrade gracefully if unavailable.