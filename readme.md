# FarHorizon

FarHorizon is a planned Minecraft mod project for rendering distant terrain at
lower detail than nearby, normally loaded chunks. The design combines
client-side terrain generation and caching with server-provided edits and
structures, so the horizon can stay visually useful without asking the server
to keep every distant full-resolution chunk loaded.

> **Project status: initial Fabric scaffold.** A minimal Minecraft 26.3 /
> Fabric mod entrypoint and Gradle build are present; the clean build and
> development client launch have been verified. Horizon generation,
> synchronization, storage, and rendering remain planned features.

## Goals

- Extend the visible terrain horizon with progressively lower levels of detail
  (LoD).
- Keep ordinary Minecraft chunk loading authoritative near players.
- Generate distant terrain on the client from the same world-generation inputs
  as the server, where compatibility permits.
- Synchronize relevant player edits and landmark information without
  transmitting full distant chunks.
- Cache generated horizon data locally and invalidate it when its inputs change.
- Keep optional performance features independently configurable and safe to
  disable.

## Development setup

The initial target is Minecraft Java Edition 26.3 on Fabric and requires a
Java 25 JDK to build and run. The Gradle wrapper downloads the pinned Gradle
9.8.2 distribution and project dependencies on first use. The project currently
pins Fabric Loader 0.20.1 and Fabric Loom 1.19.7.

On Windows, build the mod with:

```powershell
.\gradlew.bat build
```

If a PowerShell terminal was already open when Java 25 was installed, it may
still launch Gradle with its inherited Java 24 environment. Refresh that
terminal before building:

```powershell
$env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME', 'User')
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
.\gradlew.bat --stop
.\gradlew.bat clean build
```

Confirm `java -version` reports Java 25. The Gradle Java toolchain selects the
compiler, but Gradle and its plugins must themselves run on a supported JVM.

Run the development client with:

```powershell
.\gradlew.bat runClient
```

Run the development dedicated server with:

```powershell
.\gradlew.bat runServer
```

The development server follows Minecraft's EULA; review and accept it yourself
before running a server. Generated Gradle files, build output, and development
run data are ignored by Git. The build currently uses only Fabric Loader; no
horizon functionality or Fabric API integration is implemented yet.

Run focused tests with:

```powershell
.\gradlew.bat test
```

## Current compatibility and limitations

### Target and verified environment

| Area | Current status |
| --- | --- |
| Minecraft | 26.3 is the only declared target |
| Loader | Fabric Loader 0.20.1 was used for verification; metadata requires 0.20.1 or newer |
| Fabric API | 0.169.0+26.3 is required for server lifecycle registry capture |
| Java | Java 25 is required; build and launch were verified using Temurin 25.0.5.1 |
| Build | Gradle 9.8.2 and Fabric Loom 1.19.7; `clean build` succeeds |
| Client | Development client reached initialization and ran both FarHorizon entrypoints |
| Dedicated server | Development server loaded FarHorizon and reached Minecraft's `Done` startup message |
| Modded server smoke test | Minecraft 26.3 / Fabric Loader 0.20.1; FarHorizon reached `Done` among 197 loaded mods and captured a manifest containing 166 registries |
| Modded client sample | Minecraft 26.3 / Fabric Loader 0.20.1; repeated `/farhorizon sample` calls returned matching results with 272 mods loaded |
| Operating system | Local development checks were performed on Windows 11 |
| Distribution | No release has been published; GitHub Releases is the planned first distribution |

These checks verify the scaffold, server registry-capture hook, and one bounded
terrain-sampling request. They are not a guarantee of terrain compatibility
with modpacks, other Minecraft versions, other loaders, or graphics hardware.

### Known limitations

- FarHorizon has startup entrypoints and a singleplayer base-height sampling
  proof of concept. LoD rendering, network synchronization, sparse edit
  storage, cache persistence, configuration, and performance features are not
  implemented.
- No gameplay or rendering behavior is currently provided.
- Fabric API is required for server lifecycle events; no other mod dependency
  is currently required.
