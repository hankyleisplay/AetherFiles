# Changelog

本專案所有重要變更都會記錄在此；每個版本的完整繁體中文說明見 `docs/releases/`。

## v0.1.7

- 新增檔案操作中心，依序處理複製和移動，顯示進度與結果。
- 支援取消排隊或執行中的操作，並只重試未完成的項目。
- 完整說明：[docs/releases/v0.1.7.md](docs/releases/v0.1.7.md)

## v0.1.6

- 改善覆蓋、移動及回收區的資料保護，並保留尚未完成的貼上項目。
- 更新 App 桌面圖示，支援 Android 主題圖示。
- Release 改用私有簽署金鑰。舊版使用者請先備份資料，再解除安裝並安裝新版。
- 完整說明：[docs/releases/v0.1.6.md](docs/releases/v0.1.6.md)

## v0.1.5

- 文字編輯版本紀錄（存檔自動版本點、預覽／還原，`.bak` 保留並存）。
- Shizuku 服務未啟動時工具頁／設定顯示「開啟 Shizuku」按鈕，回來自動重偵測。
- 影片抓幀／音訊專輯封面縮圖（列表＋格狀，快取）；圖片縮圖指定尺寸＋記憶體／磁碟快取。
- 終端機目錄顯示對齊（實際起始目錄、`cd ..` 正規化）與鍵盤上推輸入框（imePadding）。
- 首次歡迎導覽（設定可重看）、瀏覽圖示長按功能提示、更新對話框 Markdown 渲染。
- 全新 A 款 App 圖標（adaptive icon），總覽頁圖標同步。
- 空間分析加速（迭代走訪、超多小檔重複雜湊跳過並標示）。
- 搜尋強化（副檔名＋大小上限篩選）、資料夾大小顯示（非同步快取）、壓縮包內圖片／文字預覽（不解壓）。
- 完整說明：[docs/releases/v0.1.5.md](docs/releases/v0.1.5.md)

## v0.1.4

- 修復影片／音訊播放 `ERROR_CODE_IO_FILE_NOT_FOUND`（`file:` URI 被誤當檔案路徑）。
- 修復文字編輯器存檔無反應：MediaStore 檔案可寫回，編輯器內顯示存檔成功／失敗提示。
- 保險箱新增明確「解密移出／刪除」按鈕與長按選單，刪除需確認。
- 保險箱生物辨識先檢查裝置能力，無硬體／未註冊時停用指紋選項並說明。
- 修復首頁底部「儲存位置」被導覽列遮擋。
- 已安裝 App 資料／快取大小未授權時顯示「未知（需授權）」並提供使用情況存取引導，不再誤顯示 0 B。
- 完整說明：[docs/releases/v0.1.4.md](docs/releases/v0.1.4.md)

## v0.1.3

- APK 檢視器與完整安裝器、Media3 影音播放、文字編輯器、PDF 檢視、多格式封存檔、Shizuku／Root 特權瀏覽、已安裝 App 管理、儲存空間分析、區網傳檔、加密保險箱與內建終端機。
- 完整說明：[docs/releases/v0.1.3.md](docs/releases/v0.1.3.md)

## v0.1.2

- 所有檔案存取（`MANAGE_EXTERNAL_STORAGE`）、移除「Aether 空間」示範檔、App 內 GitHub Releases 安全自動更新。
- 完整說明：[docs/releases/v0.1.2.md](docs/releases/v0.1.2.md)

## v0.1.1

- 修復啟動閃退（ViewModel 真 `(Application)` 建構子、bootstrap 降級保護、CI 模擬器冷啟動 smoke test）。
- 完整說明：[docs/releases/v0.1.1.md](docs/releases/v0.1.1.md)

## v0.1.0

- 首版：檔案瀏覽、回收區、分類、搜尋排序、空間總覽、預覽與 ZIP。
- 完整說明：[docs/releases/v0.1.0.md](docs/releases/v0.1.0.md)
