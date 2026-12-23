# Plan Pin 維運手冊 (Runbook)

> 最後更新: 2026-02-20 | 部署平台: Railway
>
> **變更日誌**:
> - 2026-02-20: 前端品質 + 效能改善 — SortableJS 遷移、Settlement 快取、個人記帳功能、測試統計更新 (1152 tests / 12 E2E specs)
> - 2026-02-13: AI 聊天機器人維運 — Gemini API、Circuit Breaker、Rate Limiting
> - 2026-02-12: 文件格式更新 — 移除程式碼區塊、更新測試統計
> - 2026-02-04: Phase 4 完成 - 新增深色模式、E2E 測試、安全強化、無障礙支援
> - 2026-02-03: Phase 3 完成 - 新增匯率 API、統計功能問題排查
> - 2026-02-02: 遷移至 Google Routes API、新增 API 問題排查、部署流程暫停
> - 2026-02-01: 新增 Transport Mode 系統、統一錯誤處理、全域概覽頁面
> - 2026-01-28: 初始版本

## 部署架構

部署流程為 GitHub (main branch) 推送觸發 Railway 建置，Railway 連線至 Supabase (PostgreSQL) 資料庫。Railway 用專案的 `Dockerfile` 建置（`railway.toml`）：映像檔是 Java 17，前端用提交進版控的建置輸出，不在映像檔裡跑 Node；健康檢查是 `/api/health`。資料表不會自動建立或修改（`ddl-auto: validate`）。

---

## 部署流程

### 自動部署

> **注意**: 部署不是 GitHub Actions 做的。`.github/workflows/deploy.yml` 是停用的（`if: false`）；正式站由 Railway 連著 GitHub 的 `main` 建置部署。

推送到 `main` 之後，CI（build、E2E、docker）全過 Railway 才會建置部署，失敗就不部署，所以 push 到 `main` 就是上線。下面是停用的 `deploy.yml` 裡的步驟，留作參考：

1. Checkout code
2. Setup JDK 17 + Node.js 20
3. Install frontend dependencies
4. Build Tailwind CSS
5. Build JAR（執行 `./mvnw clean package -DskipTests`）
6. Deploy to Railway（目前暫停）

### 手動部署

1. 執行 `railway login` 登入 Railway CLI
2. 執行 `railway up` 部署至 Railway

Railway 收到原始碼之後用 `Dockerfile` 在它那邊建置（`railway.toml`），本機不用先建 JAR。部署前先確認「這一次上線」的第 2～4 步。

---

## 這一次上線（介面重構＋付款紀錄＋Spring Boot 4.1）

`ui-refactor` 分支從 2026-11-18 到 11-28 的全部提交一次上線：每一頁的新介面、助手串流、即時更新、離線可讀、桌機雙欄、地圖、付款紀錄（新資料表）、Spring Boot 3.2.2 → 4.1.3。照這個順序做，每一步旁邊是它出問題時看哪裡。

| 步驟 | 做什麼 | 出問題時 |
|------|--------|----------|
| 1 | push 分支、開 PR。等 GitHub Actions 的工作：`build`（Java 與 JS 測試、建置輸出是不是最新）、`e2e`（Chromium 上全部的 spec，含無障礙；分成 `a11y-1`、`a11y-2`、`rest-1`～`rest-3` 五份同時跑）、`docker`（`docker build .`） | `e2e` 與 `docker` 在開發的機器上沒有跑過（沒有 Docker；E2E 是在本機跑五個引擎，不是在 runner 上）。`e2e` 失敗先下載失敗那一份的 `e2e-report-<名稱>`；`docker` 失敗看是哪一行 `RUN` |
| 2 | 備份正式資料庫（「資料庫維運」） | — |
| 3 | 在 Supabase 的 SQL Editor 執行 `openspec/changes/payment-records/payments.sql`。只有新增一張表與一個索引，舊版本的程式不受影響，可以提早做、可以重複執行。**已在 2026-12-02 執行**。版本裡有分享連結（2026-12-08 起）時，再執行 `docs/sql/share_links.sql`（同樣只有新增、可以重複執行；**已在 2026-12-08 執行**） | 沒做就部署：啟動失敗，`Schema validation: missing table [payments]`（第 23 項）或 `missing table [share_links]`（第 25 項） |
| 4 | Railway 的服務設定裡如果填了 Start Command，清掉（「JVM 參數」）。確認 Variables 裡原有的變數都還在；這次**沒有新增必填的變數** | 容器一啟動就結束（第 24 項） |
| 5 | 合併、部署。照平常的方式：Railway 連著 GitHub 的話，合併到 `main` 就會自動建置；否則用 `railway up`。`.github/workflows/deploy.yml` 是停用的（`if: false`），不會替你部署 | 健康檢查 `/api/health` 300 秒內沒有回應，Railway 會把這次部署標成失敗、留著上一版 |
| 6 | 看啟動 log（第 24 項的表）：版本是 4.1.3、沒有 `Schema validation`、`Started WegoApplication`。有舊的「已付」標記時會有一行 `Payment backfill: …`（第 23 項） | 第 24 項、第 23 項 |
| 7 | 用瀏覽器確認（下表） | 各項旁邊 |
| 8 | 實機驗收：`openspec/changes/ui-refactor/tasks.md` 的「驗收步驟」（iOS Safari、桌機 Safari 與 Firefox、VoiceOver） | 發現的問題記下來，修完補測試 |
| 9 | 觀察一週 | — |

上線後用瀏覽器確認的（開發時驗證不了的，都是「經過 Railway 的代理之後」的行為）：

| 確認什麼 | 怎麼看 | 不對時 |
|----------|--------|--------|
| 登入 | 用 Google 登入後到 `/trips`；隔天再開仍然是登入的（登入的 session 保留 7 天） | 第 3 項；逾時看 `wego.session.signed-in-timeout` |
| 沒登入時的網址 | `/trips` 被帶去登入、登入後回到 `/trips`；隨便打一個不存在的網址是 404 頁，不是登入頁 | 轉向的網址不是 https 或不是對外的網域：第 24 項 |
| 助手的回覆一段一段出現 | 在行程裡問一個問題 | 等很久才整段出現＝代理在緩衝，或真的 Gemini 的串流格式和假的不同：第 19 項；可以先關 `WEGO_FEATURE_ASSISTANT_STREAMING` |
| 即時更新 | 兩個裝置開同一個行程的待辦頁，一邊新增，另一邊幾秒內出現 | 第 21 項；可以先關 `WEGO_FEATURE_LIVE_UPDATES` |
| 離線可讀 | 手機開過行程的幾頁之後開飛航模式，再開同一頁：看得到，上方寫「離線中」 | 第 22 項；可以先關 `WEGO_FEATURE_OFFLINE` |
| 地圖 | 路線頁有站點的那一天，地圖有圖磚（開放街圖） | 只有站點與連線、沒有底圖：圖磚被擋或太慢，功能不受影響；第 20 項 |
| 結算的舊資料 | 找一個上線前標過「已付」的行程：結算頁「已經付清的」有對應的紀錄，「要付的」和上線前相同 | 第 23 項 |
| 壓縮 | `curl -sI -H 'Accept-Encoding: gzip' https://<網域>/js/dist/app-….js` 有 `Content-Encoding: gzip` | 第 24 項 |

