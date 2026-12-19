# BNS Ride

A ride-sharing app for university students (Birzeit University graduation project).

| Folder | What |
|---|---|
| `bnsride/` | Spring Boot backend (Java 21, MySQL) |
| `bns_ride/` | Flutter app (Android / iOS) |
| `ocr_service/` | Python OCR service for driver documents |
| `docs/` | Google Maps integration report, database SQL |

Google Maps, GPS, smart ride matching, route optimization and live tracking are described in
**[docs/GOOGLE_MAPS_INTEGRATION.md](docs/GOOGLE_MAPS_INTEGRATION.md)** (features, files, APIs,
algorithms, Google Cloud setup, tests, limitations).

## تشغيل سريع (Quick start)

1. **قاعدة البيانات:** شغّل MySQL وتأكد إنه في قاعدة بيانات اسمها `bns_ride` (الأعمدة الجديدة بتنضاف لحالها، وما بينحذف إشي من البيانات القديمة).
2. **الباك إند:** انسخ `bnsride/src/main/resources/application.properties.example` إلى `application.properties` بنفس المجلد وعبّي القيم (إلا إذا كانت النسخة اللي معك فيها الملف جاهز). بعدين:
   ```bash
   cd bnsride
   ./mvnw spring-boot:run        # على Windows: mvnw.cmd spring-boot:run
   ```
   مفتاح Google Routes للسيرفر بنحط بمتغير البيئة `GOOGLE_ROUTES_API_KEY` أو في `application.properties` (هاد الملف مستثنى من git).
3. **التطبيق:** انسخ `bns_ride/android/secrets.properties.example` إلى `secrets.properties` وحط فيه مفتاح Android. بعدين:
   ```bash
   cd bns_ride
   flutter pub get
   flutter run
   ```
4. **الفحص:** بعد تسجيل الدخول، `GET /api/maps/status` لازم يرجّع `"usingGoogle": true`.

> ملفات المفاتيح (`application.properties`، `android/secrets.properties`، `ios/Flutter/Secrets.xcconfig`)
> كلها مستثناة من git. لا ترفعها على GitHub.

## التحديث الثاني (Booking modes + Instant Booking)

* التطبيق ما عاد يفتح مباشرة على الجدول الأسبوعي (الحجز المسبق): بيظهر خياران، **حجز فوري** (Ride now / Go online now) أو **حجز مسبق مجدول** (الجدول الأسبوعي الموجود).
* تبويب Search صار **Book a ride** وفيه نفس الخيارين، والسائق لما يضغط Create New Trip بيختار فوري أو مجدول.
* الحجز الفوري زي العرض: السائقين القريبين مع السيارة (النوع، الموديل، السنة، اللون)، شارة Verified/Female، التقييم، المسافة، ETA، وزر Request ride واحد.
* زر *Use nearby public stop* بالجدول الأسبوعي صار ياخذ موقع GPS حقيقي، وفي خريطة لنقاط التجمع.
* التفاصيل في القسم 14 من [docs/GOOGLE_MAPS_INTEGRATION.md](docs/GOOGLE_MAPS_INTEGRATION.md).

