# Changelog

所有專案的重要變更都會記錄在這個檔案中。

格式基於 [Keep a Changelog](https://keepachangelog.com/zh-TW/1.0.0/)，
版本號遵循 [Semantic Versioning](https://semver.org/lang/zh-TW/)。

## [Unreleased]

### Planned - 規劃中
- 介面重構（六個階段）：設計語言換成「航廈」、導覽收斂成全站四項與行程內五項、新增與編輯改成抽屜、以 htmx 局部更新取代 22 處整頁重載、伺服器訊息統一出口、正式版與 demo 共用模板。詳見 `openspec/changes/ui-refactor/`
- 套件異動（尚未實作）：Tailwind 3.4 → 4；新增 htmx、Cally、esbuild、`@axe-core/playwright`；移除 anime.js、Lottie、Chart.js、flatpickr
- 瀏覽器下限將提高到 Safari 16.4、Chrome 111、Firefox 128

### Docs - 文件
- 新增 `docs/design-system/wego-ui-kit.html`：可操作的介面重構提案頁（現況、原則、導覽地圖、手機原型、互動對照、設計系統、技術與階段）
- 新增 `openspec/changes/ui-refactor/`：proposal、design、三份規格（navigation、design-system、interaction-feedback）與詳細 checklist
- `docs/ui-design-guide.md` 改版為 v3.0.0（目標規格）；上一版移至 `docs/archive/ui-design-guide-v2.1.md`
- `docs/software-design-document.md` 新增 ADR-004～007（狀態：提案中）
- `CLAUDE.md`、`openspec/config.yaml`、`README.md`、`docs/CONTRIB.md` 補上重構期間的規則與文件索引
- 介面重構第 0 階段定案（2026-11-18）：設計方向、改名、瀏覽器下限、助手入口改放頁首；Safari／iOS 實機與螢幕閱讀器驗證排到第 5 階段
- 封存 OpenSpec change `demo-full-session`（實作已完成；人工驗證未做，移交 `ui-refactor` 的 1.1.4），規格併入 `openspec/specs/demo-session/`

### 待開發
- Phase 1 MVP 功能

---

## [0.1.0] - 2024-XX-XX (預計)

### Added - 新增功能
- OAuth 登入（Google）
- 建立/編輯/刪除行程
- 新增/編輯/刪除景點
- 拖拽排序景點
- 交通時間預估（Google Maps API）
- 邀請連結（基本權限）
- 基本分帳（單幣別、均分）
- 檔案上傳（PDF、JPG、PNG）

### Security - 安全性
- HTTPS 強制啟用
- CSRF 防護
- XSS 防護（Thymeleaf 自動 escape）

---

## 版本說明

### 版本號規則
- **主版本 (Major)**：不相容的 API 變更
- **次版本 (Minor)**：向下相容的功能新增
- **修訂版本 (Patch)**：向下相容的錯誤修正

### 變更類型
- **Added**：新增功能
- **Changed**：既有功能的變更
- **Deprecated**：即將移除的功能
- **Removed**：已移除的功能
- **Fixed**：錯誤修正
- **Security**：安全性修正

---

## 開發里程碑

| 版本 | 階段 | 主要功能 |
|------|------|----------|
| 0.1.0 | Phase 1 MVP | 核心功能 |
| 0.2.0 | Phase 2 | 協作強化 |
| 0.3.0 | Phase 3 | 分帳進階 |
| 0.4.0 | Phase 4 | 體驗優化 |
| 1.0.0 | 正式版 | 完整功能 |
