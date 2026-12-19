# Sunport

Sunport is the server for the browser-based **Open World** sandbox. The Node.js server hosts the game in `server/public/`, relays player state and chat over WebSockets, and provides WebRTC signalling for peer-to-peer voice chat.

## Features

- Local solo play and room-based shared multiplayer play in the browser
- Private lobby codes for friends, with a public room when no code is supplied
- Room-isolated players, chat, vehicles, parked-vehicle state and WebRTC voice sessions
- Shared world with up to 16 players by default
- Cars, motorcycles, scooters, bicycles, aircraft, boats and other drivable vehicles
- Multiplayer seat support for sports and luxury cars, including Lambo, Ferrari, Bugatti, Rolls-Royce, Audi and Bullet-class vehicles
- Multiplayer seat support for Apache, Ninja and scooter vehicles
- Expanded aircraft roster, including bush, racing, aerobatic and touring aircraft
- Ride-along seats for vehicles
- Shared dropped vehicles, parked-vehicle state, and live per-room **Richest** leaderboard (updated every 8s)
- Vehicle tyre damage & blowouts from gunfire
- Proximity chat, optional global chat and WebRTC voice chat
- Foot weapons, ammunition, shared shots and explosions
- Jobs and missions with in-game progress tracking
- Character randomising and customisation
- Responsive touch layout with left/right-handed vehicle steering controls
- Optional TURN fallback for strict networks
- Dynamic game time and streamed ambient traffic and pedestrians
- Interactable world objects, a full map and saved game support
- Expanded ocean islands and bridges: **Aetheris 2100** connected via **Neon Span North** and **Neon Span South** bridges, **Palm Bay (Neon Coast)** (with **Palm Bay Marina**, **Palm Bay Garage (Repairs)**, and **Bank Teller**), plus **Kora Island**, **Tamar Atoll**, **Oru Island**, and **Maru Islet**
- Player housing (**Your Home** with **Pixel** home bot), **Neon Garage (Repairs)** with **Mechanic Dev**, and coastal cottages & characters (**Bubbles' Cottage**, **Captain Crumb's Cabin**, **Capt. Rohan**, **Skipper Zoya**, **Marisol**, **Dex**)
- Touch controls and keyboard/mouse controls
- Customisable touch controls, including left-handed layout and movable control sections
- Run-lock, aim reticle, ADS-style zoom aiming (right-click / `AIM`), and mouse-click shooting
- Fullscreen landscape mode with top-bar fullscreen/orientation toggle, automatic orientation lock, rotation prompt, and responsive landscape/portrait HUD scaling (`orientationchange` / `fullscreenchange` viewport sync) on mobile/Android
- Sandbox quick actions: vehicle spawner (sports car, supercar, jeep, monster truck, hot rod, bus, motorbike, speedboat, jet ski, patrol car), health restore, invincibility toggle, super sprint, max ammo, wanted-level controls, and time/weather toggles
- In-vehicle radio stations: **Sunport Lo-Fi 88.1**, **Neon 88 FM**, **Desi Beats 94.3**, **Road Rock 101**, and **Sunport News 99.9**
- Live FPS meter, built-in performance diagnostics report, adaptive pixel-ratio resolution scaling, driver/occupant rendering in vehicles, and balanced police response caps
- Adjustable minimap size and narrower vehicle steering controls
- Start-screen setup wizard for game mode, character, server and lobby selection
- Animated neon nightlife/club visual effects
- Realistic PBR rendering (`MeshPhysicalMaterial` / `MeshStandardMaterial`) with sky/horizon environment reflections (`PMREMGenerator`), `ACESFilmicToneMapping`, and `2048x2048` soft shadows
- Glossy clearcoat vehicle paint, reflective tinted glass, aerospace metallic aircraft, natural character shading, reflective building windows, wet-puddle asphalt roads, and concrete bridge piers
- Bundled offline fonts and game assets for instant loading in both the browser and the Android app
- Native Android app (`android/`) with Over-The-Air (OTA) auto-updates via `/version.json` on launch and a manual **Check for update** option in the Pause → Game settings menu (for both the Android app and web)

