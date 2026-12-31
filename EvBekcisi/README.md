# Ev Bekçisi

Eski bir Android telefonu (LG G3 / Android 6.0 dahil) hareket algılayan, alarm çalan ve
hareket anında fotoğrafı Telegram'dan size gönderen bir güvenlik cihazına çeviren uygulama.

## Özellikler

- Ana ekran: canlı kamera görüntüsü üzerinde sistem durumu, kamera/hassasiyet/Telegram özeti ve
  tek bir "ALARMI AKTİF ET" düğmesi. Tüm ayarlar ayrı ekranda, "[ AYARLAR ]" ile açılır.
- Ön ya da arka kamera seçimi; seçim ana ekrandaki canlı görüntüde hemen görülür.
- Kare farkı tabanlı hareket algılama, ayarlanabilir hassasiyet.
- Hareket anında fotoğraf çekimi ve isteğe bağlı Telegram gönderimi.
- Çıkış gecikmesi (5-120 sn): kurulum sırasında kamera açık kalır, kadrajı ayarlayabilirsiniz.
- Giriş gecikmesi (3-60 sn): alarm çalmadan önce şifre girme süresi.
- Süre dolarsa siren + titreşim; doğru şifre girilirse alarm susar ve bekleme moduna dönülür.
- Kuruluyken ekran tamamen kararır, parlaklık en alta iner, sistem çubukları gizlenir.
  Şifre girmek için karanlık ekrana dokunmak yeterlidir.
- Şifre paneli uygulama içi tuş takımıdır; sistem klavyesi açılmaz, çakışma olmaz.
- Yatay ve dikey yönde çalışır, tuş takımı ekran yönüne göre yeniden boyutlanır.
- Koyu, monospace yazı tipli terminal/hacker arayüzü.

## Kurulum

### Hazır APK ile (en hızlı)

`apk/app-debug.apk` dosyasını telefona kopyalayıp kurun (bilinmeyen kaynaklara izin vermeniz gerekir).
USB ile:

```
adb install -r apk/app-debug.apk
```

### Android Studio ile

1. Projeyi Android Studio'da açın (Gradle senkronizasyonu otomatik yapılır).
2. Telefonu USB ile bağlayın, hata ayıklama modunu açın.
3. Run tuşuna basın ya da `./gradlew assembleDebug` çalıştırın.

Gereksinimler: JDK 17, Android SDK 35. `minSdk 21`, `targetSdk 33`.

## Kullanım

1. Uygulamayı açın, kamera iznini verin. Ana ekranda canlı görüntü ve sistem özeti görünür.
2. "[ AYARLAR ]" ile ayar ekranına girin: kamera, süreler, hassasiyet, şifre, Telegram.
3. Fabrika şifresi `1234`; ilk iş olarak değiştirin.
4. "ALARMI AKTİF ET" düğmesine basın. Çıkış gecikmesi boyunca kamera açık kalır, odadan çıkın.
5. Süre bitince ekran kararır ve sistem kurulu moda geçer.
6. Geri döndüğünüzde karanlık ekrana dokunup şifreyi girin; alarm çalarken de aynı panel açılır.

### Telegram kurulumu

1. Telegram'da `@BotFather` ile yeni bot oluşturun, size verilen token'ı kopyalayın.
2. Bota bir mesaj yazın (ör. "merhaba"), böylece sohbet başlasın.
3. Chat ID için botun `getUpdates` adresine tarayıcıdan bakın
   (`https://api.telegram.org/bot<TOKEN>/getUpdates`) ve `chat":{"id":...}` değerini alın.
4. Token ve chat ID'yi uygulamaya girip "KAYDET" ve ardından "TEST" düğmesine basın.

Telegram bilgileri boş bırakılırsa uygulama yalnızca yerel alarm olarak çalışır, fotoğraflar
cihazın kendi belleğinde (`/data/data/com.evbekcisi/files/olaylar`) tutulur.

### Ayarların anlamı

| Ayar | Ne yapar |
|------|----------|
| Kamera | Ön ya da arka kamera. Tek kamera aktif olur. |
| Çıkış gecikmesi | Aktif Et'e bastıktan sonra alarmın devreye girmesine kadar geçen süre. |
| Şifre süresi | Hareket algılandıktan sonra alarmın çalmaya başlamasına kadar geçen süre. |
| Hassasiyet | Yüksek değer küçük hareketleri yakalar, ancak yanlış alarm riski artar. |
| Görüntü açık kalsın | Kuruluyken ekranın kararmaması; varsayılan kapalı. |

## Ekran ve güç davranışı

- Uygulama, Android'in arka plan kamera kısıtları nedeniyle ön planda çalışacak şekilde tasarlandı:
  ekran açık kalır (uygulama uyumaz), kuruluyken parlaklık en alta iner ve tüm arayüz siyaha
  bürünür. Böylece ekran ışığı minimuma inerken izleme sürer.
- Telefonu şarjda bırakın. Android 6'da ekranı tamamen kapatıp kamerayı arka planda çalıştırmak
  güvenilir değildir; bu yüzden "ekran açık, siyah" yöntemi kullanılıyor.
- Sürekli çalışmada cihaz ısınabilir; havalandırılan bir yerde, kablo sabitlenmiş şekilde tutun.
- Gece performansı sınırlıdır: kare farkı yöntemi karanlıkta zayıflar, hafif bir ışık bırakmak
  algılamayı belirgin şekilde iyileştirir.

## Bilinen sınırlar

- Video kaydı yok; hareket anında fotoğraf çekilir. Kısa video için `CameraX VideoCapture`
  ile `MainActivity.takeSnapshot` yanına ikinci bir kayıt akışı eklenebilir.
- Uygulama ön plandan çıkarsa kamera izleme durur.
- İnternet yoksa Telegram gönderimi yapılmaz; fotoğraf yine cihazda saklanır.
- Siren telefonun hoparlöründen çalar; cihaz hırsızın erişebileceği bir yerdeyse caydırıcılık azalır.

## Kod yapısı

| Dosya | Görev |
|-------|-------|
| `MainActivity.kt` | Ekranlar, senaryo durum makinesi, kamera bağlama, fotoğraf çekimi, şifre paneli |
| `MotionDetector.kt` | 32x24 ızgara üzerinde kare farkı ile hareket algılama |
| `SirenPlayer.kt` | Siren WAV üretimi, alarm sesi ve titreşim |
| `TelegramClient.kt` | Bot API ile fotoğraf ve metin gönderimi |
| `Settings.kt` | Ayarlar ve şifre özeti |

Senaryo durumları: `IDLE → EXIT_DELAY → ARMED → ENTRY_DELAY → ALARM → IDLE`,
ayrıca kuruluyken şifre sormak için `DISARM_PROMPT`.
