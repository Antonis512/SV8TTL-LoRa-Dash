# SV8TTL LoRa Dash

**Beta · User manual**  
Current source manual · 2 January 2027 · application version **0.11.16 (100)**

Language: **English** · [Ελληνικά](USER-MANUAL-el.md)

Newer features have their own guides: [map sharing, ATAK and Tactical mode](docs/guides/SV8TTL-LoRa-Dash-map-sharing-guide.pdf) and [MECP emergency messages](docs/guides/SV8TTL-LoRa-Dash-MECP-guide.pdf) (PDF, English and Greek). The [README](README.md) has a short overview of everything the app does.

SV8TTL LoRa Dash is a standalone Android app for connecting to MeshCore and Meshtastic radios through Bluetooth Low Energy, USB serial, or optional TCP/Wi-Fi. Multiple radios can be connected simultaneously, including more than two and a mix of both families: the app sets no fixed device-count limit, but the practical maximum depends on the phone and connections and has not yet been established by physical testing. Chat provides two device viewing slots, with selectors for switching between all connected radios. BLE/USB radio messaging works without internet, a Windows computer, or a TCP radio connection.

**New to mesh radio?** Untrained Member Mode gives you one Chat screen to choose a destination, send a message or your phone’s location, and reply. Set up **Contacts** first. This is your address book for people: one person can have both a MeshCore (MC) and a Meshtastic (MT) node. You can then choose which contacts and channels to make available in member mode.

This is an independent Android adaptation based on OverMesh Lite, incorporating original OverMesh assets. It is not an official OverMesh release. Credits and notices are available in **Config → About** and [LICENSE](LICENSE).

The pictures show the app interface rendered at phone size with fictional names, IDs, messages and readings. Physical radio and phone checks are tracked in [PHONE-TESTS.md](PHONE-TESTS.md).

## Changes in 0.11.16

2 January 2027. Full list: [release notes](docs/notes/BUILD-0.11.16.md).

- **Verify last copy** no longer fails a copy because a node's name, role or model changed after the copy; nodes change those themselves. A copied node passes when its number and key match. If a name differs, **Copy verified** shows both names. Channels and settings are checked as strictly as before.

## Changes in 0.11.15

2 January 2027. Full list: [release notes](docs/notes/BUILD-0.11.15.md).

- **Same radio, new number?** After updating a radio from Meshtastic 2.7 to 2.8 it gets a new node number. The app now connects it and offers **Move them** to bring its chats, history and settings to the new number. This cannot be undone, so make an **App backup** first.
- **Copy Radio in the background:** a window shows the progress; **Continue in background** lets the copy go on, also with the screen off. The radio being copied to refuses other actions with the reason; your other radios work as usual.
- **Shortened names** from Meshtastic 2.8 no longer cause "Copy not verified". **Only favorites** lists just the source's favorites.
- **USB:** nRF52 radios now get the "ready" signal they wait for.

## Changes in 0.11.14

2 January 2027. Full list: [release notes](docs/notes/BUILD-0.11.14.md).

- **Copy Radio** never overfills the destination radio: if too many nodes are selected, it shows the counts first and offers **Stop**, **Choose fewer** or **Copy what fits**.
- Favorites already on the destination are protected, and after a copy only the source's favorites stay favorites.
- Settings and channels are sent first; **Verify last copy** then checks them and offers **Add nodes**.
- The lists now say which radio is the **source** (copy FROM) and which the **destination** (copy TO).

## Changes in 0.11.13

29 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.13.md).

- **@ mentions**: type **@** in the message box to pick a node to mention. Received mentions show the node's name; tap one to open the node's actions.
- **Reply with MECP**: tap a received MECP message and choose **Reply with MECP** to answer with a Response code.
- **MECP**: messages with extra spaces between codes now get their map pin and ATAK copy.
- **Meshtastic connection**: the app tells the radio every 30 seconds that the phone is still there, so radios that close idle connections keep them open. It does not help with a weak Bluetooth signal or range.
- **Node histories**: Signal report, Statistics, MT Ping and Traceroute history from a node can show one or all of your radios. See [One or all of your radios](#one-or-all-of-your-radios). The MT Ping log also opens while the radio is disconnected.
- **Request timeouts**: new defaults, 15 s for MT Ping and 45 s for the others; MT Ping and MC Ping are now separate.

## Changes in 0.11.12

26 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.12.md).

- **Traceroute history**: new **SNR** graph (how we heard them and how they heard us) and **RSSI** graph (how we heard them). See [Traceroute history](#traceroute-history).
- **Node statistics**: the request now works for a node saved on the phone even when the radio no longer lists it, and each refusal says the real reason.

## Changes in 0.11.11

24 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.11.md).

- **Traceroute history**: every traceroute you send is saved, with graphs of hops and round-trip time, filters by node and date, and delete by date. See [Traceroute history](#traceroute-history).
- **Node settings**: nodes no longer show **Settings: Unknown**. They show the LoRa settings of your radio that heard them, or **via MQTT** for nodes that came over the internet.

## Changes in 0.11.10

23 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.10.md).

- **Contact names in Chat**: received messages show the name of the contact a node is linked to, beside the sender's name, in channels and DMs. If the node also has a name set with **Enter Name**, Chat shows the contact name.

## Changes in 0.11.9

22 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.9.md).

- **Copy to my radios**: give a node that only one of your radios has heard to your other radios of the same network, so they can message it too. Open the node in **Nodes** or under its person in **Contacts**. See [Copy to my radios](#copy-to-my-radios).
- **Message times**: Meshtastic messages that waited on the radio while your phone was away show the time the radio received them, not the time you connected.
- **Connect Selected** in **Config → My Nodes** no longer looks greyed out when a disconnected radio is ticked.

## Changes in 0.11.8

21 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.8.md).

- **MT Ping**: a silent check that a Meshtastic node can be reached, now or at a scheduled time, with a log of the last 50 pings. Open a node in **Nodes** and tap **MT Ping**. See [MT Ping](#mt-ping).
- **Verified delivery**: with Meshtastic firmware 2.8.1 or newer on both radios, DM ticks read **Delivered to recipient · verified**.
- **Message times**: a received message is never dated after the moment your phone got it, so it no longer appears below your own reply.

## Changes in 0.11.7

21 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.7.md).

- **Store & Forward**: messages replayed by a Meshtastic Store & Forward server show **Via S&F** before the hop count. Each replay is also listed in the debug log (Config → Export debug log).

## Changes in 0.11.6

21 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.6.md).

- **New messages in Chat**: the unread line says what is new (for example "2 new messages · 1 reaction"), new messages have an accent edge, and a **↓ N new messages** button appears when messages arrive while you read further up. Messages you saw at the end of a chat no longer bring back unread badges.
- **Reactions**: a reaction to your own message notifies you like a message and jumps to it. A long tap on a reaction lists who reacted with what.
- **Message order**: messages with a missing or wrong clock (Meshtastic and MeshCore) use the phone's time and no longer appear in the wrong place in history. The app also sets the time of a connected Meshtastic radio.
- **Delivery ticks**: confirmations that arrive after a reconnect are no longer lost (Meshtastic and MeshCore DMs).
- **Reach**: Meshtastic messages use the radio's own hop limit (up to 7) instead of always 3.
- **Favourites**: Add to Favorites works at once for Meshtastic nodes first heard after connecting.

## Changes in 0.11.5

18 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.5.md).

### MeshCore room servers

1. In **Nodes**, open the room server and tap **Log in**.
2. Enter the room password. Tick **Remember password on this phone** to keep it, and **Log in automatically when this radio connects** to log in by itself next time.
3. Tap **Log in**. The room shows your access: **Admin**, **Read and write** or **Read only**. A wrong password may still give read-only access if the room allows it.

Logging in lets you post and brings the posts you missed. Each post shows the name of the person who wrote it. **Req status** on a room server opens the **Room server status** window. Room passwords stay on this phone and are not saved in backup files.

### Meshtastic Store & Forward

Replies from a Meshtastic Store & Forward server now appear in Chat. Replayed messages go to their channel or DM with the original sender and time; other server replies (history, statistics) show as a direct message from the server. From 0.11.7, a replayed message shows **Via S&F** before its hop count in the bubble's grey line, and **Config → Export debug log** lists each replay (without the message text).

## Changes in 0.11.4

17 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.4.md).

- **Connect known nodes**: a radio that is off or out of range is skipped and the others still connect. Saved Wi-Fi radios are tried too.
- **Sounds**: message and geofence sounds play in the background whenever their own sound switch is on. **Background message notifications** now controls only the pop-up previews.

## Changes in 0.11.3

16 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.3.md).

- **Tactical screen**: a **Tracks** button. Off shows only each person's latest position, without lines or older pins.
- **Marks**: a **Firefighting** group of types (water point, fire hydrant, water tanker, fire engine, command post, ambulance and more). Infantry and Armour are now at the end of the Type list. See the [map sharing guide](docs/guides/SV8TTL-LoRa-Dash-map-sharing-guide.pdf).