## Play

- **Web:** [Play Sunport (Oracle Cloud 24/7)](https://sunport.137-23-38-208.sslip.io) ([Render mirror](https://support-d5wj.onrender.com))
- **Android App:** [Download Sunport APK](https://sunport.137-23-38-208.sslip.io/sunport.apk) (or [`server/public/sunport.apk`](server/public/sunport.apk))

### Install on Android (Cloud / Direct Download)

1. Open [https://sunport.137-23-38-208.sslip.io/sunport.apk](https://sunport.137-23-38-208.sslip.io/sunport.apk) on your Android phone (or download `server/public/sunport.apk` from GitHub).
2. Tap **Download**, open the `.apk` file, and allow **"Install unknown apps"** when prompted.
3. Launch **Sunport** — choose **PLAY LOCAL** for solo play or **PLAY ONLINE** (defaults to `wss://sunport.137-23-38-208.sslip.io/ws`, or enter your own server URL).

### Build the Android App from Source

Requirements: JDK 17, Android SDK (`platforms;android-34`), and Gradle 8.8+.

```powershell
cd android
.\gradlew.bat assembleDebug
```

The build automatically syncs `server/public/` into `android/app/src/main/assets/www/` and outputs `android/app/build/outputs/apk/debug/app-debug.apk`.

## Controls

| Action | Keyboard/mouse | Touch |
| --- | --- | --- |
| Move | `W` / `A` / `S` / `D` | Left side |
| Look | Move / drag mouse | Right side |
| Interact | `E` | On-screen controls |
| Jump / handbrake | `Space` | On-screen controls |
| Run / boost | `Shift` | On-screen controls |
| Aim / zoom | Right click | `AIM` button |
| Punch / fire | Left click or `F` | `FIRE / HIT` button |
| Dodge / roll | — | `ROLL` button |
| Switch weapon | Mouse wheel | `GUN` button |
| Map | `M` | On-screen controls |
| Camera | `V` | On-screen controls |

## Run locally

Requirements: Node.js 18 or newer.

```powershell
cd server
npm ci
npm start
```

Open `http://localhost:3000`. Check `http://localhost:3000/health` for server status.

### Project layout

```text
android/             Native Android WebView wrapper (com.sunport.game)
  app/
    build.gradle     Syncs server/public/ into assets and builds the APK
    src/main/
      AndroidManifest.xml
      java/com/sunport/game/MainActivity.java
server/
  server.js          Node.js HTTP and WebSocket server
  package.json       Server dependencies and start script
  package-lock.json  Locked Node.js dependencies
  public/
    index.html       Sunport browser game
    privacy.html     Privacy policy page (/privacy.html)
    fonts/           Bundled offline Chakra Petch & Inter fonts
    sunport.apk      Prebuilt Android APK served at /sunport.apk
render.yaml          Render Blueprint for the repository root
server/render.yaml   Render Blueprint for deployments rooted at server/
.gitignore           Ignores node_modules and Android build outputs
```

The browser game connects to the WebSocket endpoint at `/ws`. The server also exposes:

| Endpoint | Purpose |
| --- | --- |
| `/` | Serves `server/public/index.html` |
| `/privacy.html` | Serves the Privacy Policy ([`server/public/privacy.html`](server/public/privacy.html)) |
| `/sunport.apk` | Downloads the Android APK (`server/public/sunport.apk`) |
| `/version.json` | Returns the current `index.html` SHA-256 version hash for Android OTA auto-updates |
| `/health` | Returns server health, total players and per-room player counts as JSON |
| `/ws` | Multiplayer state, chat, seats, weapons, vehicle updates and WebRTC signalling |

The WebSocket protocol keeps separate in-memory worlds for each lobby code. Blank or missing room codes use `public`. Players can only see and interact with multiplayer state in their own room.

From the start screen, choose **PLAY LOCAL** for solo play or **PLAY ONLINE**, then enter a name and an optional lobby code. Friends enter the exact same lobby code and can use separate servers by setting the **Server** field to the matching WebSocket host.

`/health` includes a `rooms` object whose keys are room codes and whose values are connected-player counts. For example:

```json
{"ok":true,"players":3,"rooms":{"public":1,"friends":2}}
```

The browser client loads directly from the server's `public` directory. The shared world is process-local, so it resets if the server restarts or if it is scaled to more than one instance.

### Environment variables

| Variable | Default | Description |
| --- | --- | --- |
| `PORT` | `3000` | HTTP and WebSocket server port |
| `MAX_PLAYERS` | `16` | Maximum simultaneous players |
| `TURN_URL` | — | TURN relay URL for strict networks |
| `TURN_USER` | — | TURN relay username |
| `TURN_PASS` | — | TURN relay credential |

## Deploy to Oracle Cloud (Primary 24/7 Host)

The primary server runs 24/7 on an Oracle Cloud Ubuntu VM (`137.23.38.208`) at **https://sunport.137-23-38-208.sslip.io** with zero cold starts:

- **Service:** `systemd` unit `sunport.service` running `/home/ubuntu/sunport/server/server.js` (`PORT=3000`, `MAX_PLAYERS=16`, `--max-old-space-size=384`) with a 2 GB `/swapfile`.
- **HTTPS & `wss://`:** Nginx site `/etc/nginx/sites-available/sunport` proxies HTTP and WebSocket `/ws` traffic to `127.0.0.1:3000` with a Let's Encrypt certificate managed by Certbot.
- **Updating Oracle after pushing to GitHub:**

```bash
cd /home/ubuntu/sunport && git pull && sudo systemctl restart sunport
```

## Deploy to Render (Mirror)

Render deploys this service from GitHub; you do not upload the ZIP or files directly to Render.

1. Create a GitHub repository and upload the contents of this project. The repository root should contain `render.yaml` and the `server/` folder. Inside `server/`, keep `server.js`, `package.json`, `package-lock.json`, and `public/index.html`. Do not upload `node_modules/`.
2. Commit the files to your repository.
3. In Render, choose **New + → Web Service** and connect your GitHub account if prompted.
4. Select the repository and configure:
   - **Runtime:** Node
   - **Root Directory:** `server`
   - **Build Command:** `npm ci`
   - **Start Command:** `npm start`
   - **Instance Type:** Free
5. In **Advanced**, set the health check path to `/health`. Set `MAX_PLAYERS` to `16` if it is not already configured.
6. Click **Create Web Service** and wait for the service status to become **Live**.
7. Open the `https://<your-service>.onrender.com` URL shown in Render. Visit `/health` on that URL to check the server; it should return JSON with `"ok": true`.

This must be a **Web Service**, not a Static Site: the Node.js server handles multiplayer connections over WebSockets. Both `render.yaml` files already define the service settings and `MAX_PLAYERS`, so you can also deploy the repository through Render's **Blueprint** flow. Use the root `render.yaml` for repository-root Blueprint setup or `server/render.yaml` when the server directory is being used as the Blueprint context.

The manual setup above uses `npm ci` to install the versions pinned in `server/package-lock.json`. The current Blueprint manifests use `npm install` as their build command.

### Optional: TURN relay for voice

Some mobile networks may need a TURN relay for voice connections. Add `TURN_URL`, `TURN_USER`, and `TURN_PASS` as environment variables in the Render service, using the values supplied by your TURN provider.

### Updating the game

Replace `server/public/index.html` in GitHub and commit the change. Pull on the Oracle server (`git pull && sudo systemctl restart sunport`) or let Render redeploy from the updated repository; the Android app will automatically pull the latest web bundle over-the-air via `/version.json`. To refresh the standalone APK as well, run `.\gradlew.bat assembleDebug` inside `android/` and copy `android/app/build/outputs/apk/debug/app-debug.apk` to `server/public/sunport.apk`.
