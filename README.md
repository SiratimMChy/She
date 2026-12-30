<div align="center">
  <h1>She — Personal Safety &amp; Live Tracking Application</h1>
  <p><strong>An Android safety application built with Java and Firebase for instant SOS alerts, hardware-triggered emergency response, and real-time location tracking.</strong></p>

  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=flat&logo=android&logoColor=white" alt="Android" />
  <img src="https://img.shields.io/badge/Language-Java-007396?style=flat&logo=java&logoColor=white" alt="Java" />
  <img src="https://img.shields.io/badge/Min%20SDK-28-informational?style=flat" alt="Min SDK 28" />
  <img src="https://img.shields.io/badge/Target%20SDK-34-informational?style=flat" alt="Target SDK 34" />
  <img src="https://img.shields.io/badge/Backend-Firebase-FFCA28?style=flat&logo=firebase&logoColor=black" alt="Firebase" />
</div>

---

## Overview

**She** is a personal safety Android application developed to make emergency assistance fast, reliable, and accessible without requiring paid map APIs. In critical situations, navigating through menus or losing GPS updates when the screen turns off can delay help. She addresses this by combining hardware-based SOS triggers, an Android Foreground Service for uninterrupted background location streaming, and an interactive web tracker that lets trusted contacts monitor movement in real time from any browser.

---

## System Architecture

The application follows a decoupled client-cloud-viewer architecture. The Android client handles sensors, user interactions, and continuous GPS collection; Firebase Realtime Database acts as the real-time state broker; and a lightweight static web viewer streams updates directly to emergency contacts.

```mermaid
flowchart TD
    subgraph Android["Android Application (Java / SDK 28-34)"]
        UI["UI Fragments & Activities (HomePage, Maps, Message, Pos, AdminPanel)"]
        Triggers["Hardware Triggers (SensorManager Shake & Volume KeyEvent)"]
        Service["LiveLocationService (Foreground Location Service)"]
        GPS["FusedLocationProviderClient & Async Geocoder"]
        WebView["In-App Map WebView (Leaflet.js)"]
    end

    subgraph Cloud["Cloud & Map Services"]
        Auth["Firebase Authentication"]
        RTDB["Firebase Realtime Database (Users, Contacts, PoliceStations, live_locations)"]
        Tiles["Esri World Street & World Imagery Tiles"]
        SMS["Android SmsManager & WhatsApp Intent"]
    end

    subgraph Viewer["Live Web Tracker (GitHub Pages)"]
        SSE["Firebase REST Streaming (EventSource + Fetch Fallback)"]
        WebMap["Leaflet.js Interactive Tracker (Map, Dark, Satellite)"]
    end

    UI --> Auth
    UI --> RTDB
    Triggers --> UI
    UI -->|"Start / Stop Tracking"| Service
    UI -->|"Send SOS Alert"| SMS
    Service --> GPS
    GPS -->|"Lat, Lng, Speed, Bearing, Address"| RTDB
    Service -->|"LiveData Updates"| UI
    UI --> WebView
    WebView --> Tiles
    RTDB -->|"Real-Time SSE Stream"| SSE
    SSE --> WebMap
    WebMap --> Tiles
```

---

## Use Case Diagram

The following diagram summarizes the primary interactions for each actor across the Android application and the live web tracker.

```mermaid
flowchart LR
    User(["User"])
    Contact(["Trusted Contact"])
    Admin(["Admin"])

    subgraph System["She Safety System"]
        UC1["Sign Up & Login"]
        UC2["Manage Emergency Contacts"]
        UC3["Trigger SOS Alert (Button, Shake, Volume)"]
        UC4["Share Background Live Location"]
        UC5["Send Custom SMS & WhatsApp"]
        UC6["Locate Police Stations"]
        UC7["View Safety Tips & Blogs"]
        UC8["Track Live Movement on Web Map"]
        UC9["Add Police Stations & Manage Admins"]
    end

    User --> UC1
    User --> UC2
    User --> UC3
    User --> UC4
    User --> UC5
    User --> UC6
    User --> UC7

    UC3 -.->|"Includes"| UC4
    UC3 -->|"Dispatches SMS Link"| Contact
    UC4 -->|"Shares Tracking Link"| Contact
    Contact --> UC8

    Admin --> UC1
    Admin --> UC9
```