## Changes in 0.11.2

15 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.2.md).

- **Map filters**: the Channels filter lists every channel of your connected radios. The filters are now called **Team members – Groups**, **Team members – Contacts** and **Map items – Channels**. On the Tactical screen, team members' nodes have a blue ring.
- **Marks**: your marks stay on your map, dimmed, after they expire for the recipients. Meshtastic marks add a 📍 line in the chat with **View on map**.
- **Sound**: message sounds keep playing when you lock the phone with the app open.

## Changes in 0.11.1

15 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.1.md).

- **Tactical screen**: no clock in the top strip; hold a finger on the coordinates to copy them; **Delete** on the mark card; the send result shows under **Send**; Messages open full screen (× returns to the map); the Team panel has its own **Filters**, shared with the Map.
- **MECP**: the People field is now **Number of people affected (Pax)**.
- **Map**: Clear filters and Search nodes line up with the filter boxes.

## Changes in 0.11.0

15 December 2026. Full list: [release notes](docs/notes/BUILD-0.11.0.md).

- **Map sharing over LoRa.** Send marks, overlays (lines, areas, rectangles, circles) and geofences to private channels and contacts. Update them, delete them for everyone or let them expire. Marks can carry a tactical symbol and type, including fire, wildfire and smoke. See the [map sharing guide](docs/guides/SV8TTL-LoRa-Dash-map-sharing-guide.pdf).
- **Tactical mode and Tactical screen.** Turn on in **Config → Tactical mode**. The Tactical screen is a full-screen map with MGRS coordinates, Team list, target card, ruler, chat over the map and night colours.
- **ATAK.** Positions, chat and marks are exchanged with ATAK users over Meshtastic (compatible with ATAK).
- **MECP emergency messages.** Write and read MECP coded messages; choose their language in **Config → MECP language**. See the [MECP guide](docs/guides/SV8TTL-LoRa-Dash-MECP-guide.pdf).
- **Bluetooth off.** The question now offers Yes, YES and do not ask again, No, and NO and do not ask again. Change the remembered answer in **Config → Add Radio Connections → When Bluetooth is off**.
- **Rotation.** Turning the phone no longer disconnects the radios.
- **Busy chats.** Each chat keeps its newest 500 messages in memory; older ones are still saved and **Load older** reads them back.

## Language and recent features

### Select the interface language

Open **Config → Language (Γλώσσα) → Select Language (Επιλογή γλώσσας)**. Select **English** or **Ελληνικά**, then **Apply / Εφαρμογή**. Cancel leaves the current choice unchanged. The white Language heading and its button sit above Check for Updates, separated by a blank line.

The choice is saved on the phone and applies to normal and member mode. Leaving member mode does not reset it. Names, channel names, message bodies, drafts and technical identifiers remain unchanged. Unmapped text falls back to English. The existing member-mode flags use the same language preference.

### Persistent messages and locations

**P. Msg** and **P. Location** sit above the message box, before **Send position**. Member mode places them before **Send my location**. Choose a connected node and destination first.

For **P. Msg**, enter the message, an interval of at least **2 minutes**, and an optional expiry or maximum retry count. The maximum counts retries after the first transmission. Each message must fit one radio packet. Confirmation is automatic: MT mesh/relay/delivery evidence or matching MC channel-repeat/direct-delivery evidence stops retries, as does a linked reply. A later unlinked direct message offers **Mark answered / Stop**; it does not silently mark the message answered. Mesh acceptance and recipient delivery remain distinct outcomes. MC direct messages require recipient acknowledgment; repeater hearing alone is not treated as direct delivery.

For **P. Location**, the first qualifying phone position is sent, then another is sent only after both **100 m** of movement from the last sent position and the configured interval of at least **2 minutes**. A fix must be no more than **30 seconds** old with Android-reported horizontal accuracy of **25 m or better**. Inadequate fixes wait; an acknowledgment does not stop ongoing location sharing. Stop it explicitly or set an expiry.

Automatic sends yield to manual sending and composition. While you are composing, a due job waits **45 seconds** before checking again; this does not consume a retry. Restarted jobs return paused and require **Resume**. Reconnection does not send a catch-up burst. Android background scheduling can delay checks. The foreground notification offers **Stop all persistent** while jobs are active.

### Shared-location trails and map retention

Incoming tracked positions show a named marker at the newest report and APRS-style arrows from older to newer reports. Duplicate or stationary samples do not add movement segments, and gaps over **30 minutes** are not connected. MT groups repeated Location waypoints by sender and waypoint ID. New MC persistent channel reports include a sender identifier; older untagged MC channel markers remain separate because names alone are ambiguous. Channel-supplied identity is identified in the popup.

Received positions, tracks, received marks, heard events and geofence alert history older than **30 days** are removed. Stale node coordinates are cleared. Nodes not heard for **30 days** leave the Map and Nodes, and their saved records are deleted from this phone; favourites, your own radios and nodes linked to a person are kept. While a radio is connected, such nodes are also deleted from the radio's own node/contact list, one at a time (checked every 15 minutes); Meshtastic ignored nodes and nodes never heard are left on the radio. Messages and names are not touched. A node heard again comes back. Cleanup runs when the app starts, each minute while running, and during map reads and backup processing. Saved manual marks, geofences, overlays and offline maps remain. Restoring an old backup does not revive expired map history.

### Contacts, signal and refresh timing

Contacts uses a **Group** dropdown: **All groups**, **No group**, or one saved group. This controls which contact profiles are shown; it does not change their group assignments or the separate Map group filters.

Signal Quality graphs, statistics and reception details show only confirmed **0-hop RF reports**. Relayed, unknown-hop and MQTT reports are excluded from this view. Received RF signal reports update the sender's **Last heard** record.

While visible, Nodes refreshes after incoming events, batched by about **200 ms**, with no fixed polling interval. Map refreshes after relevant events, batched by about **300 ms**, and additionally every **60 seconds**. Storage and rendering add latency. These refreshes do not request new radio transmissions.

The sections below retain earlier version notes and illustrations. Current behavior described here takes precedence. Physical MC/MT, GPS and Android inset tests remain pending.


## Android contact linking

Open a contact and choose **Link Android Contact** (or **Refresh from Android**). Select the Android contact. Phone numbers, emails, addresses and notes are selected by default and merged without duplicates; other fields can be selected for replacement. Choose **Review profile**, then **Save Contact**. If Android blocks detail access, allow the Contacts permission prompt to retry. Denial leaves the app contact unchanged. Android contacts are never modified. **Call** opens the phone dialer with the saved number.

## Changes in 0.10.37

### Contacts and receiving devices

Within a person's **Contacts → Nodes**, each unique network/node ID appears once, even when several of your radios have recorded it. These repeated observations are not additional person records. Different IDs stay separate even when their names match. The card lists receiving devices; expand it to see each device's identity, connected/offline status, last-heard time and favorite status. Unknown hearing times remain unknown. The star on a grouped card means a favorite on at least one matching receiver.

Use **Receiving device** to filter observations. With several receivers, **Use device for node actions** selects the radio for requests and other actions. Offline records remain viewable, but do not enable live radio requests. Personal records and assignments are preserved. In **Nodes**, tapping a node shows the same **Receiving devices** section, including available records from other saved radios; the existing per-network device selectors still control the node list and actions.

Saved assigned-node names accept newer timestamped radio reports and reject older or conflicting equal-time reports. Personal names and custom assignment labels remain unchanged. This protection survives saved contact data restoration. A remote MT cached node list has no name-specific timestamp: an unknown-age report can fill an empty name, but cannot overwrite an existing one. A later timestamped name report is needed to confirm a rename.

### Connection and channel controls

- **Config → My Nodes → Connect Selected** enables when at least one checked radio is disconnected and not already connecting. Selection is retained through radio-list refreshes. Checking a radio does not itself start a connection.
- **Config → My Nodes → Manage → Copy channels between radios** copies one chosen channel at a time. Connect two radios of the same family, wait for loading to finish, open Manage on the source radio, then choose destination and channel, and confirm. The source must report its key; the destination must report an empty slot. Duplicate names, changed source data or changed connections stop the copy. Check the destination's **Manage → Channels** result: submission alone is not confirmation; matching radio read-back is required. This does not copy Contacts, node lists or radio presets.
- **My Nodes → Manage → Channels → Remove** removes a secondary channel after confirmation and radio read-back. The primary/default slot is protected. Saved message history is retained. After an unconfirmed operation or timeout, reconnect and inspect the radio before retrying.
- Own radios remain visible in Nodes. MeshCore self entries show available local statistics and a phone-local favorite; this is not a radio-synchronized favorite.
- Composer **A− / A+** controls remain visible while typing on short screens. Timed notification silence now explicitly asks for the minutes in the editable field below.

Physical MC/MT interoperability and Android gesture/three-button/keyboard inset checks remain pending. Node-list copying is not implemented.

## Changes in 0.10.36

