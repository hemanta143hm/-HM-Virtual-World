# HM World — Offline Preservation Checklist

Every pre-existing feature from HM World offline v2 MUST continue functioning both **online** and **offline**:

| Area | Preserved Component / Behavior | Status |
| :--- | :--- | :--- |
| **Android Identity** | `applicationId = "com.aistudio.hmvirtualworld.kxrqzm"`, `namespace = "com.example"`, `app_name = "HM World"`, existing `signingConfigs` | Preserved |
| **12 Connected Districts** | Rajpath Chowk, Shanti Nagar, Chandni Bazaar, Masti Hub, Bagh Garden, Raftar Zone, Akhaada, HM Junction, Civic Services, Nalanda Campus, Kaveri Enclave, Ganga-Yamuna Riverfront | Preserved |
| **3D Engine** | OpenGL ES 2.0 `HmWorldRenderer`, `MeshLibrary`, `GlbAssetLoader` (`hm_pillar.glb`, `hm_arch_gate.glb`, rigged/animated `hm_rigged_mascot.glb`), `WorldChunkManager` LOD + frustum culling, `CharacterRenderer3D`, `VehicleRenderer3D` | Preserved + Skeletal GLB & remote players added |
| **Vehicles & Physics** | 5 vehicles (Auto-Rickshaw, Scooter, Bike, Sedan, 4x4 Jeep), engine/armor upgrades, fuel consumption, suspension bounce, body roll, 1st/3rd person cameras | Preserved + Server seat-lock sync added |
| **NPCs & Traffic** | Local pedestrians, crosswalk AI, police patrols, rivals, traffic signals | Preserved locally (never disguised as online players) |
| **Story & Mini-Games** | 36 missions, 16 collectibles, 13 achievements, Cricket, Football, Arcade, Akhaada 1v1 Duel, University Quiz, Hospital, Police HQ, Railway Station, Petrol Pump | Preserved |
| **Local Persistence** | Room Database v2 (`MIGRATION_1_2`), SHA-256 verified JSON Backup/Restore, DataStore settings, Android Keystore AES-256-GCM `SecureTokenStorage` | Preserved + Encrypted Auth Vault added |
| **Zero Fake Multiplayer** | `LocalOfflineAuthority` and disconnected online mode emit **0 fake players** and **0 simulated chat messages** | Enforced |
