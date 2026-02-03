# WiFi Phone Dialer

**A sophisticated Android VoIP system that enables real-time phone calls over WiFi networks using WebRTC technology**

<p align="center">
  <img src="client_screen.png" width="250" alt="Client Interface"/>
  <img src="call_screen.png" width="250" alt="Active Call Screen"/>
  <img src="call_screen2.png" width="250" alt="Call Interface"/>
</p>

## Overview

WiFi Phone Dialer is a distributed VoIP telephony system that bridges traditional cellular networks with modern IP-based communication. The system enables Android devices without SIM cards to make and receive phone calls through a server device that has cellular connectivity, all over a WiFi network.

This project demonstrates advanced Android development skills including real-time peer-to-peer communication, network programming, service architecture, and audio processing.

## Key Technical Highlights

### Architecture & Design Patterns
- **Client-Server Architecture**: Distributed system with WebSocket-based signaling
- **WebRTC Integration**: Peer-to-peer audio streaming with low latency
- **Service-Oriented Design**: Background services for persistent connectivity
- **MVVM Pattern**: Reactive UI with Kotlin Coroutines and Flow
- **Modular Structure**: Shared common module for code reusability

### Core Technologies
- **Kotlin** - Modern, type-safe Android development
- **WebRTC** - Real-time audio communication
- **WebSocket** - Bidirectional signaling protocol
- **Coroutines & Flow** - Asynchronous programming and reactive streams
- **mDNS** - Zero-configuration network service discovery
- **NanoHTTPD** - Lightweight embedded WebSocket server
- **View Binding** - Type-safe view access

### Advanced Features
- **Automatic Server Discovery**: Dual discovery mechanism using mDNS and subnet scanning
- **Real-Time Call Management**: Live call state synchronization between client and server
- **Contact Integration**: Native Android contacts access with search functionality
- **Audio Routing**: Intelligent audio routing during calls (speaker/earpiece)
- **Connection Resilience**: Auto-reconnection with exponential backoff
- **Server Busy Detection**: Prevents call conflicts with busy state management
- **Phone State Monitoring**: Hooks into Android telephony system
- **Background Service**: Persistent server operation with notification management
- **Permission Management**: Runtime permission handling for Android 6.0+

## System Architecture

```
┌─────────────────┐                    ┌─────────────────┐
│  Client App     │                    │  Server App     │
│  (No SIM)       │                    │  (With SIM)     │
├─────────────────┤                    ├─────────────────┤
│ • Contacts UI   │                    │ • Call Manager  │
│ • WebRTC Client │◄──── WiFi ────────►│ • WebRTC Engine │
│ • Server        │     WebSocket      │ • Audio Router  │
│   Discovery     │     Signaling      │ • Phone State   │
│ • Call UI       │                    │   Monitor       │
└─────────────────┘                    └─────────────────┘
        │                                       │
        │                                       │
        ▼                                       ▼
   User makes call                    Cellular Network
   via WiFi                           (Actual phone call)
```

### Components

#### Client Module (`client/`)
- **MainActivity**: Contact list, server discovery, and connection management
- **CallActivity**: Real-time call interface with audio controls
- **CallController**: Call lifecycle management and WebRTC coordination
- **ServerDiscovery**: mDNS and IP scanning for automatic server detection
- **WebRTCClient**: WebRTC peer connection and audio stream handling
- **SignalingClient**: WebSocket client for call signaling
- **ContactsProvider**: Android contacts integration with search

#### Server Module (`server/`)
- **MainActivity**: Server control panel and status monitoring
- **ServerService**: Background service for persistent operation
- **CallManager**: Incoming/outgoing call orchestration
- **WebRTCEngine**: Server-side WebRTC implementation
- **WebSocketServer**: NanoHTTPD-based WebSocket signaling server
- **IncomingCallHandler**: Android telephony system integration
- **PhoneStateMonitor**: Real-time phone state tracking
- **AudioRouter**: Dynamic audio routing during calls
- **MDNSService**: Network service advertisement