- One modded server startup verified registry capture with 197 loaded mods,
  including Biomes O' Plenty. This does not verify peer-manifest comparison,
  generated-terrain compatibility, or support for those mods.
- Protocol version and capability negotiation primitives are implemented, with
   a bounded Fabric login handshake wired for Horizon sessions. The persistent
   cache is implemented for the 8x8 preview grid.
- Tests cover terrain-grid sampling, registry membership, protocol negotiation,
  and generation-input comparison. In-world repeatability was observed in one
  modded setup; vanilla runtime behavior, full modpack compatibility, registry
  value semantics, extraction of generator settings/seed identity, and runtime
  synchronization remain unverified.

## Protocol and cache compatibility policy

The network protocol and local cache have independent version numbers. Neither
version is inferred from the Minecraft, Fabric Loader, Gradle, or mod version.
The policies below guide the implementation. Phase 1.3 provides compatibility
primitives, Phase 3 provides the persistent preview cache, and Phase 4.1 wires
the login handshake.

### Network protocol

- The first implemented protocol starts at **version 1.0**. Handshake messages
  carry an explicit protocol major and minor version.
- A breaking packet-layout or semantic change increments the major version.
  Peers with different major versions must reject horizon synchronization
  clearly; they must not guess at compatibility or silently reinterpret data.
- Backward-compatible optional fields or features increment the minor version.
  Peers negotiate the highest mutually supported minor version within the same
  major and advertise optional capabilities explicitly.
- A peer must not use a capability that the other peer did not negotiate.
  Unknown required capabilities or malformed/unsupported messages are rejected
  with an actionable diagnostic.
- Per-region revisions and registry manifests are separate from protocol
  versioning. A protocol match alone does not establish world-generation
  compatibility.
- Development builds may change the protocol before a release, but released
  version numbers are never reused for different wire behavior.

### Local cache schema

- The first persistent horizon cache starts at **schema version 1**, stored
  explicitly in its cache metadata/header.
- Cache schema versions are independent of protocol and mod versions. Cache
  identity also includes the dimension, seed identity, registry fingerprint,
  generator configuration, and LoD inputs that affect generated data.
- Any incompatible on-disk representation change increments the schema
  version. A compatible change may retain the version only when old data can
  be read and written without changing its meaning.
- Older schemas are migrated only by an explicit, tested migration. A failed
  migration must leave the original data untouched.
- Unknown newer schemas are not opened for writing. If a schema cannot be
  migrated, report the issue and offer a deliberate cache rebuild; never
  silently delete user data.
- Changes to generation inputs invalidate affected cache entries even when the
  storage schema itself has not changed.

## Non-goals

- Replacing Minecraft's normal chunk storage or claiming that distant
  client-generated terrain is authoritative.
- Guaranteeing secrecy of a world seed once a client has received enough data
  to generate terrain from it.
- Treating a client mod hash or mod-list check as proof that a client is
  trustworthy or cheat-free.
- Changing server simulation rules by default. Chunk scheduling, mob ticking,
  physics limits, and adaptive budgets are later, opt-in work.
- Promising compatibility with every mod, loader, Minecraft version, or GPU.

## Planned architecture

The design is organized into four layers. The first implementation should be
smaller than this complete target: prove compatible terrain generation and
rendering first, then add server synchronization and optimizations.

### Layer 1 — Core, security, and sparse storage

1. **HorizonCore**
   - Shared coordinate, region, timestamp, delta, and protocol types.
   - Registry discovery and compatibility manifests for blocks, biomes,
     dimensions, and world-generation inputs.
   - Session-scoped palette IDs for compact network encoding.
   - Shared compression interfaces and bounded worker/pool ownership.
   - Registry or generator incompatibility must disable generated LoD cleanly
     rather than silently produce misleading terrain.