- DM now has **Send position** above **Reply**, for both MC and MT, with phone location confirmation and recipient checks. Message drafts are preserved.
- Send controls keep their normal size while typing. On short screens, channel/user and text-size toolbars temporarily hide while editing to keep the controls above navigation.
- **Config → Notifications → Silence Notifications** supports All, Contact, or Node, until restored or for a chosen number of minutes. Contact silencing follows assigned nodes. Messages continue to be received and saved.
- Direct signal details are hidden for relayed, unknown-route and MQTT receptions, including stale direct samples on MT nodes now marked as relayed. Detailed Signal Quality history remains available.
- The Copernicus download option is removed for now. Existing offline packs remain usable; PMTiles import remains available.
- Favorites synchronize with compatible connected MC/MT radios; contact favorite/assignment changes update assigned-node favorites. Radio confirmation and physical testing are still required.
- MT nodes offer Ignore/Unignore, with **Manage Ignored** in Config. Per-node geofence exclusions are reversible from Nodes and geofence alert history.
- The old **Heard directly (0 hops)** Nodes filter has been removed; hop-count sorting remains.

Physical phone/radio validation remains pending.

## Changes in 0.10.35

- Chat device pickers retain your choice while Android switches radios, including when returning from a third device.
- **Send position** appears above **Send** in channel Chat and above **Reply** in DM. It gets the phone location and asks for confirmation before sending to the selected radio/channel or DM recipient. Changing the recipient/device or disconnecting before confirmation prevents sending. Any unsent message draft is preserved.
- **Templates** and **Save template** sit below the composer font controls and above the text box. Both appear only while writing.
- **Heard directly (0 hops)** also excludes MT nodes whose reported hop count is positive despite an older zero-hop sample.
- Missing MT reception settings fall back to the receiving device's known preset. Recorded reception settings take precedence.
- Map **Search nodes** is inside the styled filters frame. Selecting a node no longer adds a Selected line above the map.
- Grouped map markers show a short node label and a gold **+N** badge for additional nodes. **+1** means two nodes in total. Tap to open the complete list.

Physical phone/radio validation remains pending.

## Changes in 0.10.34

### Chat and Nodes

The channel selectors beneath the device names now use brighter, bolder text. Choices still come from the selected radio.

In **Nodes**, linked contact names appear beside the node name. In **Chat**, they appear beside the sender's name in channels and DMs; if the node also has a name set with **Enter Name**, Chat shows the contact name. Expand a node to see its latest recorded signal report for the receiving radio: SNR, RSSI when available, time and reception settings. Green, yellow, orange and red indicate progressively poorer readings using Meshtastic signal-meter thresholds. SNR depends on the recorded spreading factor/preset; unknown settings remain unrated. Relayed readings describe the final hop. MeshCore V3 direct messages provide SNR but not RSSI; older or missing samples remain unavailable.

**Heard directly (0 hops)** filters by the latest recorded reception with zero incoming hops, excluding MQTT. It does not guarantee current reachability. The availability field has been removed.

**Show on map** centers and zooms to the node and opens its details. The button is greyed out when coordinates are unavailable. A saved position is not necessarily current.

### Contacts: Groups

Contacts categories are now named **Groups**; existing memberships are preserved. A contact can belong to several groups, displayed one beneath another. In **Edit → Groups**, use **Add to group** to choose an existing group. Selected groups appear beside the dropdown. Use the × beside a group to remove that membership, then **Save Contact**. **New group / Add group** creates a group. **Contacts → Tools and import → Groups** manages group names and deletion; deleting a group keeps its contacts. Log categories remain separate.

### Map filters and search

- **Groups** selects one or several groups. Multiple groups show the combined nodes of their contacts. **All groups / all nodes** removes the group restriction; × removes an individual group filter.
- **Contact** narrows the map to nodes assigned to one person. **Device** selects the receiving radio. These filters combine with the group, network, role, settings and date filters. Clear filters restores all nodes.
- **Search nodes** searches all saved nodes by partial name or key, ignoring case and current filters. Results show network and key. Nodes without coordinates are greyed out. Selecting a positioned result clears filters, centers and zooms the map, and opens its details. Multiple receiver records produce one result per node.
- Tapping a node shows linked contact names above its radio details.

### Included from 0.10.33

Per-radio channel management and MeshCore utilization history are available. A geofence can issue a **possible entrance** notification as soon as any part of a Meshtastic shared-position uncertainty circle overlaps it; the whole circle need not enter. Continuous overlap does not repeatedly trigger the same entrance alert.

These changes still require physical MC/MT radio and phone testing. In particular, check connection/reconnection, initial nodes/channels and Chat selection, simultaneous connections, Contacts scrolling, and Android gesture/three-button navigation and keyboard insets. For automatic sharing, use P. Location as described above. Signal history is not included in Full App Backup.


## Contents