---

## Data Flow Diagram (Level 1)

This diagram illustrates how data moves between users, core application processes, Firebase Realtime Database nodes, and external messaging/map services.

```mermaid
flowchart LR
    EUser["User"]
    EContact["Emergency Contact"]
    EAdmin["Admin"]

    P1(("1.0 Authentication & Profile"))
    P2(("2.0 SOS & Messaging"))
    P3(("3.0 Live Location Tracking"))
    P4(("4.0 Police & Safety Info"))

    DS1[("Firebase Auth & Users")]
    DS2[("EmergencyContacts")]
    DS3[("live_locations")]
    DS4[("PoliceStations")]

    EUser -->|"Credentials & Profile"| P1
    P1 -->|"User UID & Session"| DS1
    DS1 -->|"Auth State"| P1

    EUser -->|"Add / Edit Contacts"| P2
    P2 -->|"Contact Records"| DS2
    DS2 -->|"Phone Numbers"| P2
    EUser -->|"SOS / Custom Text"| P2
    P2 -->|"SMS & WhatsApp Alert"| EContact

    EUser -->|"GPS Coordinates, Speed, Bearing"| P3
    P3 -->|"Write Location & Address"| DS3
    DS3 -->|"SSE Stream (put / patch)"| P3
    P3 -->|"Live Map View & Telemetry"| EContact

    EAdmin -->|"Station Details & Role Updates"| P4
    P4 -->|"Store Verified Stations"| DS4
    DS4 -->|"Station List"| P4
    P4 -->|"Nearby Stations & Safety Tips"| EUser
```

---

## Real-Time Tracking & SOS Data Flow

When a user taps the SOS button, shakes the phone three times, or presses the Volume Down button three times consecutively, the app dispatches an emergency SMS and automatically starts the foreground tracking service.

```mermaid
sequenceDiagram
    participant User as User Device
    participant App as HomePage / Maps
    participant Svc as LiveLocationService
    participant Fused as FusedLocationProvider
    participant DB as Firebase RTDB
    participant Web as Live Web Tracker

    User->>App: Triggers SOS or taps Share Live Location
    App->>Svc: startForegroundService (ACTION_START)
    Svc->>Fused: requestLocationUpdates (High Accuracy)
    App-->>User: Opens Share Sheet / Sends SMS with Tracking URL

    loop Every 2-4 seconds while active
        Fused-->>Svc: Location (lat, lng, speed, bearing, accuracy)
        Svc->>Svc: Resolve street address on background thread
        Svc->>DB: updateChildren at live_locations/{uid}
        Svc-->>App: Post LiveUpdate via LiveData
        DB-->>Web: Push put/patch event via EventSource
        Web->>Web: Animate directional beacon & extend route trail
    end

    User->>Svc: Taps Stop Sharing (Notification or Map UI)
    Svc->>DB: Set isSharing = false
    Svc->>Svc: stopForeground & stopSelf
```

---

## Software Design & Core Components

### 1. Hardware-Triggered SOS System
- **One-Tap SOS:** Immediately fetches the latest coordinates and sends an SMS containing both a live tracking URL and a fallback Google Maps pin to every contact saved under `EmergencyContacts`.
- **Shake Detection:** Uses `SensorManager` (`TYPE_ACCELEROMETER`) with a gravity threshold (`2.7F`) and slop-time filtering to detect 3 intentional shakes within 3 seconds.
- **Volume Button Trigger:** Intercepts `KeyEvent.KEYCODE_VOLUME_DOWN` inside `Drawer_menu` and delegates to `HomePage` so 3 consecutive presses trigger an alert discreetly.

### 2. Background Foreground Location Service
- **`LiveLocationService`:** Declared with `foregroundServiceType="location"` in `AndroidManifest.xml` to comply with Android 10–14 background execution limits.
- **Persistent Notification:** Displays an ongoing status notification with a direct **Stop Sharing** action so tracking continues when switching tabs, minimizing the app, or locking the screen.
- **Non-Blocking Geocoding:** Resolves human-readable addresses on a dedicated single-thread `ExecutorService`, throttled by distance (25 m) and time (15 s) to avoid redundant network calls and UI freezes.
- **State Synchronization:** Exposes `LiveData<Boolean>` and `LiveData<LiveUpdate>` along with an in-memory session trail snapshot so `Maps` stays synchronized across fragment lifecycles.

