Yanlış Defterim
===============

Yanlış yaptığın soruları kaydet ve tekrar kartlarıyla çalış.

**Android 6.0 ve üzeri · Çevrimdışı · Türkçe**

`APK sürümleri <https://github.com/arascmn/yanlis-defterim/releases>`__ · `Hata bildir <https://github.com/arascmn/yanlis-defterim/issues/new>`__

Uygulamadan
-----------

|defterim| |tekrar| |denemeler|

.. |defterim| image:: docs/screenshots/defterim.png
   :width: 30%
   :alt: Derslere göre gruplanmış soru defteri

.. |tekrar| image:: docs/screenshots/tekrar.png
   :width: 30%
   :alt: Cevabı gizli bir tekrar kartı

.. |denemeler| image:: docs/screenshots/denemeler.png
   :width: 30%
   :alt: LGS puan grafiği ve geçmiş deneme sonuçları

Nasıl kullanılır?
-----------------

- **Bugün**  Kamerayı aç, tekrar zamanı gelen kartları çalış veya **Cevap bekleyenler** listesinden eksikleri tamamla.
- **Defterim**  Sorularını derslere göre gör, ara, filtrele ve düzenle.
- **Tekrar**  Soruyu yeniden çöz. Kartı çevirip cevabı kontrol et ve tekrar sonucunu kaydet.
- **Denemeler**  LGS, TYT, AYT ve YDT sonuçlarını kaydet. Net ve puan grafiklerini, ders ortalamalarını ve deneme özetini gör.
- **Görünümler**  Soru kaydettikçe yeni kart tasarımları ve uygulama temaları aç.

**Hızlı kayıt.** Fotoğraf çek, dersi seç ve kaydet. Konuyu ve doğru cevabı sonra ekleyebilirsin. Aynı derse birden fazla soru kaydederken kamerayı doğrudan yeniden açabilirsin.

YKS puan hesaplama
------------------

**Deneme → YKS puanı hesapla** ile TYT, SAY, EA, SÖZ ve DİL puanlarını çevrimdışı tahmin et. Kayıtlı son TYT ve YDT sonuçlarını forma alabilir, diploma notunla yerleştirme tahminini görebilir ve sınav puanını deneme geçmişine kaydedebilirsin.

YKS tahmini `2026 ÖSYM kılavuzundaki <https://dokuman.osym.gov.tr/pdfdokuman/2026/YKS/basvuru_kilavuz06022026.pdf>`__ test ağırlıklarını kullanır. İsteğe bağlı yerleştirme tahmini diploma notuna göre normal veya yarıya indirilmiş OBP katkısını da hesaplar.

**LGS tahmini.** `MEB’in resmî hesaplaması <https://odsgm.meb.gov.tr/meb_iys_dosyalar/2026_04/69cfb9daaf8f2557696260_LGS_Basvuru_ve_Uygulama_K%C4%B1lavuzu_2026.pdf#page=14>`__ sınav genelindeki standart puanları kullanır. Uygulama çevrimdışı tahmin için her dersteki eksik neti sabit bir puan kaybıyla çarpar ve toplam kaybı 500’den çıkarır. Bu katsayılar `Hesaplama.net’in 2026 tahmini <https://lgs-puan.hesaplama.net/>`__ referans alınarak kalibre edildi. Resmî sınav puanları için sınav geneli istatistikleri gerekir.

APK ve yedekleme
----------------

`En güncel sürümden <https://github.com/arascmn/yanlis-defterim/releases/latest>`__ imzalı APK’yı indir.

**Yedekleme → Yedeği dışa aktar** ile sorularını, fotoğraflarını, denemelerini, çalışma listelerini, tekrar ilerlemeni ve ödül ilerlemeni bir ZIP dosyasına kaydet. **Yedeği içe aktar** eksik kayıtları geri getirir ve mevcut kayıtları korur.

Geliştirme
----------

Kotlin, Jetpack Compose, Material 3, CameraX ve Room. Derleme için JDK 17 ve Android SDK 36 gerekir.

.. code-block:: sh

   ./gradlew :app:assembleDebug :app:testDebugUnitTest

GitHub Actions, ana dal ve pull request değişikliklerinde debug derlemesini ve birim testlerini çalıştırır.

Bağlı bir Android cihazında arayüz ve yedekleme testlerini çalıştırabilirsin.

.. code-block:: sh

   ./gradlew :app:connectedDebugAndroidTest

Lisans
------

Projenin özgün uygulama kaynak kodu `Apache 2.0 <LICENSE>`__ ile lisanslanmıştır. Üçüncü taraf bileşenlerin koşulları `lisans bildirimlerinde <app/src/main/assets/licenses/THIRD-PARTY-NOTICES.txt>`__ yer alır. Uygulama içinde **Yedekleme → Açık kaynak lisansları** bölümünden de okunabilir.

İmzalı APK, üçüncü taraf bildirimleri ve eşleşen desugaring kaynak arşivi `sürüm sayfasında <https://github.com/arascmn/yanlis-defterim/releases/latest>`__ birlikte sunulur.
