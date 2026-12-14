<div align="center">

# Yanlış Defterim

Yanlış yaptığın soruları kaydet ve tekrar kartlarıyla çalış.

**Android 6.0 ve üzeri · Çevrimdışı · Türkçe**

[**APK indir**](https://github.com/arascmn/yanlis-defterim/releases/download/apk-c0e8bf0b868e/yanlis-defterim-c0e8bf0b868e-debug.apk) · [Sürümler](https://github.com/arascmn/yanlis-defterim/releases) · [Hata bildir](https://github.com/arascmn/yanlis-defterim/issues/new)

</div>

## Nasıl kullanılır?

| Ekran | Yapabileceklerin |
| --- | --- |
| **Bugün** | Kamerayı aç, tekrar zamanı gelen kartları çalış veya **Cevap bekleyenler** listesinden eksikleri tamamla. |
| **Defterim** | Sorularını derslere göre gör, ara, filtrele ve düzenle. |
| **Kartlar** | Soruyu yeniden çöz. Kartı çevirip cevabı kontrol et ve tekrar sonucunu kaydet. |
| **Görünümler** | 3 kayıtta kareli kart tasarımını, 10 kayıtta gece indigosu temasını aç. |

**Hızlı kayıt.** Fotoğraf çek, dersi seç ve kaydet. Konuyu ve doğru cevabı sonra ekleyebilirsin. Aynı derse birden fazla soru kaydederken kamerayı doğrudan yeniden açabilirsin.

## APK ve yedekleme

APK’yı indirmek için özel GitHub deposuna erişimi olan hesabınla giriş yap. Sürüm sayfasından imzalı test APK’sını indir.

**Yedekleme → Yedeği dışa aktar** ile sorularını, fotoğraflarını, tekrar ilerlemeni ve ödül ilerlemeni bir ZIP dosyasına kaydet. **Yedeği içe aktar** eksik kayıtları geri getirir ve mevcut kayıtları korur.

## Geliştirme

Kotlin, Jetpack Compose, Material 3, CameraX ve Room. Derleme için JDK 17 ve Android SDK 36 gerekir.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Bağlı bir Android emülatöründe cihaz testleri için:

```sh
./gradlew :app:connectedDebugAndroidTest
```