出問題時的三種退路，由小到大：

1. **關掉一個功能**（即時更新、離線、助手串流）：Railway 的 Variables，不用重新部署（「功能開關」）。
2. **退回上一個部署**：Railway 的 Rollback。`payments`、`share_links` 表留著沒關係（舊版本不認得它們，`validate` 不在意多出來的表）；啟動時已經轉換掉的「已付」標記不會自己回來，要連資料一起退就從備份還原 `expense_splits`（第 23 項）。
3. **只退 Spring Boot 的升級**：升級是分支上獨立的幾個提交（`chore(deps): 重構收尾批 10 之一／之二`），可以單獨 revert；退到「之一」（3.5.16）或升級前（3.2.2）都是通過完整驗證的狀態。只退「之二」時，`application-prod.yml` 壓縮清單裡的 `text/javascript` 要留著（3.5.16 就需要它）。

---

## 本地開發環境

### 環境變數自動載入

專案使用 `spring-dotenv` 自動載入 `.env` 檔案。設定步驟如下：

1. 複製範本檔案 `.env.example` 為 `.env`
2. 依照 `.env.example` 中的說明填入實際值
3. 執行 `./mvnw spring-boot:run` 啟動應用程式，`.env` 會自動載入

> **注意**: Railway 部署時直接設定環境變數，不使用 .env 檔案。

---

## 環境變數設定 (Railway)

