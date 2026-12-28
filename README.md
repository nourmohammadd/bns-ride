# A Mobile Application-Based Ride-Sharing System for University Students “BNS Ride”

BNS Ride connects university students who drive with students who need a ride to or from campus. It is a graduation project at Birzeit University.

## Features

- Registration with a university email and an OTP code, plus password reset by email
- Passenger and driver roles, with role switching
- Trip creation, search, booking requests and instant booking
- Birzeit weekly timetables and recurring ride requests
- Map-based pickup points, route-aware matching and live tracking
- In-trip chat, notifications, ratings and incident reports
- Driver document verification using OCR
- Web admin console

## Architecture

| Folder | Component | Technology | Address |
|---|---|---|---|
| `bnsride/` | Backend REST API and admin console | Spring Boot, Java 21, MySQL | `localhost:8081` |
| `bns_ride/` | Mobile app | Flutter | Android emulator |
| `ocr_service/` | Document analyzer | Python, Flask, OpenCV, Tesseract | `127.0.0.1:8090` |
| `docs/` | Project documentation | | |

```
Flutter app ──► Spring Boot API ──► MySQL
                      │
                      └──► OCR service
```

## Prerequisites

- Git
- JDK 21
- MySQL Server
- Flutter SDK (Dart 3.9.2 or newer)
- Android Studio with an Android emulator
- Python 3
- [Tesseract OCR](https://github.com/UB-Mannheim/tesseract/wiki) with English language data. If it is not found, set the `TESSERACT_CMD` environment variable to the full path of `tesseract.exe`.

## First-Time Setup

All commands are for Windows PowerShell.

### 1. Clone the repository

```powershell
git clone https://github.com/nourmohammadd/bns-ride.git
cd bns-ride
```

### 2. Create the database

Run in MySQL, choosing your own password:

```sql
CREATE DATABASE bns_ride CHARACTER SET utf8mb4;
CREATE USER 'bns_user'@'localhost' IDENTIFIED BY 'your_password';
GRANT ALL PRIVILEGES ON bns_ride.* TO 'bns_user'@'localhost';
```

Tables are created automatically when the backend starts.

### 3. Configure the backend

Create or edit `bnsride/src/main/resources/application.properties` (use `application.properties.example` as a starting point):

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/bns_ride?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true
spring.datasource.username=bns_user
spring.datasource.password=your_password
server.port=8081

jwt.secret=a_long_random_secret_of_at_least_32_characters
jwt.expiration-ms=86400000

# Email used to send OTP codes (Gmail requires an App Password)
spring.mail.username=your_email@gmail.com
spring.mail.password=your_app_password

# Admin account (password must be at least 12 characters)
app.admin.email=admin@bnsride.local
app.admin.password=your_admin_password

# OCR service
app.verification.analyzer-url=http://127.0.0.1:8090

# Optional: push notifications and Google Routes
app.firebase.credentials=path/to/firebase-service-account.json
app.maps.routes-api-key=${GOOGLE_ROUTES_API_KEY:}
```

Keep the other mail and verification settings from the existing file.

Without a Routes API key, distances and arrival times are estimates.

### 4. Configure the mobile app

- **Google Maps:** copy `bns_ride/android/secrets.properties.example` to `secrets.properties` in the same folder and set `MAPS_API_KEY`.
- **Firebase:** place your `google-services.json` in `bns_ride/android/app/`.
- **Server address:** `baseUrl` in `bns_ride/lib/services/api_service.dart` is `http://10.0.2.2:8081/api`, which is how the emulator reaches your computer.

### 5. Install the OCR dependencies

From the project root:

```powershell
python -m venv .venv
.venv\Scripts\activate
pip install -r ocr_service\requirements.txt
```

## Running the Project

Start MySQL, then open **three terminals** in the project root and keep them all running.

### Terminal 1: Backend

```powershell
cd .\bnsride
.\mvnw clean spring-boot:run
```

### Terminal 2: OCR service

```powershell
.venv\Scripts\activate
cd .\ocr_service
python app.py
```

The service prints little or nothing while running. To check it, open `http://127.0.0.1:8090/health`, which should show `ok`.

### Terminal 3: Mobile app

```powershell
cd .\bns_ride
flutter pub get
flutter emulators
flutter emulators --launch <emulator_id>
flutter run
```

## Admin Console

With the backend running, open `http://localhost:8081/admin` and sign in with the admin email and password from your configuration.

## Troubleshooting

| Problem | What to check |
|---|---|
| Backend fails to start | MySQL is running and the database credentials are correct |
| App cannot reach the server | The backend is running on port 8081 |
| Document verification fails | The OCR service is running and Tesseract is installed |
| Map is blank | `MAPS_API_KEY` is set and the Maps SDK for Android is enabled |
| OTP email does not arrive | The mail credentials; with `app.dev-log-otp=true` (development only) the code appears in the backend log |
| Activating `.venv` is blocked | Run `Set-ExecutionPolicy -Scope Process RemoteSigned` |

## Security

Never commit passwords, API keys, the Firebase service account file, or uploaded documents.
