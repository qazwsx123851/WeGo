# Plan Pin 開發貢獻指南

> 最後更新: 2026-12-02
>
> 介面重構在 2026-11-28 完成，這份文件寫的是現在的做法。做 UI 工作前先讀 [ui-design-guide.md](./ui-design-guide.md)（v3.2；第 11 節是一定要守的規則）。重構每一批做了什麼、為什麼，在 `openspec/changes/ui-refactor/`（`design.md`、`baseline.md`）。
>
> **變更日誌**:
> - 2026-12-29: 助手在 1024px 以下是一整頁，不是底部抽屜 — `<wego-sheet data-full>`（淡入、不能拖、沒有遮罩；到位後背景的頁面不顯示：`<html data-page-covered>`）；點輸入框的焦點由 `js/lib/keyboard.js` 用 `preventScroll` 給，iOS 才不會推畫面；輸入列與對話用位移跟著鍵盤；viewport 改成 `interactive-widget=resizes-visual`。見「demo 行程」裡「助手與螢幕鍵盤」與「滿版的抽屜」兩條
> - 2026-12-28: 助手在手機上跟著螢幕鍵盤 — iOS 的鍵盤不會讓視窗變矮、只會把視窗往上推，面板的標題因此被推出畫面。`js/lib/keyboard.js` 把「視窗還看得到的那一塊」寫在 `<html>`（`data-keyboard`、`--view-top`、`--view-bottom`、`--view-height`），助手的面板站在那一塊裡（`components/assistant.css`）；手機上打開助手不自動跳鍵盤（`data-sheet-focus="keys"`）。見「demo 行程」裡「助手與螢幕鍵盤」那一條
> - 2026-12-08: 首頁右欄只放短片 — 範例行程的登機證卡移除（入口是看板上的「先看範例行程」），`HomeController` 不再準備 `sample`；≥ 1024px 兩欄等寬等高、在視窗中間，整頁最寬 1280px（`components/public.css` 的 `.home`、`.home-film`）。見「首頁的短片」
> - 2026-12-08: 分享連結（ADR-011）— `ShareLink`、`ShareLinkService`、`ShareController`、`security/ShareViewerFilter`、`ShareAccess`、`ShareViewerPrincipal`、`js/lib/share.js`；建表 SQL 在 `docs/sql/share_links.sql`。見「分享連結：不登入、只能看的人」
> - 2026-12-07: CI 縮短（原本一輪約 21 分鐘）— `e2e` job 分成五份同時跑（`a11y-1`、`a11y-2`、`rest-1`～`rest-3`），每份兩個 worker；`a11y.spec.ts` 原本一個案例掃完全部頁面，改成一個區塊一個案例（E2E-A11Y-011～034，掃的狀態不變）；E2E-A11Y-001／002 與 `A11Y_REPORT_ONLY`、`test:a11y:report` 移除（它們掃的頁面都在 011 之後的案例裡）；`build` job 的 Maven 從三次併成一次；`lint` job 移除（`checkstyle:check || true` 不會失敗，專案也沒有 checkstyle 規則）；只改文件的提交不跑 CI。分法與改了之後怎麼檢查見 `docs/testing-guide.md` 第 8 節
> - 2026-12-02: 產品改名為 Plan Pin — 名稱與標誌在 `fragments/ui/brand.html`（`lockup`、`logo`）與 `components/brand.css`；首頁看板的字樣是 `<wego-flap>` 的值 `PLAN·PIN`（間隔號那一格是燈，`flap.css` 的 `[data-lamp]`）；`static/favicon.svg` 是同一張圖。程式裡的識別字（`com.wego`、`<wego-*>`、`WeGo.ui`、`X-WeGo-*`、`wego.*`、`WEGO_*`）沒有改
> - 2026-11-29: 首頁的短片 — 「一個行程裡有」從清單變成五個場景的輪播：`fragments/reel.html`（場景的 SVG）、`components/reel.css`（所有動作）、`js/pages/home.js`（換場、暫停、停住的條件）；`first-paint.js` 在 `<html>` 加上 `js`。見「首頁的短片」
> - 2026-11-28: 付款紀錄（change `payment-records`，ADR-010）— 結算＝分攤 − 付款：`Payment`、`PaymentRepository`、`domain/settlement/Balances`、`PaymentBackfill`；`SettlementService#recordPayment`／`removePayment`／`getPayments`；外幣花費的匯率在記帳時固定（`ExchangeRateService#rateToFix`、`Expense#atFixedRate`）；四個標記分攤的 API 移除。**新增資料表 `payments`，部署前要先執行 `openspec/changes/payment-records/payments.sql`**
> - 2026-11-28: 介面重構 4.3 — 開過的行程頁離線時也能看（service worker，ADR-009）：`/sw.js`（`ServiceWorkerController`）、`OfflineReading`（`X-WeGo-Offline`）、`js/sw.entry.js`、`lib/offline-worker.js`、`lib/offline-core.js`、`lib/offline.js`、`lib/block-writes.js`、`templates/offline.html`、`offline.spec.ts`。見「離線可讀」
> - 2026-11-28: 介面重構 4.2 — 別人修改時，開著的行程頁自己更新（SSE，ADR-008）：`TripChanged`、`TripEventHub`、`TripEventsController`、`TripChangeRelay`、`LiveUpdatesAdvice`、`X-WeGo-Refresh`、`js/lib/live.js`、`live.spec.ts`；成員變動後 `PermissionChecker#forget`。見「別人修改時即時更新」
> - 2026-11-28: 介面重構 4.5 — 路線頁的地圖（Leaflet 加開放街圖）：`js/map.entry.js`、`js/pages/route-map.js`、`js/lib/route-stops.js`、`components/map.css`、`map.spec.ts`；清單的節點顯示站號。見「路線頁的地圖」
> - 2026-11-28: 介面重構 4.4 — 桌機（≥ 1280px）細節與助手的面板停靠在頁面旁邊，不鎖頁面：`data-dock`、`js/lib/dock.js`、`wego-sheet.js`、`components/sheet.css`；`dock.spec.ts`；截圖基準加上 1440px。見「抽屜有網址」裡的「停靠」
> - 2026-11-28: 介面重構 4.1 — 助手的回覆邊寫邊顯示：`POST …/chat/stream`（`ChatStreamApiController`、`ChatStreamService`、`EmitterSink`）、`GeminiClient#streamChat`、`lib/sse.js`；原本的端點保留當退路。見「助手回覆串流」
> - 2026-11-28: 上線前的修正 — 重新登入不再蓋掉暱稱；助手失敗回 503／504、問太快回 429（`AssistantUnavailableException`、`RateLimitedException`）；沒登入開不存在的網址回 404（`UnknownPageEntryPoint`）；session 設定搬到 `server.servlet.session.*`，登入後保留 7 天（`SignedInSuccessHandler`）；CI 新增 `e2e`、`docker` 兩個工作；`Dockerfile` 不再跑前端建置
> - 2026-11-22: 介面重構第 3 階段批 11 — `templates/demo/` 與 `static/js/demo.js` 刪除，demo 完全使用正式模板；a11y 檢查預設有違規就失敗（`npm run test:a11y`，只報告用 `test:a11y:report`）；新增 `demo.spec.ts`。第 3 階段完成
> - 2026-11-22: 介面重構第 3 階段批 10 — 首頁、登入、錯誤頁換成新介面（`components/public.css`）；錯誤頁的內容集中在 `ErrorPage`，只剩 `error/error.html` 一份模板；刪除 `landing-animation.js`、`error/403.html`、`404.html`、`500.html`。所有頁面都是 v3 了
> - 2026-11-22: 介面重構第 3 階段批 9 — 助手換成新介面：`fragments/assistant.html`（面板與頁首的入口）、`js/pages/assistant.js`、`components/assistant.css`；刪除 `chat-widget.html`（兩份）、`chat.js`、`demo-chat.js`；`LayoutAssertions#usesPageLayout` 現在也檢查助手只出現在行程的頁面
> - 2026-11-22: 介面重構第 3 階段批 6 — 文件頁換成新介面：`DocumentViewHelper`、`DemoDocumentController`、`js/pages/documents.js`、`lib/upload.js`、`lib/fragment.js#placeAnswer`；檔案欄位片段 `form :: file` 會顯示錯誤；刪除 `document-list.js`、`document/upload.html`、`static/animations/`，沒有頁面再載入 Lottie；`e2e` profile 的檔案存在記憶體裡
> - 2026-11-22: 介面重構第 3 階段批 5 — 個人花費、結算、統計換成新介面：`ExpenseChartViewHelper`（SVG 圖表的座標）、`SettlementViewHelper`、`PersonalExpenseViewHelper`、`PersonalExpenseForm`、`DemoSettlementController`、`js/pages/settlement.js`；刪除 `personal-expense.js`、`settlement.js`、`expense-statistics.js`，沒有頁面再載入 Chart.js；`ui-page-bar` 移除
> - 2026-11-22: 介面重構第 3 階段批 4 — 花費頁（團隊）換成新介面：`ExpenseViewHelper`（重寫）、`ExpenseForm`、`js/pages/expenses.js`、`.ui-facts`；刪除 `expense.js`、`expense-list.js`；htmx 的 settle 步驟關掉
> - 2026-11-22: 介面重構第 3 階段批 3 — 路線頁換成新介面：`RouteViewHelper`、`RouteText`、`StopForm`、`js/pages/route.js`、`lib/fragment.js`；刪除 `sortable-reorder.js` 等四支舊腳本與 `ActivityViewHelper`
> - 2026-11-18: 介面重構第 0 階段（設計定案）完成 — 新增提案頁、OpenSpec change `ui-refactor`、UI 設計指南 v3；`demo-full-session` 封存，規格併入 `openspec/specs/demo-session/`
> - 2026-02-20: 拖曳排序遷移至 SortableJS — 移除自訂 HTML5 DnD 實作，改用 SortableJS 函式庫，新增 sortable-reorder.js 模組
> - 2026-02-20: 前端品質改善 (7.8→9.0+) — 6 模板行內腳本抽取為外部 JS 模組、50+ onclick 改事件委派、Modal focus trap、skip-to-content、版權年份動態化
> - 2026-02-20: 效能改善 — Settlement 快取 (1min TTL + eviction)、deleteTrip Storage 非同步刪除、ExpenseSplit 複合索引
> - 2026-02-18: 個人記帳功能 — PersonalExpense entity、AUTO+MANUAL 合併、預算追蹤、7 個費用類別、Chart.js 圖表
> - 2026-02-18: 專案健康度改善第二輪 (8.4→8.7) — User composite index、GlobalExpense N+1 batch fix、HttpClientConfig Apache HC5、Google Maps CB
> - 2026-02-13: AI 旅遊聊天機器人 — Gemini API、安全強化（prompt injection 防護、circuit breaker、Unicode 驗證、OOM 修復）
> - 2026-02-13: 檔案管理頁效能優化 — Signed URL CDN 直連、Document N+1 批次查詢、Caffeine 快取
> - 2026-02-12: 例外處理收緊 (24→19 catch blocks)、模板 head fragment 統一 (27/27)、ViewHelper 單元測試、表單防重複提交
> - 2026-02-12: Auth 遷移 (`@CurrentUser UserPrincipal`)、新增 ViewHelper/common.js、Web Controller 測試全覆蓋、PermissionChecker 快取
> - 2026-02-12: 更新測試統計、移除程式碼範例、Service/E2E 表格更新
> - 2026-02-11: 新增 CSRF Token 使用方式、前後端開發注意事項、API 對照表連結
> - 2026-02-04: Phase 4 完成 - 安全強化、深色模式、E2E 測試、無障礙支援
> - 2026-02-03: Phase 3 完成 - 多幣別匯率、統計圖表、債務簡化
> - 2026-02-02: 遷移至 Google Routes API、修復 CI 測試、暫停自動部署
> - 2026-02-01: 新增 Transport Mode 系統、全域概覽頁面、Profile 頁面、統一錯誤處理
> - 2026-01-28: 新增 spring-dotenv 自動載入環境變數

## 技術棧

| 層級 | 技術 | 版本 |
|------|------|------|
| 後端 | Spring Boot | 4.1.3（Spring Framework 7、Spring Security 7.1、Hibernate 7.4、Jackson 3、Tomcat 11） |
| Java | OpenJDK | 17 |
| 前端模板 | Thymeleaf | (Spring Boot managed) |
| 安全 | Spring Security + OAuth2 | (Spring Boot managed) |
| CSS 框架 | Tailwind CSS | 4.3 |
| 資料庫 | PostgreSQL (Supabase) | 15+ |
| 建置工具 | Maven | 3.9.x |
| Node.js | (Frontend build) | 20.11.0 |
| 環境變數 | spring-dotenv（`springboot4-dotenv`） | 5.1.0 |
| Rate Limiting | Bucket4j | 8.7.0 |
| 覆蓋率 | JaCoCo | 0.8.11 |
| E2E 測試 | Playwright（`@axe-core/playwright` 做無障礙檢查） | 1.58 |
| 前端建置 | esbuild、Tailwind CLI | 0.28、4.3 |
| 前端套件（都由 esbuild 打包，沒有 CDN） | htmx、Cally、SortableJS、Leaflet | 4.0.1、0.9、1.15、1.9.4 |

---

## 開發進度

| Phase | 狀態 | 功能 | 測試 |
|-------|:----:|------|------|
| Phase 1 | ✅ | OAuth 登入、行程 CRUD、景點管理、交通預估 | Unit |
| Phase 2 | ✅ | 權限模型、代辦事項、智慧排序、天氣預報 | Unit |
| Phase 3 | ✅ | 多幣別匯率、統計圖表、債務簡化 | Unit |
| Phase 4 | ✅ | 安全強化、深色模式、E2E 測試、無障礙 | Unit + E2E |
| Phase 5 | ✅ | 個人記帳、AI 聊天、健康度改善 (8.7/10) | Unit + E2E |
| Phase 6 | ✅ | 前端品質改善 (行內 JS 抽取)、效能改善 (快取/非同步) | Unit + E2E |

