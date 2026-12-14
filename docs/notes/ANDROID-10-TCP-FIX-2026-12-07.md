# Android 10 connection crash — 0.10.50 (77)

The supplied 0.10.49 log from Android 10 records two main-thread NoSuchMethodError crashes in ProtoWire.Writer.bytes immediately after the TCP connection callback. The socket opened, but the first Meshtastic session message could not be encoded.

ByteArrayOutputStream.writeBytes(byte[]) requires Android API 33. Replace every production occurrence with write(byte[], offset, length), available since API 1: protobuf encoding, serial/TCP receive framing, and connectivity admin payload assembly. This also protects shared BLE/USB protocol paths on older Android versions. Reference: https://developer.android.com/reference/java/io/ByteArrayOutputStream#writeBytes(byte[]).

Application ID, signing configuration, MIT attribution and existing notices are unchanged. This is a locally authored compatibility fix for the independent Android adaptation based on OverMesh Lite. No third-party implementation was copied and publication was authorized on 7 December 2026.

Validation: `gradlew.bat assembleDebug` succeeded. TcpRadioSmoke, ConnectivityAdminSmoke and LoadingProtocolSmoke passed. ProtoWire, SerialFraming, TcpEndpoint and TcpRadio also compile with `javac --release 8`, which excludes the unsupported writeBytes method. This compilation is a focused Java API check, not an Android device test. APK metadata confirms org.overmesh.android, version 0.10.50 (77), and the signing certificate matches 0.10.49: 5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0.

APK SHA-256: f916679dc5e528fc5c93a2872fcae70cc0e8abd861ed966cae5aaa1c763b7c00.

Physical verification remains pending: install the corrected APK as an update on an affected Android device, retry the same TCP endpoint, and confirm initial nodes/channels, Chat selection, send/receive and reconnect. A successful build or local socket test does not establish physical radio compatibility. The earlier MC/MT Bluetooth, simultaneous connection, Contacts scrolling and gesture/three-button inset checks also remain pending.

