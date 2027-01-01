# AFly — Residence 領地飛行收費

[English](../README.md) · **繁體中文**

📥 **前往 [Modrinth](https://modrinth.com/plugin/afly) 下載**

> ✅ **目前支援的 Minecraft 版本：26.1 - 26.4**（Paper，伺服器需 Java 25）
> 編譯依據 `paper-api 26.4.build.65-alpha`（`api-version: 26.1`）；相容 Paper 26.1、26.2、26.3、26.4 與其分支（Purpur 等）。

> 一個輕量的 **Paper 插件**：玩家飛行時依所在位置每秒扣款，[Residence](https://github.com/Zrips/Residence) 領地內外費率不同。名稱取自指令 `/afly`。

玩家用 `/afly on` 開啟「付費飛行」後，雙擊空白鍵起飛即**每秒**依所在位置自動扣款。在**自己的領地**內收便宜的費率（預設 `1`/秒）；飛到**別人的領地或荒野**則收較高費率（預設 `5`/秒）；餘額不足時自動落地。

> 本版是原 AFly Skript 的**原生 Java 重寫版**——不再需要 Skript、skript-reflect 或 PlaceholderAPI。

---

## ✨ 功能特色

- 🎮 **個人開關**：任何玩家可 `/afly on` / `off` 開關自己的付費飛行。
- ⏱️ 每秒計費，**沒在飛就不扣錢**；只對生存 / 冒險模式收費（可設定）。
- 🏠 **自己或共同管理的領地享便宜費率**：低費率適用於你「擁有」的領地，亦支援讓具備 Residence 共同管理權限（`admin` 旗標）的玩家享有領地費率（`cost.allow-residence-admin`，預設開啟，可由服主關閉）；其餘別人的領地一律以荒野費率計費。
- 🛫 **起飛提示**：顯示身處領地內 / 荒野、領地名稱與目前費率。
- 👤 在別人領地飛行會**通知該領地擁有者**（可設定）。
- 🔔 **跨界提醒**：飛行中進出領地、費率變動時即時提示。
- 🧾 **飛行明細**：落地時顯示這趟飛了多久、共花多少（可個人開關）。
- 📊 動作列（物品欄上方）常駐顯示目前區域、費率與餘額。
- ⌨️ `/afly` 子指令支援 **Tab 補全**。
- 🔧 **個人偏好**（明細開關、地主通知開關）儲存在 `playerdata.yml`。
- 🌍 **遊戲內語言切換**：`/afly lang <語言>`。
- 🌐 **多語言**：`lang/*.yml`（內建英文與繁體中文）。
- 🗺️ **可設定飛行地點**：可依世界限制，並分別開關領地內 / 領地外的付費飛行。
- 🛡️ 支援**免費權限節點**（`fly.charge.bypass`）。
- 💸 餘額不足時**強制落地**並自動關閉付費飛行。

---

## 📦 安裝需求

| 類型 | 名稱 | 備註 |
| --- | --- | --- |
| 伺服器核心 | **Paper 26.1+** | 或其分支（Purpur 等），需 Java 25 執行環境 |
| 插件 | **Vault** | 經濟系統橋接 |
| 插件 | 任一經濟插件（EssentialsX / CMI…） | 提供金錢來源 |
| 插件 | **Residence** | 領地外掛 |

---

## 🚀 完整安裝教學

### 方式 A — 使用發佈的 JAR（建議）

1. **準備伺服器。** 執行 **Paper 26.1+**，將必要插件放入 `plugins/`：
   - [Vault](https://github.com/MilkBowl/Vault/releases)
   - 一個經濟插件，例如 [EssentialsX](https://essentialsx.net/downloads.html)
   - [Residence](https://github.com/Zrips/Residence/releases)
2. **確認經濟正常。** 先啟動一次伺服器、進遊戲打 `/balance`，應能看到餘額（EssentialsX 會自動掛上 Vault）。
3. **安裝 AFly。** 從 [Modrinth](https://modrinth.com/plugin/afly) 下載 `AFly-x.x.x.jar`（或 [Releases](../../releases) 頁面），放進 `plugins/`。
4. **完整重啟伺服器**（先 Stop 再 Start），不要用 `/reload`。
5. **設定檔自動生成**於 `plugins/AFly/config.yml` 與 `plugins/AFly/lang/`。要改的話改完執行 `/afly reload`。
6. **測試：** `/afly on`，雙擊空白鍵起飛，觀察動作列餘額每秒遞減。

### 方式 B — 從原始碼自行編譯

需要 **JDK 21+** 與 **Maven**（伺服器執行 Paper 26.1+ 需 Java 25）。

```bash
git clone https://github.com/Avery11111101/AFly.git
cd AFly
mvn clean package
# 成品：target/AFly-<版本>.jar
```

接著依方式 A 的 1–6 步部署你編出來的 JAR。

> ⚠️ 從 Skript 版遷移過來？請**先移除舊的 `fly_charge.sk`**——兩套同時運作會造成雙重扣款與 `/afly` 指令衝突。

---

## ⚙️ 設定說明

`plugins/AFly/config.yml`：

```yaml
language: en             # 使用哪個 lang/<language>.yml（en、zh_TW…）
interval-ticks: 20       # 每幾 tick 扣一次（20 tick = 1 秒）
cost:
  wilderness: 5.0        # 領地外（荒野）每次扣款
  residence: 1.0         # 領地內每次扣款
  allow-residence-admin: true  # 是否讓具 Residence 共同管理權限（admin 旗標）的玩家也享領地費率
charged-gamemodes:       # 哪些遊戲模式會被收費
  - SURVIVAL
  - ADVENTURE
notify-owner: true       # 在他人領地飛行時是否通知地主
actionbar-show-balance: true
vertical-column-check: false  # 是否啟用垂直投影方柱判定（true = 領地上空仍算領地內；false = 嚴格 3D 邊界）
```

> 改完執行 `/afly reload` 即可生效，免重啟。若有新版本設定項目，設定檔會自動無縫升級補齊。

`config.yml` 預設是**英文**。把 `language` 改成 `zh_TW` 再執行 `/afly reload`，`config.yml` 的註解也會跟著換成該語言（你的設定值會保留）。只要該語言有內建的 `config_<language>.yml` 模板即可運作。

### 語言

訊息字串放在 `plugins/AFly/lang/<language>.yml`（顏色代碼用 `&`）。要新增語言，把 `en.yml` 複製成例如 `fr.yml`、翻譯內容，再到 `config.yml` 設 `language: fr`。可用變數：`{residence}`、`{cost}`、`{balance}`、`{player}`、`{cost_res}`、`{cost_wild}`、`{arg}`。

---

## 🎛️ 指令一覽

所有功能都收在 `/afly` 底下（子指令支援 Tab 補全）：

| 指令 | 權限 | 說明 |
| --- | --- | --- |
| `/afly on` | `afly.use`（預設所有人） | 開啟自己的付費飛行（之後雙擊空白鍵起飛） |
| `/afly off` | `afly.use`（預設所有人） | 關閉自己的付費飛行 |
| `/afly info` | 所有人 | 查看費率與自己的開關狀態 |
| `/afly summary [on\|off]` | `afly.use`（預設所有人） | 開關自己的飛行明細（每位玩家獨立） |
| `/afly notify [on\|off]` | `afly.use`（預設所有人） | 開關「他人在你領地飛行」的通知（每位地主獨立） |
| `/afly help` | 所有人 | 顯示指令說明 |
| `/afly check [玩家]` | `afly.admin` | 查詢目前正在飛行的玩家或指定玩家狀態 |
| `/afly adminnotify [on\|off]` | `afly.admin` | 開關玩家飛行切換通知（管理員） |
| `/afly update [check\|download]` | `afly.admin` | 雙軌 GitHub Releases 自動更新檢查與下載 |
| `/afly version` | `afly.admin` | 查看版本資訊與線上更新日誌 |
| `/afly lang <語言>` | `afly.admin` | 遊戲內切換伺服器語言（設定檔 + 訊息） |
| `/afly reload` | `afly.admin` | 重新載入設定與語言檔 |

> 不帶參數直接輸入 `/afly` 等同 `/afly help`。

---

## 🔐 權限節點

| 節點 | 預設 | 意義 |
| --- | --- | --- |
| `afly.use` | `true` | 使用基礎 `/afly` 指令（`on`、`off`、`summary`、`notify`）。未明確設定時（例如 LuckPerms 預設狀態）自動放行；明確設為 `false` 才會拒絕該玩家。 |
| `fly.charge.bypass` | op | 飛行不被扣錢 |
| `afly.admin` | op | 可用 `/afly reload`、`lang`、`check`、`adminnotify`、`update`、`version` |

---

## 📝 更新日誌

### v1.9.1
- **修復一般玩家因 `afly.use` 無法飛行的問題**：在 LuckPerms 或熱重載環境下，當 `afly.use` 未明確設定時，基礎指令（`/afly on`、`off`、`summary`、`notify`）與 Tab 補全改為預設放行；僅當管理員明確將 `afly.use` 設為 `false`（否定權限）時才拒絕。
- **CI 編譯版本號改由 Git Tag 控制**：GitHub Actions 現在會直接使用推送的 Tag 作為編譯版本號與產物檔名（例如 Tag `1.0` → `AFly-1.0.jar`，Tag `v1.6.2` → `AFly-v1.6.2.jar`）；未打 Tag 的推送則自動打包為時間戳記測試預發佈版。
- 補齊指令表與權限節點文件中的 `afly.use` 與管理員指令說明。

### v1.9.0
- **Residence 領地共同管理員優惠費率（`cost.allow-residence-admin`，預設 `true`）**：擁有 Residence 領地共同管理權限（`admin` 旗標）的玩家，現在也能享有領地便宜費率（`cost.residence`）；伺服器管理員可於 `config.yml` 隨時關閉此功能。
- 於 `lang/zh_TW.yml` 與 `lang/en.yml` 新增共同管理領地專屬起飛、跨界與動作列提示訊息。
- **設定檔與語言檔自動更新**：升級插件後，`config.yml` 與內建 `lang/*.yml` 會自動補齊新版鍵值並保留既有自訂設定。

### v1.8.0
- **支援 Minecraft 26.4**：`paper-api` 依賴升級至 `26.4.build.65-alpha`，維持 `api-version: '26.1'` 完整相容 Paper 26.1 - 26.4 全系列。
- 更新 CI/CD Modrinth 發布設定，納入支援 `26.1` 至 `26.4` 版本。

### v1.7.0
- **新增半空雙擊關閉飛行行為設定**（`config.yml` 的 `double-tap-fall-mode`）：
  - `KEEP_FLYING`（預設）：維持原本行為，不讓玩家在半空中雙擊關閉飛行而掉下來，繼續保持飛行。
  - `ALLOW_FALL_DAMAGE`：允許玩家像創造模式一樣在半空中雙擊掉下去（墜落途中也可隨時再雙擊飛起），但落地時原版摔落傷害照舊。
  - `ALLOW_NO_DAMAGE`：允許玩家在半空中雙擊掉下去（墜落途中也可隨時再雙擊飛起），並免除本次墜落的摔落傷害。
- 修正高空長時間自願墜落時，因超過原本短時間視窗而可能誤觸發免摔落保護的邊界問題。

### v1.6.0
- **Minecraft 26.1 - 26.3 官方正式穩定版發布**：
  - **向下相容全系列 26.x**：宣告 `api-version: 26.1`，完整相容 Paper 26.1、26.2、26.3 及其分支（如 Purpur），消除 `Unsupported API version` 報錯，並運行於 Java 25 執行期。
  - **適配 Residence 6.x 系列 API**：動態多策略反射技術，完美相容 Residence 6.0.3.3+ 及舊版領地插件。
  - **新增垂直投影開關**：於 `config.yml` 新增 `vertical-column-check`（預設關閉），可自由設定領地上空飛行是否認定為領地內費率。
  - **雙軌自動更新系統**：內建 GitHub Releases 自動更新機制，支援正式穩定版與搶先測試版雙軌切換（`/afly update`、`/afly version`），支援熱替換與管理員進服提醒。
  - **現代化 Paper API 架構重構**：全面採用 Paper 原生 `GlobalRegionScheduler` / `ScheduledTask` 多分區排程架構，徹底剔除舊式 `BukkitRunnable`。
  - **伺服器端物理碰撞檢測**：全面改用伺服器端邊界盒碰撞判定（`isPlayerOnGround`），摒棄客戶端容易作弊且已廢棄的 Bukkit API。
  - **MiniMessage 富文本與色碼相容**：訊息引擎升級支援現代 Adventure `MiniMessage` 標籤（HEX 色碼、漸層、懸停點擊事件），並保持傳統 `&` 色碼雙向相容。
  - **設定檔自動升級**：更新版本時自動偵測並補齊新版設定項目，完整保留服主既有設定值。

### v1.7.0
- **新增半空雙擊關閉飛行行為設定**（`config.yml` 的 `double-tap-fall-mode`）：
  - `KEEP_FLYING`（預設）：維持原本行為，不讓玩家在半空中雙擊關閉飛行而掉下來，繼續保持飛行。
  - `ALLOW_FALL_DAMAGE`：允許玩家像創造模式一樣在半空中雙擊掉下去（墜落途中也可隨時再雙擊飛起），但落地時原版摔落傷害照舊。
  - `ALLOW_NO_DAMAGE`：允許玩家在半空中雙擊掉下去（墜落途中也可隨時再雙擊飛起），並免除本次墜落的摔落傷害。
- 修正高空長時間自願墜落時，因超過原本短時間視窗而可能誤觸發免摔落保護的邊界問題。

### v1.6.0-beta3
- **MC 26.x 全系列向下相容修正**：
  - 將 `plugin.yml` 的 `api-version` 由 `26.3` 調回 `26.1`，解決 26.1 / 26.2 伺服器因核心版本較低而拋出 `Unsupported API version` / `That file is not a valid plugin.` 的載入失敗問題。
  - 維持 Java 25 現代化執行期優化與 Paper 現代多分區排程，確保在 26.1、26.2、26.3 全版本皆能完美載入與執行。

### v1.7.0
- **新增半空雙擊關閉飛行行為設定**（`config.yml` 的 `double-tap-fall-mode`）：
  - `KEEP_FLYING`（預設）：維持原本行為，不讓玩家在半空中雙擊關閉飛行而掉下來，繼續保持飛行。
  - `ALLOW_FALL_DAMAGE`：允許玩家像創造模式一樣在半空中雙擊掉下去（墜落途中也可隨時再雙擊飛起），但落地時原版摔落傷害照舊。
  - `ALLOW_NO_DAMAGE`：允許玩家在半空中雙擊掉下去（墜落途中也可隨時再雙擊飛起），並免除本次墜落的摔落傷害。
- 修正高空長時間自願墜落時，因超過原本短時間視窗而可能誤觸發免摔落保護的邊界問題。

### v1.6.0-beta2
- **雙軌 GitHub Releases 自動更新機制**：
  - 引進 `io.github.avery11111102.afly.update` 套件（含 `UpdateService` 與 `UpdateListener`）。
  - 支援雙軌發布機制（正式穩定版 🌟 與 搶先測試版 🧪）。
  - 新增 `/afly update [check|download [release|beta]]` 與 `/afly version` / `/afly ver` 指令。
  - 實作安全熱替換機制與 Windows JVM 檔案鎖處理（`deleteOnExit` / `plugins/update/`）。
  - 管理員進服時延遲 40 ticks 自動推播更新通知，並設置 3 分鐘 TTL 快取防頻繁請求。
  - 新增 JUnit 5 自動化測試以保證 SemVer 版本比對正確性。

### v1.7.0
- **新增半空雙擊關閉飛行行為設定**（`config.yml` 的 `double-tap-fall-mode`）：
  - `KEEP_FLYING`（預設）：維持原本行為，不讓玩家在半空中雙擊關閉飛行而掉下來，繼續保持飛行。
  - `ALLOW_FALL_DAMAGE`：允許玩家像創造模式一樣在半空中雙擊掉下去（墜落途中也可隨時再雙擊飛起），但落地時原版摔落傷害照舊。
  - `ALLOW_NO_DAMAGE`：允許玩家在半空中雙擊掉下去（墜落途中也可隨時再雙擊飛起），並免除本次墜落的摔落傷害。
- 修正高空長時間自願墜落時，因超過原本短時間視窗而可能誤觸發免摔落保護的邊界問題。

### v1.6.0-beta1
- **全面適配 MC 26.3 與現代化 Paper API 語法**：
  - Paper API 依賴升級至 `26.3.build.140-beta`，外掛 `api-version` 升至 `'26.3'`。
  - 摒棄舊式 `BukkitRunnable`，排程全面採用 Paper 現代 `GlobalRegionScheduler` / `ScheduledTask` 架構。
  - 徹底移除已廢棄的客戶端 `Player#isOnGround()` 方法，改以伺服器端邊界盒與不可穿透方塊碰撞檢測（`isPlayerOnGround`），無任何廢棄警告。
  - 日誌輸出全面替換為原生 `ComponentLogger`（SLF4J + Adventure）。
  - 訊息系統引入 Adventure `MiniMessage` 原生標籤解析，並維持傳統 `&` 色碼雙向相容。
  - 全面採用現代 Java 25 NIO `Files.readString` / `Files.writeString` 與 `Path` 處理檔案。

### v1.5.1
- **管理員指令**：新增 `/afly check [玩家]` 指令供查詢目前正在飛行的玩家；新增 `/afly adminnotify on|off` 讓管理員可以切換是否接收玩家更改飛行模式的即時通知。

### v1.5.0
- **支援 MC 26.1.2 / 26.2**：paper-api 升至 `26.1.2.build.72-stable`，`api-version` 改為 `26.1`。
- 偵測到 Residence 新版時改用 `getOwnerUUID()` 比對擁有者（玩家改名後仍正確），舊版自動退回名稱比對。
- 通知地主改用 `Server#getPlayer(UUID)`，不再依賴可能失效的玩家名稱。
- 玩家離線時完整清理本插件記憶體中的飛行暫存狀態。

### v1.4.1
- **更聰明的摔落傷害**：系統造成的墜落（禁飛區、沒錢、領地邊界）不再扣血；但若玩家開著飛行卻「自願往下跳、沒起飛」，仍照常受到摔落傷害。

### v1.4.0
- **無縫跨界飛行**（`keep-flying-across-regions`，預設開）：跨越領地↔荒野邊界不再被放下，會繼續飛行、只跳出新費率提示。關閉時則會在邊界掉下並提示用 `/afly on` 重飛。
- 被禁飛區擋下後，回到可飛區會**自動恢復飛行**。

### v1.3.2
- **可設定的飛行地點**（`config.yml` 的 `flight-allowed`）：可用世界清單限制付費飛行，並分別開關「領地內 / 領地外」。飛到不允許的地方會把玩家安全放下並提示。
- 列出兩位作者。

### v1.3.1
- 在 `config.yml` 加上專案 GitHub 連結。

### v1.3.0
- 別人的領地改以**荒野費率**計費——便宜費率只適用於你「擁有」的領地，並新增「別人領地」專屬提示。

### v1.2.0
- 落地顯示**飛行明細**（飛多久 + 共花多少），可用 `/afly summary` 個人開關。
- **`/afly notify`** 讓地主自行開關「有人在你領地飛行」的通知（每人獨立）。
- **`/afly lang <語言>`** 可在遊戲內切換伺服器語言。
- 個人偏好持久化於 `playerdata.yml`。

### v1.1.0
- `config.yml` 改為預設**英文**；切換 `language` 並 `/afly reload` 後，設定檔註解也會本地化（數值保留）。

### v1.0.0
- 首個原生版本：個人 `/afly` 付費飛行開關、每秒計費（領地內外不同費率）、起飛與跨界提示、通知地主、Tab 補全、動作列、餘額不足強制落地。
- 獨立 `config.yml` 與多語言 `lang/*.yml`（英文 + 繁體中文）。

---

## 📄 授權

以 [MIT 授權](../LICENSE) 釋出。© 2026 Avery11111101。

---

*作者：avery11111102、Avery11111101*
