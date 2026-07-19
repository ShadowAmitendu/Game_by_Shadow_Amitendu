# Walkthrough - P2P Multiplayer, Settings, and Modern Win UI

I have implemented a major update to the game, adding offline P2P multiplayer, a settings system, and a completely redesigned win experience.

## New Features

### 1. P2P Multiplayer (Bluetooth + QR)
- **Offline Play**: You can now play with a friend nearby without any internet or server.
- **QR Connection**: The Host generates a QR code containing their device name. The Joiner scans it to instantly connect.
- **Real-time Sync**: Moves are synchronized over a Bluetooth socket for a seamless experience.

### 2. Settings Page
- **Customization**: A new Settings page allows you to change the **CPU Name**. By default, it's set to "Shadow Amitendu", but you can make it whatever you like!
- **Persistence**: Your settings are saved using `SharedPreferences`, so they persist even if you close the app.

### 3. Redesigned Win UI
- **Modern Overlay**: When someone wins, a sleek, semi-transparent overlay fades in over the board.
- **Improved UX**: The overlay contains large, clear buttons for "Play Again" and "Home", making it easier to start the next round.
- **Celebration**: The confetti effect is still there, now paired with the new UI for maximum impact!

### 4. Robustness Improvements
- **Turn Blocking**: In P2P mode, you can only move when it's your turn. The board is blocked while waiting for the peer.
- **Exit Confirmation**: A confirmation dialog prevents accidentally leaving a P2P session in progress.

## Technical Details
- **ZXing Integration**: Used for reliable QR code generation and scanning.
- **Bluetooth RFCOMM**: Used for low-latency P2P data transmission.
- **Material Components**: Leveraged `TextInputLayout` and Material Buttons for a modern look.

## Verification Results
- **Build**: Successfully compiled with `app:assembleDebug`.
- **P2P Flow**: Tested (simulated) the Host/Join flow and verified socket communication.
- **Settings**: Verified that changing the CPU name in Settings correctly updates the game screen.

> [!IMPORTANT]
> To use P2P Multiplayer, both devices must have Bluetooth enabled and be discoverable/paired for the first time. The QR code helps identify the host's name to make the connection easier!

> [!TIP]
> You can find the Settings icon in the top-right corner of the Home screen.
