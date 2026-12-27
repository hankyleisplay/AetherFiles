<div align="center">

# AetherFiles

> **Aether 系列的 Android 檔案管理器 · v0.1.2**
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
      <strong>回收區（保留 30 天）</strong><br /><br />
      <img src="docs/screenshots/trash_dark.png" alt="AetherFiles Trash Dark" width="240" />
    </td>
  </tr>
</table>

---

## ✨ 核心功能

1. **所有檔案存取與完整儲存瀏覽**：授權「所有檔案存取」後，直接瀏覽內部儲存空間 `/storage/emulated/0`（`Download`、`Documents`、`Pictures`、`DCIM`、`Android` 等全部可見）以及已掛載的外接 SD 卡／儲存卷冊；從系統設定返回 App 後自動偵測切換，無需重啟。未授權時也可選擇 SAF 單一資料夾授權模式。
2. **App 內安全自動更新**：設定頁提供「應用程式更新」區塊，顯示目前版本、支援手動檢查更新與自動檢查開關（預設開啟、最多每 24 小時檢查一次，絕不靜默下載）；僅從 GitHub 官方 HTTPS 網域下載，安裝前強制驗證 SHA-256、套件名稱、版本代碼與簽章憑證指紋。
3. **隱藏檔案顯示開關**：支援切換顯示 `.` 開頭的隱藏檔案與資料夾（預設關閉，設定會永久保存），瀏覽頁標題列與設定頁皆可一鍵切換。
4. **檔案瀏覽與麵包屑導航**：支援清單／格狀檢視切換、資料夾／檔案圖示、大小與修改日期顯示，以及可點擊跳轉的麵包屑路徑列。
5. **完整檔案操作與 30 天回收區**：支援開啟、新增資料夾、重新命名、複製、移動、貼上與長按多選批次操作。所有刪除操作皆會先彈出確認視窗，並優先移至「回收區」保留 30 天，可隨時還原；大量檔案操作皆顯示進度並可隨時取消。
6. **六大分類檢視**：一鍵依「圖片、影片、音樂、文件、APK、壓縮檔」快速尋找檔案，支援在分類內即時搜尋、排序與檢視切換。
7. **即時搜尋與自然排序**：依名稱即時搜尋（不分大小寫）；支援依「名稱、大小、日期」排序及升序／降序切換，資料夾永遠置頂並採用自然數字排序（`img2.png` < `img10.png`）。
8. **儲存空間總覽**：顯示總容量、已使用、可用空間與圓環比例圖／分段佔用長條圖，搭配各分類檔案數與容量統計卡片。
9. **內建檔案預覽**：圖片縮圖與全螢幕雙指縮放／雙擊預覽、文字檔／程式碼全螢幕預覽（行號、自動換行、字體縮放、一鍵複製）；其他類型透過 `FileProvider` 安全交由系統 App 開啟。
10. **ZIP 壓縮與解壓縮**：支援本機與 SAF 授權資料夾的 ZIP 串流壓縮、內容檢視與安全解壓縮（內建 ZipSlip 路徑穿越防護）。

## 🔒 權限與系統限制

AetherFiles 延續 Aether 系列的一貫原則：**本機優先、無廣告、無追蹤、絕不上傳使用者檔案**。

- **`INTERNET` 與 `REQUEST_INSTALL_PACKAGES`**：**僅用於 App 內檢查與下載安裝 GitHub Releases 官方更新**（並以 `usesCleartextTraffic="false"` 與 HTTPS 網域白名單限制僅連線至 `api.github.com`、`github.com`、`objects.githubusercontent.com` 與 `release-assets.githubusercontent.com`）；所有檔案瀏覽與操作皆完全本機執行，絕不上傳任何檔案。
- **所有檔案存取（`MANAGE_EXTERNAL_STORAGE`）**：用於像一般檔案管理器一樣直接瀏覽與管理整個內部儲存空間與 SD 卡，**完全選擇性**；您也可以選擇「先用資料夾授權」維持 SAF 模式。
- **回收區排除雲端備份**：`aether_trash` 已透過 `backup_rules.xml` 與 `data_extraction_rules.xml` 排除於自動雲端備份之外。
- **僅透過 GitHub 發布**：Google Play 對 `MANAGE_EXTERNAL_STORAGE` 審核極為嚴格，本專案目前僅透過 GitHub Releases 發布，不上架 Google Play。

> **已知 Android 系統限制**
> - **Android 11+ `Android/data/<package>` 與 `Android/obb/<package>`**：即使已開啟「所有檔案存取」，系統仍限制直接讀寫其他 App 的上述目錄。進入受限目錄時，AetherFiles 會明確顯示限制提示並提供「用 SAF 授權此資料夾」入口，絕不以空白資料夾誤導；部分 Android 13+ 裝置系統可能仍會阻擋 SAF 授權。
> - **App 私有目錄 `/data/data/<package>`**：需要 Root 權限，本版本不支援 Root 模式。

## 📥 下載與安裝

前往 **[GitHub Releases 最新版本頁面](https://github.com/hankyleisplay/AetherFiles/releases/latest)** 下載：

- `AetherFiles-v0.1.2-release.apk`（支援 Android 10 / API 29 以上）
- `SHA256SUMS.txt`（完整性校驗碼）

安裝前可於終端機驗證校驗碼：

```bash
sha256sum -c SHA256SUMS.txt
```

> - 首次透過 APK 安裝時，請在系統提示中允許「安裝未知應用程式」。
> - v0.1.2 沿用 v0.1.1 同一張簽章憑證，可直接覆蓋升級，原有設定與回收區資料均會保留。

## 🗺 規劃中功能（v0.2+）

- 重複檔案偵測、空資料夾清理
- 收藏／書籤資料夾
- 區域網路傳檔（SMB / WebDAV）、LAN 同步
- 桌面小工具

## 🛠 本機開發與測試

- **技術棧**：Kotlin 2.2 + Jetpack Compose（Material 3）+ DataStore + Coil + Coroutines
- **需求環境**：JDK 21、Android SDK 36、Build-Tools 35.0.0

```bash
# 執行所有單元測試與 Robolectric 測試
./gradlew :app:testDebugUnitTest

# 產生／更新介面視覺截圖
./gradlew :app:recordRoborazziDebug

# 建置 Debug 與 R8 最佳化 Release APK
./gradlew :app:assembleDebug :app:assembleRelease
```

### 發布規則

每次發布皆須於 `docs/releases/vX.Y.Z.md` 撰寫完整繁體中文 Release Notes（包含新功能／修復／改進／下載與更新／已知問題，`Full Changelog` 僅置於最後一行）。GitHub Actions CI 會在打包與發布前強制檢查該檔案，缺檔或空檔即中止發布。

## ✨ Aether 系列

- [Aether Uninstaller](https://github.com/hankyleisplay/AetherUninstallTool) — 跨平台解除安裝與深度清理
- [AetherAI Studio](https://github.com/hankyleisplay/AetherAI-Studio) — 自主 AI Agent 工作室
- [AetherMusic](https://github.com/hankyleisplay/AetherMusic) — 雲端與 Hi-Res 音樂播放器
- [AetherIDE](https://github.com/hankyleisplay/AetherIDE) — Windows 11 原生 IDE

## 📄 授權條款

本專案採用 [GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE) 開源授權。
