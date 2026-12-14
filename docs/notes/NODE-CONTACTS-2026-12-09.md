# Node contact sharing and import — local 0.10.52

Nodes has a right-aligned Import node control on the Sort row. Per-node Share remains in the selected node's actions. QR generation and camera scanning are offline through ZXing; camera hardware is optional and permission is requested only for scanning. Clipboard paste is explicit.

Meshtastic uses `https://meshtastic.org/v/#` with base64url SharedContact containing public User fields and node number. Ignore/manually-verified flags, MAC addresses and unknown fields are excluded. Public User data is retained from received NodeInfo and live NODEINFO packets so exported links include the actual public key when reported.

MeshCore uses `meshcore://contact/add?name=...&public_key=...&type=...`. Full public keys and radio-reported contact types are retained; short UI IDs are never used as substitute public keys. Legacy `meshcore://<advert hex>` links are accepted by extracting public name/type/key only, without asserting signature verification or importing routes, positions or advert timestamps. Zero-hop sharing issues companion command 16 with the selected contact's full key; firmware requires a stored signed advert. It reports command acceptance or failure without claiming recipient delivery.

Import validates bounded input, contact families, key sizes and IDs before writes. The destination picker shows connected compatible radios. It reads the radio's contacts, previews the contact and destination, re-reads on confirmation, skips existing IDs, saves a private backup and pending verification record, then uses the existing RadioCopyEngine add-contact and read-back path. The destination is disconnected after successful verification so a reconnect refreshes protocol/UI caches. Private keys, settings and channels are never part of contact links or import writes. Existing contact preservation is checked; Meshtastic firmware may favorite additions or evict entries from a full database. Camera scanning and radio interoperability need physical testing.

References consulted (no official app implementation copied):
- https://github.com/meshtastic/protobufs/blob/master/meshtastic/admin.proto
- https://github.com/meshtastic/design/blob/master/standards/audits/nfc-alignment-audit.md
- https://github.com/meshcore-dev/MeshCore/blob/main/docs/qr_codes.md
- https://github.com/meshcore-dev/MeshCore/blob/main/examples/companion_radio/MyMesh.cpp
- https://github.com/meshcore-dev/MeshCore/blob/main/src/Packet.cpp
- https://github.com/meshcore-dev/MeshCore/blob/main/src/helpers/AdvertDataHelpers.h

Tests: `tests/NodeContactSmoke.java`, `tests/node-contact-ui.cjs`, and the extended native `RadioCopyUiAssertions` suite. Final results are recorded in BUILD-0.10.52.md. Published with source and APK in Beta 0.10.53 on 10 December 2026; see BUILD-0.10.53.md.