**測試統計**: 1152 單元測試 (86 個測試檔案) + 12 個 E2E spec (Playwright)

---

## 開發環境設定

### 前置需求

- JDK 17+
- Maven 3.9+ (或使用專案內的 `./mvnw`)
- Node.js 20+ (Maven 會自動下載)
- PostgreSQL 資料庫 (建議使用 Supabase)

### 環境變數設定

複製 `.env.example` 為 `.env` 並設定：

> 完整環境變數設定請參考 [setup-guide.md](setup-guide.md#part-1-外部-api-設定)

### 載入環境變數

專案使用 `spring-dotenv` 自動載入 `.env` 檔案，無需手動 export。只需複製 `.env.example` 並填入實際值，然後直接啟動即可。

> **注意**: 單元測試使用 H2 記憶體資料庫，不需要 .env 檔案。

---

## Maven 指令參考

| 指令 | 說明 |
|------|------|
| `./mvnw spring-boot:run` | 啟動開發伺服器 (port 8080) |
| `./mvnw test` | 執行單元測試 |
| `./mvnw verify` | 執行測試 + 整合測試 |
| `./mvnw clean package -DskipTests` | 建置 JAR (略過測試) |
| `./mvnw jacoco:report` | 產生測試覆蓋率報告 |
| `./mvnw compile -Dskip.frontend=true` | 編譯 (略過前端建置) |
| `./mvnw checkstyle:check` | 程式碼風格檢查 |

### E2E 測試指令

E2E 測試位於 `e2e/` 目錄，使用 Playwright 框架：

| 指令 | 說明 |
|------|------|
| `cd e2e && npm install` | 安裝 Playwright |
| `npx playwright test` | 執行所有 E2E 測試 |
| `npx playwright test --ui` | 開啟測試 UI |
| `npx playwright test auth.spec` | 執行特定測試檔 |
| `npx playwright show-report` | 查看測試報告 |

### 覆蓋率報告位置

覆蓋率報告產生於 `target/site/jacoco/index.html`。

### 前端建置（Tailwind CSS 與 esbuild）

前端建置整合在 Maven 生命週期中，會自動執行。手動執行時，進入 `src/main/frontend` 目錄執行 `npm install`，再用下面的指令。需要 Node 20 以上。

| 指令 | 說明 |
|------|------|
| `npm run build` | 建置 CSS 與 JS（壓縮過，提交前用這個） |
| `npm run dev` | 同上，不壓縮 |
| `npm run watch` | 監看並自動重建 CSS 與 JS |
| `npm test` | JS 單元測試（Node 內建的測試執行器，不需要瀏覽器） |

建置直接寫到 Spring 的靜態目錄，不需要再複製：

| 輸出 | 來源 |
|------|------|
| `src/main/resources/static/css/styles.css` | `src/main/frontend/src/input.css` |
| `src/main/resources/static/js/dist/app.js` | `src/main/frontend/src/js/app.entry.js`（ES module，由 esbuild 打包）：每一頁都載入 |
| `src/main/resources/static/js/dist/sortable.js`、`date-range.js` | `src/js/sortable.entry.js`、`date-range.entry.js`：拖曳排序（SortableJS）與日曆（Cally）。頁面上出現 `<wego-sortable>`、`<wego-date-range>` 時才下載，見下面「需要時才下載的元素」 |
| `src/main/resources/static/js/dist/sw.js`、`sw-off.js` | `src/js/sw.entry.js`、`sw-off.entry.js`：service worker 與「註銷它」的那一支。不從這個路徑載入，由 `ServiceWorkerController` 在 `/sw.js` 送出。見「離線可讀」 |
| `src/main/resources/static/js/dist/map.js` | `src/js/map.entry.js`：路線頁的地圖（Leaflet，連同它的樣式）。地圖第一次出現在畫面上時才下載，見「路線頁的地圖」 |
| `src/main/resources/static/js/dist/first-paint.js` | `src/main/frontend/src/js/first-paint.entry.js`（一般的 script，不是 module：頁面第一次畫出來之前要做的事——套用深色主題、換頁轉場） |

這些輸出有進版控，所以沒有 Node 的環境可以用 `./mvnw compile -Dskip.frontend=true`。**改了模板、JS 或 `src/main/frontend/src/` 之後要執行 `npm run build`，並把輸出一起提交**；CI 會檢查提交的輸出是不是最新的。

檔名不帶雜湊：模板用 `@{/css/…}`、`@{/js/…}` 引用時，Spring 會自動在網址加上內容雜湊（`WebConfig`），檔案一變網址就變。

JS 都寫在 `src/main/frontend/src/js/`（ES module），從 `app.entry.js` 匯入；`static/js/` 底下只有建置輸出（`dist/`），不要手改、也不要在那裡放手寫的腳本。

目前打包的模組：

| 模組 | 用途 |
|------|------|
| `htmx-setup.js` | htmx 與所有 htmx 請求共用的行為：CSRF 標頭、錯誤通知、登入過期的導向（規則見 ADR-004） |
| `elements/wego-toast-region.js` | 通知區 `<wego-toast-region>`：伺服器訊息與腳本的 `toast({…})` 都顯示在這裡 |
| `elements/wego-nav.js` | 導覽 `<wego-nav>`：指示片滑到被點的項目、手機上往下捲時收成圖示 |
| `elements/wego-sheet.js` | 抽屜 `<wego-sheet>`：手機從底部升起（可往下拖）、1024px 以上是右側面板；新增與編輯用。標了 `data-full` 的（助手）在 1024px 以下是一整頁 |
| `elements/wego-dialog.js` | 確認對話框 `<wego-dialog>`，以及給腳本用的 `confirm({…})`（取代 `window.confirm()`） |
| `elements/wego-menu.js` | 選單 `<wego-menu>`：一顆按鈕打開幾個動作，方向鍵、Home／End、Esc |
| `elements/wego-segmented.js` | 分段選擇與分頁 `<wego-segmented>`：一個 Tab 停駐點、方向鍵切換、指示片滑動 |
| `elements/wego-amount.js` | 金額 `<wego-amount>`：輸入時加千分位，小數位數、符號、`inputmode` 依幣別 |
| `elements/wego-date-range.js` | 日期範圍 `<wego-date-range>`：把兩個原生日期欄位換成一張月曆（Cally） |
| `elements/wego-sortable.js` | 排序 `<wego-sortable>`：拖曳（SortableJS）、上移／下移、方向鍵，每次移動都播報 |
| `elements/wego-flap.js` | 翻牌 `<wego-flap>`：值是文字，格子是裝飾 |
| `lib/csrf.js` | `csrfHeaders()`：自己送請求時要帶的 CSRF 標頭（htmx 的請求已經自動帶） |
| `lib/message.js` | 把一句訊息拆成標題與說明（第一句是標題） |
| `boot.js` | 在 `<html>` 標上 `data-app-js="ready"`，測試用它確認打包檔已執行 |
| `lib/motion.js` | 彈簧（`spring`、`run`）與 FLIP |
| `lib/focus.js` | 浮動層的焦點：背景設為 `inert` 且不捲動、Tab 在層內循環、Esc、關閉後焦點返回；層可以疊（抽屜上面開對話框） |
| `lib/slide.js` | 滑動的指示片（導覽與分段選擇共用） |
| `lib/button-state.js` | 按鈕的送出中與完成：表單送出時自動，腳本用 `busy(button, promise)` |
| `lib/field.js` | 文字欄位的字數計數 |
| `lib/amount.js` | 金額的格式規則（純函式，`npm test` 測） |
| `lib/date-range.js` | 日期範圍的解析與「4 天 3 夜」的寫法（純函式，`npm test` 測） |
| `lib/announce.js` | 給螢幕閱讀器的播報（版面裡的 `#live-region`） |
| `lib/reduced-motion.js` | 「減少動態效果」的統一判斷 |
| `lib/icon.js` | 在腳本裡產生圖示（與模板的 `fragments/ui/icon` 用同一份 sprite） |

模組之間直接 `import`。另外打包的進入點（`sortable`、`date-range`、`map`、`dev-ui`）不能匯入有狀態的模組（會變成兩份），需要這些工具時用全域的 `WeGo.ui.announce(…)`、`WeGo.ui.openLayer(…)`、`WeGo.ui.motion`、`WeGo.ui.toast({…})`、`WeGo.ui.confirm({…})`、`WeGo.ui.busy(button, promise)`。

`src/js/dev-ui.entry.js` 另外打包成 `static/js/dist/dev-ui.js`，只有 `/dev/ui` 載入，放那一頁的示範按鈕；它不匯入其他模組，一律透過 `WeGo.ui`。

**需要時才下載的元素**（2026-11-28）

`<wego-sortable>` 與 `<wego-date-range>` 帶著最重的兩個套件，大多數頁面都用不到，所以各自是一個檔案，不在 `app.js` 裡：

- `lib/lazy-elements.js` 在頁面載入時、以及之後每次頁面內容有變動時（抽屜的內容、htmx 換進來的片段）看有沒有「還沒定義的」這兩種元素，有就 `import()` 它的檔案。兩種都定義之後就不再看。
- 檔案的網址寫在 `<head>`：`<meta name="wego-module-sortable" content="/js/dist/sortable-<雜湊>.js">`（`fragments/head.html`；網址帶雜湊，腳本裡寫不了）。
- `<html data-app-js="ready">` 會等「現在頁面上有的」元素載完才標上去，所以測試等 `ready` 之後就能直接用；之後才出現的（例如抽屜裡的行程表單），等元素自己的標記（`data-ready`，或日曆的 `…-calendar`）。
- 檔案載不到時，元素維持伺服器輸出的樣子：日期是兩個原生的日期欄位，照樣能用；清單維持原順序，不能排序。下次頁面有變動時會再試（換一個網址 `?retry=1`：瀏覽器會記住同一個網址載入失敗，不會真的再去要）。
- **要再加一個這樣的元素**：寫 `src/js/<名稱>.entry.js`、加進 `build.mjs` 的 `entryPoints` 與 `lib/lazy-elements.js` 的 `LAZY_ELEMENTS`、在 `fragments/head.html` 加一個 `<meta>`。不開 esbuild 的 `splitting`，所以兩個進入點都匯入的模組會各有一份：**這種進入點只能匯入沒有狀態的模組**（`announce`、`motion`、`icon` 這類）；有狀態的（通知、浮動層的堆疊）透過 `WeGo.ui` 取用。
- 元素要在「還沒定義」時也像樣：伺服器輸出的內容本身要能用，或至少不壞。

**路線頁的地圖**（2026-11-28）

地圖也是自己一個檔案（`map.js`，Leaflet 是全站最重的套件），但不是「頁面上有這個元素就下載」，而是「地圖出現在畫面上才下載」：< 1280px 要按「地圖」展開，≥ 1280px 進路線頁就在右側。

| 檔案 | 做什麼 |
|------|--------|
| `templates/activity/list.html` 的 `#route-map` | 地圖的框。放在 `#route-day` 外面：換天時 `#route-day` 整個被換掉，地圖不能跟著重做 |
| `js/lib/route-stops.js` | 從清單的 DOM 讀出當天的站（`readStops`），算出要畫什麼（`planOf`：站、線、沒有位置的站）。不碰地圖，有單元測試 |
| `js/pages/route-map.js` | 在 `app.js` 裡：什麼時候下載、展開與收合、清單一變就重畫、清單與地圖互相標示、載不到時說什麼 |
| `js/map.entry.js` | 只有這裡匯入 Leaflet：建立地圖、畫站與線、縮放鈕、「全部站點」 |
| `components/map.css` | 框、站、線，以及把 Leaflet 的字體、顏色、按鈕大小換成專案的 |

要知道的事：

- **資料從清單來**。每一列有 `data-lat`、`data-lng`（`RouteViewHelper.StopRow`；沒有地點、或地點是手動輸入而沒有座標時不輸出）。要讓地圖多畫一種東西，先讓清單的 HTML 帶著它，再改 `route-stops.js`。不要另外開一支給地圖用的 API。
- **清單怎麼變都不用通知地圖**：`route-map.js` 用 `MutationObserver` 看 `<main>`。新的片段只要照樣輸出 `.ui-route > .ui-stop[data-id]` 就會被畫出來。
- **第三方的樣式要放進 `components.vendor` 這一層**。專案的元件樣式在 `components` 層；不在任何層裡的樣式會贏過所有層，`map.css` 就蓋不掉它。`map.entry.js` 把 Leaflet 的樣式包在 `@layer components.vendor { … }` 裡、用 `adoptedStyleSheets` 掛上去。之後再引入帶樣式的套件，照這個做法。
- **Leaflet 的層級編到 1000**，所以地圖的框有 `isolation: isolate`，不然縮放鈕會浮在抽屜與通知上面。
- **站的大小變化要做在裡面那一層**（`.route-map__pin > span`）：Leaflet 用 `transform` 擺站的位置，在同一個元素上加 `scale` 會連位置一起放大。
- **圖磚**來自 `tile.openstreetmap.org`（`map.entry.js` 的 `TILES`）。要換來源就改那一行與出處文字；CSP 的 `img-src` 已經允許 `https:`。
- **測試**：E2E 的 fixture 用一張空白圖回答所有圖磚請求，不會連到 OpenStreetMap。要測「圖磚載不到」就在測試裡自己 `page.route(…, route => route.abort())`。等地圖畫好是等站出現（`getByTestId('route-map-pin')`），不是等 `data-app-js="ready"`——地圖不算在 ready 裡。

**功能開關**（2026-11-28）

三個功能可以不重新部署就關掉（環境變數設成 `false` 後重啟；預設都開）：

| 功能 | 設定 | 環境變數 |
|------|------|----------|
| 別人修改時即時更新 | `wego.features.live-updates` | `WEGO_FEATURE_LIVE_UPDATES` |
| 離線可讀 | `wego.features.offline` | `WEGO_FEATURE_OFFLINE` |
| 助手回覆串流 | `wego.features.assistant-streaming` | `WEGO_FEATURE_ASSISTANT_STREAMING` |

- 後端：controller 的建構子拿 `FeatureFlags`（`isLiveUpdates()` 等）。它宣告成 `@ControllerAdvice` 只是為了在 `@WebMvcTest` 裡也存在。
- 前端：`import { featureOn } from './lib/features.js'`，`featureOn('offline')`。版面把開著的功能列在 `<meta name="wego-features">`。
- 每個功能關掉時，頁面與端點要各有一個測試（關掉之後的行為是「沒有這個功能」，不是錯誤）。

**助手回覆串流**（2026-11-28）

一個問題先送到 `<端點>/stream`，回應是 `text/event-stream`：

| 事件 | 內容 | 意思 |
|------|------|------|
| `delta` | `{"text":"…"}` | 下一段文字 |
| `done` | `{"reply":"…","sources":[…]}` | 完整的回覆，串流結束 |
| `error` | `{"status":503}` 或 `504` | 模型沒有寫完，串流結束 |

- 流程：`ChatStreamApiController` 在請求的執行緒上呼叫 `ChatService#prepare`（或 `prepareDemo`）做完所有檢查——這裡丟的例外照舊由 `ApiExceptionHandler` 回 JSON——再把 `PreparedChat` 交給 `ChatStreamService#start`，它在 `chatStreamExecutor` 上呼叫 `ChatService#answer`。**新的檢查加在 `prepare`，不要加在 `answer`**：串流開始後已經回了 200。
- `SseEmitter` 不出 controller 這一層；service 只認得 `ChatStreamSink`。寫不出去（對方走了）時 sink 丟 `ListenerGoneException`，一路往上讓 `GeminiClientImpl` 停止讀取；這不算模型失敗，不記進斷路器。
- `GeminiClient#streamChat` 在介面上有預設實作（整段拿到後一次交出），新的實作不必寫串流。
- 前端：`pages/assistant.js` 的 `request()`。串流的網址回 404／405、或功能名單裡沒有 `assistant-streaming` 時改問原本的端點。事件的解析在 `lib/sse.js`（`takeEvents`，純函式，有單元測試）。
- E2E 裡回假的串流：`route.fulfill({ contentType: 'text/event-stream', body })`，內容用 `chat.spec.ts` 的 `events(piece(…), whole(…))`。假的回應只能一次給完；要一段一段給（E2E-CHAT-013）得在頁面裡換掉 `fetch`。對串流的網址回一整份 JSON 也可以，頁面照樣收（多數測試這樣做）。

**別人修改時即時更新**（2026-11-28；決策與取捨在 ADR-008）

行程的頁面開著時，別人改了行程，這一頁自己換成新的。事件只說「哪一區被誰改了」，不帶內容；頁面用自己的權限把那一區重新取一次。

| 一段 | 在哪裡 | 做什麼 |
|------|--------|--------|
| 發出 | 各 service 的寫入方法最後一行：`events.publishEvent(new TripChanged(tripId, TripArea.X, userId))` | 說「這個行程的這一區改了」。在交易裡發；回滾就不會送出 |
| 轉交 | `controller/web/TripChangeRelay`（`@TransactionalEventListener`，提交之後） | 讀出這個請求的 `X-WeGo-Tab`，交給 hub。從不丟例外 |
| 分送 | `events/TripEventHub`（記憶體裡，自己的執行緒 `tripEventExecutor`） | 告訴這個行程開著的每一頁，除了發出修改的那個分頁；每 25 秒送一次心跳；每人最多 4 條連線 |
| 連線 | `GET /trips/{id}/events`（`TripEventsController`，`text/event-stream`） | 先送 `hello`（行程現在的位置），之後每次修改送 `changed` |
| 頁面 | `js/lib/live.js`、`lib/live-core.js`（純函式）、`lib/tab.js` | 聽、判斷這一頁有沒有顯示那一區、重新取、放回去 |

- **新增一個會改行程的 service 方法**：最後發一個 `TripChanged`。區域是 `TripArea`（`ROUTE`、`EXPENSES`、`TODOS`、`DOCUMENTS`、`MEMBERS`、`TRIP`）；一個方法動到兩區就發兩個（合併虛擬成員）。測試用 `Announced.changed(events, tripId, TripArea.X)` 與 `Announced.nothing(events)`（`src/test/java/com/wego/service/Announced.java`）。不要從 controller 發：REST 端點與沒有 JavaScript 的表單也要涵蓋。
- **讓一個頁面跟著更新**：清單那一區的最外層元素加 `data-live-area="route trip"`（這一區顯示哪些資料，空白分隔）與 `data-live-href`（這一頁自己的網址）；controller 的清單 GET 加一行 `return isRefresh(request) ? 更新用的片段 : 整頁;`——片段就是存檔後回的那一個（`*-update`），所以計數、頁籤這些 `hx-swap-oob` 的部分也跟著換，頁面自己的狀態（待辦的篩選、路線開著的那一天）不動。這兩個屬性要寫在片段裡，換過之後才還在。現在有的：待辦、路線、花費、結算、文件、總覽。個人花費只有本人看得到，不需要。
- **什麼時候不換**：有抽屜、對話框、選單蓋在頁面上，或自己的修改還沒回來 → 等，過了就換，不出聲。正在排序（`wego-sortable` 的 `data-sorting`、`data-moving`）、在那一區打字、或頁面模組說它在忙（`holdUpdatesWhile(() => …)`，路線頁用它擋還沒存到的順序）→ 也等，等超過 1.2 秒就在頁面底部出現「阿哲剛改過這一頁。」加「更新」鈕（`.ui-live-note`）。**停靠在旁邊的面板（≥ 1280px）不算蓋住頁面**：清單照常更新，面板與裡面打的字不動。
- **自己的修改不會回到自己身上**：頁面發的每個寫入請求都帶 `X-WeGo-Tab`。htmx 的請求在 `htmx-setup.js` 統一加；自己送的請求（路線排序的 `fetch`、文件上傳的 XHR）要自己加 `...tabHeaders()`，並在送出時呼叫 `ownWrite()`（`lib/live.js`）——少了前者，自己會收到自己的事件；少了後者，一個正在路上的更新可能蓋掉剛送出的修改。
- **補抓**：每次連上，伺服器先說行程現在的位置（`<這次啟動的代號>-<第幾次修改>`）；和頁面知道的不一樣就整區重新取一次。所以頁面產生到連上之間、背景分頁斷線期間、伺服器重啟期間漏掉的修改都補得回來，不需要重播事件。
- **連線數**：分頁到背景 60 秒後斷線，回到前景再連。超過每人 4 條時回 204（比瀏覽器在 HTTP/1.1 下對一個網站的 6 條少，聽事件的頁面不會把連線佔滿）（瀏覽器的 `EventSource` 收到 204 就不再重連）；沒有權限或功能關掉回 404（同樣不再重連）。
- **成員變動後權限立刻生效**：`PermissionChecker` 的結果會記 5 秒；`TripService` 在加入、改角色、移除之後呼叫 `permissionChecker.forget(tripId, userId)`。即時更新讓被移除的人在一秒內就重新取頁面，沒有這一步他會拿到一份新的頁面。
- **功能關掉**（`wego.features.live-updates=false`）：版面不輸出 `<meta name="wego-live">`，頁面不連線；端點回 404。service 照樣發 `TripChanged`，只是沒有人聽。
- **測試**：E2E 的 fixture 對 `/trips/{id}/events` 一律回 204（開著的連線會讓頁面永遠等不到「網路閒置」，測試自己的修改也會被多取一次）。要測即時更新的 spec 對每個 context 呼叫 `listenLive(context)`，並等 `html[data-live="open"]` 再動手（`live.spec.ts`）。

**結算與付款紀錄**（2026-11-28；決策與取捨在 ADR-010）

- 每個人的淨額只有一個算法：`Balances.of(欠款, 付款)`。要顯示「誰還欠多少」的地方（結算頁、花費摘要、總覽、統計）都從它或 `SettlementService#calculateSettlement` 拿，不要自己加總分攤。`expense_splits.is_settled` 已經不讀，新程式不要用它
- 把金額換算成行程的幣別：先問 `expense.atFixedRate(金額)`，回 `null` 才用 `ExchangeRateService` 的當天匯率（並告訴使用者金額可能不準）。新增會建立花費的路徑時，記得讓它經過 `ExpenseService#createExpense`，匯率才會被固定
- 記付款只有一個入口：`SettlementService#recordPayment(tripId, from, to, amount, userId)`。它鎖住行程、重算、確認這一筆還在結算結果裡才記；回 `false` 不是錯誤，是「畫面過期了」——controller 顯示最新結果加一句說明
- 會讓人從行程消失或換身分的操作（合併虛擬成員、移除、刪除行程）要一起處理 `payments`：範例在 `GhostMemberService`、`TripService#deleteTrip`
- **加資料表或欄位**：正式環境是 `ddl-auto: validate`、沒有 Flyway。把 SQL 放進 change 的目錄、寫進 `docs/RUNBOOK.md`「上線前要建的資料表」，並用 Hibernate 的 PostgreSQL 方言產生一次建表語法確認一致（做法記在 `openspec/changes/payment-records/tasks.md` 5.3）

**離線可讀**（2026-11-28；決策與取捨在 ADR-009）

開過的行程頁存在裝置上，連不上伺服器時拿出來顯示。

| 一段 | 在哪裡 | 做什麼 |
|------|--------|--------|
| 標示 | `controller/web/OfflineReading`（攔截器，view 渲染之前） | 可以存的回應加上 `X-WeGo-Offline: <使用者的摘要>`；告訴版面要註冊 worker（`<meta name="wego-offline">`） |
| worker | `js/sw.entry.js` → `lib/offline-worker.js`（做什麼）、`lib/offline-core.js`（純函式：一個請求算哪一種、期限、標記） | 存、拿、丟。打包成 `static/js/dist/sw.js`，由 `ServiceWorkerController` 在 `/sw.js` 送出 |
| 頁面 | `js/lib/offline.js`、`lib/offline-state.js`、`lib/block-writes.js`、`components/offline.css` | 註冊 worker、告訴它這一頁用了哪些檔案；離線時顯示提示、擋下寫入 |
| 沒存過的頁面 | `templates/offline.html`（`GET /offline`） | worker 在有連線時抓一次存起來；離線時在原本的網址顯示它 |

- **哪些回應會被存**：`GET`、回 200、渲染了 view、網址是 `/trips` 或 `/trips/{id}/…`、不是表單的網址（結尾是 `new`、`create`、`edit`、`duplicate`、`upload`、`optimize`，和 `block-writes.js` 同一份清單）、model 裡沒有 `success`／`error`。新增一個行程底下的頁面不用做任何事；新增一種「表單的網址」要兩邊一起加（`OfflineReading.FORM`、`block-writes.js` 的 `WRITE_ADDRESS`）。
- **worker 不碰的**：不是 GET 的請求、`/api/**`、`/login`、`/logout`、`/oauth2/**`、事件串流、帶 `X-WeGo-Refresh` 的請求、其他網域。它只「看到」`POST /logout`，用來把存的頁面丟掉。
- **頁面怎麼知道自己是存的**：worker 送出存的頁面時在 `<html>` 加 `data-offline="<存的時間>"`，所以第一個畫面之前 CSS 就知道（排序的把手不顯示）。頁面自己斷線時，`offline.js` 加的是沒有值的 `data-offline`。腳本裡問 `isOffline()`（`lib/offline-state.js`）。
- **離線時的寫入**：`blockWrites()` 在 capture 階段攔下不是 GET 的表單與通往表單的連結，改成說明。所以模板不用為離線做任何標記——但**寫入一定要是表單或通往表單的連結**；用腳本直接送的寫入（路線排序）要自己處理（那個是用 CSS 把把手藏起來）。
- **改 worker 之後**：`npm run build` 會產生新的 `sw.js`，瀏覽器比對內容不同就換上新的，不用改版本號。改了快取的結構（名字、裡面放什麼）才要把 `offline-worker.js` 裡的 `wego-…-v1` 換成 `v2`，舊的會在啟用時刪掉。
- **本機開發**：worker 在 `localhost` 也會註冊。覺得「改了沒有生效」時先看 DevTools 的 Application → Service Workers；要完全不要它，設 `WEGO_FEATURE_OFFLINE=false`。靜態檔案的網址帶內容雜湊，改了就是新網址，不會拿到舊的。
- **測試**：worker 的邏輯在 `test/offline.test.js`，用 Map 做的假快取跑，不需要瀏覽器。E2E 全域擋掉 service worker（`playwright.config.ts`），只有 `offline.spec.ts` 用 `test.use({ serviceWorkers: 'allow' })` 打開，而且只在 Chromium 的 project 上跑。**Playwright 的 `context.setOffline(true)` 管不到 worker 自己發的請求**：模擬斷線要兩件事一起做——`context.route('**/*', route => route.abort())` 加上 `setOffline(true)`（`offline.spec.ts` 的 `goOffline`）。worker 是在回應送出之後才存，測試要等存好再斷線（`open(page, path)`）。
- **功能關掉**（`wego.features.offline=false`）：版面不輸出 `<meta name="wego-offline">`、回應不帶標頭、`/offline` 是 404、`/sw.js` 送出會註銷自己的那一支（`sw-off.entry.js`）；頁面載入時也會自己註銷（`offline.js`）。

**通知怎麼發**（兩種來源，同一個樣子；規則見 `docs/ui-design-guide.md` 6.5）：

| 在哪裡 | 寫法 |
|--------|------|
| controller | 設 `success` 或 `error`（轉向用 flash），版面會顯示 |
| 打包檔裡的模組 | `import { toast } from './elements/wego-toast-region.js'`，`toast({ type: 'success', title: '已新增「淺草寺」', message: '排在第 2 天的第 3 站。' })` |
| 手上只有一句話時 | `toast({ type: 'success', ...splitMessage(text) })`（`lib/message.js`：第一句是標題） |

成功、提示、警告 4.5 秒後自己關閉；錯誤留到使用者關掉，不要為了讓它消失而改用別的類型。頁面不要自己畫通知。

**抽屜、對話框、選單怎麼用**（每一個在 `/dev/ui` 都有可以操作的範例；規則見 `docs/ui-design-guide.md` 6.4）：

| 要做什麼 | 寫法 |
|----------|------|
| 新增或編輯，不換頁 | `overlays` 區塊放 `~{fragments/ui/sheet :: sheet('add-stop', '新增一站', ~{::add-stop-form})}`；按鈕加 `data-sheet-open="add-stop"`；第一個欄位加 `data-sheet-focus`（寫成 `data-sheet-focus="keys"` 的話，只在不會跳出螢幕鍵盤的裝置上才給焦點：手機上焦點在面板，點了欄位才出鍵盤；助手用這個），取消鍵加 `data-sheet-close` |
| 做了就回不去的動作先問一次 | `overlays` 區塊放 `~{fragments/ui/dialog :: confirm('delete-expense', '刪除這筆花費？', '…刪除後無法復原。', '刪除', true)}`；按鈕加 `data-dialog-open="delete-expense"`；回答是元素上的事件 `wego-dialog:close`（`detail.confirmed`） |
| 腳本裡要問（原本的 `confirm()`） | `const ok = await WeGo.ui.confirm({ title: '移除小美？', message: '…', confirmLabel: '移除', danger: true })` |
| 一列的「更多」動作 | `~{fragments/ui/menu :: menu('expense-menu', '更多動作', 'end', ~{::expense-menu-items})}`，項目是 `role="menuitem"` 的按鈕或連結；選了之後是事件 `wego-menu:select`（`detail.value`） |

- 抽屜與選單的內容寫成頁面裡的 `th:fragment`，放在 `content`／`overlays`／`scripts` 三個區塊**之外**（照 `templates/dev/ui.html` 的寫法），否則會被輸出兩次。
- 三種都可以疊：抽屜裡開選單、選單裡的「刪除」再開對話框。Esc 一次只關最上面那一層，焦點回到打開它的地方。開著的時候背景不能操作、也不會捲動，通知照常可以用。
- 對話框的標題寫出要做什麼和對象（「刪除這筆花費？」），確認鍵寫動詞（「刪除」），不寫「確定」。打開時焦點在「取消」。
- 不手寫對話框，不用 `window.confirm()`：全站的浮動層只有這三種。

**按鈕、表單、清單的片段怎麼用**（`templates/fragments/ui/`；每一個在 `/dev/ui` 都有範例，參數的完整說明在各片段檔案開頭的註解）：

| 要做什麼 | 寫法 |
|----------|------|
| 按鈕 | `~{fragments/ui/button :: btn(label='儲存行程', variant='accent', type='submit', testid='trip-save')}`。`variant`：`signal`（整個畫面的那一個動作）、`accent`（這個區塊的主要動作）、不給（一般）、`ghost`、`danger`；`size`：`sm`、不給、`lg`。連結用 `link-btn`（多一個 `href`），只有圖示用 `icon-btn`（`label` 是給螢幕閱讀器的名稱） |
| 送出中與完成 | 表單送出時，送出鍵自己變成送出中，不用寫。腳本裡的請求用 `WeGo.ui.busy(button, fetch(…), { doneText: '已儲存' })`：成功打勾、失敗回到原本的字，寬度不變 |
| 文字欄位 | `~{fragments/ui/form :: text(id='trip-title', name='title', label='行程名稱', value=${trip.title}, maxlength=50, invalid=${titleError}, testid='trip-title')}`；多行用 `multiline`，選單用 `dropdown`，另有 `switch`、`checkbox`、`radio`、`chips`＋`chip`（類別）、`file` |
| 幾選一（分攤方式、幣別） | `~{fragments/ui/segmented :: choice('split', '怎麼分', 'splitType', ${form.splitType}, ~{::split-modes})}`，項目是 `<button role="radio" data-value="EQUAL">`；改變時是事件 `wego-segmented:change`（`detail.value`）。分頁用 `tabs`，項目是 `role="tab"` 加 `aria-controls` |
| 金額 | `~{fragments/ui/amount :: amount('expense-amount', 'amount', '金額', ${form.amount}, ${form.currency}, ~{::currencies})}`；送出的是不含千分位的值。事件 `wego-amount:change`。金額旁的幣別選單：`~{fragments/ui/amount :: currency('expense-currency', ${formView.currencies}, ${form.currency})}` |
| 行程的起訖日 | `~{fragments/ui/date-range :: date-range('trip-dates', '日期', 'startDate', 'endDate', ${start}, ${end}, ${today}, true)}`；送出的欄位名稱與原生欄位相同。單一日期用 `text(type='date')` |
| 可以排序的清單 | `<wego-sortable data-unit="站"><ol class="ui-route" data-sortable-list aria-label="第 1 天的路線">` 裡面放 `~{fragments/ui/list :: stop(id=…, name=…, sortable=true, …)}`；順序改變時是事件 `wego-sortable:change`（`detail.order`、`detail.id`、`detail.to`），存檔失敗就呼叫 `detail.revert()` 並發錯誤通知 |
| 清單的一列 | `list :: expense`、`doc`、`todo`、`settle`；摘要卡 `total`、預算條 `budget`；幾種幣別的總和 `sums`（view helper 給「每種幣別一個金額」的清單，不自己接成一個字串：接起來的字串在窄螢幕沒有地方斷行） |
| 行程卡、頭像、標記 | `card :: pass`、`avatar`、`avatars`、`tag`；名字就寫在旁邊的頭像用 `beside-name(name, tone, size, ghost)`（裝飾用、不重複念名字；`ghost=true` 是還沒有帳號的人） |
| 抽屜表單最後的「取消＋送出」 | `~{fragments/ui/sheet :: actions(cancelHref=${listHref}, cancelTestid='stop-cancel', saveLabel='加入路線', saveTestid='stop-save')}`；取消是回到底下那一頁的連結，沒有 JavaScript 也能用 |
| 頁首 | `~{fragments/ui/page-header :: page-header('花費', ${trip.title}, @{/trips/{id}(id=${trip.id})}, '返回行程總覽', ~{::header-actions})}`；最上層的頁面 `backHref` 給 `null` |
| 沒有資料、載入中、載入失敗 | `state :: empty(title, text, action)`、`skeleton(count, shape)`、`error(id, title, text, retryHref)`。骨架外面的區塊要有 `aria-busy="true"` 與名稱 |

寫片段與呼叫片段時要知道的 Thymeleaf 規則（這一批每一條都踩過）：

- **片段不能取跟 HTML 標籤一樣的名字**（`button`、`link`、`form`、`textarea`、`select`、`summary`、`meter`…）。片段選擇器也會比對標籤名稱，`:: button(…)` 會把檔案裡每一個 `<button>` 都帶出來。所以按鈕叫 `btn`、多行欄位叫 `multiline`、抽屜裡的表單叫 `editor`（待辦）或 `settings`（行程）——行程的表單原本叫 `form`，結果同一個檔案裡說明卡的 `<form>` 也被帶進抽屜。
- **`th:insert`、`th:replace` 和 `th:if` 不要寫在同一個元素上**。Thymeleaf 先做插入、後做判斷：`<th:block th:if="${actions != null}" th:insert="${actions}">` 在 `actions` 是 null 的時候不是「不顯示」，而是整頁 500。把判斷寫在外面一層：`<th:block th:if="…"><th:block th:insert="…"></th:block></th:block>`。
- **`th:replace`／`th:insert` 比同一個元素上的 `th:if`、`th:each` 先執行**。條件與迴圈寫在外面包一層 `<th:block th:if=…>`、`<th:block th:each=…>`。
- **可以不給的片段參數**（`aside`、`action` 這類片段型的參數）在片段裡要先判斷：`<th:block th:if="${action != null}"><div th:insert="${action}"></div></th:block>`。
- **沒有寫參數列的片段**（`btn`、`text`、`stop`…）用名字給參數，沒給的就是 `null`。沒給的名字會往外層找同名的變數，所以 model 的屬性不要取 `label`、`icon`、`size`、`value` 這種名字。
- SpEL 裡 `map[currency]` 取的是字串 `"currency"` 這個鍵；要用變數的值當鍵寫成 `map[currency + '']`。
- 有條件的屬性寫 `th:attr="data-done=${done} ? 'true'"`；寫成 `? ''` 屬性不會出現。

### 換頁轉場

換頁是整頁載入，轉場交給瀏覽器（跨文件的 View Transitions；Chrome 126、Safari 18.2 起。其他瀏覽器、開啟減少動態效果時直接換頁）。規則在 `docs/ui-design-guide.md` 第 8 節「換頁」。

| 東西 | 位置 |
|------|------|
| 開啟轉場、各種轉場的動畫 | `src/main/frontend/src/page-transition.css`（`@view-transition` 要在樣式表的最外層，所以不放在 `components/` 的 layer 裡） |
| 方向與共享元素的判斷 | `src/js/lib/page-transition.js`（純函式，`npm test` 測）與 `src/js/page-transition.entry.js`（打包在 `first-paint.js` 裡） |
| 這一頁在導覽上的位置 | 版面寫在 `<html data-nav-kind="trip" data-nav-item="expenses">`，來源是 `layout :: page` 的 `nav` 與 `navItem` |

- `first-paint.js` 是 `<head>` 裡唯一沒有 `defer` 的腳本：`pagereveal` 在頁面第一次畫出來時觸發，比 module 與 `defer` 的腳本早；深色主題也要在第一次畫出來之前套上去。它會擋住頁面，所以只放這兩件事，不要往裡面加別的東西。
- 新頁面只要 `nav`、`navItem` 給對，方向就是對的，不用另外寫。導覽項目的順序在 `lib/page-transition.js` 的 `NAV_ORDER` 有一份，改 `fragments/nav.html` 的順序時要一起改（單元測試會比對兩邊）。
- 清單上的卡片與它通往的頁面要共用元素時：卡片的連結加 `data-vt-card`，裡面要共用的部分加 `data-vt-part="cover"` 或 `"title"`（卡片整張都要共用時，`data-vt-part` 可以直接寫在連結上：登機證整張變成行程總覽的看板）；目的頁在頁首加 `th:attr="data-vt-detail=@{/trips}"`（值是清單的網址），對應的部分加同樣的 `data-vt-part`。腳本只替被點的那張卡片命名，離開後把名字拿掉。要多一種共用的部分，在 `page-transition.css` 加 `::view-transition-group(shared-名字)` 的規則。
- 不要在樣式裡直接寫 `view-transition-name`（導覽列除外）：同一頁有兩個元素同名，整個轉場會被瀏覽器取消。

### 元件放在哪裡、怎麼新增

| 東西 | 位置 |
|------|------|
| 元件樣式 | `src/main/frontend/src/components/*.css`，類別一律以 `ui-` 開頭，值只用 token |
| 片段 | `templates/fragments/ui/*.html` |
| 自訂元素 | `src/main/frontend/src/js/elements/wego-*.js` |
| 圖示 | `static/images/icons.svg`（一份 sprite）；模板用 `~{fragments/ui/icon :: icon('plane', 20)}`，尺寸只有 16、20、24 |
| 每個元件的每種狀態 | `/dev/ui`（只在 `dev`、`e2e` profile；`DevUiController`、`templates/dev/ui.html`） |

- 字級、顏色、焦點樣式是全站的（`components/base.css`、`tokens.css`），頁面與元件不需要任何標記（`ui='v3'`、`data-ui` 在 2026-11-28 移除）。
- 頁面的排版用 Tailwind 的 token utility（`bg-surface`、`text-ink-2`、`rounded-card`、`border-line`…）；元件內部的樣式寫在元件的 CSS 檔。
- 新增一個元件的步驟：
  1. 先確認現有的片段拼不出來（`/dev/ui` 上都有）。
  2. 樣式：`components/<名字>.css`，類別以 `ui-` 開頭，值只用 token；在 `components/index.css` 匯入。
  3. 片段：`templates/fragments/ui/<名字>.html`，開頭的註解寫明參數；片段的名字不能和 HTML 標籤相同。
  4. 需要行為時才寫自訂元素（`js/elements/wego-<名字>.js`，不用 Shadow DOM，在 `app.entry.js` 匯入）；規則寫成 `lib/` 裡的純函式並加單元測試（`npm test`）。帶重套件的元素另開進入點（「需要時才下載的元素」）。
  5. 在 `/dev/ui`（`templates/dev/ui.html`）加一節，放每一種狀態；互動元素加 `data-testid`。
  6. 測試：`components*.spec.ts` 加鍵盤與焦點的案例；`a11y.spec.ts` 掃 `/dev/ui`，有違規就失敗。
  7. `docs/ui-design-guide.md` 第 6 節的對照表加一列；`npm run build` 的輸出一起提交。

### 頁面怎麼寫

範例是待辦頁：`TodoWebController`、`templates/todo/list.html`、`templates/todo/fragments.html`、`js/pages/todos.js`。

- 頁面沒有自己的 `<script>`：CSP 只允許本站的腳本檔，行內腳本與 `onclick=` 不會執行（`LayoutAssertions#obeysContentSecurityPolicy` 與 E2E 都會擋下）。
- 頁面自己的行為寫成模組 `src/main/frontend/src/js/pages/*.js`，匯出一個 `setupXxxPage()`，在 `app.entry.js` 呼叫；版面傳 `pageId='todos'`（`<html data-page="todos">`），模組開頭檢查它，不是這一頁就什麼都不做。模板裡不寫 `onclick=` 與內嵌 `<script>`。
- 頁面要的資料整理成 view record，由 ViewHelper 從 DTO 組出來（`TodoViewHelper#board`），有單元測試。正式與 demo 的 controller 呼叫同一個 helper。
- 連結與表單的位址從 model 的 `tripBase` 組（正式是 `/trips/{id}`，demo 是 `/demo/trip`），模板不直接寫 `/trips/`。
- 寫入後回 `xxx/fragments :: …-update` 這種片段：主要的區塊加上用 `hx-swap-oob` 更新的計數與摘要。整份清單一起換，順序由伺服器決定。
- 金額用 `MoneyFormat.format(amount, currency)`（「¥4,500」「NT$1,200」「$12.50」，小數位依幣別，規則與瀏覽器端的 `lib/amount.js` 相同），在 ViewHelper 裡格式化好再給模板。類別的圖示、路線色、名稱用 `CategoryLook.ofPlace`／`ofExpense`／`ofTransport`，不在模板裡寫對照表。
- 沒有自己的行為的頁面不用寫模組（行程總覽 `trip/view.html` 就沒有），`pageId` 照樣傳。
- 一頁要顯示好幾種資料時，只載入這個狀態會用到的；其中一種載入失敗時留空、記 log，頁面照常顯示（`TripController#showTripDetail` 的 `load`）。
- 一頁有好幾個片段、細節也在抽屜裡的例子是路線頁：`ActivityWebController`、`templates/activity/fragments.html`、`RouteViewHelper`、`js/pages/route.js`。表單用一個表單物件接（`StopForm`：`@Valid @ModelAttribute`，訊息寫在驗證標註上，`toCreateRequest`／`toUpdateRequest` 轉成 service 的請求），跨欄位的檢查在 controller 補進 `BindingResult`。
- 片段的名字不要跟檔案裡任何 HTML 標籤同名：`:: form` 會連同檔案裡每一個 `<form>` 一起選到（路線頁的表單片段因此叫 `stop-form`；花費頁的摘要叫 `totals`，因為 `<details>` 裡有 `<summary>`）。
- 欄位多、有第二層選項的表單看花費頁：`ExpenseWebController`、`templates/expense/fragments.html`、`ExpenseForm`、`js/pages/expenses.js`。少用的選項收在 `<details>` 裡，摘要那一行說明現在的設定；伺服器回錯誤時把它展開。編輯時由表單物件比對原本的內容，沒變的部分不送出（`ExpenseForm#toUpdateRequest`：分攤沒變就不重建，已付清的標記才不會不見）。
- 抽屜裡「標籤＋內容」的幾列（時間、地點、誰先付、備註）用 `.ui-facts`（`components/sheet.css`），站點細節與花費細節共用。
- 自訂元素在連上頁面時改自己子元素的屬性（`<wego-amount>` 把 `name` 搬到隱藏欄位）是可以的：htmx 的 settle 步驟已經關掉（ADR-004），不會把屬性改回去。
- 頁面出來之後才補的區塊（路線頁的天氣）：元素帶 `hx-get`、`hx-trigger="load"`、`hx-swap="outerHTML"` 與骨架，回應是同一個 `id` 的片段。
- 不是點連結也要換片段時（路線頁用方向鍵切換日期），頁面的腳本呼叫 `lib/fragment.js` 的 `replaceWithFragment(address, target)`，不直接呼叫 htmx。
- 表單要自己送出時（文件的上傳要顯示進度，htmx 用的 fetch 做不到）：看 `js/pages/documents.js`。表單本身仍是一般的 `<form method="post">`（沒有 JavaScript 時照常送出、轉向）；腳本攔下送出，用 `XMLHttpRequest` 帶 `HX-Request: true` 與 CSRF 標頭送到同一個網址，controller 不用分兩種寫法。回應交給 `lib/fragment.js` 的 `placeAnswer({ text, header, target })`：它照 htmx 的方式處理 `HX-Retarget`、`HX-Reswap`、`hx-swap-oob` 與 `HX-Trigger`，所以抽屜會關、清單與摘要會換、通知會出現。能在送出前判斷的錯誤（沒選檔案、太大、格式不符）由純函式判斷（`lib/upload.js`，有單元測試），訊息由伺服器放在表單的 `data-msg-*` 上，兩邊說的是同一句話。
- 檔案欄位用 `fragments/ui/form :: file`（參數 `invalid`、`message`）；錯誤寫在欄位下面的 `{testid}-error`，不出通知。
- 本機與 E2E 的檔案：`e2e` profile 用 `MockStorageClient`（存在記憶體裡，重啟就沒了）；其他 profile 用 `SupabaseStorageClient`，沒設定金鑰時上傳會回「檔案沒有傳上去」。
- handler 的第一行是 `OpenTrip open = openTrip(tripId, principal);`（會改行程的用 `openTripToEdit`）：拿到使用者與行程（`open.user()`、`open.trip()`、`open.base()`、`open.canEdit()`、`open.isOwner()`）。沒登入、找不到行程或沒有權限看、不能編輯，都由它丟例外、`WebExceptionHandler` 回答（轉到登入頁、回行程列表並顯示原因、403 頁），handler 不用自己判斷。只需要使用者時用 `signedIn(principal)`。其他要帶訊息的轉向用 `redirectWithError`／`redirectWithSuccess`，不用 `?error=xxx`（沒有頁面讀它）。

### 抽屜有網址

新增與編輯在抽屜裡完成，網址照舊（`…/todos/new`、`…/todos/{id}/edit`）。每個重構過的頁面都有一個共用的抽屜 `#route-sheet`（版面放的，頁面不用寫），由 `js/lib/sheet-route.js` 管。

模板：

```html
<!-- 入口是真的連結，加上 data-sheet-link -->
<a th:href="|${tripBase}/todos/new|" data-sheet-link data-testid="todo-add">新增</a>

<!-- 表單片段：根元素用 data-sheet-title 說自己叫什麼；表單送進抽屜。
     片段不叫 form：選擇器 `:: form` 也會選到檔案裡其他的 <form> -->
<div th:fragment="editor" th:attr="data-sheet-title=${sheetTitle}">
  <form method="post" th:action="${formAction}"
        th:attr="hx-post=${formAction}" hx-target="#route-sheet-body" hx-swap="innerHTML" novalidate>
    …欄位（第一個欄位加 data-sheet-focus）…
    <a class="ui-btn" th:href="${sheetCloseHref}" data-sheet-close>取消</a>
    <button type="submit" class="ui-btn ui-btn--accent">儲存</button>
  </form>
</div>
```

Controller（`BaseWebController` 的方法）：

| 情況 | 回什麼 |
|------|--------|
| `GET …/new`，htmx 請求（`isHtmx(request)`） | 表單片段 |
| `GET …/new`，直接開啟或重新整理 | 清單頁，抽屜已經開著。兩種一起寫：`return openSheet(model, 片段, 標題, 關閉後的網址).over(清單頁, request, () -> addBoard(…));`——htmx 回片段，其餘先填清單頁要的資料再回整頁 |
| `POST`，驗證沒過 | 200 與表單片段（htmx），或抽屜開著的清單頁（一般送出）。每一欄的訊息用 `FieldErrors.put(binding, model, error -> …)` 放進 `{欄位}Error`；型別不對的值用 `FieldErrors.say(error, "固定的一句")`，不接例外的文字 |
| `POST`，成功，htmx | `return closeSheet(response, "已新增待辦", "#todo-list", 更新用的片段);`：把清單換掉（`HX-Retarget`／`HX-Reswap`）、關閉抽屜並顯示訊息 |
| `POST`，成功，htmx，抽屜要留著 | 抽屜的新內容，加上 `notice(response, "邀請連結好了")`：只顯示訊息，不關抽屜（成員抽屜） |
| `POST`，成功，htmx，抽屜底下整頁的內容都要跟著變 | 回頁面的主要內容：`closeSheet(response, 訊息, "#main-content", 片段)`；分頁標題也要變時，片段裡放一個 `<title>`（行程設定：`trip/fragments :: saved`） |
| `POST`，成功，一般送出 | `redirectWithSuccess(清單網址, 訊息)` |
| 做完要離開這一頁（離開行程、行程不見了） | 一樣是 `redirectWithSuccess`／`redirectWithError`。htmx 請求時它回 200 與 `HX-Redirect`，訊息照樣帶到下一頁（回 302 的話 htmx 會在背景跟著轉向，訊息在那裡就被用掉、使用者看不到） |

行為：點連結會把網址推進歷史並打開抽屜；✕、Esc、下拉、取消會回上一筆歷史（清單沒有重新載入，捲動位置不變）；返回鍵等於關閉，往前等於再打開。直接開啟網址時，關閉是把網址換成清單的網址。沒有 JavaScript 時，同一個回應就是「表單疊在清單上」，取消與 ✕ 是連結。

**停靠（≥ 1280px）**：這個抽屜與助手標了 `data-dock`，視窗夠寬時站在頁面旁邊，不蓋住頁面（`js/lib/dock.js`、`elements/wego-sheet.js`）。寫頁面時要知道的：

- 面板開著時頁面是活的：清單可以點、可以捲、htmx 照常換區塊。頁面的腳本不能假設「抽屜開著就沒有人會動清單」。
- 面板開著時點清單上的另一筆，面板換成那一筆，歷史不新增（返回鍵仍然是關掉面板）。面板裡的表單填了東西還沒存，會先問要不要放棄；這是看欄位和頁面給的值一不一樣（`hasUnsavedInput`），所以**表單的初始值要寫在 HTML 裡**（`value`、`checked`、`selected`），不要用腳本填。
- 內容區在面板開著時窄 400px（1280px 的視窗剩 704px）。版面用 `@media (min-width: 1024px)` 分欄的頁面，要在 1280px、面板開著時看一次。
- 要讓別的抽屜也停靠：在 `<wego-sheet>` 加 `data-dock`。一次只會開一個停靠的面板。
- 測試：桌機 project 的視窗寬度就是 1280px，所以那裡跑到的是停靠的面板；手機 project 是底部抽屜；1024～1279px「蓋住頁面的右側面板」只有 `dock.spec.ts` 會跑到。斷言「頁面被鎖住」「Tab 留在裡面」之前先看寬度（`sheet-route.spec.ts` 的 E2E-SHEET-011 是例子）。

抽屜裡的連結也可以帶 `data-sheet-link`（路線頁：站點細節裡的「編輯」「複製」）。這時抽屜的內容換成那個網址的片段、網址跟著換，但不多一筆歷史：返回一次就關閉抽屜，不會退回上一個內容。

細節抽屜的標題是內容自己的名字（片段根元素的 `data-sheet-title`），controller 用同一個 `openSheet(model, 片段, 標題, 關閉後的網址)`。

一個抽屜有好幾種內容、表單送出後要換成另一種時（成員抽屜：在「一個人」按儲存，回到「所有人」）：片段的根元素加 `data-sheet-address`，寫這個內容自己的網址。回應放進抽屜之後，`sheet-route.js` 把網址換成它（不多一筆歷史），重新整理才會回到看到的內容。抽屜底下的頁面要跟著變時，同一個回應帶 `hx-swap-oob` 的區塊（`member/fragments :: changed` 連同總覽的頭像與內容一起回）。

複製按鈕：`<button type="button" data-copy="欄位的 id" data-copied="已複製邀請連結">`（`js/lib/copy.js`）。要複製的字放在一個唯讀的 `<input>` 裡：瀏覽器不讓頁面寫剪貼簿、或沒有 JavaScript 時，使用者還是可以自己選取。

刪除放在編輯的抽屜裡，用 `hx-confirm`（見 ADR-004）。`hx-confirm` 只在有 JavaScript 時會問；刪掉之後連同別人的資料一起不見的動作（刪除行程），伺服器要自己再問一次：不是 htmx 的請求、又沒帶 `confirmed=true` 時，不刪除，回一頁確認（`TripController#deleteTrip`、`trip/fragments :: delete-check`），那一頁的表單帶著 `confirmed=true` 再送一次。

表單裡有檔案、又不需要顯示上傳進度時（行程的封面），表單加 `enctype="multipart/form-data"` 與 `hx-encoding="multipart/form-data"`，其餘照一般的抽屜表單寫；檔案的問題（太大、格式不對）在建立或修改任何東西之前先檢查，寫在欄位下面。

只出現到使用者關掉為止的說明（行程清單上方的說明卡）：關閉是一個表單，伺服器用 cookie 記住（`TripController#closeIntro`、cookie `wego_intro`），頁面渲染時就決定要不要放，不用 `localStorage`——沒有 JavaScript 也能關，有 JavaScript 時也不會先出現再消失。每個回片段的端點都要有 `@WebMvcTest`：htmx 與一般請求各一、403、404。E2E 是 `sheet-route.spec.ts`。

### demo 行程

demo 用的是正式模板，資料來自 `DemoDataProvider`。demo 的 controller 繼承 `DemoWebController`，呼叫 `addDemoTrip(model, trip)`（設 `isDemo=true`、`tripBase='/demo/trip'`、`canEdit=true`、`isOwner=false`），回傳正式頁面的 view 名稱；版面傳 `demo=${isDemo}`。

- 畫面與正式版一樣，看得到新增、編輯、勾選的入口。寫入一律被攔下、顯示登入提示：瀏覽器裡由 `js/lib/demo.js` 在送出前攔（`/demo/` 底下不是 GET 的表單，以及通往 `new`／`create`／`edit`／`duplicate`／`upload`／`optimize` 的連結），伺服器由 `DemoWriteFilter` 再擋一次（htmx 請求回 200 與 `HX-Trigger: wego:demo-prompt`，一般請求轉向 `/login?demo`）。模板不用為 demo 加任何標記。
- demo 沒有表單的網址（`/demo/trip/todos/new` 是 404），所以 demo controller 只需要清單與細節的 `GET`。
- 版面在 demo 頁面的最上面放「這是範例行程」的說明與註冊按鈕；不屬於範例行程但也傳 `demo=true` 的頁面傳 `demoNote=false`。
- demo 行程的日期相對於今天：`demoDataProvider.on(viewerTime.today(request))` 回傳一份「今天是第 2 天」的資料（行程昨天出發、後天回程），所以 demo 的總覽固定是「旅途中」。不帶日期直接呼叫時用台北的今天。
- 助手：行程的頁面在版面傳 `assistant=true`，版面就會掛上面板（`fragments/assistant :: assistant`），頁首片段會在最右邊放入口（`fragments/assistant :: entry`；自己寫頁首的總覽直接引用它）。demo 與正式是同一份模板與同一個模組（`js/pages/assistant.js`），差別只在面板上的 `data-endpoint` 與 `data-limit`。頁面不用載任何腳本。
- 滿版的抽屜：`<wego-sheet data-full>` 在 1024px 以下是一整頁（`components/sheet.css` 的「Full screen」），目前只有助手。它淡入、不能拖（標題列不加 `data-sheet-grab`）、沒有遮罩，只有 ✕ 與 Esc 能關。到位後 `<html>` 有 `data-page-covered`，背景的頁面（`lib/focus.js` 設成 `inert` 的那些）是 `visibility: hidden`、底色換成面板的顏色：iOS 會在手指或鍵盤底下移動整個視窗，擋不完，所以讓後面沒有東西可以看到。關閉時先恢復頁面與它的捲動位置，再把焦點還回去（藏著的元素拿不到焦點）
- 助手與螢幕鍵盤：鍵盤蓋住視窗的下半，視窗本身不變矮（`fragments/head.html` 的 `interactive-widget=resizes-visual`；不用 `resizes-content`，Safari 27.3 的實作會讓頁面滑動，WebKit bug 332686）。`js/lib/keyboard.js` 讀 `visualViewport`，在 `<html>` 上說看得到的是哪一塊：`data-keyboard`（`open`；視窗只是被移動時是 `held`，樣式那時不做轉場）與 `--view-top`、`--view-bottom`、`--view-height`；要在變化前後量東西的腳本用 `aroundView()`。它不動任何元件，目前只有助手讀這些值
  - 標了 `data-keyboard-fit` 的元件裡的欄位，點擊不交給瀏覽器：在 `touchend` 取消，由腳本 `focus({ preventScroll: true })`。iOS 自己給焦點時一定會把視窗推到欄位在正中間，不管欄位是不是本來就看得到（WebKit 的 `_zoomToRevealFocusedElement` 只有 `preventScroll` 會略過）
  - iOS 要等鍵盤到位才回報高度，所以先照上一次量到的（`localStorage` 的 `wego_keyboard`）移動；第一次用估計值（直放的手機：視窗高度的 45%），量到之後修正。1 秒內鍵盤沒有來（接了實體鍵盤）就收回，下次不再猜
  - 1024px 以下，助手的輸入列（`.ui-chat__dock`）疊在對話的下緣上面，對話在最後留出它的高度（`--dock-height`，`js/pages/assistant.js` 的 `fit`）。鍵盤出來時沒有任何方塊改變大小：輸入列用 `transform` 往上移，對話捲到新的結尾、再用同樣的時長與曲線（`--t-keyboard`、`--ease-keyboard`）滑過去（`glide`）。iOS 的輸入游標是系統畫在頁面上面的，只在選取改變或有東西捲動時重算位置，所以輸入列到位後讓欄位原地捲 1px 再捲回來（`placeCursor`）
  - 判斷都在 `fitOf`、`keyboardState`（`test/keyboard.test.js`）。E2E 沒有螢幕鍵盤：`chat.spec.ts` 的 `withKeyboard` 在頁面裡放一個照測試說的回報的 `visualViewport`（E2E-CHAT-016、017）；真的鍵盤動起來的樣子只能在手機上看
- `templates/demo/` 已經不存在，不要再建。demo 的頁面要多顯示什麼，改正式模板（用 `isDemo` 判斷），不要複製一份。
- demo 沒有新增與編輯用的頁面：`/demo/trip/activities/new` 這類網址回 404（`DemoWebController#noSuchDemoPage`）。

### 分享連結：不登入、只能看的人

行程的建立者與編輯者可以在成員抽屜開啟分享連結；拿到連結的人不用登入就能看那個行程的每一頁，不能修改，也不是成員（ADR-011）。和 demo 一樣，他看的是正式模板、由正式的 controller 回應——沒有第二套頁面。

怎麼運作：

- `GET /share/{token}`（`ShareController`）驗過連結後在 session 記下「這個瀏覽器可以看這個行程」（`ShareAccess`），轉向 `/trips/{id}`。之後的網址沒有 token。
- `ShareViewerFilter` 對 `/trips/{id}/**` 與 `/api/trips/{id}/**` 把這個請求的身分換成 `ShareViewerPrincipal`（`UserPrincipal` 的子類別，`isShareViewer()` 是 true；id 是連結的 id）。controller 照常用 `@CurrentUser UserPrincipal`，不用知道這件事。
- 能不能看由 `PermissionChecker#canView` 決定（查不到成員時問是不是這個行程現在的分享連結）。`isMember`、`canEdit`、`canInvite` 對這個人都是 false。
- 這個身分所有不是 GET 的請求都被 `ShareViewerFilter` 拒絕（htmx：200 與 `HX-Trigger: wego:share-prompt`；其他：403），頁面上由 `js/lib/share.js` 在送出前先攔下並說明。
- 模板拿得到 `shareView`（`ShareViewAdvice`）。版面據此放最上面那一句說明、拿掉助手、在 `<body>` 加 `data-share`；即時更新與離線都不給這個人（`LiveUpdatesAdvice`、`OfflineReading`、`TripEventsController`）。

寫頁面時要注意的：

- **讀取的頁面不用為他做任何事**，只要權限檢查用的是 `canView`、寫入的入口用 `canEdit`／`isOwner` 包著（本來就該這樣）。不要用 `shareView` 來藏寫入的入口。
- **看的人可能不是成員、也不在 `users` 表裡**。`findCurrentMember` 之類的查詢對他回空值；頁面不能因此當成找不到行程或丟例外。
- **只給成員的讀取用 `isMember`**（例如個人花費），不要用 `canView`；頁面上對應的入口用 `shareView != true` 藏起來。
- **寫入一定不是 GET**（離線可讀已經要求這一點）：filter 只看方法。
- 同一個連結的所有人是同一個 id，「一個使用者最多幾次」的限制他們共用。新功能要按人計數時，先想這個人該不該用。
- 會把連結交出去的畫面只給 `canInvite` 的人（`ShareLinkService#addressOf`）；成員只知道「連結分享中」（`#isShared`）。
- 新增行程底下的讀取頁面時，在 `share.spec.ts` 的 E2E-SHARE-002 加一行；新的寫入端點不用加（filter 不分端點）。

測試：`ShareLinkServiceTest`、`ShareViewerFilterTest`、`ShareAccessTest`、`ShareLinkIntegrationTest`（真的安全設定、filter、controller、版面一起）、`MemberWebControllerTest` 的「the share link」、`e2e/tests/share.spec.ts`。

### 「今天」是看的人的今天

打包檔在每一頁把瀏覽器的時區寫進 cookie `wego_tz`（`js/lib/timezone.js`）。controller 需要「今天」或「現在」時注入 `ViewerTime`，用 `viewerTime.today(request)`／`now(request)`，再傳給 ViewHelper；不要在 service 或 helper 裡用 `LocalDate.now()`。沒有 cookie（第一次造訪的第一個請求）或值不是有效的時區時用台北時間。行程在出發前、旅途中還是回程後用 `TripViewHelper#phaseOf(trip, today)`：出發日與回程日當天都算旅途中。

### 頁面版面

每個頁面都透過 `fragments/layout :: page` 輸出，`<head>`、跳至內容連結、通知區、導覽列、AI 助手都只在版面裡定義一次。頁面自己提供三個區塊：

```html
<!DOCTYPE html>
<html lang="zh-TW" xmlns:th="http://www.thymeleaf.org"
      th:replace="~{fragments/layout :: page(title=${trip.title}, bodyClass='min-h-screen bg-gray-50 dark:bg-gray-900',
                   nav='trip', navItem='expenses', tripId=${trip.id}, assistant=true,
                   content=~{::content}, overlays=~{::overlays}, scripts=~{::scripts})}">
<body>
<th:block th:fragment="content">  <!-- 頁首與 <main id="main-content"> --> </th:block>
<th:block th:fragment="overlays"> <!-- 對話框、選單（選填） -->        </th:block>
<th:block th:fragment="scripts">  <!-- <script>（選填） -->            </th:block>
</body>
</html>
```

- `nav`：`'global'`（全站導覽）、`'trip'`（行程導覽，要給 `tripId`）或不給（沒有導覽）；`navItem`：這一頁屬於導覽的哪一項（見下方「導覽」）
- 對話框放 `overlays`：它的 z-index（50 以上）高於導覽列（30），開啟時會蓋住導覽列，不需要另外把導覽藏起來
- 伺服器訊息：controller 設 `success` 或 `error`（轉向時用 `RedirectAttributes#addFlashAttribute`），版面會顯示在通知區。頁面要自己顯示時（例如錯誤顯示在欄位旁）傳 `serverMessages=false`
- 完整參數說明在 `templates/fragments/layout.html` 開頭

### 導覽

產品只有兩條導覽，都由版面輸出（`templates/fragments/nav.html`、`<wego-nav>`、`components/nav.css`）。頁面不自己放導覽，也不自己留底部的空間。

| `nav` | 項目（`navItem` 的值） | 用在 |
|-------|------------------------|------|
| `'global'` | 行程 `trips`、花費 `expenses`、文件 `documents`、我的 `profile` | 不屬於某個行程的頁面 |
| `'trip'` | 總覽 `overview`、路線 `activities`、花費 `expenses`、文件 `documents`、待辦 `todos` | 行程內的每一頁，包含表單 |
| 不給 | — | 首頁、登入、邀請、錯誤頁 |

- `navItem` 對應的項目會帶 `aria-current="page"`。子頁面填它所屬的項目：結算、統計、個人花費是 `expenses`；成員、編輯行程是 `overview`；新增或編輯的表單填它新增到的那個清單。
- 1024px 以下是底部的浮動列（往下捲時收成圖示），1024px 以上是左側直欄。內容區的留白由版面依 `<body data-nav>` 處理：手機在底部留出浮動列的高度（含安全區域），桌機在左邊留出直欄的寬度。
- 頁面底部不放固定的送出列：新增與編輯都在抽屜裡，按鈕在抽屜內（`ui-page-bar` 在最後三個舊表單換掉之後已移除）。
- 登入後的首頁是 `/trips`。`/dashboard` 只剩轉向，不要再連過去。
- 新頁面要在 controller 測試加上 `usesPageLayout(NAV_TRIP, "expenses")`（見 `docs/testing-guide.md`），導覽種類或目前項目填錯會讓測試失敗。

Tailwind 4 沒有 `tailwind.config.js`，設定都在 CSS 裡：

| 檔案（`src/main/frontend/src/`） | 內容 |
|------|------|
| `input.css` | 入口。要掃描的來源（`@source`）、把 token 對應成 utility 的 `@theme inline`；本身不放任何數值 |
| `tokens.css` | 設計 token 的唯一來源（顏色、字級、圓角、陰影、動效、層級），亮暗兩組 |
| `components/` | 元件與各頁的樣式，匯入到 `components` layer |

顏色只有 token 產生的 class（`bg-paper`、`text-ink`、`rounded-card`、`shadow-e2`…）；Tailwind 的預設色票（`gray-*`、`blue-*`…）與舊色名（`primary-*`、`adventure-*`）都不存在了，寫了不會有樣式。字級與動效曲線和 Tailwind 的預設同名但數值不同（`text-sm` 是 13px），說明在 `tokens.css` 開頭。

> **重要**: 在 JavaScript 裡動態組合的 class，建置時掃不到就不會產生。狀態請用 `data-*` 或 `aria-*` 屬性表達，樣式寫在組件類別裡；真的需要時用 `@source inline("…")` 列出。

---

### 首頁的短片

首頁右邊整欄（手機是看板下面）的「一個行程裡有」是一段輪播的短片：五個場景（路線、花費、文件、待辦、助手），每個場景用縮小的介面演一段操作，演完換下一個。這是全站唯一會自己換內容的地方，條件寫在 `docs/ui-design-guide.md` 第 8 節。

| 檔案 | 放什麼 |
|------|--------|
| `templates/fragments/reel.html` | 五個場景，各是一個 360×220 的 SVG。**畫的是場景演完的樣子** |
| `components/reel.css` | 版面、場景用的零件（`.rl-…`）、每個場景會動的部分（`.rs-…`）與全部的動作 |
| `js/pages/home.js` | 把清單變成章節的按鈕、換場、暫停、什麼時候停住 |

- **畫的是最後一格，動作寫的是「從哪裡來」**。SVG 與基本樣式是演完的畫面，所以沒有腳本、樣式沒載完、開了「減少動態效果」時看到的都是一張完整的圖。動作全部在 `@media (prefers-reduced-motion: no-preference)` 裡，用 `[data-on]` 觸發：只做一件事的零件用共用的 keyframes（`rl-up`、`rl-pop`、`rl-draw`…）加延遲；連續做好幾件事的零件有自己的 keyframes，一律用六秒的時鐘（1% = 60ms），兩個零件的百分比才能互相對照。
- **換場靠 CSS 動畫的結束事件**：章節底下的飛機飛完這一段（`reel-fly`）就換下一個。所以「停住」就是暫停那個動畫（拿掉 `data-playing`），不需要計時器；「減少動態效果」時飛機不飛，自然不換場。
- **章節底下是一條航線**（`.reel__leg`，2026-12-08 取代原本的進度條）：每個章節一段，上、下交替地從一站彎到下一站，五段首尾相接成一條波浪；還沒飛的是虛線，飛過的是實線，目前這一章的那段有一架飛機沿著線飛。飛機停在一段的終點、也就是下一段的起點，方向相同，所以換章時看起來是同一架飛機接著飛。線與飛機的路徑由 `home.js` 的 `legPath` 用頁面當下的像素算出來（SVG 的 `d` 與 `--reel-over`／`--reel-under` 兩個 `path()`），章節變寬變窄時重算（`ResizeObserver`）——虛線與飛機不能像長條那樣拉伸。高度寫在兩個地方要一致：`home.js` 的 `LEG_HEIGHT` 與 `.reel__leg` 的 `height`；腳本執行前清單先留同樣的空間（`.reel:not([data-ready]) … li` 的 `padding-bottom`），章節變成按鈕時下面的東西不會跳。飛機的大小（進站時縮小）縮放的是裡面的圖形，不是帶 `offset-path` 的那個元素：`scale` 寫在帶路徑的元素上會連沿路徑的位移一起縮，飛機就到不了實線的盡頭（E2E-PUB-012 量這個距離）。它是裝飾（`aria-hidden`）；顏色只用 token（走過的那幾段用 `color-mix` 調淡，不用透明度，底下的虛線才不會透出來）。
- **沒有腳本時是清單**：`first-paint.js` 在 `<html>` 加上 `js`，樣式用它在第一次繪製前就排成短片的版面（不會先看到清單再跳一下）；沒有這個 class 時舞台不顯示，五個部分照原本的清單排。
- **場景裡的 SVG 不寫 `transform` 屬性、不寫色碼**：位置直接寫在座標上（CSS 的 `transform` 會蓋掉屬性），顏色只用 class（看板的 token：舞台跟著主題走，亮色是旅券亞麻紙、暗色是暖胡桃炭；畫紙張用 `--board-paper`／`--board-print`，翻牌格用 `--flap…`，這兩組在兩個主題下都是「淺色的紙、深色的格子」；畫出來的河川用 `--map-water`）。要「畫出來」的線加 `pathLength="1"`。
- **舞台的比例固定是 360：220**（`.reel__stage` 的 `aspect-ratio`，和場景的 `viewBox` 相同）：寬度跟著卡片，高度由寬度算出來，所以畫面不會被拉伸或裁切。≥ 1024px 時短片的卡片和看板等寬等高（`.home` 兩欄各半、整頁最寬 1280px）：卡片比看板高時由它決定這一列的高度，看板比較高時（1024px 附近）短片在卡片裡垂直置中。不要給舞台固定的高度，也不要讓它 `flex` 撐高；要讓短片更大就加寬那一欄。看板上的名稱在這個寬度會縮小字級，八格才排得進半頁（`.home-board__brand`）。
- **改動作時怎麼看**：場景可以單獨凍結在任一個時間點——把所有動畫 `pause()` 後設 `currentTime`，再截圖。改完跑 `public-pages.spec.ts`（E2E-PUB-012～014）並重錄首頁的截圖基準。

## 開發工作流程

### 1. 建立分支

分支命名規則: `feature/P{phase}-{module}-{id}-{description}`

### 2. TDD 開發

本專案採用 TDD 開發流程：先寫失敗測試 (RED) → 實作最小程式碼通過 (GREEN) → 重構 (REFACTOR)。
詳細測試方法論與程式碼範例請參考 [testing-guide.md](testing-guide.md)。

### 3. 執行測試

使用 `./mvnw test` 執行所有單元測試。

### 4. 確認覆蓋率

使用 `./mvnw jacoco:report` 產生覆蓋率報告，目標為整體覆蓋率 >= 80%。

### 5. 提交變更

Commit 類型: `feat`, `fix`, `refactor`, `docs`, `test`, `chore`, `perf`, `ci`

---

## 測試規範

### 測試覆蓋率目標

| 層級 | 目標 |
|------|------|
| Service | >= 80% |
| Domain | >= 90% |
| Controller | >= 70% |
| **整體** | **>= 80%** |

### 測試命名規範

測試方法採用 `methodName_scenario_expectedBehavior` 格式命名，例如 `createTrip_withValidInput_shouldReturnCreatedTrip` 或 `createTrip_withNullTitle_shouldThrowValidationException`。

### 測試設定檔

測試使用 H2 記憶體資料庫，設定在 `src/test/resources/application-test.yml`

### Spring Boot 4 的寫法（2026-11-28 起）

升級的來龍去脈在 `openspec/changes/spring-boot-upgrade/design.md`。寫新程式時會碰到的：

| 要做什麼 | 寫法 |
|----------|------|
| 測試裡換掉一個 bean | `@MockitoBean`（`org.springframework.test.context.bean.override.mockito`）。`@MockBean` 已經移除 |
| `@WebMvcTest`、`@AutoConfigureMockMvc` | `org.springframework.boot.webmvc.test.autoconfigure.…` |
| `@DataJpaTest` | `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest`；`TestEntityManager` 在 `org.springframework.boot.jpa.test.autoconfigure` |
| 測試要用到新的技術（例如 WebSocket） | 加那個技術的測試 starter（`spring-boot-starter-<技術>-test`）。沒有「全部都有」的 `spring-boot-starter-test` 了 |
| `@SpringBootTest` 裡要 `MockMvc` | 另外加 `@AutoConfigureMockMvc`（不會自動有） |
| 一個請求輔助方法要同時收一般請求與 multipart 請求 | 參數寫成泛型 `<B extends AbstractMockHttpServletRequestBuilder<B>> B`；multipart 的 builder 不再是 `MockHttpServletRequestBuilder` 的子類別 |
| 讀寫 JSON | Jackson 3：`tools.jackson.databind.{ObjectMapper, JsonNode}`、`tools.jackson.core.JacksonException`（不受檢）。標註仍然是 `com.fasterxml.jackson.annotation.*`。`java.time` 內建，不用註冊模組 |
| 從 `JsonNode` 取值 | 一律用帶預設值的版本：`asString("")`、`asInt(0)`、`asLong(0)`、`asDouble(0)`、`asBoolean(false)`。不帶預設值的版本在型別不對時會丟例外（Jackson 2 是回 0 或空字串） |
| 可以是 null 的參數 | `org.jspecify.annotations.Nullable`（`org.springframework.lang.Nullable` 已棄用） |
| 驗證集合裡的每一個元素 | `List<@Valid Item>`，不是 `@Valid List<Item>` |
| entity 的 `LocalTime` 欄位 | 寫明 `@Column(secondPrecision = 6)`：Hibernate 7 的預設是 0，和資料庫現有的 `time(6)` 不同 |
| 加或改 `application*.yml` 的設定 | 先確認那個 key 在這一版還存在——寫錯或已經搬家的 key 不會報錯，只是沒有作用。`application-prod.yml` 沒有測試會啟動它；會影響行為的設定加進 `ProductionSettingsTest` |

API 的 JSON 規則維持 Jackson 2 的預設（`spring.jackson.use-jackson2-defaults: true`）：請求裡沒帶的 `boolean` 欄位是 `false`。不要拿掉這個設定，除非同時檢查過每一個 `@RequestBody`。

---

## 專案結構

```
src/
├── main/
│   ├── java/com/wego/           # 套件與誰能依賴誰：docs/software-design-document.md 2.3（ArchitectureTest 會檢查）
│   │   ├── WegoApplication.java    # Spring Boot 入口
│   │   ├── controller/
│   │   │   ├── web/                # 頁面控制器、WebExceptionHandler、ErrorPage 與頁面共用的幫手
│   │   │   └── api/                # REST API 控制器、ApiExceptionHandler
│   │   ├── view/                   # 頁面要顯示什麼（*ViewHelper、CategoryLook、RouteText）
│   │   ├── service/                # 業務流程；external/ 是別家的 API
│   │   ├── events/                 # TripChanged、TripArea、TripEventHub
│   │   ├── demo/                   # DemoDataProvider
│   │   ├── migration/              # PaymentBackfill
│   │   ├── domain/                 # 規則（權限、結算、分攤、路線）
│   │   ├── dto/                    # 請求、回應、頁面的表單物件
│   │   ├── repository/             # 資料存取
│   │   ├── entity/                 # JPA 實體與列舉
│   │   ├── security/               # 登入、身分、請求的過濾（ShareViewerFilter、DemoWriteFilter、ApiRateLimitFilter）
│   │   ├── config/                 # 設定類別
│   │   ├── exception/              # 例外
│   │   ├── util/、constant/        # 小工具與常數
│   ├── resources/
│   │   ├── templates/              # Thymeleaf 模板
│   │   ├── static/css/styles.css   # 建置輸出（Tailwind）
│   │   ├── static/js/dist/         # 建置輸出（esbuild）；沒有手寫的腳本
│   │   └── application.yml
│   └── frontend/                   # 前端原始碼：src/tokens.css、src/components/、src/js/；build.mjs
└── test/
    └── java/com/wego/             # 測試類別（套件跟著正式程式；共用的在 testsupport/）
```

---

## 認證系統

### Google OAuth 登入流程

```
使用者 ──▶ /login ──▶ Google OAuth ──▶ /login/oauth2/code/google
                                              │
                                              ▼
                                    CustomOAuth2UserService
                                              │
                              ┌───────────────┼───────────────┐
                              ▼               ▼               ▼
                        新使用者          舊使用者         錯誤
                              │               │               │
                              ▼               ▼               ▼
                         建立 User      更新 User      登入失敗
                              │               │
                              └───────┬───────┘
                                      ▼
                              UserPrincipal 放入 SecurityContext
                                      │
                                      ▼
                              重導向至 /trips
```

### API 端點

| 端點 | 方法 | 說明 |
|------|------|------|
| `/api/auth/me` | GET | 取得目前使用者資訊 |
| `/api/auth/logout` | POST | 登出 (API 版本) |
| `/logout` | GET | 登出 (Web 版本) |

### 使用 @CurrentUser 註解

在 Controller 方法參數中使用 `@CurrentUser UserPrincipal principal` 註解即可取得當前登入使用者的 ID 和 Email。

---

## 核心服務架構

### Service 層級

| Service | 職責 | 依賴 |
|---------|------|------|
| `UserService` | 使用者管理、OAuth 建立/更新 | UserRepository |
| `TripService` | 行程 CRUD、成員管理；刪除整個行程交給 `TripDeletion`，封面交給 `CoverImageService` | TripRepository, TripMemberRepository |
| `InviteLinkService` | 邀請連結建立/接受/管理 | InviteLinkRepository, TripMemberRepository |
| `ActivityService` | 景點 CRUD、排序、拖曳重排 | ActivityRepository, TransportCalculationService |
| `ExpenseService` | 支出記錄、分帳計算 | ExpenseRepository, SettlementService |
| `SettlementService` | 結算＝分攤 − 付款紀錄；記一筆付款、刪一筆付款（含 1 分鐘快取，權限檢查在快取之前） | Balances, DebtSimplifier, PaymentRepository, CacheManager |
| `PaymentBackfill`（`migration/`） | 啟動時把舊的「已付」打勾轉成付款紀錄、替沒有匯率的外幣花費補上匯率（可重跑、`wego.payments.backfill`） | PaymentRepository, ExpenseSplitRepository, ExchangeRateService |
| `TodoService` | 代辦事項管理 | TodoRepository |
| `DocumentService` | 檔案上傳/下載/預覽；回應由 `DocumentResponses` 組（三次查詢）、檔案在儲存空間的路徑是 `Document#storagePath()` | StorageClient, DocumentRepository |
| `TransportCalculationService` | 交通時間/距離計算、批次重算 | GoogleMapsClient, PlaceRepository |
| `GlobalExpenseService` | 跨行程支出統計 | ExpenseRepository, TripMemberRepository |
| `GlobalDocumentService` | 跨行程文件管理 | DocumentRepository, TripMemberRepository |
| `ExchangeRateService` | 匯率查詢與轉換 (8 種貨幣) | ExchangeRateClient, CacheManager |
| `StatisticsService` | 支出統計分析 (分類/趨勢/成員) | ExpenseRepository |
| `WeatherService` | 天氣預報 (5天) | WeatherClient, CacheManager |
| `PlaceService` | 地點查詢與建立 (find-or-create) | PlaceRepository |
| `RouteViewHelper`（`view/`） | 路線頁的顯示邏輯（一天的站、站點細節、最短順序的預覽、天氣） | - (純邏輯) |
| `RouteText`（`view/`） | 站點與交通的文字（「停留 90 分」「步行 6 分，450 m」），總覽與路線頁共用 | - (純邏輯) |
| `ExpenseViewHelper`（`view/`） | 花費頁的顯示邏輯（摘要、依日期分組與小計、一筆花費的細節、表單裡的人） | - (純邏輯) |
| `ExpenseForm`（`dto/request`） | 花費表單送來的欄位：檢查分攤、轉成建立／更新的請求（分攤沒變就不送） | - (純邏輯) |
| `PermissionChecker` | 角色權限檢查 (含請求級 Caffeine 快取) | TripMemberRepository, CacheManager |
| `ChatService` | 助手的問答：權限、頻率限制、輸入清理、呼叫 Gemini；給助手看的行程資料由 `TripContextBuilder` 寫 | GeminiClient, TripRepository, TripContextBuilder |
| `StopService` | 路線頁表單的「加一站／改一站」：先確認能改，再找或建地點、存活動 | ActivityService, PlaceService |
| `MapLookupService` | 地點搜尋、地點細節、兩點路線的查詢與快取 | GoogleMapsClient, CacheManager |
| `RateLimitService` | 應用層限流（Caffeine 滑動視窗） | Caffeine Cache |
| `CustomOAuth2UserService` | OAuth2 使用者處理 | UserRepository |
| `WebExceptionHandler`（`controller/web/`） | Web 錯誤頁面處理；`SignInNeededException`、`TripUnavailableException`、`SentBackException` 的轉向 | - |

### Domain 層級 (核心演算法)

| Domain | 演算法 | 說明 |
|--------|--------|------|
| `RouteOptimizer` | Greedy Nearest Neighbor | 路線優化，O(n^2) 時間複雜度 |
| `DebtSimplifier` | Greedy Debt Settlement | 最小化交易次數的債務簡化 |
| `PermissionChecker` | Role-based | 基於角色的權限檢查 |
| `ExpenseAggregator` | Aggregation | 支出資料聚合與統計 |

### 外部服務整合

| Client | 外部 API | Fallback |
|--------|----------|----------|
| `GoogleMapsClientImpl` | Google Routes API (computeRouteMatrix) | MockGoogleMapsClient (Haversine) |
| `GoogleMapsClientImpl` | Google Places API (New) - searchText/details | MockGoogleMapsClient |
| `OpenWeatherMapClient` | OpenWeatherMap 5-day | MockWeatherClient |
| `SupabaseStorageClient` | Supabase Storage | MockStorageClient |
| `ExchangeRateApiClient` | ExchangeRate-API | MockExchangeRateClient (固定匯率) |
| `GeminiClientImpl` | Gemini API (gemini-helium；用 `GEMINI_MODEL` 換) | MockGeminiClient (固定回覆) |

#### Google Routes API 遷移 (2026-02-02)

專案已從 Distance Matrix API 遷移至 Routes API：

| 特性 | Distance Matrix API (舊) | Routes API (新) |
|------|-------------------------|-----------------|
| Endpoint | `/distanceMatrix/json` | `/distanceMatrix/v2:computeRouteMatrix` |
| 認證 | URL 參數 `key=` | Header `X-Goog-Api-Key` |
| 功能 | 基本距離/時間 | 支援交通偏好、詳細資訊 |
| Fallback | N/A | TRANSIT 至 DRIVING 自動降級 |

環境變數 `GOOGLE_MAPS_USE_ROUTES_API` 設為 `true` 使用新 API（推薦），設為 `false` 則使用舊 Distance Matrix API。

新增 DTO 包括 `TransitPreferences`（交通偏好設定）、`TransitDetails`（轉乘詳細資訊）、`DirectionResult.ApiSource`（區分 API 來源）。

### Transport Mode 系統

交通模式系統支援多種運輸方式，並追蹤計算來源和警告：

**TransportMode 枚舉**:
| 模式 | 說明 | 支援 API 自動計算 |
|------|------|:------------------:|
| `WALKING` | 步行 | Yes |
| `TRANSIT` | 大眾運輸 | Yes |
| `DRIVING` | 開車 | Yes |
| `BICYCLING` | 騎車 | Yes |
| `FLIGHT` | 飛機 | No (手動輸入) |
| `HIGH_SPEED_RAIL` | 高鐵 | No (手動輸入) |
| `NOT_CALCULATED` | 不計算 | N/A |

**TransportSource 枚舉** (計算來源追蹤):
| 來源 | 說明 | Badge 樣式 |
|------|------|------------|
| `GOOGLE_API` | Google Maps 精確路線 | 綠色 |
| `HAVERSINE` | 直線距離估算 | 藍色 |
| `MANUAL` | 使用者手動輸入 | 紫色 |
| `NOT_APPLICABLE` | 不適用 (首個景點) | 灰色 |

**TransportWarning 枚舉** (警告提示):
| 警告 | 觸發條件 | 嚴重度 |
|------|----------|--------|
| `NONE` | 無問題 | - |
| `ESTIMATED_DISTANCE` | 使用 Haversine 估算 | info |
| `UNREALISTIC_WALKING` | 步行超過 5 km | warning |
| `UNREALISTIC_BICYCLING` | 騎車超過 30 km | warning |
| `VERY_LONG_DISTANCE` | 任何模式超過 100 km | warning |
| `NO_ROUTE_AVAILABLE` | Google API 無路線 | warning |

---

---

## CSRF Token 使用方式

### 基本設定

| 項目 | 值 |
|------|---|
| Cookie 名稱 | `XSRF-TOKEN` |
| Header 名稱 | `X-XSRF-TOKEN` |
| Repository | `CookieCsrfTokenRepository` (Spring default for cookie-based) |
| CSRF 豁免 | `/api/health`, `/api/weather/**`, `/api/test/auth/**` |

### 前端 JavaScript 使用方式

CSRF token 由版面寫在 `<meta name="_csrf">`／`<meta name="_csrf_header">`。htmx 的請求由 `htmx-setup.js` 自動帶上；模組自己送請求時用 `lib/csrf.js`：`fetch(url, { method: 'POST', headers: { ...csrfHeaders() } })`。（`static/js/common.js` 與全域的 `WeGo.getCsrfToken()` 在 2026-11-28 移除。）

### 規則

- 所有 `POST`/`PUT`/`DELETE` 請求**必須**附帶 CSRF token
- `GET` 請求**不需要** CSRF token (附帶也不影響，但屬於不必要的開銷)
- HTML form 使用 Thymeleaf `th:action` 會自動附帶 hidden CSRF input

---

## 前後端開發注意事項

### 雙介面並行架構

系統同時提供 Web Form 和 REST API 兩套介面：

| 介面 | Controller 位置 | 參數綁定 | 回傳格式 |
|------|----------------|----------|----------|
| Web Form | `controller/web/*` | `@RequestParam` | HTML (Thymeleaf) |
| REST API | `controller/api/*` | `@RequestBody` (JSON) | JSON (`ApiResponse`) |

> 新增 API endpoint 時，需考慮是否同時需要前端呼叫，或僅作為 API-only (供未來 mobile/SPA 使用)。
> 詳細前後端 API 對照表請參考 [testing-guide.md](./testing-guide.md) Part 3。

### API 路徑模式不一致

Activity/Expense 的 CRUD 路徑存在不一致：

| 操作 | 路徑模式 | 範例 |
|------|----------|------|
| 建立/列表 | `/api/trips/{tripId}/[resource]` | `POST /api/trips/{id}/activities` |
| 更新/刪除 | `/api/[resource]/{resourceId}` | `PUT /api/activities/{id}` |

這是有意的設計 (update/delete 透過 resourceId 即可唯一識別)，但開發新端點時請保持一致。

### 認證方式

| 介面 | 識別使用者方式 | 取得方式 |
|------|---------------|----------|
| Web Controller | `@CurrentUser UserPrincipal` | `principal.getUser()` (零 DB 查詢) |
| API Controller | `sub` attribute | `UUID.fromString(principal.getAttribute("sub"))` |

> **注意**: Web Controller 已於 2026-02-12 從 `@AuthenticationPrincipal OAuth2User` + `getUserByEmail()` 遷移至 `@CurrentUser UserPrincipal` + `principal.getUser()`，消除每次 Web 請求的額外 DB 查詢。

---

## 新增功能指南

### 全域概覽頁面

新增了跨行程的全域概覽功能：

| 頁面 | 路由 | Controller | 說明 |
|------|------|------------|------|
| 支出總覽 | `/expenses` | `GlobalExpenseController` | 所有行程的支出統計、待結算清單 |
| 文件總覽 | `/documents` | `GlobalDocumentController` | 所有行程的文件搜尋、篩選 |
| 個人檔案 | `/profile` | `ProfileController` | 使用者資料、統計、暱稱編輯 |

### 統一錯誤處理

專案使用雙層錯誤處理架構：

| Handler | 範圍 | 回傳格式 |
|---------|------|----------|
| `ApiExceptionHandler`（`controller/api/`） | API Controllers | JSON (ApiResponse) |
| `WebExceptionHandler` | Web Controllers | HTML (error/error.html) |

錯誤頁只有一份模板（`error/error.html`），兩條路都會到這裡：web controller 丟出的例外（`WebExceptionHandler`），以及其他所有錯誤（不存在的網址、filter 設的狀態碼；`ErrorController`）。頁面上的字由 `controller/web/ErrorPage` 依狀態碼決定：

- 說發生什麼事、下一步是什麼。**例外的訊息、錯誤代碼、時間都不顯示**，只寫進 log。
- 「再試一次」是連到原本那個網址的連結，只在伺服器這邊出錯（5xx）、原本是 GET、而且路徑確定是本站的路徑時出現。頁面沒有腳本，也沒有 `location.reload()`。
- 401 的下一步是登入，其他是「回到我的行程」。
- 規則擋下來的動作（`BusinessException`、`ValidationException`）正常由 controller 接住、在原地說明原因；漏到這裡的用 `ErrorPage.refused()`。
- 新增一種狀態的說法：改 `ErrorPage.of`，並在 `ErrorPageTest` 補一列。
- 這一頁在沒有 CSRF token 的請求上也要能顯示（請求在進到 security filter 之前就失敗時沒有 token），所以 `fragments/head.html` 的兩個 `<meta>` 有條件。

### Activity 拖曳重排

路線頁一次顯示一天，這一天的站可以重新排序：
- 元件是 `<wego-sortable>`（包住打包進 `app.js` 的 SortableJS）：拖曳把手、點把手後的上移／下移、把手上的 ↑ ↓
- `js/pages/route.js` 聽 `wego-sortable:change`，把整天的順序送到 `POST /trips/{id}/activities/reorder`（`day`、`ids`）；連續移動會合併成一次請求
- 清單不置換（正在用的把手不會失去焦點）；存檔後只把每一站到下一站的交通換成伺服器算好的
- 存不進去：還原成伺服器有的順序並通知
- 換到另一天不靠拖曳：在編輯的抽屜裡改「哪一天」
- Viewer 與 demo 沒有把手

### 批次重算交通時間

提供一鍵重新計算所有景點的交通資訊（路線頁「重新計算交通」，先問再做）：
- 同步執行，回這一天的片段與結果的訊息；等待時按鈕是載入狀態
- Google Maps API Rate Limiting (100ms 間隔)
- 超過限額自動降級為 Haversine 估算
- 返回詳細統計 (API 成功數、估算數、跳過數)

### 深色模式

支援深色模式切換：
- 預設是淺色。**切換的入口目前收起來了**（2026-12-10：「我的」的「外觀」區塊在 `templates/profile/index.html` 裡包在註解中），暗色主題本身與 `js/lib/theme.js` 都還在；重新開放時把區塊從註解拿出來、把 `e2e/tests/dark-mode.spec.ts` 的 `CHOICE_OFFERED` 改回 `true`
- 開放時在「我的」選擇：淺色、深色、跟著裝置（`js/lib/theme.js`；選擇只記在這個瀏覽器）
- 選「跟著裝置」時照裝置的偏好設定，裝置切換時頁面跟著變。E2E 要測暗色時在 `localStorage` 寫 `theme = dark`，只模擬裝置的 `colorScheme` 不會變暗
- FOUC (Flash of Unstyled Content) 防護
- 圖表是伺服器輸出的 SVG，顏色跟著主題的 token
- localStorage 記住使用者偏好

**技術實作**:
- Tailwind CSS 的 `dark:` 變體跟著 `<html>` 的 `.dark` class（`input.css` 的 `@custom-variant dark`）
- `head` 內嵌同步腳本避免閃爍

### 安全強化 (Phase 4)

Phase 4 完成的安全修復：

| 類別 | 修復項目 |
|------|----------|
| 認證 | API Controllers 認證檢查 |
| 授權 | IDOR 跨行程資料洩漏防護 |
| XSS | DOM XSS (innerHTML) 修復 |
| 驗證 | 分帳金額/百分比驗證 |
| Rate Limiting | Caffeine cache 防止記憶體耗盡 |
| 資料清理 | 刪除行程時級聯刪除相關資料 |
| Prompt Injection | 結構分離 — 行程資料移至 user message，sanitizeField 清理 |
| AI 回覆截斷 | maxOutputTokens (1500) + 5000 字安全截斷 |
| Circuit Breaker | Gemini API 連續 3 次失敗斷路，5 分鐘冷卻 |
| Unicode 繞過 | 零寬度字元清理 + 2KB byte 驗證 |
| OOM 防護 | RateLimitService ConcurrentHashMap → Caffeine |

### E2E 測試架構

Playwright E2E 測試覆蓋以下流程：

| 測試檔 | 測試數 | 覆蓋範圍 |
|--------|:------:|----------|
| `auth.spec.ts` | 26 | 登入/登出、OAuth Mock |
| `trip.spec.ts` | 18 | 行程 CRUD、邀請連結 |
| `activity.spec.ts` | 18 | 景點管理、拖曳重排 |
| `expense.spec.ts` | 12 | 支出記錄、分帳、統計 |
| `document.spec.ts` | 15 | 文件上傳、搜尋 |
| `todo.spec.ts` | 14 | 代辦事項管理 |
| `dark-mode.spec.ts` | 28 | 深色模式切換、持久化 |
| `member.spec.ts` | 8 | 成員管理、角色變更 |
| `settlement.spec.ts` | 10 | 結算流程：誰付給誰、標記已付（記下畫面上的金額）、改回未付、頁面過期時不記錄 |
| `profile.spec.ts` | 5 | 個人檔案編輯 |
| `chat.spec.ts` | TBD | AI 聊天功能 |
| `personal-expense.spec.ts` | TBD | 個人記帳功能 |
| **總計** | **TBD** | 12 個 spec 檔案 |

---

## 相關文件

| 文件 | 說明 |
|------|------|
| [testing-guide.md](./testing-guide.md) | 測試指南（TDD + 測試案例 + API 端點參考） |
| [setup-guide.md](./setup-guide.md) | 環境設定與 API Key 設定指南 |
| [RUNBOOK.md](./RUNBOOK.md) | 部署與維運手冊 |
| [software-design-document.md](./software-design-document.md) | 軟體設計文件 |
| [quality-review-report.md](./quality-review-report.md) | 品質審查報告 |
| [ui-design-guide.md](./ui-design-guide.md) | UI 設計指南 v3（重構的目標規格） |
| [design-system/wego-ui-kit.html](./design-system/wego-ui-kit.html) | 介面重構提案頁（用瀏覽器開啟） |
| [../openspec/changes/ui-refactor/tasks.md](../openspec/changes/ui-refactor/tasks.md) | 介面重構 checklist |
