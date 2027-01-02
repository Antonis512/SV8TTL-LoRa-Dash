# SV8TTL LoRa Dash Beta 0.11.14 (98)

2 January 2027

Safer Copy Radio: it never overfills a radio, protects favorites, and says clearly which radio is the source and which the destination (pull requests 89 to 91).

## Copy Radio and Transfer nodes / contacts

- **Room on the destination:** the app works out how many nodes a Meshtastic radio can hold from its model and firmware, subtracts the favorites, ignored and verified nodes already there, and keeps about 10 places free. MeshCore radios report their capacity. Before, a copy to an nRF52 radio could stop after the 80th node and the channels never arrived.
- **Not enough room:** if too many nodes are selected, the app shows the counts before sending anything and offers **Stop**, **Choose fewer** or **Copy what fits** (favorites first, then the most recently heard).
- **Favorites protected:** favorites already on the destination are never displaced. After all nodes are added, only the nodes that are favorites on the source keep their star; Meshtastic stars every added node, so before every copied node became a favorite. Nodes from backups saved by 0.11.13 or older keep the star, because those backups do not record favorites.
- **Settings and channels first:** they are sent before the nodes. The radio restarts after them and the app shows **Radio is restarting** instead of an alarm. **Verify last copy** then checks them, offers **Add nodes**, continues an interrupted copy, and offers **Remove stars** if stars were left after a lost connection.
- **Read-back:** older non-favorites that a full Meshtastic radio drops are no longer reported as an error; a lost favorite still is.
- **Clearer wording:** the lists now ask **Copy FROM which radio? (source)** and **Copy TO which radio? (destination)**, with the source radio marked.
- **Copy to my radios** and **Import node** refuse a radio that is full of favorites.

Greek is included, and the user manuals (EN + GR) are updated. The APK was built, signed and checked on GitHub (Release workflow), and the automated tests (GitHub Actions) passed. These changes have not yet been tried on a real radio. The APK uses the same application ID and signing certificate as 0.11.13. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).
