# Implementation Plan - P2P UX Refinement & UI Polish

This plan details the refinement of the P2P joining experience, adding entrance animations for connected players, and finalizing the Dark/Light mode support.

## User Review Required

> [!IMPORTANT]
> - **Joining Flow Change**: The "Join" button will no longer open the camera by default. Instead, it will immediately start searching for nearby hosts and display them in a list. A small icon will allow switching to the QR scanner if needed.
> - **Connection Animations**: When two players connect, the `Gamedisplay` will feature a coordinated "Board Reveal" animation and pulsing markers on their respective names.
> - **Theme Persistence**: Background colors will now dynamically switch between Soft White (Light Mode) and Deep Charcoal (Dark Mode) based on system settings.

## Proposed Changes

### [P2P Setup Experience]

#### [MODIFY] [P2PSetupActivity.java](file:///C:/Users/Amitendu/StudioProjects/Game_by_Shadow_Amitendu/app/src/main/java/com/shadow/gamebyshadowamitendu/P2PSetupActivity.java)
- Update `joinBtn` logic: Trigger `initNearby()` and `nearbyManager.startDiscovery()` immediately.
- Add a "Scan QR" secondary button or icon for cases where discovery is slow.
- Implement a pulsing "Search" animation in the empty list state.

### [Game Start Visuals]

#### [MODIFY] [Gamedisplay.java](file:///C:/Users/Amitendu/StudioProjects/Game_by_Shadow_Amitendu/app/src/main/java/com/shadow/gamebyshadowamitendu/Gamedisplay.java)
- **Entrance Animation**: When `onCreate` finishes (or when P2P connects), animate the `boardCard` to slide up from the bottom.
- **Player Pulse**: Pulse the local player's name card when the game begins.
- **Marker Assign Animation**: Briefly show a large "X" or "O" overlay to confirm marker assignment to the user.

### [Aesthetics & Themes]

#### [MODIFY] [colors.xml](file:///C:/Users/Amitendu/StudioProjects/Game_by_Shadow_Amitendu/app/src/main/res/values/colors.xml)
- Optimize colors for maximum legibility in both modes.

#### [MODIFY] [game_display.xml](file:///C:/Users/Amitendu/StudioProjects/Game_by_Shadow_Amitendu/app/src/main/res/layout/game_display.xml)
- Ensure all views use `?attr/android:windowBackground` or themed references for backgrounds.

## Verification Plan

### Manual Verification
1. **Join Flow**: Click "Join" and verify the list starts populating without the camera opening first.
2. **P2P Join Animation**: Connect two devices and verify the board "slides in" and names animate.
3. **Mode Switching**: Toggle System Dark Mode and verify all backgrounds and text colors update correctly.
