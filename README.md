<div align="center">

# AetherFiles

> **Aether 系列的 Android 檔案管理器 · v0.1.7**
> **本機優先 · 隱私優先 · 開源 · 繁體中文介面**

[![Release](https://img.shields.io/github/v/release/hankyleisplay/AetherFiles?color=22d3ee&label=Release)](https://github.com/hankyleisplay/AetherFiles/releases/latest)
[![License](https://img.shields.io/badge/License-AGPL--3.0-0284c7)](LICENSE)
[![Android](https://img.shields.io/badge/Android-10%2B%20(API%2029%2B)-34d399)](https://github.com/hankyleisplay/AetherFiles/releases/latest)

[下載 APK](#-下載與安裝) · [功能亮點](#-核心功能) · [介面預覽](#-介面預覽) · [權限與系統限制](#-權限與系統限制) · [本機開發](#-本機開發與測試)

</div>

---

## 📸 介面預覽

<table>
  <tr>
    <td align="center" width="33%">
      <strong>所有檔案存取導引（深色）</strong><br /><br />
      <img src="docs/screenshots/overview_onboarding_dark.png" alt="AetherFiles All Files Access Onboarding" width="240" />
    </td>
    <td align="center" width="33%">
      <strong>儲存空間總覽（深色模式）</strong><br /><br />
      <img src="docs/screenshots/overview_dark.png" alt="AetherFiles Overview Dark" width="240" />
    </td>
    <td align="center" width="33%">
      <strong>儲存空間總覽（淺色模式）</strong><br /><br />
      <img src="docs/screenshots/overview_light.png" alt="AetherFiles Overview Light" width="240" />
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <strong>內部儲存空間完整瀏覽</strong><br /><br />
      <img src="docs/screenshots/browse_dark.png" alt="AetherFiles Browse Dark" width="240" />
    </td>
    <td align="center" width="33%">
      <strong>六大分類檢視</strong><br /><br />
      <img src="docs/screenshots/category_dark.png" alt="AetherFiles Category Dark" width="240" />
    </td>
    <td align="center" width="33%">
      <strong>進階工具頁（深色）</strong><br /><br />
      <img src="docs/screenshots/tools_dark.png" alt="AetherFiles Tools Dark" width="240" />
    </td>
  </tr>
</table>

---

## ✨ 核心功能

1. **所有檔案存取與完整瀏覽**：授權後直接瀏覽 `/storage/emulated/0` 與外接 SD 卡；未授權時維持 SAF 授權模式，並保留收藏書籤、最近開啟、雙欄模式（平板／橫向）、遞迴搜尋篩選（副檔名／大小）、資料夾大小顯示、影音縮圖、首次歡迎導覽、新增檔案／資料夾、批次更名與同名衝突處理對話框（覆蓋／跳過／保留兩份／全部套用）。
2. **APK 檢視器與完整安裝器**：點擊 `.apk`／`.apks`／`.xapk`／`.apkm` 先進檢視器（圖示、版本對比與降版警告、危險權限標示、元件清單、簽章憑證、內部檔案瀏覽與單檔解壓），支援系統 `PackageInstaller.Session` 分割安裝、OBB 資產複製、多選批次安裝，以及經權限確認後的 Shizuku／Root 靜默安裝。
3. **內建媒體播放與強化預覽**：Media3 ExoPlayer 支援影片（`mp4`/`mkv`/`webm`/`mov` 倍速、比例、全螢幕、字幕軌）與音訊（`mp3`/`flac`/`wav`/`m4a`/`ogg` 封面、進度、倍速）；圖片檢視支援左右滑動切換同資料夾圖片與 GIF 動畫。
4. **檔案編輯、PDF 與多格式封存**：內建文字編輯器（行號、搜尋取代、字體縮放、UTF-8/BOM/Big5/GBK 偵測、未存檔提醒、存檔自動版本紀錄＋`.bak` 備份）；`PdfRenderer` 逐頁 PDF 瀏覽；支援 ZIP（含 AES-256 密碼）、TAR、GZ/TGZ、BZ2/TBZ2、XZ、7Z 瀏覽、解壓與不解壓圖片／文字預覽（RAR 因專有授權限制誠實提示並提供外部開啟）。
5. **檔案屬性與雜湊**：顯示完整路徑、大小、修改時間、POSIX 權限位元與擁有者，支援計算並複製 MD5／SHA-1／SHA-256，Root 模式下可執行 `chmod`／`chown`。
6. **Shizuku 與 Root 特權瀏覽**：整合 Shizuku（shell `uid 2000`，可進 `Android/data`、`Android/obb` 與部分根目錄）與 Root（`su`，可讀寫 `/data/data/<package>`），身分標示明確，刪除特權路徑須額外二次確認並核對完整路徑。
7. **已安裝 App 管理**：區分使用者／系統 App，檢視大小與權限、萃取 `.apk`／`.apks` 備份、解除安裝、停用／啟用、強制停止、清除快取與資料（二次確認）。
8. **儲存空間分析**：遞迴資料夾大小排行（可取消）、大檔案清單、重複檔案偵測（大小 → 部分雜湊 → 完整 SHA-256，絕不自動刪除）。
9. **區網傳檔（HTTP / WebDAV）**：預設關閉，啟動前提示區網風險；提供瀏覽器網頁介面與 WebDAV 服務、QR Code 連線、帳號密碼 Basic Auth、唯讀／讀寫切換及常駐通知一鍵停止。
10. **加密保險箱（AES-256-GCM）**：金鑰由 Android Keystore 保護（絕不離開裝置、排除於雲端備份），支援 PIN／生物辨識解鎖、加密移入與解密移出、離線預覽，離開逾時自動上鎖並清除暫存檔。
11. **內建終端機**：於目前資料夾依一般 Shell／Shizuku／Root 身分執行指令，含指令歷史、常用指令快捷列、輸出複製、Ctrl+C 中斷與危險指令（如 `rm -rf /`）執行前確認。
12. **App 內安全自動更新（Markdown 更新說明）**：沿用 GitHub Releases 官方 HTTPS 網域白名單與 4 重驗證（SHA-256、套件名、versionCode、簽章憑證），絕不靜默下載或安裝。

## 🔒 權限與系統限制

AetherFiles 延續 Aether 系列的一貫原則：**本機優先、無廣告、無追蹤、絕不上傳使用者檔案**。

- **`INTERNET`、`ACCESS_NETWORK_STATE`、`ACCESS_WIFI_STATE`**：僅用於檢查／下載 GitHub Releases 官方更新，以及使用者手動啟動的區網傳檔伺服器（停用明文 HTTP 對外請求 `usesCleartextTraffic="false"`）。
- **`REQUEST_INSTALL_PACKAGES`、`REQUEST_DELETE_PACKAGES`、`QUERY_ALL_PACKAGES`**：用於 APK 檢視安裝（含分割／批次／更新）與已安裝 App 管理、APK 萃取。
- **`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`POST_NOTIFICATIONS`**：僅用於區網傳檔伺服器運行時的常駐通知與一鍵停止。
- **`USE_BIOMETRIC`**：用於加密保險箱指紋／臉部辨識解鎖。
- **排除雲端備份**：`aether_trash`（30 天回收區）與 `aether_vault`（加密保險箱）均已排除於自動雲端備份與裝置移轉之外。
- **僅透過 GitHub 發布**：本專案宣告 `MANAGE_EXTERNAL_STORAGE` 與 `QUERY_ALL_PACKAGES`，僅透過 GitHub Releases 發布，不上架 Google Play。

> **已知 Android 系統限制**
> - **Shizuku 非 Root**：Shizuku 僅具備 shell（`uid 2000`）權限，可讀取 `Android/data`、`Android/obb`，但多數其他 App 的私有目錄 `/data/data/<package>` 仍需 Root 模式。
> - **RAR 專有格式**：因 unrar 授權與開源條款限制，RAR 不內建瀏覽與解壓，請改用外部 App 開啟。
> - **遺失保險箱 PIN**：金鑰儲存於本機 Android Keystore 且無雲端備份，忘記 PIN 碼將無法復原檔案。

## 📥 下載與安裝

前往 **[GitHub Releases 最新版本頁面](https://github.com/hankyleisplay/AetherFiles/releases/latest)** 下載：

- `AetherFiles-v0.1.7-release.apk`（支援 Android 10 / API 29 以上）
- `SHA256SUMS.txt`（完整性校驗碼）

安裝前可於終端機驗證校驗碼：

```bash
sha256sum -c SHA256SUMS.txt
```

> - 沿用 v0.1.1 / v0.1.2 同一張簽章憑證（SHA-256：`656d44f0f6af72391b44dd34c17b668e23b69eabd0e08b802564f98ea88f0967`），可直接覆蓋升級。

## 🛠 本機開發與測試

- **技術棧**：Kotlin 2.2 + Jetpack Compose（Material 3）+ Media3 ExoPlayer + Coil (+ GIF) + Shizuku API + Apache Commons Compress / XZ / Zip4j + Biometric + ZXing + DataStore + Coroutines
- **需求環境**：JDK 21、Android SDK 36、Build-Tools 35.0.0

```bash
# 執行所有單元測試與 Robolectric 測試
./gradlew :app:testDebugUnitTest

# 產生／更新介面視覺截圖
./gradlew :app:recordRoborazziDebug

# 建置 Debug 與 R8 最佳化 Release APK
./gradlew :app:assembleDebug :app:assembleRelease
```

## ✨ Aether 系列

- [Aether Uninstaller](https://github.com/hankyleisplay/AetherUninstallTool) — 跨平台解除安裝與深度清理
- [AetherAI Studio](https://github.com/hankyleisplay/AetherAI-Studio) — 自主 AI Agent 工作室
- [AetherMusic](https://github.com/hankyleisplay/AetherMusic) — 雲端與 Hi-Res 音樂播放器
- [AetherIDE](https://github.com/hankyleisplay/AetherIDE) — Windows 11 原生 IDE

## 📄 授權條款

本專案採用 [GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE) 開源授權。
