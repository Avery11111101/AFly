# AFly — Residence-based Pay-to-Fly

**English** · [繁體中文](docs/README.zh-TW.md)

📥 **Download on [Modrinth](https://modrinth.com/plugin/afly)**

> ✅ **Supported Minecraft versions: 26.1 - 26.4** (Paper, Java 25 runtime)
> Built against `paper-api 26.4.build.65-alpha` with `api-version: 26.1`; works on Paper 26.1, 26.2, 26.3, 26.4 and forks (Purpur etc.).

> A lightweight **Paper plugin** that charges players money per second while flying, with different rates inside vs. outside [Residence](https://github.com/Zrips/Residence) regions. Named after its command, `/afly`.

Players run `/afly on` to enable paid flight; once they double-tap space to take off, money is deducted **every second** based on where they are. Flying inside **your own Residence** is cheap (default `1`/sec); flying over **someone else's land or the open wilderness** costs more (default `5`/sec). When a player runs out of money they are dropped out of flight automatically.

> This is the native Java rewrite of the original AFly Skript — no Skript, skript-reflect, or PlaceholderAPI required.

---

## ✨ Features

- 🎮 **Per-player toggle** — anyone can `/afly on` / `off` to control their own paid flight.
- ⏱️ Charges **per second, only while actually flying** (no flight = no charge). Survival / Adventure only (configurable).
- 🏠 **Cheap only on your own (or co-managed) land** — the low rate applies inside residences *you own*, and optionally residences where you have the Residence `admin` (co-admin) flag (`cost.allow-residence-admin`, enabled by default and toggleable by server admins). Someone else's residence is charged at the wilderness rate.
- 🛫 **Takeoff notice** — shows whether you're inside a region or in the wild, the region name, and the current rate.
- 👤 **Owner notification** — flying inside someone's region notifies that region's owner (configurable).
- 🔔 **Boundary alerts** — crossing into/out of a region (rate change) is announced instantly.
- 🧾 **Flight summary** — on landing, players see how long they flew and how much they spent (per-player toggle).
- 📊 A persistent **action bar** shows your current zone, rate, and balance.
- ⌨️ `/afly` sub-commands support **tab completion**.
- 🔧 **Per-player preferences** (summary on/off, owner-alerts on/off) persist in `playerdata.yml`.
- 🌍 **In-game language switching** via `/afly lang <language>`.
- 🌐 **Multi-language** via `lang/*.yml` (ships with English & Traditional Chinese).
- 🗺️ **Configurable flight zones** — restrict paid flight by world, and toggle it inside / outside residences.
- 🛡️ **Bypass permission** (`fly.charge.bypass`) for staff who shouldn't be charged.
- 💸 Out of money → **forced landing** and paid flight auto-disabled.

---

## 📦 Requirements

| Type | Name | Notes |
| --- | --- | --- |
| Server | **Paper 26.1+** | or a fork (Purpur, etc.) — Java 25 runtime |
| Plugin | **Vault** | economy bridge |
| Plugin | An economy plugin (EssentialsX, CMI, …) | provides the actual money |
| Plugin | **Residence** | land-claim plugin |

---

## 🚀 Installation (full tutorial)

### Option A — Use the released JAR (recommended)

1. **Prepare the server.** Run **Paper 26.1+**. Install the required plugins into `plugins/`:
   - [Vault](https://github.com/MilkBowl/Vault/releases)
   - An economy plugin, e.g. [EssentialsX](https://essentialsx.net/downloads.html) (`EssentialsX.jar` + `EssentialsXSpawn` optional)
   - [Residence](https://github.com/Zrips/Residence/releases)
2. **Confirm economy works.** Start the server once, join, run `/balance` — you should see a balance. (EssentialsX hooks into Vault automatically.)
3. **Install AFly.** Download `AFly-x.x.x.jar` from [Modrinth](https://modrinth.com/plugin/afly) (or the [Releases](../../releases) page) and drop it into `plugins/`.
4. **Restart the server** — do a **full restart** (stop, then start), not `/reload`.
5. **Config is generated** at `plugins/AFly/config.yml` and `plugins/AFly/lang/`. Edit if desired, then run `/afly reload`.
6. **Test:** `/afly on`, double-tap space to fly, and watch the action bar tick your balance down.

### Option B — Build from source

Requires **JDK 21+** and **Maven** (server runtime needs Java 25 for Paper 26.1+).

```bash
git clone https://github.com/Avery11111101/AFly.git
cd AFly
mvn clean package
# Result: target/AFly-<version>.jar
```

Then follow steps 1–6 above with the JAR you built.

> ⚠️ Migrating from the Skript version? **Remove the old `fly_charge.sk`** first — running both at once causes double charging and `/afly` command conflicts.

---

## ⚙️ Configuration

`plugins/AFly/config.yml`:

```yaml
language: en             # which lang/<language>.yml to use (en, zh_TW, …)
interval-ticks: 20       # ticks between each charge (20 ticks = 1 second)
cost:
  wilderness: 5.0        # cost per charge outside any region
  residence: 1.0         # cost per charge inside a region
  allow-residence-admin: true  # allow Residence co-admins (admin flag) to also get the residence rate
charged-gamemodes:       # which game modes are charged
  - SURVIVAL
  - ADVENTURE
notify-owner: true       # notify a region's owner when someone flies inside it
actionbar-show-balance: true
vertical-column-check: false  # true = airborne above residence counts as inside; false = strict 3D bounds
```

> After editing, run `/afly reload` — no server restart needed. Configuration files are automatically upgraded if new settings are introduced.

`config.yml` ships in **English**. Set `language: zh_TW` and run `/afly reload` — the comments in `config.yml` also switch to that language (your values are preserved). This works for any language that has a bundled `config_<language>.yml` template.

### Languages

Message strings live in `plugins/AFly/lang/<language>.yml` (color codes use `&`). To add a language, copy `en.yml` to e.g. `fr.yml`, translate the values, and set `language: fr` in `config.yml`. Available placeholders: `{residence}`, `{cost}`, `{balance}`, `{player}`, `{cost_res}`, `{cost_wild}`, `{arg}`.

---

## 🎛️ Commands

Everything lives under `/afly` (sub-commands tab-complete):

| Command | Permission | Description |
| --- | --- | --- |
| `/afly on` | `afly.use` (default: everyone) | Enable your paid flight (then double-tap space to fly) |
| `/afly off` | `afly.use` (default: everyone) | Disable your paid flight |
| `/afly info` | everyone | Show rates and your current status |
| `/afly summary [on\|off]` | `afly.use` (default: everyone) | Toggle your end-of-flight summary (per player) |
| `/afly notify [on\|off]` | `afly.use` (default: everyone) | Toggle alerts for flights in *your* residences (per land owner) |
| `/afly help` | everyone | Show the help menu |
| `/afly check [player]` | `afly.admin` | Check who is currently using paid flight |
| `/afly adminnotify [on\|off]` | `afly.admin` | Toggle alerts when players switch flight mode |
| `/afly update [check\|download]` | `afly.admin` | Dual-track GitHub Releases update check & download |
| `/afly version` | `afly.admin` | View version details and online release notes |
| `/afly lang <language>` | `afly.admin` | Switch the server language (config + messages) in-game |
| `/afly reload` | `afly.admin` | Reload config & language files |

> Running `/afly` with no argument is the same as `/afly help`.

---

## 🔐 Permissions

| Node | Default | Meaning |
| --- | --- | --- |
| `afly.use` | `true` | Use basic `/afly` commands (`on`, `off`, `summary`, `notify`). Allowed when unset (e.g. under LuckPerms); explicitly set to `false` to block a player. |
| `fly.charge.bypass` | op | Fly without being charged |
| `afly.admin` | op | Use `/afly reload`, `lang`, `check`, `adminnotify`, `update`, and `version` |

---

## 📝 Changelog

### v1.9.1
- **Fixed `afly.use` blocking regular players**: Basic commands (`/afly on`, `off`, `summary`, `notify`) and tab-completion are now allowed by default when `afly.use` is unset (e.g. under LuckPerms or hot reloads), and only denied when `afly.use` is explicitly set to `false`.
- **Tag-driven CI versioning**: GitHub Actions now compiles JARs using the exact Git tag as the plugin version (e.g. tag `1.0` builds `AFly-1.0.jar`, tag `v1.6.2` builds `AFly-v1.6.2.jar`). Pushes without a tag automatically build timestamped pre-releases.
- Updated commands and permissions documentation to reflect `afly.use` and all admin commands.

### v1.9.0
- **Residence co-admin rate discount (`cost.allow-residence-admin`, default `true`)**: Players who have the Residence `admin` flag (co-admin permission) on a residence can now also fly at the cheaper residence rate (`cost.residence`). Server admins can disable this in `config.yml` to restrict the discount strictly to residence owners.
- Added dedicated co-managed residence takeoff, entry, and action bar messages in `lang/en.yml` and `lang/zh_TW.yml`.
- **Automatic config & language file updates**: Existing `config.yml` and bundled `lang/*.yml` files automatically add newly introduced keys on startup/reload while preserving all custom values.

### v1.8.0
- **Minecraft 26.4 support**: Upgraded `paper-api` dependency to `26.4.build.65-alpha` while maintaining `api-version: '26.1'` for full compatibility across Paper 26.1 - 26.4.
- Updated CI/CD Modrinth release metadata to target Minecraft `26.1` through `26.4`.

### v1.7.0
- **Configurable mid-air double-tap fall behavior** (`double-tap-fall-mode` in `config.yml`):
  - `KEEP_FLYING` (default): prevents dropping mid-air when double-tapping jump, keeping the player hovering/flying.
  - `ALLOW_FALL_DAMAGE`: allows dropping mid-air (and double-tapping to fly again at any time), while normal vanilla fall damage applies on landing.
  - `ALLOW_NO_DAMAGE`: allows dropping mid-air (and double-tapping to fly again at any time), cancelling fall damage for that drop.
- Fixed an edge case where long high-altitude intentional drops could outlast the short timestamp window and accidentally receive fall protection.

### v1.6.0
- **Official Stable Release for Minecraft 26.1 - 26.3**:
  - **Full Backward Compatibility**: Declares `api-version: 26.1` to support all Paper 26.x server versions (26.1, 26.2, 26.3 and forks like Purpur) without `Unsupported API version` errors, running on Java 25.
  - **Residence 6.x Support**: Multi-strategy dynamic reflection supporting Residence 6.0.3.3+ and legacy versions.
  - **Vertical Column Option**: Added `vertical-column-check` (default: `false`) in `config.yml` to allow aerial flight above residence plots to count as inside residence.
  - **Dual-Track Auto-Updater**: Built-in GitHub Releases updater supporting both Stable (Release) and Beta channels (`/afly update`, `/afly version`), safe file swapping, and admin join alerts.
  - **Modern Paper API Architecture**: Transitioned to Paper's `GlobalRegionScheduler` / `ScheduledTask` multi-region architecture (deprecated `BukkitRunnable` removed).
  - **Server-Side Collision Detection**: Ground status verified via 100% server-side bounding box collision detection (`isPlayerOnGround`), eliminating client-side spoofing and deprecated Bukkit API calls.
  - **MiniMessage & Dual Color Code Support**: Modern Adventure `MiniMessage` parsing (RGB, gradients, hover events) alongside legacy `&` color codes.
  - **Automatic Configuration Upgrade**: Seamlessly auto-migrates and preserves configuration keys during version upgrades.

### v1.7.0
- **Configurable mid-air double-tap fall behavior** (`double-tap-fall-mode` in `config.yml`):
  - `KEEP_FLYING` (default): prevents dropping mid-air when double-tapping jump, keeping the player hovering/flying.
  - `ALLOW_FALL_DAMAGE`: allows dropping mid-air (and double-tapping to fly again at any time), while normal vanilla fall damage applies on landing.
  - `ALLOW_NO_DAMAGE`: allows dropping mid-air (and double-tapping to fly again at any time), cancelling fall damage for that drop.
- Fixed an edge case where long high-altitude intentional drops could outlast the short timestamp window and accidentally receive fall protection.

### v1.6.0-beta3
- **MC 26.x Full Backward Compatibility**:
  - Adjusted `api-version` in `plugin.yml` from `26.3` to `26.1`, allowing servers on Paper 26.1, 26.2, and 26.3 to load the plugin without `Unsupported API version` rejection.
  - Retained Java 25 runtime optimizations and modern Folia/Paper schedulers, ensuring seamless execution across all 26.x server environments.

### v1.7.0
- **Configurable mid-air double-tap fall behavior** (`double-tap-fall-mode` in `config.yml`):
  - `KEEP_FLYING` (default): prevents dropping mid-air when double-tapping jump, keeping the player hovering/flying.
  - `ALLOW_FALL_DAMAGE`: allows dropping mid-air (and double-tapping to fly again at any time), while normal vanilla fall damage applies on landing.
  - `ALLOW_NO_DAMAGE`: allows dropping mid-air (and double-tapping to fly again at any time), cancelling fall damage for that drop.
- Fixed an edge case where long high-altitude intentional drops could outlast the short timestamp window and accidentally receive fall protection.

### v1.6.0-beta2
- **Dual-Track GitHub Releases Auto-Update Mechanism**:
  - Introduced `io.github.avery11111102.afly.update` package with `UpdateService` and `UpdateListener`.
  - Added dual-track release support (Official Stable 🌟 vs. Early Beta 🧪) via GitHub API.
  - Added `/afly update [check|download [release|beta]]` and `/afly version` / `/afly ver` commands.
  - Implemented safe in-place JAR replacement with Windows JVM file-lock handling (`deleteOnExit` / `plugins/update/`).
  - Added delayed admin join notifications (40 ticks) for new updates.
  - Added 3-minute TTL cache and re-entrancy locks to prevent API rate limiting.
  - Added JUnit 5 automated unit testing for SemVer comparisons and Markdown formatting.

### v1.7.0
- **Configurable mid-air double-tap fall behavior** (`double-tap-fall-mode` in `config.yml`):
  - `KEEP_FLYING` (default): prevents dropping mid-air when double-tapping jump, keeping the player hovering/flying.
  - `ALLOW_FALL_DAMAGE`: allows dropping mid-air (and double-tapping to fly again at any time), while normal vanilla fall damage applies on landing.
  - `ALLOW_NO_DAMAGE`: allows dropping mid-air (and double-tapping to fly again at any time), cancelling fall damage for that drop.
- Fixed an edge case where long high-altitude intentional drops could outlast the short timestamp window and accidentally receive fall protection.

### v1.6.0-beta1
- **MC 26.3 support & Modern Paper API modernization**:
  - Upgraded Paper API dependency to `26.3.build.140-beta` and `api-version` to `'26.3'`.
  - Replaced legacy `BukkitRunnable` / Bukkit scheduler with Paper's modern `GlobalRegionScheduler` / `ScheduledTask` architecture.
  - Replaced deprecated `Player#isOnGround()` with 100% server-side bounding box / passable block collision detection (`isPlayerOnGround`).
  - Upgraded logger to native `ComponentLogger` (SLF4J + Adventure).
  - Upgraded language parser with Adventure `MiniMessage` support (RGB hex, gradients, hover/click events) while maintaining legacy `&` color code compatibility.
  - Modernized Java NIO file handling with `Files.readString` / `Files.writeString` and `Path`.

### v1.5.1
- **Admin commands**: Added `/afly check [player]` to view who is currently flying, and `/afly adminnotify on|off` to toggle receiving alerts when players toggle their flight mode.

### v1.5.0
- **MC 26.1.2 / 26.2 support**: upgraded Paper API to `26.1.2.build.72-stable`, `api-version` bumped to `26.1`.
- Now picks up Residence's `getOwnerUUID()` when available (correct after player name changes); falls back to name comparison for older Residence builds.
- Owner notifications resolve the recipient by UUID via `Server#getPlayer(UUID)`.
- Player session state is now fully cleaned up on quit.

### v1.4.1
- **Smarter fall damage**: system-caused drops (no-fly zone, out of money, region boundary) no longer hurt the player, but a player who has flight on and *chooses* to fall without flying still takes normal fall damage.

### v1.4.0
- **Seamless cross-boundary flight** (`keep-flying-across-regions`, default on): crossing residence↔wilderness no longer drops you — you keep flying and just see the new rate. When off, you drop at boundaries with a hint to `/afly on` again.
- Blocked in a no-fly zone? Flight **auto-resumes** when you return to an allowed area.

### v1.3.2
- **Configurable flight locations** (`flight-allowed` in `config.yml`): restrict paid flight by world list, and toggle it inside / outside residences. Flying into a disallowed spot drops the player safely with a notice.
- Listed two authors.

### v1.3.1
- Added the project GitHub link to `config.yml`.

### v1.3.0
- Someone else's residence is now charged at the **wilderness rate** — the cheap rate applies only inside residences you own. Adds dedicated "other residence" notices.

### v1.2.0
- **Flight summary** on landing (time aloft + total spent) with a per-player `/afly summary` toggle.
- **`/afly notify`** lets land owners toggle "someone is flying in your residence" alerts (per player).
- **`/afly lang <language>`** switches the server language in-game.
- Per-player preferences persist in `playerdata.yml`.

### v1.1.0
- `config.yml` now defaults to **English**; switching `language` and running `/afly reload` localizes the config comments too (values preserved).

### v1.0.0
- First native release: per-player `/afly` paid-flight toggle, per-second billing with inside/outside Residence rates, takeoff & boundary notices, owner notifications, tab completion, action bar, forced landing when out of money.
- Independent `config.yml` and multi-language `lang/*.yml` (English + Traditional Chinese).

---

## 📄 License

Released under the [MIT License](LICENSE). © 2026 Avery11111101.

---

*Authors: avery11111102 & Avery11111101*
