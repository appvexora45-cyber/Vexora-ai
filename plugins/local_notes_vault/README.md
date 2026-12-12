# Local Notes Vault Plugin

Offline notes use app-private SharedPreferences. File read/write/search uses a dedicated `filesDir/vexora-vault` folder, rejects absolute paths and traversal, and caps files at 512 KB. Content remains on the device.