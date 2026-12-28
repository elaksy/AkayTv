# AkayTV – kişisel IPTV / medya oynatıcı (Android, Kotlin + Compose)

Kendi liste(ler)ini oynatan bir istemcidir. İçerik/kanal/film **içermez**; yalnızca senin sahip olduğun
Xtream hesabı veya M3U listesiyle çalışır.

## Özellikler
- Xtream Codes girişi (test eder) ve M3U listesi desteği
- Canlı TV, Film, Dizi (sezon/bölüm), kategoriler, arama, favoriler
- Program rehberi: oynatıcıda "Şimdi / Sonra" + ⏰ hatırlatıcı bildirimi (Xtream short EPG)
- TMDB ile afiş, özet, puan, oyuncular (ücretsiz anahtarını Ayarlar'a gir)
- Kaldığın yerden devam (film/bölüm), "Devam et" ve "Favoriler" satırları
- Çoklu profil, PIN kilidi, çocuk profili (yetişkin kategoriler gizlenir)
- Radyo sekmesi (adında radio/radyo geçen kategoriler)
- Chromecast (üstteki Cast düğmesi), Android TV başlatıcısı (leanback) desteği
- Yedekle / geri yükle (listeler, profiller, favoriler, ilerleme → tek JSON dosyası)

## Derleme
1. Android Studio'da klasörü aç (Gradle wrapper'ı kendisi oluşturur), "Sync" yap.
2. Telefonu bağla → Run. APK için: Build > Build APK(s).

> Not: Kod bu ortamda derlenemedi (Android SDK/ağ yok). İlk derlemede küçük sürüm/import
> düzeltmeleri çıkabilir; hata mesajını bana yapıştırırsan düzeltirim.

## Dosyalar
- `Data.kt` modeller, Xtream, M3U, TMDB • `State.kt` kalıcı durum, yedek, hatırlatıcı, Cast ayarı
- `Ui.kt` tüm ekranlar • `Player.kt` ExoPlayer + Cast • `MainActivity.kt` tema

## GitHub'da APK üretme
1. Yeni bir GitHub deposu aç, bu klasörün içeriğini yükle (`.github` klasörü dahil).
2. Repo > **Actions** sekmesi > "APK derle" > **Run workflow** (push ile de otomatik çalışır).
3. İş bitince çalıştırmanın sayfasında **Artifacts > AkayTV-debug-apk** dosyasını indir, zip'ten çıkan APK'yı telefona kur.

## Windows sürümü
`desktop/` klasörü Android ile **aynı kaynak dosyalarını** derler; ayrıca yazılan yalnızca Android'e özel parçaların
Windows karşılıklarıdır (VLC oynatıcı, pencere, güncelleme). "Windows derle" iş akışı `AkayTV-Kurulum.exe` üretir;
`main` dalında Akay anahtarıyla imzalayıp `win-N` sürümü olarak yayınlar.

- Kısayollar: **Esc** geri, **F11** tam ekran, **Ctrl+F** arama
- Windows'ta olmayanlar: Chromecast, sesli arama. Hatırlatıcılar yalnızca uygulama açıkken bildirir.