2. **HorizonGuard**
   - Login capability negotiation, protocol versioning, nonces, and session
     authentication.
   - Protect seed/session transport with an established authenticated key
     exchange and authenticated encryption, using reviewed libraries and
     standard protocols rather than custom cryptography.
   - Keep sensitive seed material short-lived and out of logs, persistent
     caches, and crash reports.
   - A client-side hash check can detect accidental mismatch, but cannot prove
     client integrity: a modified client can bypass local checks. Seed
     encryption protects transport, not the seed after a client can use it.
   - Surface filtering is a data-minimization feature, not a guarantee against
     base discovery; only data needed for the horizon should be sent.

3. **SparseEditStore**
   - Store eligible world changes as position, state, timestamp, source, and
     revision records, indexed by dimension and region.
   - Distinguish player-caused edits from natural simulation and world
     generation. Never prune confirmed player builds automatically.
   - Make persistence and recovery behavior explicit. Sparse storage is an
     additional synchronization index; it must not bypass or replace vanilla
     world saves.
   - Prune only eligible, unmodified records according to an administrator
     configured policy; retain unlimited mode.

4. **SnapshotManager**
   - Snapshot sparse records and their revisions before bulk operations.
   - Support dry-run previews and scoped rollback by dimension, region,
     timestamp window, and source.
   - Rollback must create a recoverable pre-operation snapshot, apply changes
     in a deterministic order, and publish resulting cache invalidations.

### Layer 2 — Server CPU, RAM, and tick management

5. **WorldPressureController** (planned successor to ConeLoader /
   AdaptiveBudget)
   - Retain the normal chunk safety margin around players.
   - Optionally prioritize forward travel when a player is moving quickly;
     merge overlapping interest/ticket work where the loader API permits.
   - Observe server pressure before changing optional budgets. Use conservative
     limits, hysteresis, and administrator controls to avoid rapid oscillation.
   - Do not unload chunks still required by vanilla gameplay.

6. **SmartTick**
   - Evaluate lower-frequency work for distant or occluded entities only where
     the platform exposes safe hooks.
   - Treat item/XP merging and mob AI throttling as separate, opt-in features.
   - Preserve gameplay-critical ticking and make every changed rule
     configurable.

7. **PhysicsLimiter**
   - Bound optional cascade work such as fluid and falling-block updates per
     tick/region.
   - Preserve vanilla behavior by default; any cap must have clear semantics
     and be tested for correctness.
   - Do not classify world-generation settling or natural simulation as a
     player edit merely because an update occurred.

### Layer 3 — Interest-based network bridge

8. **NetCrunch**
   - Encode states through the negotiated session palette and batch by region.
   - Use bounded asynchronous compression; do not perform expensive work on the
     main tick thread.
   - Preserve packet ordering/revisions where needed and reject malformed or
     oversized payloads.
   - Skip only updates proven redundant; never drop correctness-critical
     changes based on visual heuristics.

9. **HorizonSync**
   - Accept a client dimension, LoD radius, anchor, protocol version, and
     last-seen region revision.
   - Send only eligible, newer deltas inside the subscription.
   - Batch updates and provide a resynchronization path after disconnect,
     packet loss, or revision gaps.
   - Apply a documented surface/visibility policy. A simple `skyLight == 0`
     check is not sufficient to determine whether a change is relevant.

10. **LandmarkSync**
    - Publish compact structure descriptors with dimension, bounds, type/key,
      and revision.
    - Require registry/generator compatibility before using a descriptor to
      alter generated geometry.
    - Keep landmark correction separate from ordinary block-delta application.

### Layer 4 — Client generation, cache, and rendering

11. **SeedHorizon**
    - Check the local cache before scheduling terrain generation.
    - Generate only the stages required by the chosen LoD, using bounded
      background workers and cancellation when regions leave priority.
    - Include dimension, seed identity, registry fingerprint, generator
      configuration, LoD, and region coordinates in cache identity.
    - Overlay server-provided edits and compatible landmark data in a
      deterministic order.
    - Release temporary chunk/generation objects promptly; do not persist
      raw generation objects as the cache format.

12. **VoxyBridge / HorizonRenderer**
    - Store packed LoD data and metadata in a local embedded database behind a
      replaceable storage interface.
    - Render visible LoD nodes and rebuild only dirty regions.
    - Keep rendering capability separate from generation and networking.
    - Detect graphics capabilities at runtime and provide a safe fallback
      (disable distant rendering with an explanation if no supported path is
      available).
    - Enforce configurable disk limits, expiration, LRU eviction of unpinned
      entries, and optional build-region pinning.