### 3. API-Keyless In-App & Web Mapping
- **In-App Map (`Maps` + `in_app_map.html`):** Renders Leaflet.js inside an Android `WebView` using Esri World Street Map and Esri World Imagery tiles—requiring no paid Google Maps billing or API keys. Native Android telemetry cards display current address, coordinates, speed (`km/h`), GPS accuracy (`±m`), and a **Resend** link button.
- **Live Web Tracker (`live_web_map/index.html`):** A zero-dependency static HTML/JS tracker hosted on GitHub Pages. It connects to Firebase Realtime Database via `EventSource` (with automatic `fetch` polling fallback) so no Firebase API key needs to be exposed in the repository.

### 4. Supporting Modules
- **Trusted Contacts (`EmergencyContactsActivity`):** CRUD management of emergency contacts backed by Firebase Realtime Database.
- **Direct Messaging (`Message`):** Quick SMS and WhatsApp message composer for saved contacts.
- **Police Station Locator & Admin Panel (`Pos`, `AdminPanel`, `AddPoliceStationActivity`, `MakeAdminActivity`):** Role-based administration for managing verified police station listings.
- **Safety Resources (`SafetyTips`, `Blog`):** Offline safety guidelines and awareness content.

---

## Android Permissions & Capabilities

| Permission | Purpose |
| :--- | :--- |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | High-accuracy GPS tracking for SOS and live map updates |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_LOCATION` | Keeps `LiveLocationService` active in the background on Android 10–14 |
| `POST_NOTIFICATIONS` | Displays the persistent live-tracking notification on Android 13+ |
| `SEND_SMS` | Dispatches automated SOS alerts and custom emergency SMS messages |
| `INTERNET` | Syncs with Firebase Realtime Database and loads map tiles |
| `CALL_PHONE` | Enables quick emergency calling from contact/station views |

---

## Technology Stack

- **Language & Build:** Java 8, Android Gradle Plugin, ViewBinding (`minSdk 28`, `targetSdk 34`, `compileSdk 34`)
- **UI Components:** Material Design, `DrawerLayout`, `BottomNavigationView`, `RecyclerView`, `CardView`, `WebView`
- **Location & Sensors:** `play-services-location` (`FusedLocationProviderClient`), `Geocoder`, `SensorManager`
- **Backend:** Firebase Authentication, Firebase Realtime Database, Firebase Storage
- **Web & Mapping:** Leaflet.js, Esri ArcGIS Map Tiles, Firebase RTDB REST Streaming (`EventSource`)
- **Networking & Images:** Retrofit 2, Gson, Volley, Glide

---

## Setup & Configuration

### Prerequisites
- Android Studio (JDK 17+)
- A Firebase project with **Authentication** and **Realtime Database** enabled

### 1. Clone & Open
```bash
git clone https://github.com/SiratimMChy/She.git
```
Open the project in Android Studio and allow Gradle to sync.

### 2. Firebase Realtime Database Rules
In **Firebase Console > Realtime Database > Rules**, configure the rules so authenticated users manage their own records while shared `live_locations` links can be read in real time by the web tracker:

```json
{
  "rules": {
    ".read": "auth != null",
    ".write": "auth != null",
    "live_locations": {
      "$uid": {
        ".read": true,
        ".write": "auth != null && auth.uid == $uid"
      }
    }
  }
}
```

### 3. Host the Live Web Tracker
1. Upload `live_web_map/index.html` to a public GitHub repository (such as `she-live-map`) and enable **Settings > Pages > Branch: `main` (`/root`)**.
2. Update `DATABASE_URL` inside `live_web_map/index.html` if you connect a different Firebase Realtime Database.
3. Point `app/src/main/res/values/strings.xml` to your hosted URL:
   ```xml
   <string name="live_map_base_url">https://&lt;your-username&gt;.github.io/she-live-map/</string>
   ```

### 4. Build & Run
Run the app on a physical device or emulator from Android Studio, or build the debug APK from the terminal:
```bash
./gradlew assembleDebug
```

---

## Developers

- **Siratim Mustakim Chowdhury**
- **Ruhit Dhar Raz**