> 完整環境變數設定請參考 [setup-guide.md](setup-guide.md#part-1-外部-api-設定)
> Railway 部署時需在 Variables 頁面設定所有必要環境變數。

### 功能開關：不重新部署就關掉一項功能

三個功能各有一個開關，預設都開。出問題時在 Railway 的 Variables 把對應的變數設成 `false`（Railway 會自動重啟），其他功能不受影響：

| 變數 | 關掉之後 |
|------|----------|
| `WEGO_FEATURE_LIVE_UPDATES` | 別人的修改不會自動出現，要重新整理頁面 |
| `WEGO_FEATURE_OFFLINE` | 沒有網路時開不了行程頁；已經存在使用者裝置上的內容，在那台裝置下一次連線開啟頁面時清掉（見第 22 項） |
| `WEGO_FEATURE_ASSISTANT_STREAMING` | 助手的回覆等整段寫完才顯示 |

確認有沒有生效：開任何一頁看原始碼裡的 `<meta name="wego-features" content="…">`，列出來的是開著的功能。

### GitHub Secrets (CI/CD)

| Secret | 說明 |
|--------|------|
| `RAILWAY_TOKEN` | Railway API Token (用於自動部署) |

---

## 監控與健康檢查

### 健康檢查端點

對 `https://your-app.railway.app/api/health` 發送 GET 請求，預期回傳 JSON 包含 `success: true`、`application: "Plan Pin"`、`status: "healthy"` 及時間戳。

### Railway 監控

1. 進入 Railway Dashboard
2. 選擇 wego 服務
3. 檢視 Deployments / Logs / Metrics

### 日誌查看

透過 `railway logs` 指令查看即時日誌，或在 Railway Dashboard 的 Logs 頁面檢視。

---

## 常見問題與修復

### 1. 資料庫連線失敗

**症狀**: `FATAL: Tenant or user not found` 或 `Connection refused`

**原因**: 連線字串格式錯誤

**修復**: 開發環境使用 Direct Connection 格式，DATABASE_URL 設為 `jdbc:postgresql://db.[project-ref].supabase.co:5432/postgres`，DATABASE_USERNAME 設為 `postgres`。生產環境使用 Pooler Mode（IPv4/IPv6 相容），DATABASE_URL 設為 `jdbc:postgresql://aws-0-[region].pooler.supabase.com:6543/postgres`，DATABASE_USERNAME 設為 `postgres.[project-ref]`。

### 2. Port 8080 被佔用

**症狀**: `Port 8080 was already in use`

**修復**: 執行 `lsof -ti:8080 | xargs kill -9` 終止佔用程序，或透過設定 `PORT=8081` 環境變數後執行 `./mvnw spring-boot:run` 使用其他埠號。

### 3. OAuth 登入失敗

**症狀**: Google 登入後重導向錯誤

**檢查**:
1. 進入 Google Cloud Console 的 OAuth 2.0 Client IDs 設定
2. 確認 Authorized redirect URIs 包含開發環境 `http://localhost:8080/login/oauth2/code/google` 及生產環境 `https://your-app.railway.app/login/oauth2/code/google`

**症狀**: `Error 400: redirect_uri_mismatch`

**修復**: Authorized redirect URI 必須完全符合，包括協定和路徑

**症狀**: `Access blocked: This app's request is invalid`

**修復**: OAuth consent screen 需完成設定，並在 Test users 加入測試用的 Gmail 帳號

### 3a. 使用者建立失敗

**症狀**: OAuth 登入成功但 redirect 到錯誤頁面

**原因**: Google 未回傳 email (罕見)

**檢查**: 確認 application.yml 中的 OAuth scope 設定包含 `email` 和 `profile` 兩個範圍。

### 4. Tailwind CSS 未載入

**症狀**: 頁面無樣式

**修復**: 進入 `src/main/frontend` 目錄，依序執行 `npm install` 和 `npm run build`，確認 `src/main/resources/static/css/styles.css` 有更新。

### 5. 測試覆蓋率不足

**症狀**: CI 警告覆蓋率低於 80%

**檢查**: 執行 `./mvnw jacoco:report` 產生報告，再以瀏覽器開啟 `target/site/jacoco/index.html` 檢視。目前專案有 1152 個單元測試 (86 個測試檔案) 和 12 個 E2E spec。

### 6. 天氣 API 失敗

**症狀**: 天氣卡片顯示「載入中...」或「無法取得天氣資料」

**可能原因**:
- OpenWeatherMap API Key 未設定或無效
- 日期超過 5 天預報範圍
- 座標無效

**修復**:
1. 確認 `OPENWEATHERMAP_API_KEY` 已正確設定
2. 確認 `OPENWEATHERMAP_ENABLED=true`
3. 若 API 配額用盡，系統會自動 fallback 到 MockWeatherClient
4. 可透過 `railway logs` 搜尋 weather 相關訊息排查問題

### 7. CSP 阻擋資源載入

**症狀**: Console 顯示 `violates the following Content Security Policy directive`

**檢查位置**: `SecurityConfig.CONTENT_SECURITY_POLICY`（每一行為什麼這樣設，寫在它的註解裡；`ContentSecurityPolicyTest` 會擋下任何多出來的來源）

CSP 只能收緊，不能放寬。出現違規時改的是頁面：

| 被擋下的東西 | CSP 指令 | 解決方法 |
|--------------|----------|----------|
| 模板裡的 `<script>`、`onclick=` | script-src `'self'` | 寫成 `src/main/frontend/src/js/` 的模組 |
| 模板裡的 `<style>` | style-src | 寫進 `src/main/frontend/src/components/` |
| 其他網域的腳本或樣式（CDN） | script-src／style-src | 用 npm 安裝後打包；樣式表只允許 Google Fonts |
| 腳本向其他網域送請求 | connect-src `'self'` | 由後端代為呼叫 |

允許的例外只有：`style` 屬性（進度條用它帶入比例）、任何 https 的圖片、Google Fonts 的樣式表與字型檔、Supabase 的 PDF 預覽（iframe）。E2E 的每個測試都監聽違規（`e2e/fixtures/test.ts`），有就失敗。

### 8. 圖片上傳失敗

**症狀**: 封面圖片上傳後無反應或錯誤

**可能原因**:
1. Supabase 使用了錯誤的 Key (anon key 而非 service_role key)
2. Storage bucket 未建立
3. 檔案大小超過限制 (10MB)

**修復**:
1. 確認使用 `service_role` key (JWT 格式，以 `eyJ` 開頭)
2. 在 Supabase Dashboard 建立 `trip-covers` bucket
3. 設定 bucket 為 public 或配置適當的 RLS
4. 可透過對 `$SUPABASE_URL/storage/v1/bucket` 發送帶 Authorization header 的 GET 請求驗證 Supabase 連線

### 9. 路線優化無效果

**症狀**: 點擊「智慧排序」後順序未改變

**可能原因**:
- 活動少於 3 個 (無需優化)
- 活動沒有地點座標
- 原本順序已是最佳

**注意**:
- RouteOptimizer 使用 Greedy Nearest Neighbor 演算法
- 若活動超過 15 個會顯示警告
- 第一個活動的位置會被保留為起點
- 可透過 `railway logs` 搜尋 RouteOptimizer 相關訊息排查問題

### 10. 批次重算交通時間問題

**症狀**: 重算功能無反應或顯示錯誤

**可能原因**:
- Google Maps API 配額用盡
- 網路連線問題
- 景點缺少座標

**Rate Limiting 機制**:
- API 呼叫間隔: 100ms
- 預設最大呼叫次數: 無限制 (可透過參數設定)
- 超過限額自動切換 Haversine 估算

**回傳統計說明**:
| 欄位 | 說明 |
|------|------|
| `apiSuccessCount` | Google API 成功呼叫次數 |
| `fallbackCount` | 降級為 Haversine 估算次數 |
| `skippedCount` | 跳過的景點 (首個景點、NOT_CALCULATED 模式) |
| `manualCount` | 保留手動輸入的景點 (FLIGHT/HIGH_SPEED_RAIL) |

### 11. Transport Source Badge 不顯示

**症狀**: 交通資訊顯示但沒有來源 Badge (精確/估算/手動)

**原因**: 舊資料可能沒有 `transportSource` 欄位值

**修復**:
1. 執行批次重算功能更新所有景點
2. 或手動編輯景點觸發重新計算

Thymeleaf 模板中透過判斷 `activity.transportSource` 是否非 null 來決定是否顯示 Badge，並使用對應的 `badgeClass` 和 `displayName` 屬性渲染樣式與文字。

### 12. 全域概覽頁面無資料

**症狀**: `/expenses` 或 `/documents` 頁面顯示空白

**可能原因**:
- 使用者尚未加入任何行程
- 行程中沒有支出/文件
- 權限問題 (非成員無法查看)

**注意**: 全域概覽只顯示使用者有權限存取的行程資料。可透過 `railway logs` 搜尋 GlobalExpenseService 或 GlobalDocumentService 相關訊息排查。

### 13. 錯誤頁面顯示不正確

**症狀**: 錯誤發生時顯示白屏或預設錯誤頁面

**可能原因**:
- `WebExceptionHandler` 未正確載入
- 錯誤模板不存在
- CSP 阻擋樣式載入

**檢查**:
1. 確認 `error/error.html` 存在於 templates 目錄
2. 確認 `WebExceptionHandler` 標註 `@Order(1)`
3. 確認 CSS 檔案正確部署

錯誤模板位於 `src/main/resources/templates/error/` 目錄下，包含統一錯誤頁面 `error.html` (動態內容) 以及備用的 `403.html`、`404.html`、`500.html` 頁面。

### 14. 拖曳重排無法儲存

**症狀**: 拖曳景點後刷新頁面順序恢復原狀

**可能原因**:
- JavaScript 錯誤
- API 呼叫失敗
- 權限不足 (Viewer 角色)

**把手沒有反應（不能拖、點了沒有上移下移）**: 排序的程式是另一個檔案（`/js/dist/sortable-<雜湊>.js`），頁面上有清單時才下載。在 Network Tab 看這個檔案有沒有載到；`<wego-sortable>` 上有 `data-ready` 才表示它載好了。行程表單的日曆（`date-range-<雜湊>.js`）同理，載不到時顯示的是兩個原生的日期欄位。

**權限需求**: 需要 OWNER 或 EDITOR 角色才能重排景點。可透過瀏覽器 Console 和 Network Tab 檢查前端錯誤，並透過 `railway logs` 搜尋 reorder 相關訊息排查後端問題。

### 15. 匯率 API 失敗

**症狀**: 支出頁面匯率顯示錯誤或無法轉換

**可能原因**:
- ExchangeRate API Key 未設定
- API 配額用盡
- 不支援的貨幣代碼

**修復**:
1. 確認 `EXCHANGERATE_API_KEY` 已設定
2. 確認 `EXCHANGERATE_ENABLED=true`
3. 若 API 配額用盡，系統會 fallback 到 MockExchangeRateClient (固定匯率)

**支援貨幣**: TWD, USD, JPY, EUR, GBP, CNY, KRW, HKD

### 16. 深色模式問題

**症狀**: 切換深色模式後頁面閃爍 (FOUC)

**可能原因**:
- `/js/dist/first-paint.js` 沒有載入（它在 `<head>` 裡、沒有 `defer`，負責在第一次畫出來之前套用主題）
- localStorage 被清除

**修復**:
1. 確認 `fragments/head.html` 載入 `first-paint.js`，而且回應是 200
2. 清除 localStorage 後重新選擇主題

CSP 的 `script-src` 是 `'self'`，沒有 `'unsafe-inline'`：不要為了這個問題把行內腳本加回來。

**症狀**: 圖表顏色未隨主題變化

**修復**: 圖表（花費的統計、個人花費、行程總覽）是伺服器輸出的 SVG，顏色來自 CSS 的 token（`components/expense.css`、`tokens.css`），不需要腳本。顏色不對時檢查 `<html>` 的 `dark` class 與 `styles.css` 是否是最新的建置。

深色模式偏好儲存於 localStorage 的 `theme` 鍵，值為 `dark` 或 `system`（跟著裝置）；沒有這個鍵（或值是 `light`）就是淺色，淺色是預設。

2026-12-10 起「我的」上不顯示外觀的切換（入口收起來了，暗色主題還在）。有人回報「頁面是深色的、找不到地方切回來」：他之前在這個瀏覽器選過深色。請他在瀏覽器的 console 執行 `localStorage.removeItem('theme')` 後重新整理，或清除這個網站的資料。

### 17. E2E 測試失敗

**症狀**: Playwright 測試無法通過

**可能原因**:
- 應用程式未啟動
- OAuth Mock 未正確設定
- 瀏覽器驅動過期

**檢查**: 確認應用程式在 `http://localhost:8080/api/health` 可存取，並執行 `npx playwright install` 更新瀏覽器驅動。

**修復步驟**:
1. 進入 `e2e` 目錄執行 `npm install`
2. 執行 `npx playwright install chromium` 安裝瀏覽器
3. 執行 `npx playwright test --debug` 以除錯模式執行測試

**OAuth Mock 機制**:
- E2E 測試使用 `/api/test/auth/login` 端點進行模擬登入
- 需在 `application-test.yml` 啟用測試 profile
- 測試用戶: `testuser@wego.test`

### 19. AI 聊天回覆失敗

**症狀**: 助手顯示「助手現在沒辦法回答，等一下再試。」「等太久了，助手沒有回應。」，或回覆寫到一半停住、下面出現「回覆到一半就斷了，上面不是完整的回答。」

**可能原因**:
- Gemini API Key 未設定或無效
- API 配額用盡
- Circuit Breaker 已開啟（連續 3 次失敗；使用者中途關掉面板不算）
- 使用者 Rate Limited（每分鐘 5 次，回 429，畫面是「問得太快了」）
- 同時在串流的回覆到了上限（8 個，範例行程 3 個），多的立刻回 503

**修復**:
1. 確認 `GEMINI_API_KEY` 已設定且有效
2. 確認 `GEMINI_ENABLED=true`（`false` 時用的是 `MockGeminiClient`，回覆是固定的示範內容）
3. 模型是 `GEMINI_MODEL`（沒設時是 `gemini-helium`，2026-12-23 從 `gemini-4-hydrogen` 換過來：價格相同，同樣的思考等級下輸出的 token 較少；新模型有問題時把這個變數設成 `gemini-4-hydrogen` 重啟就退回去）。看換了之後的用量：log 的 `Gemini usage:` 那一行，`thoughts` 是思考用掉的 token，和回覆共用 `GEMINI_MAX_OUTPUT_TOKENS`。模型被下架或改名時回覆會整個失敗：到 Google 的 deprecations 頁面查替代的模型，改這個變數後重啟，不用改程式。Railway 上如果設了 `GEMINI_MODEL`（例如還留著舊的 `gemini-2.5-flash` 或 `gemini-4-hydrogen`），要拿掉或改掉，否則預設值不會生效
4. Google 搜尋（`GEMINI_SEARCH_GROUNDING=true`）在 Gemini 3 以後的模型只有付費帳號能用：金鑰是免費額度時把它設成 `false`
5. 透過 `railway logs` 搜尋 `circuit breaker` 確認斷路器狀態
6. 若斷路器開啟，等待 5 分鐘冷卻後自動恢復

**只有串流有問題時**（整段回覆最後一次出現、或常常寫到一半就斷）:
1. 用瀏覽器的開發者工具看 `…/chat/stream` 這個請求：回應應該是 `text/event-stream`，內容隨時間一段一段增加。如果等很久之後一次全部出現，是中間的代理把回應緩衝起來了
2. 把 `WEGO_FEATURE_ASSISTANT_STREAMING` 設成 `false`（見上面的「功能開關」）：頁面改問一次回覆的端點，功能照常，只是回覆等寫完才出現
3. 一段回覆最長 120 秒；兩段之間 30 秒沒有內容，伺服器就當成 Gemini 逾時

### 20. 路線頁的地圖

地圖用 Leaflet 加 OpenStreetMap 的圖磚（`tile.openstreetmap.org`），不用金鑰、不經過我們的伺服器：使用者的瀏覽器直接向 OpenStreetMap 要圖。

| 症狀 | 原因與處理 |
|------|------------|
| 地圖是一片底色，站與線都在，下方寫「底圖載入不了」 | 圖磚要不到：使用者的網路擋了那個網域，或 OpenStreetMap 那邊有狀況或拒絕（它的[使用規範](https://operations.osmfoundation.org/policies/tiles/)不保證可用，流量大會被擋）。站的位置仍然正確，功能不受影響。持續發生就換圖磚來源：改 `src/main/frontend/src/js/map.entry.js` 的 `TILES` 與出處文字，`npm run build` 後部署 |
| 地圖的位置寫「地圖載入不了」，有「再試一次」 | `/js/dist/map-<雜湊>.js` 下載失敗。確認這個檔案在部署的版本裡（`static/js/dist/map.js`）、回的是 200 |
| 縮放鈕變回白底的小按鈕 | Leaflet 的樣式沒有進到 `components.vendor` 這一層（`map.entry.js` 的 `adoptStyles`） |
| 站都擠在同一點、或在海上 | 那些地點的座標是錯的（資料問題），不是地圖的問題。沒有座標的地點（0, 0）不會畫，會列在地圖下方 |

CSP 不需要為地圖放寬：圖磚走既有的 `img-src https:`，腳本與樣式都是本站的檔案。

### 21. 別人的修改沒有自己出現（即時更新）

行程的頁面開著時會連到 `GET /trips/{id}/events`（SSE，一直開著的回應）。伺服器只說「哪一區被改了」，頁面再用自己的網址加 `X-WeGo-Refresh` 標頭把那一區取回來。只支援一個執行個體（事件在記憶體裡分送，見 ADR-008）。

| 症狀 | 原因與處理 |
|------|------------|
| 完全不會更新，瀏覽器的 Network 裡沒有 `events` 這個請求 | 功能關著（`WEGO_FEATURE_LIVE_UPDATES=false`），或頁面的 `<meta name="wego-live">` 沒有輸出。打開就會連 |
| 有 `events` 請求，但別人改了之後要等很久、或一次冒出好幾筆 | 代理把回應緩衝住了。回應已經帶 `X-Accel-Buffering: no` 與 `Cache-Control: no-store`；確認 Railway 沒有對 `text/event-stream` 做壓縮或緩衝 |
| `events` 每隔不到一分鐘就斷線重連 | 代理的閒置逾時比心跳（25 秒）短。調短 `TripEventHub.BEAT_SECONDS` 後部署。正常情況是 10 分鐘結束一次、3～7 秒後自動重連 |
| `events` 回 204 | 這個人已經有 4 個頁面在聽（上限）。關掉幾個分頁；分頁到背景 60 秒後會自己斷線 |
| `events` 回 404 | 不是這個行程的成員，或功能關著 |
| 開了第二個執行個體之後，有些人收不到 | 預期中的限制：事件只送給連在同一個執行個體上的頁面。回到一個執行個體，或依 ADR-008 換成跨執行個體的通知 |
| 記錄裡出現 `A change of trip … was not passed on: the sender is full` | 送事件的佇列滿了（200）。那一次通知被丟掉，頁面下次連上時會補抓，不影響資料。持續出現代表有連線寫不出去又沒有斷，重啟可以清掉 |

出問題時最快的處理是關掉功能：`WEGO_FEATURE_LIVE_UPDATES=false` 後重啟。頁面變回「載入時的內容」，其他功能不受影響；service 照樣發事件，只是沒有人聽。

上線後確認一次：兩個瀏覽器登入兩個帳號、開同一個行程的待辦頁，一邊新增，另一邊應該在一兩秒內出現並跳出「…剛改了待辦」。

### 22. 離線可讀（service worker）

登入的頁面會註冊 `/sw.js`。它把開過的行程頁（伺服器回應帶 `X-WeGo-Offline` 的）與網站自己的 CSS、JS 存在使用者的瀏覽器裡，連不上伺服器時拿出來顯示（ADR-009）。有連線時頁面一律來自伺服器，所以它出錯的最壞結果是「離線時看不到」。

| 症狀 | 原因與處理 |
|------|------------|
| 使用者說「改版之後畫面還是舊的」 | 不會是 worker 造成的：頁面先連線；靜態檔案的網址帶內容雜湊，改了就是新網址。先請對方重新整理；仍然是舊的，看回應是不是來自 CDN 或代理的快取 |
| 離線時畫面沒有樣式 | 那一頁用的 CSS／JS 沒有存到。有連線時再開一次任何頁面就會補上（頁面會告訴 worker 自己用了哪些檔案） |
| 離線時字型不一樣 | 預期中：字型來自 Google Fonts，不在保存的範圍，離線時用系統字型 |
| 離線時整頁是「這一頁還沒存下來」 | 那個網址沒有在這台裝置上開過，或存超過 14 天，或登出過。行程以外的頁面（全站的花費、文件、我的）不保存 |
| 有連線，但頁面底部一直顯示「離線中」 | 頁面是 4 秒內等不到回應才拿存檔的（伺服器慢或剛重啟）。伺服器恢復後那一條會變成「已恢復連線。載入最新內容」。常常發生代表伺服器回應太慢，看 Railway 的 metrics |
| 要讓所有裝置停用、清掉存的內容 | `WEGO_FEATURE_OFFLINE=false` 後重啟。`/sw.js` 會改送一支「刪掉所有存的內容、註銷自己」的 worker；每台裝置下一次有連線開啟頁面時生效。沒有再連線的裝置，存的頁面會留到 14 天期限 |
| 單一使用者要清掉 | 登出（會清掉存的頁面），或在瀏覽器的網站資料裡清除 |

隱私上要知道的：**登入過期之後，存的頁面在那台裝置上仍然讀得到**（最多 14 天，或到登出、換人登入為止）。這是功能的本意（出門時登入剛好過期也要看得到）。共用的裝置要登出。

上線後確認一次：手機上登入、開一個行程的總覽與路線 → 開飛航模式 → 重新整理路線頁，應該看到內容與底部的「離線中，這是 … 的內容。」；按「新增一站」應該出現「離線中，這個動作做不了」→ 關飛航模式，那一條變成「已恢復連線。載入最新內容」。Safari（iOS）一定要實機看一次：Playwright 只在 Chromium 上測得到 worker。

### 23. 結算與付款紀錄

結算＝花費的分攤 − 付款紀錄（資料表 `payments`）。「標記已付」照畫面上的金額記一筆，「改回未付」刪掉那一筆。外幣花費的匯率在記帳當下存在那筆花費上（`expenses.exchange_rate`），之後換算都用它。細節在 `openspec/changes/payment-records/design.md`。

| 症狀 | 原因與處理 |
|------|------------|
| 啟動失敗，log 有 `Schema validation: missing table [payments]` | 還沒建表。在 Supabase 執行 `openspec/changes/payment-records/payments.sql`（見下方「上線前要建的資料表」）再重新部署 |
| 按「標記已付」後出現「這一筆已經不在要付的清單裡」 | 預期中：頁面載入之後花費被改過，或同一筆剛被別人標過。頁面上已經是最新的結果，再按一次即可 |
| 之前標過已付的帳，升級後顯示成還沒付 | 那個行程的轉換還沒完成。看啟動時的 log：`Payment backfill: trip … waits for a rate JPY -> TWD` 表示當時查不到匯率，下一次啟動會再試（重啟即可）；`could not be converted` 後面有例外的原因 |
| 結清的行程又出現小額要付的 | 有外幣花費沒有固定的匯率（記帳當下查不到），正在用當天的匯率換算；結算頁會有一句「有外幣現在查不到匯率／金額可能不準」。下一次啟動時會補上匯率 |
| 外幣花費換算後的金額看起來不對 | 它是記帳那一刻的匯率，不是今天的。把那筆花費的幣別改掉再改回來會重新取匯率 |
| 行程的幣別被改過（只有 API 能改）之後金額不對 | 已知的限制：花費上固定的匯率是對舊幣別的。把受影響的外幣花費逐筆改幣別再改回來 |

啟動時的轉換（`PaymentBackfill`）每次啟動都會跑，轉換完之後只是兩個查詢。有東西可做時 log 會有一行：

```
Payment backfill: 3 rates fixed, 2 trips converted into 5 payments, 0 trips left for later
```

要關掉：`WEGO_PAYMENTS_BACKFILL=false`。它失敗不會讓應用程式啟動不了（log 有 `Payment backfill failed; it runs again at the next start`）。

上線後確認一次：找一個上線前標過「已付」的行程，結算頁「已經付清的」有對應的紀錄、「要付的」和上線前相同；`select count(*) from expense_splits where is_settled = true` 應該是 0（有行程在等匯率時例外）。

### 24. Spring Boot 4 升級後第一次上線

2026-11-28 從 3.2.2 升到 4.1.3（Spring Framework 7、Spring Security 7.1、Hibernate 7.4、Jackson 3、Tomcat 11）。決策與驗證方式在 `openspec/changes/spring-boot-upgrade/design.md`。升級是分支上最後兩個提交，可以單獨退回。

第一次部署時看這幾件事：

| 看什麼 | 正常的樣子 | 不正常時 |
|--------|------------|----------|
| 容器有沒有起來 | 有啟動 log | 一啟動就結束、log 是 `Unable to access jarfile` 或 `ClassNotFoundException: …JarLauncher`：Railway 的設定裡填了舊的 Start Command，清掉（見「JVM 參數」） |
| 啟動 log 的版本 | `:: Spring Boot ::  (v4.1.3)` | 還是 3.x：部署到的不是這個版本 |
| 啟動 log 有沒有 `Schema validation:`（Hibernate 7 的寫法，沒有連字號；Hibernate 6 是 `Schema-validation:`） | 沒有 | 應用程式起不來。訊息會指出哪一張表的哪一個欄位。**先退回上一個部署**（Railway 的 Rollback），再處理 |
| `Started WegoApplication in … seconds` | 和升級前差不多（本機 2.5 秒左右；Railway 上以升級前的數字為準） | 明顯變慢或記憶體不夠被重啟：調 `JAVA_OPTS` 的 `MaxRAMPercentage`，或退回 |
| 首頁的回應標頭（`curl -sI -H 'Accept-Encoding: gzip' https://<網域>/js/dist/app-….js`） | `Content-Encoding: gzip`、`Content-Type: text/javascript` | 沒有壓縮：看 `application-prod.yml` 的 `server.compression.mime-types` 有沒有 `text/javascript` |
| 沒登入開 `/trips` | 轉到 `https://<網域>/login`（是 https、是對外的網域） | 變成 http 或內部的主機名：`server.forward-headers-strategy: native` 沒有生效，或代理沒有送 `X-Forwarded-*` |
| 用 Google 登入 | 回到 `/trips` | 看第 3 項（OAuth） |
| 助手回覆 | 一段一段出現 | 看第 19 項 |

`Schema validation` 的幾種訊息：

| 訊息 | 意思 | 處理 |
|------|------|------|
| `missing table [payments]` | 還沒建表 | 第 23 項 |
| `missing table [share_links]` | 還沒建表 | 第 25 項 |
| `missing column [x] in table [y]` | 資料庫少一個欄位 | 這次升級沒有加欄位；正式資料庫和程式本來就對不上，升級前只是沒被用到。補上那個欄位（照 entity 的定義） |
| `wrong column type encountered in column [x] in table [y]; found [a], but expecting [b]` | Hibernate 7 對這個欄位期待的型別和資料庫不同 | **不要改資料庫**。在 entity 的 `@Column` 上寫明定義，讓程式去配合資料庫（`Activity.startTime` 的 `secondPrecision = 6` 就是這樣來的），重新部署 |

本機已經做過的：用升級前的程式產生的 13 張表（PostgreSQL 17），讓 4.1.3 以 `prod` 設定檔啟動，`validate` 通過；少一個欄位時會被擋下來。沒做到的：正式資料庫的實際定義（它是更早的版本陸續建出來的）。

之後升 4.2.x 是小版本：改 `pom.xml` 的 parent，跑完整驗證，照上表看一次。

### 25. 分享連結

行程的建立者與編輯者可以在成員抽屜開啟「分享連結」。拿到連結的人不用登入就能看那個行程的每一頁（含花費與文件的檔案），不能修改，也不會成為成員。一個行程最多一個連結，沒有期限，按「停止分享」才失效；再分享是新的連結。資料表是 `share_links`，一列就是一個有效的連結。設計在 `docs/software-design-document.md` 的 ADR-011。

| 症狀 | 原因與處理 |
|------|------------|
| 啟動失敗，log 有 `Schema validation: missing table [share_links]` | 還沒建表。在 Supabase 執行 `docs/sql/share_links.sql`（見下方「上線前要建的資料表」）再重新部署 |
| 拿到連結的人看到「這個分享連結已經停止」 | 連結被停止了（或行程被刪除），或網址被截斷。請分享的人在成員抽屜複製現在的連結；停止過再分享，舊的連結不會復活 |
| 拿到連結的人原本看得到，隔一陣子被帶去登入頁 | 預期中：「這個瀏覽器可以看哪個行程」記在 session 裡，session 過期（預設 7 天沒有活動，`wego.session.signed-in-timeout`）或重新部署之後要再開一次連結。連結本身沒有失效 |
| 拿到連結的人按了東西，出現「這個行程只能看」 | 預期中：寫入在頁面上就被攔下（`js/lib/share.js`），伺服器再擋一次（`ShareViewerFilter`：htmx 請求回 200 與 `HX-Trigger: wego:share-prompt`，其他回 403） |
| 拿到連結的人看不到別人剛做的修改 | 預期中：透過連結看的頁面不連即時更新，重新整理才是最新的。也不能離線看、沒有助手、沒有「個人」花費 |
| 成員開了分享連結，畫面和平常一樣 | 預期中：已經是成員的人照自己的身分進行程，不會變成只能看 |
| 想知道哪些行程正在分享、誰開的 | `select trip_id, created_by, created_at from share_links;`。log 裡每次有人開連結會有一行 `Share link <連結 id> opened for trip <行程 id>`（不含 token） |
| 要立刻收回連結，但進不了畫面 | `delete from share_links where trip_id = '…';`，最慢 5 秒後生效（權限檢查的快取 `permission-check`）。全部收回：`delete from share_links;` |

這個功能沒有開關。要整個停用：刪掉 `share_links` 的所有列（已經開著的頁面在下一個請求失效），成員抽屜裡的「開啟分享」仍然看得到。

### 18. Rate Limiting 觸發

**症狀**: API 回傳 `429 Too Many Requests`

**預設限制**:
- 100 requests/minute per IP
- Bucket 使用 Caffeine cache (TTL: 5 分鐘)
- 最大追蹤 IP 數: 100,000

**調整**: 需修改 `RateLimitConfig.java` 中的 `REQUESTS_PER_MINUTE`（預設 100）、`MAX_CACHE_SIZE`（預設 100,000）及 `CACHE_TTL_MINUTES`（預設 5）常數。

---

## 回滾程序

### Railway 回滾

1. 進入 Railway Dashboard 的 Deployments 頁面
2. 找到上一個成功的部署
3. 點擊 "Redeploy"

### Git 回滾

1. 執行 `git log --oneline -10` 查看最近提交歷史
2. 執行 `git revert HEAD` 建立回滾提交
3. 執行 `git push origin main` 推送至遠端

如需強制回滾至特定 commit，可使用 `git reset --hard <commit-hash>` 搭配 `git push origin main --force`（需要權限，請謹慎使用）。

---

## 資料庫維運

### Supabase 備份

Supabase Pro 方案自動備份。手動備份可使用 `pg_dump -h db.[project-ref].supabase.co -U postgres -d postgres > backup.sql` 指令匯出。

### 執行 Migration

**資料表不會自動建立或修改。** 正式環境是 `spring.jpa.hibernate.ddl-auto: validate`（`application-prod.yml`）：啟動時只檢查資料表和程式對不對得上，對不上就啟動失敗。專案沒有 Flyway 之類的工具，所以每一次 schema 變更都要手動執行 SQL，**而且要在部署之前**。

手動 SQL 用 Supabase Dashboard 的 SQL Editor 執行，或 `psql -h db.[project-ref].supabase.co -U postgres -d postgres -f migration.sql`。

### 上線前要建的資料表

| 版本 | 要執行的 | 說明 |
|------|----------|------|
| 付款紀錄（change `payment-records`） | `openspec/changes/payment-records/payments.sql` | 新增 `payments` 表與一個索引，並打開這張表的 RLS。只有新增，舊版本的程式不受影響，所以可以提早執行；可以重複執行。**正式資料庫已在 2026-12-02 執行**（migration `create_payments_table`） |
| 分享連結（ADR-011，2026-12-08） | `docs/sql/share_links.sql` | 新增 `share_links` 表（兩個唯一限制：一個行程一個連結、token 不重複），並打開這張表的 RLS。只有新增，舊版本的程式不受影響，所以可以提早執行；可以重複執行。**正式資料庫已在 2026-12-08 執行**（migration `create_share_links_table`） |

新的資料表一律打開 RLS（`alter table … enable row level security`）、不加 policy：Supabase 會把 `public` 裡新資料表的全部權限給 Data API 的角色（`anon`、`authenticated`），沒開 RLS 的表拿著 anon key 就能從 `https://[project-ref].supabase.co/rest/v1/` 讀寫。應用程式用資料表的擁有者（`postgres`）連線，RLS 管不到它，所以不受影響。

早期建的 12 張表（`users`、`trips`、`places`、`trip_members`、`invite_links`、`activities`、`expenses`、`expense_splits`、`documents`、`todos`、`personal_expenses`、`ghost_members`）原本沒有開 RLS，**已在 2026-12-08 全部打開**（migration `enable_rls_on_application_tables`，同樣不加 policy）。現在 `public` 裡每一張表都開著：`anon` 與 `authenticated` 看到的是 0 列，`postgres` 照舊。之後如果有東西要經由 Data API 讀某一張表，為那張表加 policy，不要關掉 RLS。萬一要退回某一張表：`alter table public.<表> disable row level security;`。

順序：

1. 備份（上面的 `pg_dump`，或 Supabase 的備份）
2. 執行 SQL
3. 部署
4. 看啟動的 log 有沒有 `Schema validation` 的錯誤（第 24 項），以及 `Payment backfill:` 那一行（第 23 項；有東西要轉換時才會出現）

退版：舊版本不認得 `payments` 與 `share_links`，但 `validate` 不在意多出來的表，可以直接退（退版之後分享連結打不開，是 404；表裡的列留著，再升回來時連結照舊能用）。退版之後，啟動時轉換掉的「已付」標記不會回來——要連資料一起退就從備份還原 `expense_splits`。

---

## 效能調校

### JVM 參數 (Railway)

Railway 用專案的 `Dockerfile` 建置（`railway.toml`：`builder = "DOCKERFILE"`），啟動指令是映像檔的 `ENTRYPOINT`：`java $JAVA_OPTS -jar application.jar`。JVM 參數改 `JAVA_OPTS` 這個環境變數（預設值在 `Dockerfile`：`-XX:MaxRAMPercentage=75.0 -XX:InitialRAMPercentage=50.0 …`、`-Dspring.profiles.active=prod`）。

**不要在 Railway 的設定裡另外填 Start Command**：它會蓋掉 `ENTRYPOINT`。映像檔裡沒有 `target/`，也沒有舊的 `JarLauncher` 版面（2026-11-28 起解開 jar 的方式換了，見第 24 項），所以 `java -jar target/wego-1.0.0-SNAPSHOT.jar` 或 `java … org.springframework.boot.loader.launch.JarLauncher` 這類舊指令會讓容器起不來。如果現在有填，上線前清掉。

### 連線池設定

在 `application.yml` 中設定 HikariCP 連線池參數：`maximum-pool-size` 建議 10（根據 Railway 資源調整）、`minimum-idle` 建議 2、`connection-timeout` 建議 30000 毫秒。

---

## 快速診斷清單

當系統出現問題時，依序檢查：

### 啟動失敗
- [ ] `.env` 檔案存在且包含所有必要變數
- [ ] log 有沒有 `Schema validation: missing table`／`missing column`／`wrong column type`：有 schema 變更的版本要先執行 SQL（「資料庫維運」）；升級 Spring Boot 之後第一次出現的話看第 24 項
- [ ] `DATABASE_URL` 格式正確 (`jdbc:postgresql://...`)
- [ ] `GOOGLE_CLIENT_ID` 和 `GOOGLE_CLIENT_SECRET` 已設定
- [ ] Port 8080 未被佔用

### 登入失敗
- [ ] Google OAuth redirect URI 設定正確
- [ ] OAuth consent screen 已配置
- [ ] 測試使用者已加入 (開發模式)

### 功能異常
- [ ] 檢查 browser console 是否有 CSP 錯誤
- [ ] 檢查 network tab 是否有 4xx/5xx 錯誤
- [ ] 查看 Railway/應用程式日誌

### 效能問題
- [ ] 檢查 HikariCP 連線池狀態
- [ ] 檢查外部 API 回應時間 (Google Maps, OpenWeatherMap)
- [ ] 檢查是否有 N+1 查詢問題

### Transport 相關問題
- [ ] 確認 Google Maps API Key 已設定且有效
- [ ] 確認 `GOOGLE_MAPS_ENABLED=true`
- [ ] 檢查景點是否有有效座標
- [ ] 檢查 TransportMode 是否支援自動計算

### 全域概覽問題
- [ ] 確認使用者已登入
- [ ] 確認使用者是行程成員
- [ ] 檢查 GlobalExpenseService/GlobalDocumentService 日誌

### 深色模式問題
- [ ] 檢查 localStorage 中 `theme` 值
- [ ] 確認 `<html>` 標籤有 `dark` class
- [ ] 確認 `/js/dist/first-paint.js` 有載入（在第一次畫出來之前套用主題）
- [ ] 圖表是 SVG，顏色跟著 token：確認 `styles.css` 是最新的建置

### AI 聊天問題
- [ ] 確認 `GEMINI_API_KEY` 已設定
- [ ] 確認 `GEMINI_ENABLED=true`
- [ ] 檢查 Circuit Breaker 是否開啟 (`railway logs` 搜尋 `circuit breaker`)
- [ ] 檢查使用者 Rate Limit 是否觸發
- [ ] 確認 Gemini API 配額未用盡

### E2E 測試問題
- [ ] 確認應用程式在 localhost:8080 運行
- [ ] 確認 Playwright 瀏覽器已安裝
- [ ] 檢查 OAuth Mock 端點 `/api/test/auth/login` 是否可存取
- [ ] 執行 `npx playwright test --debug` 除錯

---

## 緊急聯絡

| 角色 | 聯絡方式 |
|------|----------|
| 維運 | (待設定) |
| 資料庫 | Supabase Support |
| 部署 | Railway Support |
| 地圖 API | Google Cloud Support |
| 天氣 API | OpenWeatherMap Support |
| 匯率 API | ExchangeRate-API Support |

---

## 新功能維運指南

### Transport Mode 系統監控

可透過 `railway logs` 搭配關鍵字搜尋以下項目進行監控：

| 關鍵字 | 監控項目 |
|--------|----------|
| TransportCalculation | 交通計算狀態 |
| GoogleMapsClient / Routes API | Google Maps API 呼叫 |
| Haversine | Haversine fallback 狀態 |
| fallback / fromFallback | TRANSIT 到 DRIVING 的 fallback |

**監控指標**:
- Google API 成功率
- Haversine fallback 頻率
- TRANSIT 到 DRIVING fallback 頻率
- 平均計算時間

### AI 聊天系統監控

可透過 `railway logs` 搭配關鍵字搜尋以下項目進行監控：

| 關鍵字 | 監控項目 |
|--------|----------|
| `Gemini` | Gemini API 呼叫狀態 |
| `circuit breaker` | 斷路器開啟/關閉 |
| `RATE_LIMITED` | 聊天限流觸發 |
| `MESSAGE_TOO_LONG` | 訊息過長被拒 |

**配置參數**:
| 參數 | 預設值 | 說明 |
|------|--------|------|
| `chat.rate-limit-per-minute` | 5 | 每使用者每分鐘聊天次數 |
| `gemini.circuit-breaker-failure-threshold` | 3 | 觸發斷路器的連續失敗次數 |
| `gemini.circuit-breaker-cooldown-minutes` | 5 | 斷路器冷卻時間 |
| `gemini.max-output-tokens` | 1500 | AI 回覆最大 token 數 |

### Google Routes API 問題排查

**症狀**: 交通時間計算失敗

**可能原因**:
1. API Key 未啟用 Routes API
2. TRANSIT 模式在日本部分地區無資料
3. API 配額用盡

**Fallback 機制**: 先嘗試 Routes API (TRANSIT)，失敗時降級為 Routes API (DRIVING) 並標記 `fromFallback=true`，若再失敗則拋出 GoogleMapsException。

**環境變數切換**: 設定 `GOOGLE_MAPS_USE_ROUTES_API=true` 使用新 Routes API（推薦），設定為 `false` 則回退到舊 Distance Matrix API。

### 全域概覽頁面監控

**關鍵端點**:
| 端點 | 說明 |
|------|------|
| `/expenses` | 全域支出概覽 |
| `/documents` | 全域文件概覽 |
| `/profile` | 使用者個人檔案 |

**效能注意事項**:
- 全域概覽需要聚合多行程資料
- 文件頁面支援分頁 (每頁 20 筆)
- 建議監控這些端點的回應時間

### 錯誤處理架構

系統採用雙層錯誤處理：API Controller 的例外由 ApiExceptionHandler 處理並回傳 JSON Response；Web Controller 的例外由 WebExceptionHandler 處理並渲染 `error/error.html` 模板回傳 HTML Response。

**自訂錯誤碼**:
| ErrorCode | HTTP Status | 說明 |
|-----------|-------------|------|
| `VALIDATION_ERROR` | 400 | 驗證失敗 |
| `AUTH_REQUIRED` | 401 | 需要登入 |
| `ACCESS_DENIED` | 403 | 無權限 |
| `TRIP_NOT_FOUND` | 404 | 行程不存在 |
| `ACTIVITY_NOT_FOUND` | 404 | 景點不存在 |
| `INTERNAL_ERROR` | 500 | 內部錯誤 |
| `RATE_LIMITED` | 400 | 聊天請求過於頻繁 |
| `MESSAGE_TOO_LONG` | 400 | 訊息超過 byte 限制 |
| `CIRCUIT_BREAKER_OPEN` | 500 | AI 服務暫時不可用 |

---

## 相關文件

| 文件 | 說明 |
|------|------|
| [CONTRIB.md](./CONTRIB.md) | 開發貢獻指南 |
| [setup-guide.md](./setup-guide.md) | 環境設定與 API Key 設定指南 |
| [software-design-document.md](./software-design-document.md) | 軟體設計文件 |
| [ui-design-guide.md](./ui-design-guide.md) | UI 設計指南 |
| [../CLAUDE.md](../CLAUDE.md) | AI 開發指南與錯誤模式 |

---

## Phase 4 新增維運項目

### 深色模式監控

**關鍵檔案**:
| 檔案 | 說明 |
|------|------|
| `app.js` | DarkMode 控制器 |
| `fragments/head.html` | FOUC 防護腳本 |
| `components/expense.css` | 圖表（SVG）的顏色，跟著主題的 token |

**localStorage 鍵**:
- `theme`: 使用者偏好 (`light` / `dark` / `system`)

### E2E 測試維運

**測試檔案位置**: `e2e/tests/`

**測試統計**: 1152 個單元測試 (86 個測試檔案)，12 個 E2E spec

| 測試 | 說明 | 執行時間 |
|------|------|----------|
| `auth.spec.ts` | 登入/登出流程 | ~30s |
| `trip.spec.ts` | 行程 CRUD | ~45s |
| `activity.spec.ts` | 景點管理 | ~40s |
| `expense.spec.ts` | 分帳功能 | ~35s |
| `document.spec.ts` | 文件上傳 | ~30s |
| `todo.spec.ts` | 代辦事項 | ~25s |
| `dark-mode.spec.ts` | 深色模式 | ~40s |
| `member.spec.ts` | 成員管理 | ~20s |
| `settlement.spec.ts` | 結算流程 | ~25s |
| `profile.spec.ts` | 個人檔案 | ~15s |
| `statistics.spec.ts` | 支出統計 | ~20s |
| `personal-expense.spec.ts` | 個人記帳 | ~30s |

**執行 E2E 測試**: 進入 `e2e` 目錄，依序執行 `npm install` 安裝依賴、`npx playwright install chromium` 安裝瀏覽器。執行 `npx playwright test` 運行所有測試，或以 `npx playwright test auth.spec.ts` 指定特定測試檔案。使用 `npx playwright test --debug` 進入除錯模式，測試完成後以 `npx playwright show-report` 查看報告。

**CI 整合**: `.github/workflows/ci.yml` 的 `e2e` job 在 Chromium 上跑全部的 spec（含無障礙檢查），報告上傳成 `e2e-report`；`docker` job 建置部署用的映像檔。說明在 `docs/testing-guide.md` 第 8 節。

### 安全監控

可透過 `railway logs` 搭配關鍵字監控以下安全相關事件：

| 關鍵字 | 監控項目 |
|--------|----------|
| rate limit / 429 | Rate Limiting 觸發 |
| RateLimitConfig | IP bucket 狀態 |
| unauthorized / authentication | 認證失敗 |
| forbidden / access denied | 授權失敗 (IDOR 嘗試) |
| validation / invalid | 驗證失敗 |

### 效能監控 (Phase 4 優化)

**N+1 查詢優化**:
- `DocumentRepository.findByTripIdWithUser()` - Batch fetch
- `ExpenseSplitRepository.findByExpenseIds()` - Batch fetch
- `TripService.getTripWithMemberNames()` - Join fetch

**快取設定** (Caffeine):
| 快取名稱 | TTL | 最大條目 | 說明 |
|----------|-----|---------|------|
| `exchangeRates` | 1 小時 | 100 | 匯率快取 |
| `weather` | 30 分鐘 | 500 | 天氣預報快取 |
| `settlement` | 1 分鐘 | 200 | 結算快取 (支出變動時 eviction) |
| `rateLimitBuckets` | 5 分鐘 | 100,000 | IP Rate Limiting |
| `chatRateLimit` | 2 分鐘 | 10,000 | 聊天限流 |
| `permissionCheck` | 5 秒 | - | 權限檢查 (請求級快取) |