#### Common Module (`common/`)
- **SignalingMessage**: WebSocket protocol message definitions
- **CallState**: Shared state machine for call lifecycle
- **Constants**: Network configuration and defaults
- **NetworkUtils**: Network helper utilities

## Technical Challenges Solved

### 1. Real-Time Network Discovery
Implemented a dual-strategy discovery system combining mDNS (Multicast DNS) for zero-config service advertisement and parallel subnet scanning for networks where multicast is blocked. The scanner efficiently probes 255 IP addresses with configurable timeout.

### 2. WebRTC Signaling Protocol
Designed a custom signaling protocol over WebSocket to exchange SDP (Session Description Protocol) offers/answers and ICE (Interactive Connectivity Establishment) candidates between peers for NAT traversal.

### 3. Audio Quality Optimization
Configured WebRTC audio codecs (Opus) with optimized settings for voice communication, implementing echo cancellation, noise suppression, and automatic gain control.

### 4. Concurrent Call Management
Built a state machine to handle call states (IDLE, RINGING, ACTIVE, ENDED) with proper synchronization to prevent race conditions and ensure only one active call at a time.

### 5. Android Telephony Integration
Deep integration with Android's TelephonyManager and CallManager APIs to intercept incoming calls, monitor phone state changes, and route audio appropriately.

### 6. Background Service Reliability
Implemented a foreground service with proper lifecycle management, ensuring the server continues running even when the app is backgrounded or the screen is off.

## Features

### Client Features
- Browse and search device contacts
- Manual dialing with custom number input
- Automatic server discovery on local network
- Manual server IP configuration
- Real-time connection status indicator
- Server busy/available status
- Incoming call notifications
- Active call UI with duration timer
- Audio controls (mute, speaker)
- Call history tracking

### Server Features
- One-tap server start/stop
- Real-time connection monitoring
- Connected clients list with IP addresses
- Call status display
- Forwarding mode selection (SIM/Client)
- Persistent background operation
- Auto-start on device boot
- Notification-based controls

## Requirements

### Client Device
- Android 8.0 (API 26) or higher
- WiFi connectivity
- Microphone access
- Contacts read permission

### Server Device
- Android 8.0 (API 26) or higher
- Active SIM card with call capability
- WiFi connectivity
- Phone call permissions
- Microphone access

## Building the Project

### Prerequisites
- Android Studio Arctic Fox or later
- JDK 8 or higher
- Android SDK with API 34
- Gradle 8.2+

### Build Instructions

1. Clone the repository:
```bash
git clone https://github.com/wasimxe/WifiPhoneDialer.git
cd WifiPhoneDialer
```

2. Build the client app:
```bash
./gradlew :client:assembleDebug
```

3. Build the server app:
```bash
./gradlew :server:assembleDebug
```

4. Install APKs:
```bash
# Install client on device without SIM
adb -s <client_device> install client/build/outputs/apk/debug/client-debug.apk

# Install server on device with SIM
adb -s <server_device> install server/build/outputs/apk/debug/server-debug.apk
```

Alternatively, use the provided build scripts:
- Windows: `build_client.bat` / `build_server.bat`
- Linux/Mac: Build commands above

## Usage

### Setup

1. **Server Setup**:
   - Install server app on a device with SIM card
   - Grant all required permissions (Phone, Contacts, Microphone)
   - Tap "Start Server"
   - Note the displayed IP address

2. **Client Setup**:
   - Install client app on device(s) without SIM
   - Grant required permissions (Contacts, Microphone, WiFi)
   - The app will automatically discover the server
   - If auto-discovery fails, manually enter server IP

### Making a Call

1. Open the client app
2. Wait for server connection (green indicator)
3. Search or select a contact, or manually enter a number
4. Tap the contact or "Call" button
5. The server device will initiate the actual cellular call
6. Audio is routed through WebRTC between devices

### Receiving a Call

1. When someone calls the server device's number
2. All connected clients receive an incoming call notification
3. Any client can answer the call
4. Audio is routed to the answering client

## Network Configuration

