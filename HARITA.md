# AkayTV repo haritası

Bir iş için önce bu dosyaya bak: neyin nerede olduğu, hangi ayarın hangi dosyada durduğu ve işlem sırası burada. Kaynak dizini: `app/src/main/java/com/akay/tv/` (aşağıda yalnızca dosya adı yazılır). Satır numarası yerine ad yazılır, çünkü satırlar kayar.

## 1. Akış (uygulama açılınca)
`MainActivity` → `AccessGate` (Access.kt, davet kodu) → `AppRoot` (Ui.kt: karşılama, profil, `MainScreen`) → sekmeler: 0 Ana ekran (Home), 1 Canlı TV, 2 Filmler, 3 Diziler, 4 Radyo (hepsi `ContentScreen`, Browse.kt), 5 Ayarlar (Settings), 6 Eklentiler (Addons). Bir içeriğe basınca `DetailScreen` (Detail.kt) ya da doğrudan `PlayerScreen` (Player.kt).

Veri yolu: `AppState.accounts` (State.kt) → her hesap için `loadCatalog` (Data.kt: M3U/Xtream/JSON okuma) → `mergeCatalogs` → `retarget` (listeyi Canlı/Film/Dizi'ye taşıma) → `Catalog` (Ui.kt'de `catState`) → ekranlar.

## 2. Dosyalar
| Alan | Dosya | İçerik |
|---|---|---|
| Giriş / kabuk | MainActivity.kt, Ui.kt | Açılış, ana iskelet, sekme sayfası, güncelleme penceresi, profil seçimi |
| Erişim | Access.kt | Davet kodu kapısı, cihaz kimliği, Cloudflare sunucusuna sorma |
| Veri | Data.kt | Veri sınıfları (`Item`, `Cat`, `Catalog`), `XtreamApi`, `M3u.parse`, `loadCatalog`, TMDB, `Http` (önbellekli indirme) |
| Veri önbelleği | ParsedCache.kt, Perf.kt | İşlenmiş katalog diske yazma/okuma; yükleme süresi ölçümü |
| Kaynaklar | Sources.kt, Codes.kt, Presets.kt, Archive.kt, Radio.kt, XtreamLink.kt, Headers.kt | `sources.json`/`codes.json` okuma, hazır listeler, Internet Archive, ulusal radyo, Xtream bağlantısı çözme, istek başlıkları |
| Kategori / düzen | Genre.kt, Group.kt | Tür çıkarma, canlı kanal otomatik kategori (`liveGroupOf`), `safeRx`; film/dizi adından sezon-bölüm ve gruplama |
| Logo / rehber | Logos.kt, Xmltv.kt, FreeMeta.kt | iptv-org logo eşleştirme (`keys` ad temizleme), XMLTV rehber, ücretsiz meta |
| Liste ekranları | Browse.kt, Cinema.kt, Home.kt, Detail.kt | Kategori+liste, Sinema stili (hero, kayan çipler), ana sayfa rafları, ayrıntı |
| Oynatıcı | Player.kt (1300+ satır) | Media3 oynatma, kontroller, altyazı, kayıtlar. **Yalnızca arayüz/düğme değişir; oynatma mantığına dokunma.** |
| Radyo | RadioScene.kt, Ambient.kt | Radyo sahneleri ve ortam sesi |
| Yeni TV arayüzü | TvShell.kt, TvDashboard.kt | Sol menü, neon ana ekran, ikonlar `res/drawable-nodpi/tvi_*`; TV modunda varsayılan açık (`tvNew`); Ayarlar ya da Geri tuşunu 3 sn basılı tutmak kapatır |
| Profil / asistan | ProfilePage.kt, Assistant.kt, AssistantParser.kt | Profilim (sekme 7), maskotlu sesli komut (`assistant` ayarı), komut kuralları |
| Görünüm | Akai.kt, NeonIcons.kt, Prefs.kt (Theme/Power) | Üst/alt çubuk, düğmeler, neon ikonlar, tema renkleri |
| Ayarlar | Settings.kt | Tüm ayar ekranı (`SetSwitch`/`SetChoice`/`SetText`…). Ayar eklemek = buraya satır + kullanan dosyada `pf.xxx("anahtar")` |
| Eklentiler | Addons.kt | Şimdilik boş ekran |
| Durum | State.kt, Prefs.kt | Hesaplar, profiller, favoriler, izleme ilerlemesi; `Prefs` (metin olarak saklanan ayarlar) |
| Güncelleme | Updater.kt | GitHub sürümünü kontrol, imza ve SHA-256 doğrulama, kurulum |
| Tanılama | Diag.kt, DiagWatch.kt | Çökme/olay günlüğü; donma anında kod satırı, ekran bazında yavaş kare aşaması (Ayarlar → Teşhisi göster) |

