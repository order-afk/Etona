# Etona

Android telefon, tablet ve TV kutuları için sade, Türkçe canlı TV (IPTV) uygulaması. Dokunmatik ve
kumandalı arayüz aynı APK'dadır; Google servisleri gerekmez.

**[Son sürümü indir](https://github.com/order-afk/etona/releases/latest)** ·
[Teknik belirtim](SPEC.md) · [Kurulum ve test listesi](docs/SIDELOAD_CHECKLIST.md) ·
[Kanal listesi](https://github.com/order-afk/etona-data)

| | |
|---|---|
| Uygulama kimliği | `app.etona` |
| Android sürümü | 8.0 (API 26) ve üzeri |
| APK boyutu | yaklaşık 2,4 MiB |
| İzinler | yalnızca `INTERNET` ve `ACCESS_NETWORK_STATE` |
| Lisans | GNU GPL-3.0-or-later |

**Hedef cihazlar:** Android telefonlar, Huawei MatePad T8 (2 GB RAM, Google servisleri yok) ve
Google TV / Android TV kutuları (Next Start Pro 4K, G10 kumanda).

## Özellikler

### İki arayüz

- **Dokunmatik:** Kategorilere ayrılmış kanal kartları, favoriler ve büyük düğmeli tam ekran oynatıcı.
- **TV:** Son izlenen kanalla doğrudan tam ekran açılır; tamamı yön tuşlarıyla kullanılır.
- Arayüz cihaza göre seçilir. Ayarlar > Arayüz Modu ile elle de değiştirilebilir.

TV'de menü ve liste kapalıyken kumanda tuşları:

| Tuş | İşlev |
|---|---|
| Yukarı / Aşağı | Sonraki / önceki kanal |
| OK veya Sol | Kanal listesi ve arama |
| Sağ | Hızlı Menü: duraklatma, ses, kalite, görüntü, favori, tema, ayarlar |
| Sağ → OK | Hızlı duraklatma |
| Geri (iki kez) | Çıkış |

### Oynatıcı

- **Duraklat / Oynat:** Duraklatınca oynatıcı tamamen durur; arabelleğe alma ve yedek kaynağa geçiş
  çalışmaz. Devam edince eski görüntü değil, canlı yayın açılır.
- **Ses açık / kapalı:** Yalnızca uygulamanın sesini kapatır, cihazın ses düzeyine dokunmaz. Kanal ve arayüz
  değişse de korunur; düğmeler gizliyken köşede küçük bir "Ses kapalı" işareti görünür.
- **Kumandanın medya tuşları:** TV arayüzünde oynat/duraklat ve sessiz tuşları desteklenir. Bazı kutular
  sessiz tuşunu uygulamaya iletmez; orada Hızlı Menü kullanılabilir.
- **Görüntü:** Sığdır / Doldur / Esnet.
- **Sessiz yedekleme:** Bir kaynak hata verirse sıradaki yedek kendiliğinden denenir. Açılışta hata veren
  yayın listesinden yedeğe geçiş testlerde 1 saniyenin altındadır; hiç yanıt vermeyen kaynak 8 saniye sonra bırakılır.

### Kanallar ve arama

- **Hazır liste:** APK içinde 52 kanal bulunur. Güncel liste
  [`order-afk/etona-data`](https://github.com/order-afk/etona-data) deposundan alınır; bağlantı yoksa son
  indirilen veya paketteki liste kullanılır.
- **Türkçe arama:** Büyük/küçük harf, Türkçe karakter, boşluk ve noktalama farkını yok sayar. Diğer adları da
  bulur: "fox" yazınca NOW çıkar.
- **TV'de arama:** Uygulamanın kendi harf tuşlarıyla yapılır; sistem klavyesi (Gboard) açılmaz.
- **Yayın akışı (EPG):** Şu anki ve sonraki program, önümüzdeki 24 saat için saklanır.
- **Harici liste:** İsteğe bağlı bir M3U adresi ayrı bir "Harici" kategorisinde gösterilir. Varsayılan olarak kapalıdır.

### Performans ve gizlilik

- **2 GB RAM için ayarlı:** Hedef oynatma arabelleği dokunmatikte 24 MB, TV'de 40 MB'dir.
- **Cihaza göre kalite (`QualityPolicy`):** TV'de en çok 1080p. Dokunmatikte ekran, bellek ve donanım çözücüye
  göre 720p–1440p; MatePad T8'de 720p.
- **Google Play Services ve Firebase içermez.** Hesap, reklam veya analitik bileşeni de yoktur.
- Kanal listesi yalnızca HTTPS ile indirilir. Yayın, EPG ve harici liste adresleri HTTP olabilir.

## Kurulum

Etona yalnızca [GitHub Releases](https://github.com/order-afk/etona/releases) üzerinden, APK dosyası olarak
dağıtılır (sideload). F-Droid ve Google Play kapsam dışıdır.

1. [Son sürümden](https://github.com/order-afk/etona/releases/latest) `Etona-v….apk` ve aynı adlı `.sha256`
   dosyasını aynı klasöre indirin.
2. Dosyayı doğrulayın:

   ```bash
   sha256sum -c Etona-v*.apk.sha256
   ```

   macOS'ta `shasum -a 256 -c Etona-v*.apk.sha256`. Windows'ta `certutil -hashfile DOSYA.apk SHA256` çıktısını
   `.sha256` dosyasındaki değerle karşılaştırın.
3. APK'yı cihazda açıp kurulumu onaylayın veya `adb` ile kurun:

   ```bash
   adb install -r DOSYA.apk
   ```

Cihaz ayarları, TV kutusuna bağlanma ve test adımları: [docs/SIDELOAD_CHECKLIST.md](docs/SIDELOAD_CHECKLIST.md)
(İngilizce).

> **Sade TV'den (1.1.0 ve öncesi) geçiş:** Etona, Android için ayrı bir uygulamadır ve eskisinin yanına kurulur.
> Favoriler ve ayarlar taşınmaz. Bunları yeniden seçtikten sonra Sade TV'yi kaldırabilirsiniz.

## Derleme ve kalite denetimi

JDK 17 veya üzeri ve Android SDK gerekir; SDK yolu `ANDROID_HOME` değişkeninde olmalıdır.

```bash
./gradlew assembleDebug
```

Birim testleri, lint ve R8 ile küçültülmüş release derlemesinin tamamı:

```bash
./scripts/qa-gate.sh
```

Betik ayrıca release APK'sında izinleri, GMS/Firebase bulunmadığını, telefon ve TV başlatıcı kayıtlarını ve
4 MiB boyut sınırını denetler. İmza anahtarı yoksa APK imzasız üretilir; imzalama ve sürüm yayımlama adımları
[docs/SIDELOAD_CHECKLIST.md](docs/SIDELOAD_CHECKLIST.md) içindedir.

**Yapı:** Kotlin, Jetpack Compose, Compose for TV, Media3 ExoPlayer, Room, DataStore. Tek modül: `data/`,
`player/`, `ui/touch/`, `ui/tv/`, `ui/theme/`. Kod paketi, uygulamanın eski adından kalan `com.orderafk.sadetv`
adını bilerek korur.

## Lisans

Copyright (C) 2026 order-afk

Etona özgür yazılımdır: Free Software Foundation tarafından yayımlanan **GNU Genel Kamu Lisansı**'nın 3. sürümü
veya (tercihinize göre) daha sonraki bir sürümünün koşulları altında dağıtabilir ve değiştirebilirsiniz
(**`GPL-3.0-or-later`**). Yararlı olması umuduyla, ancak **hiçbir garanti verilmeden** dağıtılır. Tam metin:
[LICENSE](LICENSE).

## Yasal uyarı

- Etona bir oynatıcıdır; yayın barındırmaz veya yeniden yayınlamaz. Yayınlar, listedeki üçüncü taraf
  adreslerinden doğrudan açılır; erişilebilirlikleri garanti edilmez ve ülkeye göre değişebilir.
- Kanal adları, logolar ve yayın içerikleri kendi hak sahiplerine aittir ve bu lisansın kapsamında değildir.
- Etona'nın yayıncılarla resmî bir bağı yoktur. Eklediğiniz harici listelerin yasal kullanımından siz sorumlusunuz.
