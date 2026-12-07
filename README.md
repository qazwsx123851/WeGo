# Plan Pin - 旅遊規劃協作平台

> 產品在 2026-12-02 從 WeGo 改名為 **Plan Pin**。改的是使用者看得到的名稱與標誌；程式裡的識別字沒有改（套件 `com.wego`、自訂元素 `<wego-*>`、`WeGo.ui`、`X-WeGo-*` 標頭、`wego.*` 設定與 `WEGO_*` 環境變數、資料夾與 repo 名稱），文件裡出現這些地方照舊寫 `wego`。

專為好友、小團體設計的「重協作」旅遊規劃平台，解決行程排版混亂、交通時間難估算、憑證分散以及分帳麻煩等痛點。

---

## 功能特色

### 路線
- **一天一頁的路線** - 每一站的時間、停留多久、怎麼去下一站；拖曳、上移下移或方向鍵調整順序
- **交通預估** - 自動計算站與站之間的距離與時間，支援 7 種交通方式（步行、開車、大眾運輸、騎車、高鐵、飛機、手動輸入）
- **最短順序** - 一鍵排出當天的最短順序，先看預覽再套用（Greedy Nearest Neighbor）
- **地圖** - 當天的站點畫在開放街圖上（Leaflet）；桌機固定在右側，手機可以展開
- **天氣** - 每一站未來的天氣（5 天預報）

### 協作
- **多人共編** - Owner／Editor／Viewer 三種角色
- **邀請連結** - 用連結加入行程，可以指定角色與有效期限；還沒有帳號的人也能先被加進分攤
- **即時更新** - 別人改了路線、花費、待辦、文件，開著的頁面會自己更新（SSE）
- **待辦** - 指派、到期日、完成進度

### 花費
- **多幣別** - 外幣花費的匯率在記帳當下固定，之後不會跟著匯率變動
- **四種分攤方式** - 均分、百分比、自訂金額、按比例
- **結算** - 互相抵銷之後算出最少的轉帳次數；付了就照畫面上的金額記一筆付款，可以改回未付
- **統計** - 類別、每天、每個人的花費（伺服器輸出的 SVG 圖表）
- **個人花費** - 自己的支出加上分攤到的部分，預算與進度

### 文件
- **上傳** - PDF、JPG、PNG、HEIC，單檔上限 10MB，有進度
- **依站點與日期整理** - 文件可以掛在某一天或某一站
- **預覽** - 圖片與 PDF 在頁面裡看
- **額度** - 每個行程 100MB，用了多少看得到

### 助手
- **問行程** - 根據行程內容回答（Gemini API），回覆一段一段出現
- **防護** - prompt injection 檢查、斷路器、頻率限制

### 使用體驗
- **兩條導覽** - 全站四項（行程、花費、文件、我的）；行程內五項（總覽、路線、花費、文件、待辦）。手機是底部的浮動列，桌機是左側直欄
- **新增與編輯在抽屜裡** - 不離開清單；每個抽屜有自己的網址，返回鍵、書籤、分享連結都照常運作。桌機 ≥ 1280px 時細節與助手停靠在頁面右側
- **寫入之後不重新載入整頁** - 只換掉受影響的區塊（htmx）
- **離線可讀** - 開過的行程頁在沒有網路時仍然看得到（唯讀）
- **亮暗主題** - 跟隨系統或手動切換
- **無障礙** - 只用鍵盤走得完、浮動層鎖住焦點、對比符合 WCAG 2.2 AA（每一頁的每種狀態都由 axe 檢查）、尊重「減少動態效果」
- **沒有 JavaScript 也能用** - 每個頁面與表單在沒有腳本時仍然完整
- **範例行程** - 不用登入就能看一個完整的行程（`/demo/trip`）

瀏覽器下限：Safari 16.4、Chrome 111、Firefox 128。

---

## 技術架構

| 層級 | 技術 |
|------|------|
| 後端 | Spring Boot 4.1（Java 17+） |
| 前端 | Thymeleaf（伺服器渲染）+ Tailwind CSS 4（設計 token）+ htmx 4 + 10 個自訂元素；JS 是 ES module，由 esbuild 打包，沒有 CDN。圖表由伺服器輸出 SVG；地圖用 Leaflet 與開放街圖 |
| 資料庫 | Supabase（PostgreSQL 15+） |
| 檔案儲存 | Supabase Storage |
| 部署 | Railway |
| 外部 API | Google Maps、OpenWeatherMap、ExchangeRate-API、Gemini API |
| 認證 | Google OAuth 2.0 + Spring Security |
| 快取 | Caffeine（統計、匯率、權限、Signed URL） |
| 限流 | Bucket4j（IP 層）+ 應用層限流 |

### 專案規模

2026-11-28 的數字。