## 3. Depo kökü
- `sources.json`: herkese açık yayıncı listesi (içinde kimlik bilgisi olmaz). `codes.json`: özel bölüm kodları (düz kod yerine hash). `access.json`: davet kodu özetleri, `enabled`, `revoked`, `server`.
- `lists/`, `demo/`: M3U dosyaları. `demo/` emülatör testinde kullanılır. `lists/` içindeki üçüncü taraf listeleri uygulama bitince kaldırılacak (kullanıcı kararı).
- `cloudflare/`: cihaz sınırı Worker kodu ve kurulum notu. `yenilikler.txt`: sürüm notu (her PR'da ezilir). `README.md`.
- `.github/workflows/`: `build.yml` (her dal: derleme; yalnızca `main`: imzalı release + `build-N` yayını), `hizli.yml` (dal `hizli/**`: emülatör kontrolü, sonuç `test-sonuc` dalına), `ekran.yml` (ekran görüntüsü). `.github/ekran/hizli.sh`: emülatör adımları.

## 4. Çalışma kuralları
- Her iş ayrı dalda, PR açılır, `main`'e kullanıcı birleştirir. Release numarası = CI çalışma numarası.
- İmza anahtarı depoya girmez (GitHub gizli değişkenleri: `KEYSTORE2_*`, `TMDB_KEY`). Herkese açık dosyalara kullanıcı adı/şifre/anahtar yazılmaz.
- Lisanssız kaynak çözen kod (embed sayfası çözücü, üçüncü taraf eklenti/scraper yükleyici) yazılmaz.
- Emülatör yalnızca görsel değişikliklerde; Android'in regex motoru (ICU) Java'dan katı: köşeli/küme parantezi kaçır, yeni desenler `safeRx` ile kurulur.

- Her teslim mesajında PR bağlantısı, Actions derleme bağlantısı ve Sürümler (`https://github.com/elaksy/AkayTv/releases`) bağlantısı bulunur. Commit mesajları `Co-Authored-By` ve oturum satırıyla biter. `yenilikler.txt` her PR'da yeniden yazılır (madde madde).
- Yeni bir sohbete başlarken: `elaksy/AkayTv` deposu eklenir, önce bu dosya okunur. Önceki sohbetler okunmaz; süreklilik bu dosyadan, `git log` ve kapalı PR'lardan gelir.
- Bash komutları 2 dakikada zaman aşımına uğrar; derleme beklerken en fazla ~110 sn'lik beklemelerle sorgulanır. GitHub'da dal/etiket/sürüm silemem, kullanıcı arayüzden siler.

## 5. "Şunu yapacağım, nereye bakayım?"
- Kanal logosu/kategori/EPG: Logos.kt, Genre.kt (`liveRules`), Xmltv.kt, Browse.kt `LiveRow`.
- Yükleme yavaş: Data.kt (`loadCatalogRaw`, `M3u.parse`, `Http.getCached`), ParsedCache.kt, Ui.kt (`catState`/merge), Perf.kt ölçümü.
- Film/Dizi grid ve kategori görünümü: Browse.kt (`catMode`, `cine`), Cinema.kt.
- Üst/alt çubuk, sekme: Ui.kt `MainScreen`, Akai.kt `AkaiHeader`/`AkaiBottomBar`.
- Ayar eklemek: Settings.kt.
- Güncelleme/imza sorunu: Updater.kt, build.yml. Davet kodu/cihaz sınırı: Access.kt, access.json, cloudflare/.
- Çökme: Ayarlar > tanılama raporundaki ilk `at com.akay.tv.…` satırı hangi dosyada ise oraya bak.

## 6. Açık işler (güncel tut)
- Diziler yükleme süresi: #86/#87 birleşti, etkisi ölçülmedi. Sıradakiler: arka plan ön yükleme, kategori önce gösterme, grup önbelleği.
- Eklentiler sekmesi boş. Yalnızca yasal kaynaklarla, uygulamanın kendi modülleri olarak doldurulacak (YouTube, Internet Archive, Jellyfin/Plex, RSS…). Üçüncü taraf eklenti/scraper yükleyicisi yapılmaz.
- Cihaz sınırı: Worker `akaytv-erisim.elaksy.workers.dev`, `MAX_DEVICES` Cloudflare'de, sıfırlama `/admin?key=…&reset=kNN`.
- Uygulama bitince `lists/` içindeki üçüncü taraf listeler depodan kaldırılacak (kullanıcı yapacak ya da isteyecek).
- Eski sürüme dönüş: Android daha düşük numaralı APK'yı kurmaz. Bozuk PR'ı GitHub'da **Revert** ile geri alan yeni PR → birleştir → yeni sürüm herkese otomatik gider.