## Data flow

```text
Login
  -> negotiate protocol and registry compatibility
  -> establish authenticated session (if server policy permits)
  -> client subscribes to a dimension and LoD radius

Server
  -> normal Minecraft chunk handling remains authoritative nearby
  -> eligible changes enter SparseEditStore
  -> HorizonSync filters by subscription and revision
  -> NetCrunch batches/compresses and sends deltas and landmark descriptors

Client
  -> check local LoD cache
  -> generate missing compatible regions in background
  -> apply landmarks and server deltas
  -> save packed regions and update dirty render nodes
  -> render through the best supported graphics path
```

## Repository and packaging direction

Use **one GitHub repository**. Begin with the smallest project layout supported
by the chosen loader and toolchain. Split into modules only when the server,
client, and shared boundaries are clear.

The intended logical boundaries are:

| Component | Responsibility |
| --- | --- |
| `common` | Protocol types, registry manifest, coordinates, shared interfaces |
| `server` | Sparse edit index, interest filtering, publishing, server controls |
| `client` | Terrain generation, local cache, client networking, rendering |

These are architectural names, not existing build modules or published JARs.
The initial target is one Fabric mod artifact in this single repository;
client/common source separation can be used without creating separate
client/server JARs. Split into published artifacts only if the implementation
later demonstrates a concrete benefit.

### Phase 0.1 platform decisions

| Decision | Selection |
| --- | --- |
| Game | Minecraft: Java Edition 26.3 |
| Loader | Fabric |
| Java baseline | Java 25, matching Minecraft 26.3's version metadata |
| Build system | Gradle with Fabric Loom |
| Mapping strategy | Use Minecraft's non-obfuscated names directly; do not configure Yarn/intermediary remapping for 26.3 |
| Mod ID | `farhorizon` |
| License | GNU GPL v3, retaining the existing [`LICENSE`](./LICENSE) |
| Initial distribution | GitHub Releases |
| Initial packaging | One Fabric mod artifact; keep client-only code separated from common/server code |

These are project selections, not a compatibility claim beyond the tested
setup. Minecraft's 26.3 metadata specifies Java 25. Fabric's metadata lists a
stable loader for 26.3. Fabric Loom documents a non-remapping plugin path for
Minecraft 26.1 and newer; the Fabric Yarn metadata endpoint returned no Yarn
mapping entry for 26.3 when checked on 2026-12-08. Loader 0.20.1, Loom 1.19.7,
and Gradle 9.8.2 are pinned in the scaffold and the clean build has passed.

References:

- [Mojang version manifest](https://launchermeta.mojang.com/mc/game/version_manifest_v2.json)
- [Minecraft 26.3 version metadata](https://piston-meta.mojang.com/v1/packages/4142ce6c33c3325c3da35162a1db19d4dc8b4677/26.3.json)
- [Fabric Loader metadata for Minecraft 26.3](https://meta.fabricmc.net/v2/versions/loader/26.3)
- [Fabric Loom documentation](https://docs.fabricmc.net/develop/loom/)
- [Fabric Yarn metadata for Minecraft 26.3](https://meta.fabricmc.net/v2/versions/yarn/26.3)

## Development roadmap

Each phase is gated on its acceptance criteria. Do not start performance
optimizations before the correctness and compatibility foundations are proven.

### Phase 0 — Project decisions and build skeleton

**0.1 Choose platform — complete**

- Selected Minecraft Java Edition 26.3 with Fabric as the initial target.
- Selected Java 25, Gradle with Fabric Loom, and Minecraft's non-obfuscated
  names for development.
- Selected mod ID `farhorizon`, retained GPL v3, and chose GitHub Releases for
  initial distribution.
- Limited the first compatibility target to Minecraft 26.3. The clean build
  and development client have been verified for this target; broader
  compatibility is not claimed.

**0.2 Create the smallest loadable project — complete**

- [x] Add Gradle/Loom build files, Fabric metadata, split client/common source
  sets, and minimal entrypoints.
- [x] Build the mod with Gradle 9.8.2, Fabric Loom 1.19.7, Fabric Loader 0.20.1,
  and Java 25.
- [x] Launch the development client and confirm both mod entrypoints initialize.
- [x] Complete a dedicated-server startup after the server operator reviewed
  and accepted Minecraft's EULA; the server loaded FarHorizon and reached the
  normal `Done` startup message.

**0.3 Establish contribution and compatibility policy — complete**

- Documented the verified Minecraft/Fabric/Java/build environment and the
  current feature and compatibility limitations.
- Defined independent network protocol and cache schema versioning rules,
  rejection behavior, migration expectations, and cache invalidation policy.
- Added contributor guidance for third-party code and license review in
  [`agents.md`](./agents.md).

**Exit criteria:** clean build and development client/server launch work from
documented commands. No horizon features are claimed as implemented.

### Phase 1 — Shared compatibility foundation

**1.1 Registry inventory — complete**

- [x] Inventory static registries through `BuiltInRegistries` and live
  datapack/world registries through `RegistryAccess`.
- [x] Create a deterministic SHA-256 manifest from sorted registry and entry
  identifiers. The capture method combines the builtin registry set with a
  caller-provided live `RegistryAccess`.
- [x] Test that registry/entry order does not affect the fingerprint, changed
  membership changes it, and duplicate entry identifiers are rejected.
- [x] Verify capture includes actual built-in registry membership.

The current fingerprint covers registry and entry identifier membership only.
It does not fingerprint registry values, block-state definitions, datapack
contents, or world-generation settings, and must not be used by itself as proof
that two worlds generate identical terrain. Phase 1.3 adds server lifecycle
capture and synthetic modded-registry checks. A user-provided modded server log
also confirms that startup capture ran and reported 166 registries with 197
mods loaded; it does not validate client comparison or terrain compatibility.

**1.2 Coordinate and region model — complete**

- [x] Add dimension-aware chunk coordinates and 32×32-chunk regions, including
  bounds, containment, and local offsets.
- [x] Convert block-to-chunk and chunk-to-region coordinates with floor-based
  arithmetic so negative coordinates map correctly.
- [x] Add version-1 binary coordinate encoding with bounded UTF-8 dimension
  identifiers; reject unsupported versions and malformed identifiers.
- [x] Test negative coordinates, region edges, dimension separation, and
  chunk/region encoding round-trips.

The coordinate codec is a versioned serialization primitive, not the negotiated
network protocol. Phase 1.3 adds compatibility primitives used by the Phase
4.1 login handshake.

**1.3 Protocol compatibility — complete**

- [x] Define independent network protocol 1.0 and cache schema 1 versions.
- [x] Negotiate the highest common minor version, intersect supported
  capabilities, and reject major-version or required-capability mismatches.
- [x] Fail closed when dimension, seed, registry, or generator-settings
  fingerprints differ; reject incomplete or non-canonical fingerprints.
- [x] Capture the server's registry membership manifest on `SERVER_STARTED`,
  clear it on `SERVER_STOPPED`, and provide a strict peer-manifest comparison.
- [x] Test deterministic matching and a representative synthetic modded
  registry set.
- [x] Smoke-test server lifecycle capture in a modded 26.3 server: FarHorizon
  reached `Done` with 197 mods loaded and logged 166 captured registries.

The manifest fingerprints registry and entry identifiers only. Phase 4.1
exchanges the registry fingerprint at login and confirms it against the client's
synchronized registry after joining. FarHorizon does not yet extract seed or
generator settings for multiplayer terrain generation or prove that arbitrary
modded worlds generate identically.

**Exit criteria:** incompatible protocol, registry, and generation inputs are
rejected; coordinate and serialization tests pass.

### Phase 2 — Client-only terrain proof of concept

**2.1 Minimal LoD generation — complete**

- [x] Add an immutable, row-major terrain height grid capped at 64 samples, with
  checked dimensions and coordinate arithmetic.
- [x] Adapt Minecraft's `ChunkGenerator.getBaseHeight` using the
  `WORLD_SURFACE_WG` heightmap for base-terrain sampling.
- [x] Test repeatability, sample ordering, bounds, and rejection before invoking
  the sampler for invalid requests.
- [x] Add `/farhorizon sample` for integrated singleplayer: sample 64 columns
  off-thread and report the base-height range and deterministic fingerprint.
- [x] Run the command in a modded 26.3 client with 272 mods loaded; it returned
  64 Overworld samples.
- [x] Repeat the command with the same sample origin `(436, 202)`; both runs
  reported the same height range and fingerprint.

This proof of concept samples base terrain heights only; it does not include
carvers, surface features, or structures. Phase 2.3 adds a simple untextured
surface preview of these samples, not a full terrain mesh. The command is
limited to integrated singleplayer because seed and generator negotiation are
not implemented for multiplayer. It accepts noise-based generators only, does
not load or save chunks, and runs one bounded 8×8 sample at a time. Run
`/farhorizon sample` from singleplayer chat; it samples 8×8 points at 16-block
spacing, starting 128 blocks east of the player. A successful sample displays
the preview described in Phase 2.3. The background executor has one worker and
a queue capped at eight pending requests (one sample runs while up to eight
wait); it keeps generation off the render and server tick threads. Modded
generator behavior is not generally verified; these repeated samples are one
modpack smoke test.
Vanilla-only runtime behavior has not been separately checked.

**2.2 Worker lifecycle — complete**

- [x] Add a bounded priority executor with FIFO ordering among equal-priority
  jobs (larger priority values run first); reject submissions when its pending
  queue is full. Current sample requests share the same interactive priority.
- [x] Allow sample requests to queue, then cancel pending and active work when
  the client disconnects, changes dimension, or shuts down.
- [x] Surface generation failures to the log and client, and reject work
  explicitly after executor shutdown.
- [x] Test priority ordering, queue bounds, cancellation, failure propagation,
  and worker shutdown.
- [x] Keep all terrain generation away from render and server tick threads.

**2.3 Basic rendering — complete**

- [x] Convert adjacent height samples into a bounded quad surface mesh.
- [x] Submit the preview through Fabric's client level-render event with
  camera-relative vertices and Minecraft's debug-quad render type.
- [x] Check for a render device and compiled debug-quad pipeline; skip only the
  FarHorizon preview when unavailable, leaving vanilla rendering untouched.
- [x] Clear the preview when the client changes dimension or disconnects.
- [x] Test mesh face count, sample ordering, and negative-coordinate placement.
- [x] Run the client with 272 mods and submit four terrain samples; all returned
  `preview mesh prepared` without a FarHorizon render fallback warning or
  crash in the supplied log.
- [x] Confirm the preview was visible in the running client.

The preview is a solid-color height surface, slightly offset to reduce
z-fighting. It does not replace vanilla terrain, draw vertical sides, or use
custom shaders. The supplied log reports Intel UHD Graphics with OpenGL 3.3
and Iris shaders disabled; the user confirmed the preview was visible in this
setup. This is a smoke test, not a general graphics compatibility guarantee.

**Exit criteria:** repeat generation for the same inputs produces equivalent
LoD data; missing/failed regions do not crash the game.

### Phase 3 — Local cache

**3.1 Cache schema and identity — complete**

- [x] Define immutable packed region records and region cache identities.
- [x] Include dimension, seed, registry, generator-settings fingerprints,
  region coordinates, LoD, and the exact generation-profile fingerprint in
  the cache-key fingerprint. Keep the key encoding and generation-algorithm
  versions explicit and independent of the cache schema version.
- [x] Define schema-version classification. Schema 1 is the first format, so
  no older format is migrated; invalid and unsupported versions are rejected.
  Storage code must preserve the existing cache on rejection. Add migrations
  only as explicit, tested steps before replacing stored data.

**3.2 Cache read/write — complete**

- [x] Connect `/farhorizon sample` to cache-first `getOrGenerate` lookup and
  write operations using one file per region key.
- [x] Include a hash of the seed, registry manifest, encoded noise settings,
  Minecraft version, installed mod versions, sample coordinates, grid shape,
  and dimension in the cache identity.
- [x] Serialize and validate cached height-grid dimensions and sample layout.
- [x] Bound packed payloads to 16 MiB, validate the schema and key identity,
  and verify a SHA-256 checksum before returning cached bytes.
- [x] Write to a temporary file in the cache directory and atomically replace
  the region file; reads ignore incomplete temporary files.
- [x] Report corrupt entries per region, regenerate and replace only that
  entry, and leave unsupported schema or payload formats untouched.
- [x] Confirm repeated `/farhorizon sample` requests at the same position report
  `generated and cached` first and `cache hit` afterward. Runtime validation
  observed this at (510, 200) with cache fingerprint `46dbb625a7c4`.
- [x] Repeat the same sample after restarting the world/client and confirm it
  reports `cache hit`. Runtime validation reused
  `46dbb625a7c4` after the integrated server restart.

The client uses `<game directory>/farhorizon/cache`. Its current cache artifact
is the preview command's exact 8×8 height grid, not a complete horizon-region
mesh. The cache and terrain generation run on the sampler worker, not on the
client/server tick or render thread.

**3.3 Retention controls — complete**

- [x] Add configurable disk caps and expiration days. The defaults are unlimited;
  edit `<game directory>/farhorizon/cache-retention.json` to set
  `maxDiskBytes` and `expirationDays`. Both accept `-1` for unlimited.
- [x] Touch valid cache hits for deterministic LRU ordering and prune oldest
  unpinned entries until the configured disk cap is reached.
- [x] Preserve expiration and LRU entries protected by sidecar `.pin` markers.
- [x] Provide `/farhorizon cache status`, `/farhorizon cache pin`,
  `/farhorizon cache unpin`, and `/farhorizon cache prune` for the last sampled
  terrain entry.
- [x] Cover disk-cap eviction, expiration, LRU access updates, and pinned-entry
  preservation with focused cache tests.

**Exit criteria:** restarting a world reuses valid regions; changed generation
inputs invalidate old entries; disk limits and recovery tests pass.

### Phase 4 — Protocol and server-to-client synchronization

**4.1 Session and capability negotiation — implementation complete; context verification pending**

- [x] Exchange bounded Phase 1.3 offers over the Fabric login channel, negotiate
  protocol/capabilities, and reject incompatible recognized clients.
- [x] Send the registry fingerprint and available dimensions in the server
  offer; after join, compare the client's synchronized registry manifest and
  active dimension against the server context before confirming the session.
- [x] Keep session context unverified until the server confirms the registry
  and active-dimension checks; mark the client session verified only after its
  confirmation packet arrives.
- [x] Establish explicit behavior when the server disables horizon support:
  `-Dfarhorizon.enabled=false` allows login without Horizon capabilities.
  Clients that do not recognize the login query can also join without a Horizon
  session; they cannot use Horizon features.
- [x] Confirm a live client/server login negotiates protocol 1.0 and the shared
  capability set.
- [ ] Confirm the server receives the post-join context, validates the registry
  fingerprint/dimension, and returns its context confirmation. The latest live
  logs exposed a session-key mismatch: Minecraft's login listener includes the
  remote address in its loggable username, while the play-stage profile contains
  only the username. Session keys now remove that login-only suffix. Rebuild and
  redeploy the server, then re-run the live check; the client protocol is unchanged.
- [ ] Verify incompatible protocol and required-capability rejection in a live
  client/server login.

The login handshake does not yet provide terrain to multiplayer clients.
`/farhorizon sample` is a singleplayer-only preview command; multiplayer
generation and synchronization are future work. To inspect cache controls, use
the complete client command `/farhorizon cache status` (the `cache` node alone
is intentionally incomplete).

**4.2 Interest subscriptions**

- Implement radius and anchor updates with server-side validation and limits.
- Prevent unbounded requests and excessive subscription churn.

**4.3 Sparse edit capture**

- Identify relevant edit sources and distinguish them from natural changes.
- Store deltas with dimension, position, state, timestamp, source, and revision.
- Preserve normal world saving.

**4.4 Delta catch-up and live batches**

- Send newer deltas for subscribed regions and recover from revision gaps.
- Validate payload size, state IDs, coordinates, and ordering.

**Exit criteria:** reconnecting clients catch up without duplicate or missing
edits; unrelated regions are not sent; normal world saves remain intact.

### Phase 5 — Landmark synchronization and visibility policy

**5.1 Structure descriptors**

- Define versioned, dimension-aware structure descriptors and bounds.
- Handle unknown structure types without breaking terrain generation.

**5.2 Delta relevance policy**

- Define and test what qualifies as visible/relevant to distant LoD.
- Avoid relying only on sky light or a single block-level heuristic.

**5.3 Overlay ordering**

- Specify deterministic order for generated terrain, landmark correction, and
  player deltas.
- Invalidate affected cached/rendered regions on updates.

**Exit criteria:** landmarks and edits agree with authoritative nearby terrain
at transition boundaries; filtering does not reveal excluded underground data.

### Phase 6 — Reliability and recovery

**6.1 Snapshots**

- Snapshot sparse records and metadata with recoverable revision markers.
- Test interrupted writes and startup recovery.

**6.2 Scoped rollback**

- Add dry run, region/time/source filters, pre-rollback snapshot, and audit
  output.
- Ensure player edits are not silently pruned or overwritten by cleanup.

**6.3 Cache invalidation**

- Propagate region revisions and invalidations after edits, rollback, or
  generator changes.

**Exit criteria:** rollback is deterministic and recoverable; affected clients
rebuild or update only the necessary regions.

### Phase 7 — Optional server performance features

**7.1 Instrumentation baseline**

- Measure MSPT, ticket counts, entity counts, queue depths, and compression
  time before changing behavior.

**7.2 Chunk prioritization**

- Add opt-in movement-aware prefetching while preserving vanilla safety
  tickets and movement correctness.

**7.3 Adaptive budgets**

- Add conservative, hysteretic controls with administrator-defined bounds.
- Test behavior across player counts and synthetic server load.

**7.4 Entity and physics controls**

- Add each behavior as a separate opt-in setting.
- Verify gameplay semantics and ensure natural generation does not become a
  player edit.

**Exit criteria:** measured improvement under documented workloads without
  chunk loss, gameplay regressions, or uncontrolled budget oscillation.

### Phase 8 — Compatibility, performance, and release

**8.1 Compatibility matrix**

- Test declared Minecraft/loader versions, dedicated server, integrated
  server, and representative world-generation mods.
- Mark untested combinations unsupported rather than implying universal
  support.

**8.2 Performance and resource limits**

- Measure generation time, memory, disk, network bytes, and render cost.
- Test bounded queues, cancellation, and cache pressure.

**8.3 Security and failure review**

- Review protocol validation, sensitive-data lifecycle, permissions, and
  failure handling.
- Do not describe client verification as anti-cheat.

**8.4 Release readiness**

- Document installation, configuration, incompatibilities, backups, and
  diagnostics.
- Version protocol/cache schemas and provide migration or rebuild guidance.

**Exit criteria:** clean builds and declared tests pass; release notes accurately
describe tested support and known limitations.

## Configuration principles

- Defaults should preserve vanilla gameplay and world persistence.
- Server owners control subscription limits, synchronization, pruning, and
  optional simulation changes.
- Clients control cache limits, expiration, and rendering quality.
- Invalid configuration should produce a useful error rather than silently
  selecting an unsafe value.
- Performance features should expose metrics and be individually disableable.

## Contributing

See [`agents.md`](./agents.md) for repository-specific implementation and
assistant guidance. Keep changes scoped, document user-visible settings, and
add focused tests for new behavior.

No build or test commands are documented yet because the project build system
and Minecraft platform have not been selected.

## License

See [`LICENSE`](./LICENSE).