| 指標 | 數量 |
|------|------|
| REST API 端點 | 67 個 |
| Web 端點（頁面與片段） | 87 個 |
| Service 類別 | 44 個（含 12 個 ViewHelper） |
| Entity / Enum | 13 / 6 個 |
| Repository | 13 個 |
| HTML 模板 | 44 個 |
| JS 模組 | 61 個（建置輸出 8 個檔案） |
| Java 測試 | 2033 個（143 個測試檔案） |
| JS 單元測試 | 155 個 |
| E2E 測試 | 32 個 Playwright spec；五個瀏覽器設定合計 1437 個 |

---

## 快速開始

### 前置需求

- Java 17+
- Maven 3.8+
- Node.js 20+（前端建置與 E2E 測試；只跑後端可以不裝，用 `./mvnw … -Dskip.frontend=true`）

## 專案結構

```
wego/
├── src/main/java/com/wego/
│   ├── config/          # 設定（Security、CSP、Cache、Rate Limit、HttpClient、功能開關）
│   ├── controller/      # web/（頁面與片段，87 個端點）、api/（REST，67 個端點）
│   ├── service/         # 業務邏輯（44 個，含 ViewHelper）；external/ 是外部服務的 client
│   ├── domain/          # 領域邏輯（DebtSimplifier、Balances、RouteOptimizer、PermissionChecker…）
│   ├── repository/      # 資料存取（13 個）
│   ├── entity/          # JPA Entities（13 個）
│   ├── security/        # OAuth2、未登入時的 entry point
│   └── dto/             # Request / Response DTOs
├── src/main/frontend/   # 前端原始碼：tokens.css、components/、js/（ES module）；build.mjs
├── src/main/resources/
│   ├── templates/       # Thymeleaf 模板（44 個）；fragments/ui/ 是元件的片段
│   └── static/          # 建置輸出（css/styles.css、js/dist/），有進版控
├── src/test/            # Java 測試（2033 個）
├── e2e/                 # E2E 測試（Playwright，32 支 spec）
├── openspec/            # 規格與每一次變更的提案、決策、checklist
└── docs/                # 專案文件
```

---

## 開發進度

| Phase | 狀態 | 功能 |
|-------|:----:|------|
| Phase 1 | 完成 | OAuth 登入、行程 CRUD、景點管理、交通預估、邀請連結、基本分帳 |
| Phase 2 | 完成 | 權限模型、待辦、智慧排序、天氣預報、檔案管理 |
| Phase 3 | 完成 | 多幣別匯率、統計圖表、債務簡化、Caffeine 快取 |
| Phase 4 | 完成 | 安全強化、深色模式、E2E 測試、無障礙支援、效能優化 |
| Phase 5 | 完成 | 個人記帳（AUTO+MANUAL 合併、預算追蹤）、7 個費用類別、AI 聊天整合 |
| UI 重構 | 開發完成（2026-11-28），待實機驗收與上線 | 設計語言「航廈」、兩條導覽、抽屜、htmx 局部更新、助手串流、即時更新、離線可讀、桌機雙欄、地圖；另有付款紀錄與 Spring Boot 4.1 升級。上線前要做的事見 [checklist](openspec/changes/ui-refactor/tasks.md) 第 5.4 與第 6 節 |

---

## 文件索引

### 核心文件

| 文件 | 說明 |
|------|------|
| [CLAUDE.md](CLAUDE.md) | AI 開發指南與 Thymeleaf SpEL 規範 |
| [docs/software-design-document.md](docs/software-design-document.md) | 軟體設計文件（架構、ADR、Entity 設計） |
| [docs/archive/requirements.md](docs/archive/requirements.md) | 需求規格書（封存） |
| [docs/CONTRIB.md](docs/CONTRIB.md) | 貢獻指南與開發流程 |

### 開發指南

| 文件 | 說明 |
|------|------|
| [docs/testing-guide.md](docs/testing-guide.md) | 測試指南（TDD + 測試案例 + API 端點參考） |
| [docs/setup-guide.md](docs/setup-guide.md) | 環境設定與 API Key 設定指南 |
| [docs/ui-design-guide.md](docs/ui-design-guide.md) | UI 設計指南 v3.1（設計語言「航廈」，現行規格） |
| [docs/design-system/wego-ui-kit.html](docs/design-system/wego-ui-kit.html) | 當初的設計提案頁（可操作的原型，用瀏覽器開啟）；實作以元件頁 `/dev/ui` 為準 |
| [openspec/changes/ui-refactor/](openspec/changes/ui-refactor/) | 介面重構的提案、設計決策、規格與 [checklist](openspec/changes/ui-refactor/tasks.md) |
| [docs/ai-coding-guidelines.md](docs/ai-coding-guidelines.md) | AI 輔助開發規範 |

### 運維與品質

| 文件 | 說明 |
|------|------|
| [docs/RUNBOOK.md](docs/RUNBOOK.md) | 運維手冊：部署、功能開關、上線要看什麼、常見問題 |
| [docs/quality-review-report.md](docs/quality-review-report.md) | 品質審查報告（2026-02 的審查；前端一節是重構前的狀況，已註明） |

---

## 授權

MIT License