1. [Install and connect](#1-install-and-connect)
2. [Find your way around](#2-find-your-way-around)
   - [Config controls](#config-controls)
3. [Use Chat](#3-use-chat)
   - [Set up Contacts and Untrained Member Mode](#member-guide)
   - [Long-press actions in Chat](#chat-hold)
4. [Save preset messages](#4-save-preset-messages)
5. [Understand sending and delivery](#5-understand-sending-and-delivery)
6. [Split messages and send to multiple destinations](#6-split-messages-and-send-to-multiple-destinations)
7. [Explore Nodes and signal information](#7-explore-nodes-and-signal-information)
   - [Use Map offline](#use-map-offline)
8. [Notifications and background use](#8-notifications-and-background-use)
9. [Back up and restore](#9-back-up-and-restore)
10. [Update the app](#10-update-the-app)
11. [Troubleshooting](#11-troubleshooting)

## 1. Install and connect

You need an Android 8.0 or newer phone with a working Android WebView provider, a compatible MeshCore or Meshtastic radio, and Bluetooth, a USB data connection, or a reachable compatible TCP endpoint. For USB, use a phone-compatible USB host adapter or cable as needed.

The GitHub repository is **Antonis512/SV8TTL-LoRa-Dash**: [open the repository](https://github.com/Antonis512/SV8TTL-LoRa-Dash). Open its **updates** folder and select **SV8TTL-LoRa-Dash-debug.apk**, or use this [direct APK download](https://raw.githubusercontent.com/Antonis512/SV8TTL-LoRa-Dash/main/updates/SV8TTL-LoRa-Dash-debug.apk). On your phone, open the downloaded APK from **Downloads** to install it.

Android may ask you to permit installation from the app opening the APK. The current package uses development signing. Installing a compatible update preserves app data; uninstalling removes it, so export a backup before considering removal.

### Connect a new Bluetooth radio

1. Power on the radio and enable Bluetooth on the phone.
2. Open **Config → Add Radio Connections**.
3. Under **MeshCore** or **Meshtastic**, tap **Scan new**.
4. Allow the Bluetooth permissions and activation prompts requested by Android.
5. Select your radio and complete any Android pairing prompt.
6. Wait for connection and initial radio data loading to finish. Use **Stop scanning** if you need to cancel discovery.

### Connect by TCP / Wi-Fi

1. Make the radio's TCP service reachable from the phone's network or VPN. MeshCore needs compatible TCP companion firmware or a serial bridge; ordinary BLE firmware alone is not a TCP endpoint.
2. Open **Add Radio Connections** and tap **TCP / Wi-Fi** under **Meshtastic** or **MeshCore**.
3. Enter the host/IP and port. Meshtastic defaults to **4403**. MeshCore starts at **5000**; change it to the endpoint's configured port.
4. Tap **Connect** and wait for the radio's identity, nodes and channels to load. The existing Chat device selection applies.
5. After a successful identity exchange, use the saved node's **Connect** action to reconnect. Its most recently saved address is used. Disconnect ends the TCP connection; interrupted outgoing messages are not automatically resent.

Hostnames, IPv4 and IPv6 addresses are supported. TCP connections can coexist with BLE, USB and other TCP sessions. **Connect All Available** still discovers USB and Bluetooth only; connect saved TCP nodes individually. TCP is unencrypted: use a trusted local network or VPN. A timeout can indicate an unreachable address, wrong port, wrong radio family or incompatible endpoint. Physical radio validation is pending.

### Connect by USB

1. Connect the powered radio to the phone with a USB data cable and any required adapter.
2. Open **Config → Add Radio Connections**.
3. Tap **USB serial** under the correct radio family.
4. Select the device when prompted and grant Android's USB permission.
5. Wait for the radio's contacts and channels to load.

### Reconnect saved radios

Open **Config → My Nodes**. Connect an individual radio, or tick several and tap **Connect Selected**. A radio may show as queued while another completes its initial loading.

**Same radio, new number?** Updating Meshtastic from 2.7 to 2.8 gives a radio a new number. When a radio connects at the address of one saved under another number, the app asks whether it is the same radio. **Move them** brings its chats, history and settings to the new number and leaves one entry in My Nodes; anything already saved under the new number stays too. This cannot be undone. **Not now** asks again at the next connection, and **Different radio** keeps the two apart and stops asking. A radio used only by USB has no address to recognise it by: connect it once by Bluetooth to be asked.

**Connect All Available** checks attached USB devices first, then discovers saved Bluetooth radios. It connects known identities; use **Add Radio Connections** for a new radio. Discovery does not guarantee a connection. If some connections fail, review the failed-device list and use its retry option.

Multiple radios can remain connected. Use the individual disconnect controls or **Disconnect all** when finished.

## 2. Find your way around

| Tab | Purpose |
| --- | --- |
| **Chat** | Channel messages and direct messages, with independent left and right radio selections. |
| **Nodes** | Contacts reported by the selected radio, filters, details and available actions. |
| **Map** | Offline maps, saved MC/MT positions, history, trails, marks, overlays and geofences. |
| **Contacts** | Save contact profiles and link their nodes. |
| **Log** | Write notes and organize them with categories and templates. |
| **Config** | Radio connections, saved radios, presets, sending settings, notifications, backups, updates and About. |

**MC** means MeshCore. **MT** means Meshtastic. **DM** means direct message.

### Config controls

Use the **Radios**, **Messaging**, **Map & alerts** and **Data & app** headings to find a setting in **Config**. Inside a section, **← Config** returns to that screen. A round **i** button shows or hides the explanation beside it. **×** and **Close** dismiss a settings window; use any explicit Save button before leaving an editor.

#### My Nodes

Read the statistics below each connected device name. **Device 1 (MeshCore)** shows cumulative TX and RX airtime in seconds on supported companions. **Device 2 (Meshtastic)** shows **AirUtil TX**, the percentage of the last hour it spent transmitting, and **ChUtil**, the percentage of time it sensed a busy channel. “Not reported” means a reading is unavailable. This screen does not calculate remaining duty-cycle allowance.

<img src="docs/manual/my-nodes.png" width="360" alt="My Nodes showing readings for Device 1 and Device 2">

Opens your saved radios and their locally stored messages. From top to bottom, its controls are:

| Control | What it does |
| --- | --- |
| **Connect All Available** | Looks for saved radios, checking attached USB devices before Bluetooth discovery, and attempts to connect them. |
| **i** buttons | Explain automatic discovery and individual/selected-radio connections. |
| Radio selection checkbox | Selects a saved radio for the batch connection buttons below the list. Selecting the checkbox alone does not connect it. |
| **Connect / Disconnect** on each radio | Connects that saved radio, or disconnects/cancels its current connection attempt. |
| **View messages** on each radio | Opens a full-screen saved-history window, including offline history. |
| **Remove** on each radio | Requests confirmation to remove the saved radio, its messages and channel names from this phone. A connected session for it is disconnected. Export a backup first if you want to keep the history. |
| **Connect Selected** | Connects the radios whose checkboxes you ticked. Initial loading may be queued. |
| **Disconnect Selected** | Disconnects the checked radios. |
| **Disconnect all** | Stops all radio connections. |
| **Export node backup** | Lets you choose a saved radio and export its JSON backup. |
| **Import node backup** | Opens the file picker to import a radio's JSON backup. |

Within **View messages**, choose a channel or **Direct**. The full-screen window shows saved messages newest first; **Load older messages** pages through older records. Search matches body text across the entire stored conversation, and **Senders** checkboxes limit both the visible list and search results. **Open in Chat** returns to the conversation for replies. **Export backup** saves the radio's JSON history; **Export CSV** saves it for reading or analysis. Enter an age in days and press **Erase** to remove older stored messages through the confirmation flow. The **×** at the top right returns to My Nodes.

#### Add Radio Connections

Opens connection controls for new radios. The **MeshCore** group comes first, followed by **Meshtastic**, with the same buttons in each:

| Button | What it does |
| --- | --- |
| **Scan new** | Starts Bluetooth discovery for that radio family and lets you choose a radio. Android may request permission or Bluetooth activation. |
| **USB serial** | Starts a USB connection for that family; select the attached device and allow USB access when prompted. |
| **Disconnect** | Appears when applicable and disconnects the session represented by that family panel. Use My Nodes for individual saved-radio control. |
| **Stop scanning** | Appears during scanning and stops discovery. |

#### Message Templates

Choose **Add new** to enter a template name and message, then **Save**. Each saved template has **Edit** and **Remove** controls. In Chat, tap **Templates** to insert saved text.

#### Sending options

Opens three buttons, in this order:

| Button | What it opens |
| --- | --- |
| **Send to Multiple** | The enable switch, pacing settings, destination sets and saved-chain monitor. |
| **Message Split** | The switch for splitting oversized messages and the interval between parts. |
| **MeshCore DM attempts** | Known-route and flood attempt counts for supported MeshCore firmware. |

In **Send to Multiple**, controls run from **Enable Send to multiple**, through **Pause before next message** (1–30 seconds, default 3) and **MeshCore channel observation timeout** (1–300 seconds, default 5), to **Destination sets** and **Sending chain · pause / continue**. The **i** buttons explain the adjacent settings. **Destination sets** opens management of named destination groups. **Sending chain · pause / continue** opens the saved chain so you can inspect progress and control pending sends. **Close / ×** dismisses the window. Start a new multi-send from the button in Chat.

In **Message Split**, **Enable Message Split** allows oversized drafts to become separate messages. **Message Split interval** sets the delay after the previous part's result or observation window (1–300 seconds, default 5). The two **i** buttons explain these controls. **Close / ×** dismisses the window.

In **MeshCore DM attempts**, enter **Known route** and **Flood** counts, then press **Save attempts**. Each accepts 1–10 and includes the first transmission. The settings apply to new DMs on supported firmware. **Close / ×** dismisses the window. See [sending and delivery](#5-understand-sending-and-delivery) and [splitting and multi-send](#6-split-messages-and-send-to-multiple-destinations) for their effects.

#### Request timeouts

Opens six numeric fields, from top to bottom: **Signal Quality**, **MT Ping**, **MC Ping** (MeshCore), **Traceroute**, **Req info** and **Req position**. Each sets how long a new request waits for a response, from 5–600 seconds. The default is 15 for MT Ping and 45 for the others. Values you have already set are kept when the app updates. Changes save when a field changes; there is no separate Save button. A request already running retains its original timeout.

#### Notifications

Opens three groups in this order:

| Group and controls | What they do |
| --- | --- |
| **Background message notifications** | **Show message previews when the app is in the background** enables background message previews (pop-ups), subject to Android permission. Message sounds follow their own sound switches, also in the background. **Android notification settings** opens the phone's notification settings for the app. |
| **Message Notification sounds** | **Play a sound for new messages** enables message audio. **Sound setup** selects separate MC/MT/DM sounds or one shared sound. **Select system sound / Change system sound** opens Android's sound picker for each displayed category. Its **Play** selector sets one, two or three plays. |
| **Unexpected Disconnection of Device** | **Play a sound when a device disconnects unexpectedly** enables disconnect audio. **Select system sound / Change system sound** chooses that sound, and **Play** sets its repeat count. Intentional disconnects and app closure do not trigger it. |

#### App backup

Opens **Export full backup**, followed by **Import full backup**. Export saves radios, messages, settings, Log, Map records and installed map packs to a ZIP file through Android's file picker. Import merges missing data while keeping existing settings and histories. Older full JSON backups still import. Presets and destination sets are included; Signal Quality history is excluded. See [Back up and restore](#9-back-up-and-restore) for migration details.

#### Save / Load Settings

Open **Config → Data & app → Save / Load Settings**, select a connected radio, enter a profile name and choose **Save current settings**. The app reads the radio's current settings and stores a named profile on this phone. After changing settings in the official app, disconnect that app, reconnect the same radio here and choose **Load settings** beside the profile. Review the confirmation before applying it.

MT profiles preserve the complete LoRa configuration. MC profiles preserve frequency, bandwidth, spreading factor, coding rate, transmit power and client repeat. Channels, keys and other device settings are excluded. Profiles apply only to their original radio. **Check saved settings** compares without changing the radio; **Delete** removes only the phone's profile. An interrupted restore can leave some values changed. If MT reboots, reconnect and check again. Physical-radio validation is still pending for this Beta feature.

#### Channel backup

In **Config → Notifications**, **New Node Seen** controls alerts for newly seen MT nodes after the radio’s initial sync.

Opens a **Connected device** selector, followed by a **Channel** selector. Choose the radio and one of its reported channels, then press **Export channel as CSV**. The button becomes available when the required selection is ready. This exports that channel's messages stored on the phone, not a radio-configuration backup.

#### Export debug log

Opens the export flow for the app's diagnostic log, up to 10 MB. Use it when reporting connection or app problems. Message bodies and keys are excluded. Review the exported file before sharing it.

#### Check for Updates

Checks **Antonis512/SV8TTL-LoRa-Dash** on GitHub for a newer APK and displays the result. When offered, **Update** downloads and verifies the APK before opening Android's installer. **Close / ×** dismisses the window. Internet access is required for this check and download; Android asks separately for installation approval.

#### About

Displays the installed version, **Beta** designation, **By SV8TTL**, the independent adaptation description, and open-source licenses and notices. The **OverMesh Lite by Slofi** link opens the upstream project. Use **← Config** to return.

## 3. Use Chat

<img src="docs/manual/chat.png" width="360" alt="Chat with User 1 and User 2 and the Send to multiple button between the Users buttons">

<a id="member-guide"></a>

### Set up Contacts and Untrained Member Mode

1. In the full app, open **Contacts → + Add Contact** and enter the person’s name. Choose **Assign Nodes**, select their radio nodes, then tap **Done → Save Contact**. For someone already in your address book, open their profile and choose **Assign Nodes**.
2. Connect the radios and let their channels and nodes load. Open **Config → Untrained Member Mode**, tick **Enable member mode**, select the channels for each radio and the prepared contacts, then tap **Save**. The flags in member Chat switch between English and Greek.
3. In **Chat**, choose the sending radio, then one channel or one contact. For a DM, select the contact **and** one of their available nodes, then tap **OK**. To answer someone already in the history, tap **Reply** beside their message.
4. To share the **phone’s position**, tap **Send my location** above the message box. Allow Android location access if prompted. When the coordinates appear, check the destination and tap **Send** or **Cancel**. Your typed draft stays in the box.
5. MT sends a waypoint and MC sends a map marker message. In Dash, the recipient can tap **View on map** to see the pin and who shared it, then close the map to return to Chat. To return to the full app, open **Config → Disable Untrained Member Mode**.

<img src="docs/manual/contact-profile.png" width="320" alt="Contact profile with Assign Nodes beneath the person’s name">

*Use Assign Nodes on the person’s profile to link the radios they use.*

<img src="docs/manual/member-chat-en.png" width="320" alt="Member Chat with a destination selector, message history and Send my location above the message box">

*Send my location shares your position. View on map opens a position someone sent you.*

<img src="docs/manual/location-en.png" width="320" alt="Location confirmation showing the recipient, coordinates and Cancel and Send buttons">

*Here the location is addressed to Pat over MT. Check the name or channel before tapping Send.*

<a id="chat-hold"></a>

### Long-press actions in Chat

In standard Chat, hold your finger still for about half a second. The action depends on exactly where you press.

| Press and hold | What opens |
|---|---|
| **DM** at the top of Chat | Saved direct conversations. Tap a name to read its history. |
| A name under **Saved conversations** | **Delete this Conversation** for that local conversation. |
| A name under **All contacts** on the DM screen | Node details and history tools. **Erase older messages** lets you specify an age in days. **Clear DM history** clears the conversation. **Export chat as CSV** saves a copy. |
| A name under **Messageable users** on the Channels screen | Details and available actions for that node. A quick tap opens a DM instead. |
| A received message | The sender’s node actions when Dash can identify them. If the sender is ambiguous, Dash opens the message menu. |
| Your own message | The message menu, including send status and, when available, resend or stop retries. |

A **quick tap** on a message opens actions such as **Copy Text**, **Add to Log**, **Add to Message Templates** and **Delete Message**. Received messages also offer **Reply**, and received MECP messages **Reply with MECP**: it opens the MECP window on the Response codes, and your answer goes to the same channel or person. In member mode, use the visible **Reply** button.

<img src="docs/manual/hold-sender.png" width="320" alt="MeshCore node actions opened by holding a message from Alice">

*Alice is a known MC contact. The actions offered depend on the node and the connected radio.*

### Choose between connected radios

At the top of Chat, the left and right device dropdowns sit beside their **MC / MT** buttons. Each dropdown lists connected radios and saved offline radios. Either side can show either family; the two slots are views, not a two-radio connection limit.

If more than two radios are connected:

1. Tap the device dropdown on the side you want to change.
2. Scroll through the choices if necessary and select the intended radio by its name and **MC / MT** family. Saved disconnected choices are marked **offline**; choose a connected radio to send.
3. For a channel message, choose that radio's channel in the selector immediately below. To activate a side whose channel is already selected, tap its **MC / MT** button.
4. For a DM, open **DM** and select a contact or saved conversation belonging to that radio.
5. Check the conversation title and destination before sending from the central editor.

For example, with radios A, B and C connected, you can display A on the left and B on the right, then choose C from the right dropdown. B remains connected and can still receive messages. Select B again from either dropdown to return to its messages. Changing a viewing slot does not disconnect the radio it previously showed. A **●** beside a radio in the dropdown indicates unread messages.

### Send a channel message

1. Open **Chat** and choose **Channels**.
2. Select the intended radio in a left or right device dropdown. If it is not currently displayed, open either dropdown and choose it from the connected devices, as described above.
3. Choose a channel reported by that radio in the selector below it. Tap that side's **MC / MT** button if you need to activate its already-selected channel.
4. Enter a short message in the central composer. Check the conversation title, selected radio and channel before sending.
5. Tap **Send** and review the status beneath the message.

Channel names come from the selected radio. If its data has not arrived, wait for loading to finish; the app does not create numbered channel choices. A saved offline radio can show previously saved channel names and history, but sending requires a connection.

### Start or reopen a direct message

Open **Nodes**, select the radio, tap a contact and choose its direct-message action. Chat opens for that contact. You can also open **DM** in Chat, choose the intended radio from either device dropdown and select a contact from that side's list. With more than two radios connected, use the dropdown to bring the third or later radio into either viewing slot first; then choose its contact. Check the recipient in the central conversation, enter your message and tap **Reply**.

Long-press **DM** to browse saved conversations for the selected side. Tap a name to reopen it. Long-press a name for **Delete this Conversation**; this removes the local conversation. Offline selections retain saved history, and drafts stay with their radio and peer.

### Read and manage messages

- Use **Users** to hide or show each side's contact list and make more room for messages.
- Use **A− / A+** to adjust message text size. **Enlarge** opens a larger contact-list panel.
- Tap a message for its available actions, such as copying text, replying or deleting it. Available actions depend on the network and saved message data.
- Long-press a message from a loaded contact to open node actions.
- Load older history when you reach the history paging control.
- Use the middle-column search box to find text in message bodies across the selected conversation's saved history. In **Senders**, tick the people to show, including **Me**. Search results use only those selected senders. Clear the controls to return to the usual Chat view.
- Glowing Chat, Channels or DM indicators mark unread messages.
- **Mention someone with @**: type **@** in the message box and a list of nodes opens above it. Keep typing to narrow it by name, short name or node ID, then tap a name. It works in Channels, DM and Untrained Member Mode, on Meshtastic and MeshCore, and other apps recognise the mention. On Meshtastic the message carries the node's ID (10 bytes), so the byte counter may show less than the name you see; an app without mentions shows that ID. In received messages a mention shows the node's name in blue: tap it to open the node's actions. A mention does not change sounds, notifications or silenced nodes.

Meshtastic reactions require a message with a saved packet reference. The app offers 👍 and digits 0–7; received reactions may contain other emoji. Tap a reaction to see its sender information; long-tap it to list who reacted with what.

## 4. Save preset messages

1. Open **Config → Message Templates**.
2. Tap **Add new** and enter a name and reusable text. You can save up to 50 messages.
3. Tap **Save** to store the template.
4. Open the expanded Chat or Reply editor and tap **Templates**.
5. Choose an entry, review the resulting draft and send when ready.

Choosing a preset inserts text without replacing the existing draft or sending it. Normal byte limits and splitting rules still apply. Full App Backup includes saved presets.

## 5. Understand sending and delivery

| Indication | What it establishes |
| --- | --- |
| Queued | The app is waiting to submit the message. |
| MeshCore channel Sent | The local radio accepted the message. This does not establish recipient delivery. |
| Heard Repeats | The receiving radio observed matching rebroadcast packets. Counts are not necessarily unique repeaters or recipient acknowledgments. |
| DM delivery acknowledgment | A matching acknowledgment was received for the message. |
| Delivered to recipient · verified | Meshtastic firmware 2.8.1 or newer: the recipient's radio signed its acknowledgment with a key only your two radios share. |
| Timeout or unconfirmed | Expected feedback did not arrive in the allowed time. The message may still have been received remotely. |
| Failed | Review the error and connection before deciding whether to retry. |

For MeshCore channel messages, the message menu can show **Heard Repeats** or **Message Paths** when observations are available. Old messages and missing raw observations cannot reconstruct paths. Unknown or ambiguous path names remain unresolved.

MeshCore DMs support automatic retry attempts. Configure them in **Config → Sending options → MeshCore DM attempts**, then tap **Save attempts**. Counts include the first transmission. Configurable budgets apply to supported protocol versions; older firmware retains its supported behavior. **Stop retries** prevents further attempts but cannot recall a transmission already issued. Meshtastic retries are managed by its firmware.

## 6. Split messages and send to multiple destinations

### Long messages

The composer counts **UTF-8 bytes**, not characters. Greek letters and emoji may use several bytes each. Use the displayed limit for the selected radio and destination: Meshtastic uses 200 bytes; this version caps MeshCore DMs at 138 bytes, while MeshCore channel budgets also account for the sender name and packet overhead and may be smaller.

Open **Config → Sending options → Message Split** to enable splitting and set the interval between parts. The default interval is 5 seconds, with a range of 1–300 seconds. With splitting disabled, an oversized draft remains available for editing.

With splitting enabled, an ordinary oversized Chat or Reply submission produces separate messages. Queued bubbles may appear immediately, but each part waits for the previous result or observation window and then the configured interval. The receiver should not be assumed to combine them automatically.

If a part fails or remains unconfirmed, sending pauses for **Retry / Cancel**. Retry resends that part; Cancel stops the remaining parts of that message. Missing confirmation does not prove non-delivery, so a retry can produce a duplicate at the receiver. Ordinary split queues do not survive app closure as resumable multi-send chains.

### Send to multiple destinations

1. In **Chat**, tap **Send to multiple** between the two **Users** buttons. If enabled, it opens the destination picker.
2. On first use, select **Enable Send to multiple**, close the settings window, then tap **Send to multiple** again.
3. Select a radio and choose channel or DM destinations. Use search for contacts as needed.
4. Tap **Save Destinations** for your choices, then repeat for other radios.
5. Enter the text, review the destinations and tap **Send Chain**.

Choose up to five destinations. A split message can contain up to three parts. When all items succeed, the button shows a five-minute countdown. Ordinary Chat messages remain available.

<img src="docs/manual/multi-send.png" width="360" alt="Send to Multiple settings with the enable switch">

Each destination uses its selected source radio. Required radios must be connected. Named **Destination sets**, managed under Send to Multiple settings, let you reuse groups and are included in App Backup.

Sequential sending waits for results; concurrent mode is also available. The default **Pause before next message** is 3 seconds after the result. MeshCore channel observation defaults to 5 seconds, waiting for a repeat or timeout. These are separate from the Message Split interval; existing saved preferences may differ.

Use the chain monitor to pause, continue and review individual outcomes. **Cancel remaining** stops pending items without recalling active transmissions. **Cancel Chain** clears the saved chain while retaining Chat history. An interrupted saved multi-send chain reopens paused after restart; inspect its results before continuing.

## 7. Explore Nodes and signal information

<img src="docs/manual/nodes.png" width="360" alt="Node 1 and Node 2 reported by the two example devices">

Choose a radio in **Nodes**, then search by name, ID or role. Filters include network, role, infrastructure/users, messageability and favorites. A Last Heard visibility filter can hide older contacts; unknown timestamps remain unknown.

Tap a contact to inspect the details and supported actions. **Enter Name** adds a private app-local label; it does not rename the remote radio. Clear the label to remove it. Position and hardware details appear only when supplied by the network. MeshCore contact advertisements provide contact type rather than a hardware model.

**Favorites:** the star requests a favorite change on the connected radio; a pending indication remains until confirmed. Contact favorite and node-assignment changes also update the associated node favorites. Physical behavior depends on compatible firmware.

**MT Ignore:** open a node and choose **Ignore** or **Unignore**. **Config → Manage Ignored** lists the last reported ignored nodes for each MT radio. Connect that radio to unignore a node and wait for confirmation. MeshCore does not offer this control.

**Geofence exclusions:** choose **Exclude from geofence alerts** for an individual node. Restore alerts with **Allow geofence alerts for this node** or through geofence alert history. These exclusions apply across receiving devices; position updates continue, and restoring alerts does not replay suppressed crossings.

Available actions depend on the contact and network:

- **Meshtastic:** DM, traceroute, node information, position requests, **MT Ping** and Signal Quality.
- **MeshCore:** DM, receiver path discovery, compatible learned-repeater trace, and status requests for supported contacts. Ping is available for supported repeaters and repeating room servers.
- **Map:** Focus a reported position in the in-app offline Map.
- **Share:** Opens sharing for this selected node: show its contact QR code, copy its contact link, or share that link through Android. MeshCore also offers **Share over radio — zero-hop**, forwarding its stored signed advert to nearby radios. This requires a received advert and may include the advert's published position. Radio acceptance does not confirm reception.

**Import node** sits at the right of the Sort row. Choose **Scan contact QR code** (camera permission is requested when needed) or **Paste contact link**. Both work offline with official Meshtastic contact links and MeshCore contact QR links. Legacy MeshCore advert links are accepted as public contact details only; they do not import verified status, advert history, position or routes.

Choose a connected destination of the matching radio family, review the name/ID and destination, then tap **Add to radio**. Existing IDs are skipped. The app saves a private destination backup, writes the missing contact, and reads it back to verify it. Reconnect after success to refresh Nodes. If verification fails, reconnect and use Config → Copy Radio → Verify last copy before retrying. Imported entries are marked **Imported**, not treated as recently heard. Channels, settings and the destination's identity remain unchanged. Meshtastic firmware may favorite an imported contact or evict an older entry when its database is full; read-back checks existing contacts too. Importing does not independently verify public keys or establish radio reachability. **Import node backup** under Config is still the separate JSON/history backup action.

Meshtastic **Signal Quality** stores reception history separately for each receiving radio and remote node. Direct SNR/RSSI graphs exclude relayed and unknown-route receptions. Node statistics are separate and can be requested explicitly, also from a node saved on the phone that the radio no longer lists; unsupported requests may time out. The latest 1,000 records per pair are retained. **Signal history is not currently included in App Backup.**

### One or all of your radios

**Signal report**, **Statistics**, **MT Ping** and **Traceroute history**, opened from a node, have a **My radio** list at the top. It starts on the radio whose node list you opened.

- Choose one radio to see what that radio recorded for this node. It does not need to be connected.
- Choose **All my radios** to see the records of all your radios for this node together. Each record names its radio, and the graphs have one line per radio.
- To send a new request, choose one radio. With **All my radios**, the clear and delete buttons apply to all of them.

### Traceroute history

The app saves every Meshtastic traceroute and MeshCore path discovery you send, answered or not. Open a node in **Nodes** and tap **Traceroute history**, or use the same button on a finished traceroute. **Config → Radios → Traceroute history** shows all nodes together.

- Four graphs show how the route changes over time: **Hops** (solid line out, dashed line back; 0 is direct), **Round trip** in seconds, **SNR** and **RSSI**. SNR has two lines: **We heard them** (the reply at your radio) and **They heard us** (your request at the other node). RSSI shows only **We heard them**, because the other node does not send its RSSI back; it is saved for traceroutes sent from this version on. With relays in between, these are the signals of the last relay before each end, not of the other node directly; the saved record names that relay. A MeshCore path discovery does not report how they heard us. Tap a graph to read the nearest traceroute, then tap the line below it to open that record.
- **Saved traceroutes** lists each one with its date, hops and time. Tap it to see the full route, with the SNR of each hop when the radio reports it. **✗ No reply** means no answer arrived within the Traceroute timeout.
- **New traceroute** sends one from here. All Meshtastic traceroutes share a 30-second wait.
- From a node, choose [one or all of your radios](#one-or-all-of-your-radios) at the top. From Config, choose a node (or **All nodes**). Then choose a period: the last 24 hours, 7 days, 30 days, all dates, or **Choose dates**.
- **To delete by date**, choose the node and the dates, then tap **Delete … traceroutes** at the bottom and confirm. Exactly the traceroutes of that node and period are deleted. To delete a single one, open it and tap **Delete this traceroute**.
- The newest 1,000 per radio and node are kept on this phone, also when the radio is not connected. They are not included in App Backup. Forgetting a node deletes its traceroutes.

### Copy to my radios

If only one of your radios has heard a node, the others cannot message it. Open the node in **Nodes**, or under its person in **Contacts**, and tap **Copy to my radios**. Tick the radios that should get it and tap **Copy**. This works for Meshtastic and MeshCore, between radios of the same network.

- A connected radio gets the node at once. A radio that is not connected shows **Will be copied when this radio connects**; **Cancel** stops that.
- The radio that heard the node does not need to be connected. The app remembers the public details each radio reports. For a node last loaded before this version, connect a radio that knows it once; the copy then continues by itself.
- Only public details are copied: name, type and public key. Heard times, routes, position, channels and settings are not. The node is marked **Imported** until the radio hears it. Meshtastic firmware also stars it, so that it is not removed when the radio's list fills up.
- Meshtastic radios need firmware 2.6.8 or newer.
- Copying does not extend range. The other radio must use the same LoRa settings and be able to reach the node, directly or through the mesh.
- The other side must also know the radio you send from. On Meshtastic, if the first message fails, wait a few seconds and send it again. On MeshCore, send a **Flood Routed** advert from that radio first.

### MT Ping

**MT Ping** checks that a Meshtastic node can be reached, without bothering anyone. Open a node in **Nodes** and tap **MT Ping**. Nothing appears on the other radio's screen or in the other person's app.

- **Ping now** sends one tiny packet (about 33 bytes on air, 21 bytes with firmware older than 2.5). The node's radio confirms it by itself. Only a confirmation from that node counts as a reply; a relay being heard does not.
- A reply shows the time it took and the hops. A direct reply (0 hops) also shows SNR and RSSI. **verified** means the node's radio signed the reply (firmware 2.8.1 or newer on both radios).
- **Schedule a ping** sends one ping at a chosen date and time, at least 1 minute ahead and within 30 days. Up to 10 per node. It is sent only if the app is running and the same MT radio is connected then; otherwise the log shows **Skipped** or **Missed**.
- The **Ping log** keeps the newest 50 pings per radio and node on this phone. Open it again any time with **MT Ping** on the node, also while the radio is not connected (then only **Ping now** is unavailable). The node's details also show the **Last ping** line.
- With firmware 2.5 or newer, your radio needs the node's public key, as for a DM. If it is missing, use **Req info** first.

MT Ping has its own timeout, 15 seconds by default.

Under **Config → Request timeouts**, set separate waits for Signal Quality, MT Ping, MC Ping, traceroute, Req info and Req position. Changes apply to new requests. A timeout is not a measurement of poor signal.

In **Config → Radios → MT utilization history**, enable recording for connected MT radios. Select devices and a time range to compare AirUtil TX and ChUtil in a graph or table. To delete records, select the individual device and choose the displayed period or its entire history.

### Use Map offline

Tap **Maximize map** to fill the screen and **Restore map** to return. On MT, the circle indicates uncertainty in the shared position. It appears by default when position precision is available, including around grouped nodes.

The map opens in Online mode. Tap **Online ⇄** to switch to Offline mode. Node positions can still appear with no installed basemap. Every position, hearing event, mark, overlay and geofence is stored on the phone. Map works without internet after you install a map pack.

1. While online, open **Map → Offline maps → Open BBBike area download**. Choose the area you need and the **PMTiles** format. Download the completed file or ZIP to your phone. A smaller area is easier to store and back up.
2. In **Offline maps**, choose **Detailed map**, **BBBike / Shortbread**, then **Install file from phone**. Select the download. You can instead use a compatible Protomaps PMTiles pack and select **Protomaps**.
3. Switch off mobile data and Wi-Fi. Return to Map, zoom and pan around the downloaded area to confirm it works. The pack's native maximum zoom appears in the pack list; further zoom only enlarges existing detail.
4. For offline satellite view, import a prepared raster PMTiles pack. The Copernicus download option has been removed for now; existing installed packs remain usable.

Choose **All**, **MC** or **MT** in the network filter. Narrow the view by receiving device, node role and **Heard from/to** dates. Position age and last heard time are different: hearing a node does not prove it has moved or sent a new position. Tap a node for details and its recorded position trail. **Map** in a Node action opens the same screen and focuses that node.

**Preset / Settings** of a node (in **Nodes**, **Contacts** and **Map**) are the LoRa settings of your radio that heard it, at the time it heard it. If you later change the radio's preset, nodes heard before the change keep the old one until they are heard again. A node that arrived over the internet shows **via MQTT**, because no radio of yours heard it.

For MT nodes sharing approximate locations, **Show shared-position uncertainty circles** displays the radius indicated by the sender's sharing precision. Several nodes can legitimately share the same approximate centre. Nearby overlapping nodes have a numbered marker; open it to select an individual node. This display control does not change what your radio broadcasts. Popups show the receiving device, coordinates, source, report/advertisement time, GPS fix time when supplied, and phone receipt time separately. A dashed marker border means the position's age is unknown. Selecting one receiving device shows its own saved observation; All devices compares the available position metadata. Previously lost precision cannot be recovered without another suitable radio report or backup.

The six Map tools have short steps in the app:

- **Passive activity:** Connect a radio and let it listen. Filter the saved hearing and position history later; this tool sends nothing.
- **Ask positions:** Choose a connected MT radio and one of its reported channels, then tap **Ask for positions**. This broadcasts a position request with the radio's own hop limit. A timestamped popup shows the radio, channel, and write result. The app limits requests to one every three minutes.
- **Radio path:** Choose a node and request a trace. Hops describe radio routing, not the node's movement. The map draws only hops with known positions.
- **Marks:** Tap the map, enter coordinates, or fetch a phone position. The phone asks for foreground location permission when needed. Use × to clear a field, then name and save the mark. Optionally send it on a reported channel or directly to a selected contact as a Meshtastic waypoint or a MeshCore marker message containing the coordinates and name. Received MT waypoints and MC marker messages appear as pins under **Saved map items**. An MC marker stays visible in Chat, for example `m:37.975500,23.734800|Meet at the gate|poi`. Use **Delete** beside a saved mark to remove the local pin. A GeoJSON file can also be shared without internet using a nearby file transfer method.
- **Overlays:** Draw a line or area and save it. Export or import the GeoJSON file to share it between phones.
- **Geofences:** Draw an area and save it. If the first eligible position reported for a node is inside the area, the phone shows “appeared in”. Later reports trigger an alert only when the node enters or leaves. Approximate MT positions and retained older precise coordinates do not trigger exact-location alerts. Importing a shared geofence leaves alerts off until you review and enable it.

## 8. Notifications and background use

Open **Config → Notifications** to select shared or separate MC, MT and DM sounds, configure repeats, and enable an unexpected-disconnection sound.

**Silence Notifications** offers **Silence All**, **Silence Contact**, and **Silence Node**, each either until restored or for a chosen number of minutes. Contact silencing follows all nodes assigned to that person; node silencing applies to that radio identity across receiving devices. Messages continue to arrive and are saved. Silencing suppresses message previews/sounds, new-node alerts and geofence alerts; Silence All also suppresses disconnect sounds. The ongoing radio service notification remains visible. Use **Restore alerts** beside a rule to remove it; another active rule can still silence that sender. Timers survive app restarts and expire automatically. MeshCore channel names are matched to known nodes only when unambiguous; unknown named senders can be silenced under their named-sender entry.

On Android 13 and newer, the app asks for notification permission on its first launch after installation. Allow it to show the running-app notification and notification icons. Declining does not prevent radio connections, and the app will not repeatedly prompt at startup. You can enable notifications later in Android's app settings. This permission does not automatically enable background message previews.

Background message previews are off by default. Enable **Show message previews when the app is in the background** and grant Android notification permission when requested. Message and geofence sounds do not depend on this switch: they follow their own sound settings, with the app on screen or in the background.

Active connections use an Android foreground service with a separate running notification. Android permission and system settings affect notification visibility. Removing the app from Recents stops its radio sessions. The service does not automatically restore connections after app closure or process death. Keep the app in the foreground for initial radio checks.

The app-running status also stays in the notification shade when you press Home with no radio connected. An active radio connection uses the foreground-service notification instead. Closing the app removes its running status. Android permission, channel settings and the phone's treatment of silent notifications still control status-bar visibility.

## 9. Back up and restore

### Full backup

Keep the app open until **Backup exported and verified** appears. Full export prepares and checks the ZIP, saves it to the location you chose, then reopens that saved file to verify its contents. It needs temporary free phone storage in addition to space at the destination; offline maps can make the backup large. Sound selections are saved but the sound files themselves are not embedded.

Import checks archive integrity, including offline-map entries and included satellite ZIP packs, before merging history. **Missing ZIP end** or **incomplete or damaged** means the archive cannot be trusted for restoration; choose another complete backup or export again from the original installation. The original cause cannot be determined if the failing file has been deleted.

1. Open **Config → App backup → Export full backup**.
2. Choose a location using Android's file picker and keep the ZIP file somewhere you can retrieve it. It may be large if you installed map packs.
3. To restore or merge, open **Import full backup** and select the file.

Full backup includes saved radio identities, channel names, messages, app settings, Log, Map history, map items and installed map packs. Import adds missing data while retaining existing histories and settings. Older full JSON backups still import. It is a merge, not a reset of the receiving phone.

Bluetooth permissions and pairing may need to be set up again. A selected sound can only be used if available on the receiving phone. Signal Quality history is excluded. The backup is not a firmware or complete radio-configuration backup.

### Selected history and CSV

Use the node backup controls around **My Nodes** for individual saved-radio JSON backups. **My Nodes → View messages** opens saved history.

For a channel CSV, open **Config → Channel backup**, select a connected device and one of its reported channels, then tap **Export channel as CSV**. It exports messages stored on this phone. DM history also offers CSV export. CSV is intended for reading or analysis; use JSON for app restoration.

## 10. Update the app

1. Connect the phone to the internet.
2. Open **Config → Check for Updates**.
3. If a newer version is offered, review it and tap **Update**.
4. Allow installation from this app if Android requests it, then approve Android's installer.

The updater checks the repository's version information and verifies the downloaded APK before opening the installer. An in-place update requires a higher version code and a compatible signing certificate. A signature mismatch cannot be repaired by the updater. Export a backup before removing an installed version.

## 11. Troubleshooting

| Symptom | What to check |
| --- | --- |
| Bluetooth radio does not appear | Confirm power, Bluetooth and requested permissions. Scan under the correct family; the discovery list filters for recognizable radios. |
| USB radio does not connect | Check the data cable/adapter and Android USB permission. Select USB serial under the correct family. |
| No channels appear | Confirm the intended radio is connected and loading has finished. Choices depend on its reported channel data. |
| Radio is red in Chat | The selected saved radio is offline. Reconnect it in My Nodes to send. |
| Expected node is missing | Check the selected radio, search, role and Last Heard filters. Your own saved radios are excluded from the Nodes contact list. |
| Message exceeds the limit | Read the byte counter, shorten the text or enable Message Split. Emoji and non-ASCII text may consume extra bytes. |
| Sent message has no delivery confirmation | Check whether it is a channel message or DM, and read its status. Radio acceptance and heard repeats do not establish recipient delivery. |
| Split message stops | Review the failed or unconfirmed part and choose Retry or Cancel. Reconnect its original radio if required. |
| Signal request times out | Check connectivity and firmware support. Increase the relevant request timeout only if appropriate; no response is not a signal measurement. |
| No background alert | Check the app's background-preview switch and Android notification permission/settings. Confirm the radio session is still connected. |
| Update will not install | Read the installer error and check version/signature compatibility. Preserve a backup before any uninstall. |

For a reproducible problem, record the app version from **Config → About**, phone/Android version, radio firmware, Bluetooth or USB transport, and the steps that led to the problem. Use **Config → Export debug log** to save diagnostics. This log excludes message bodies and keys; review exported files before sharing them.

### Remaining manual work

- Add screenshots from the actual Android app for connection, Chat, presets and backup workflows.
- Walk through the instructions with physical MeshCore and Meshtastic radios over Bluetooth and USB.
- Check narrow screens, keyboard-open layouts, display cutouts, gesture navigation and three-button navigation.
- Refine instructions from those observations without treating a successful build as proof of radio delivery.

## Update 0.10.17

Offline maps → Map Display Style selects Full (default) or Dark and remembers the choice. The six map tools are below the map, above their expanding information panel. The Chat magnifying glass shows or hides message search. Role filters separate MC and MT; MeshCore User is displayed as Companion.

## Radio Wi-Fi / Bluetooth — 0.10.48

1. Connect the radio using an existing Bluetooth, supported USB or TCP connection, and wait for loading to finish. You cannot enable a disconnected radio remotely without a working connection.
2. Open **Config → Radio Wi-Fi / Bluetooth**, select the radio, and wait for its current settings and capabilities to load.
3. Choose **Use Wi-Fi**, enter the network name (SSID), and either keep the saved password or enter a new one. Changing the network name requires an explicit password choice. An empty new password selects an open network and requires confirmation.
4. Alternatively choose **Use Bluetooth**. On Meshtastic this disables radio Wi-Fi and Ethernet and enables Bluetooth. Wi-Fi mode disables radio Bluetooth. Existing IP settings, pairing mode and PIN are preserved.
5. Confirm **Apply and reconnect**. The radio may reboot/disconnect. For Wi-Fi, put the phone on the same reachable network and use **Add Radio Connections → TCP / Wi-Fi** with the radio's IP (from its screen or router) and configured port. Meshtastic normally uses 4403. For Bluetooth, enable phone Bluetooth and scan again. Reopen this settings screen to verify the result.

MeshCore requires protocol 14 or newer with local CLI and Wi-Fi commands enabled in its firmware build. Unsupported firmware displays an explanation. On compatible builds, **Use Bluetooth** disables Wi-Fi; Bluetooth itself remains controlled by the firmware build. The app cannot add Bluetooth/Wi-Fi capability missing from the installed firmware or hardware. Settings are read back before requesting a reboot; this does not prove that Wi-Fi subsequently connected.

Only the selected local radio is configured. Passwords stay in native memory and are excluded from Chat, WebView state, logs and backups. Settings are unavailable in member mode. Interrupted or rejected operations are not automatically retried; reconnect and read the settings before trying again. Supported USB can provide recovery. Physical MT/MC switching, native dialog keyboard behavior and both Android navigation modes remain pending before publication.


## Copy Radio and Transfer nodes / contacts (Beta 0.10.53)

In Config, choose **Copy Radio**, then **Copy from a connected radio** or **Copy from a saved radio backup**. The app asks two questions: **Copy FROM which radio? (source)** is the radio whose settings you want, and it is only read; **Copy TO which radio? (destination)** is the radio that will be changed. In the second list the radio you copy from is marked **Source**. Both must be of the same family. Both radios need not be connected at once: read the source, cancel the destination picker, connect the destination, then use the saved backup.

Select the offered categories and optional missing contacts. Channels include keys and overwrite destination slots; extra reported destination slots are cleared. Hardware-dependent settings are offered only for matching reported hardware and firmware. A preview lists the categories and destination channel names before Copy. Fixed coordinates, Wi-Fi credentials and MQTT are separate, unchecked options. Identity, identity keys, device name, firmware, pairing records, hardware pins and calibration are preserved. Wi-Fi copying excludes static IP addresses and Ethernet.

**Transfer nodes / contacts** only adds selected missing IDs. Existing IDs are skipped even when their names/keys differ. Imported entries are labelled **Imported**; signal measurements, heard times and routes are not transferred. In the list, **★** marks the source's favorites, which come first. Meshtastic stars every node it is given, so after all nodes are copied the app removes the star from those that are not favorites on the source. A full radio drops nodes that are not favorites when it hears new ones. Nodes from a backup saved by version 0.11.13 or older keep the star, because those backups do not record favorites. Read-back checks that the favorites already on the destination remain (on MeshCore, all previous contacts); an ACK alone is not verification.

**Only favorites:** in both Copy Radio and Transfer nodes / contacts the app first shows how many nodes are missing on the destination and how many of them are favorites on the source. **Only favorites** lists just those, already ticked; **All nodes** lists everything. A backup saved by version 0.11.13 or older does not record favorites, so it offers only **All nodes**.

**Not enough room:** if you select more nodes than the destination can hold, the app says so before anything is sent and shows how many fit. **Stop** ends the copy, **Choose fewer** returns to the list, and **Copy what fits** takes your favorites first and then the nodes heard most recently. It is offered only when all selected favorites fit. Favorites already on the destination are never removed. MeshCore radios report how many contacts they hold. Meshtastic radios do not, so the app works it out from the model and firmware, uses the smaller number when unsure, and keeps about 10 places free. **Copy to my radios** and **Import node** make the same check.

**Settings and nodes together (Meshtastic):** settings and channels are copied first and the radio restarts, which the app announces as expected. Connect it again and choose **Verify last copy**: the app checks the settings and then offers **Add nodes**. The same step continues a copy that was interrupted while nodes were being added or stars removed.

**Waiting for the radio:** if no radio is ready, or the chosen one is still busy, a window says what it is waiting for and continues by itself as soon as it can. **Cancel** ends it; nothing has been sent by then.

**Long names:** Meshtastic 2.8 keeps only about 25 bytes of a long name, which is about 12 Greek letters. Copied nodes with longer names appear shortened on such a radio, and the check accepts that. The check is about the node's number and public key. A node sends its own name, role and model, so these can change at any time and do not fail a copy; if the radio shows a different name, **Copy verified** lists the old and the new one. If a node is missing or has another key, the app names it and says so.

**In the background:** while the app reads or writes a radio, a window shows a bar with the percentage and, for a whole copy, the step (read, write, check). **Continue in background**, or Back, closes the window and the copy goes on, also with the screen off. **Copy Radio** shows it again, and the app's notification shows the percentage. Questions and the result open by themselves; if the app is not on the screen, a notification tells you. Your other radios work as usual, and the source radio is free once it has been read. The radio being read or written cannot send: if you try a message, a command or a setting on it, the app tells you why, and your typed message stays in its box. Persistent messages and **Send to multiple** wait for it, and a scheduled MT Ping is logged as skipped. Disconnecting that radio or closing the app asks first, because it stops the copy. Removing the app from the recent apps list stops it without asking.

Before writing, the app rereads the destination, rejects changes since preview and saves an automatic backup. Do not close the app. An interruption stops the operation without automatically repeating writes. Reconnect and use **Verify last copy**: at **Which radio did you copy TO? (destination)**, choose the radio that was changed, not the one you copied from. If it differs, the pending record and backup remain. Use **Copy from a saved radio backup** to restore compatible settings from an earlier destination backup. Contact transfer is additive; restoring a backup does not delete extra contacts. Backups cover the supported categories, not a byte-for-byte firmware image or identity-key recovery.

**Manage saved radio backups** removes selected local backups. They are stored in the app's private no-backup folder, contain channel/network secrets, and are not included in exported app history or Android cloud backup. Uninstalling or clearing app data removes them. There is a 100-snapshot limit; existing backups are never silently removed.

MeshCore Wi-Fi copying requires local CLI protocol 14+ and readable credentials. MQTT copying is Meshtastic-only. Physical MC/MT checks are pending; emulator and protocol simulations do not prove radio compatibility.