### Default Ports
- **Signaling Port**: 8080 (WebSocket)
- **WebRTC**: Dynamic port range (negotiated via ICE)

### Firewall Configuration
For networks with strict firewall rules, ensure the following:
- UDP/TCP traffic allowed within local subnet
- mDNS multicast (224.0.0.251:5353) enabled
- WebSocket port (8080) accessible

## Project Structure

```
WifiPhoneDialer/
├── client/                 # Client application module
│   ├── src/main/
│   │   ├── java/.../client/
│   │   │   ├── MainActivity.kt
│   │   │   ├── CallActivity.kt
│   │   │   ├── call/
│   │   │   ├── contacts/
│   │   │   ├── network/
│   │   │   ├── ui/
│   │   │   └── webrtc/
│   │   └── res/           # Layouts, drawables, strings
│   └── build.gradle.kts
├── server/                 # Server application module
│   ├── src/main/
│   │   ├── java/.../server/
│   │   │   ├── MainActivity.kt
│   │   │   ├── call/
│   │   │   ├── network/
│   │   │   ├── receiver/
│   │   │   ├── service/
│   │   │   └── webrtc/
│   │   └── res/
│   └── build.gradle.kts
├── common/                 # Shared module
│   ├── src/main/java/.../common/
│   │   ├── Constants.kt
│   │   ├── models/
│   │   └── utils/
│   └── build.gradle.kts
└── build.gradle.kts       # Root build configuration
```

## Dependencies

### Core Libraries
- **AndroidX Core KTX** 1.12.0 - Kotlin extensions
- **AndroidX AppCompat** 1.6.1 - Backward compatibility
- **Material Components** 1.11.0 - Material Design UI
- **ConstraintLayout** 2.1.4 - Flexible layouts

### Networking & Communication
- **Stream WebRTC** 1.1.0 - WebRTC implementation
- **OkHttp** 4.12.0 - HTTP client and WebSocket
- **NanoHTTPD** 2.3.1 - Embedded HTTP/WebSocket server
- **Gson** 2.10.1 - JSON serialization

### Asynchronous Programming
- **Kotlin Coroutines** 1.7.3 - Async/await pattern
- **Lifecycle KTX** 2.7.0 - Lifecycle-aware coroutines

### Utilities
- **PermissionX** 1.7.1 - Runtime permission handling

## Performance Characteristics

- **Call Setup Time**: < 2 seconds (local network)
- **Audio Latency**: 50-150ms (typical for WebRTC)
- **Network Bandwidth**: ~50 Kbps per call (Opus codec)
- **Battery Impact**: Optimized with foreground service
- **Memory Footprint**: ~50-80 MB per app instance

## Security Considerations

- Local network only (no internet routing)
- No call encryption implemented (WebRTC supports DTLS-SRTP)
- Server IP address required for connection
- Permissions strictly enforced

**Note**: This is a proof-of-concept system. For production use, implement:
- TLS/SSL for signaling
- SRTP encryption for media
- User authentication
- NAT traversal with TURN servers

## Future Enhancements

- [ ] End-to-end encryption for voice streams
- [ ] Video call support
- [ ] Group calling capability
- [ ] Call recording functionality
- [ ] SMS forwarding
- [ ] Remote phone number lookup
- [ ] TURN server integration for internet calls
- [ ] Quality of Service (QoS) monitoring
- [ ] Network statistics dashboard

## Skills Demonstrated

This project showcases proficiency in:
- Advanced Android development with Kotlin
- Real-time communication protocols (WebRTC, WebSocket)
- Network programming and service discovery
- Concurrent programming with Coroutines
- Android Services and background processing
- System-level integration (Telephony APIs)
- Audio processing and routing
- Modular architecture and clean code
- Reactive programming with Flow
- Material Design UI/UX

## License

This project is open source and available for educational and personal use.

## Contributing

Contributions are welcome! Please feel free to submit pull requests or open issues for bugs and feature requests.

## Contact

For questions or collaboration opportunities:
- GitHub: [@wasimxe](https://github.com/wasimxe)

---

**Built with ❤️ using Kotlin and WebRTC**
