# Plan Pin - AI 開發指南

> 旅遊規劃協作平台 | Spring Boot 4.1 + Thymeleaf + Tailwind CSS + Supabase
>
> 產品在 2026-12-02 從 WeGo 改名為 **Plan Pin**。改的是使用者看得到的名稱與標誌；程式裡的識別字沒有改（套件 `com.wego`、自訂元素 `<wego-*>`、`WeGo.ui`、`X-WeGo-*` 標頭、`wego.*` 設定與 `WEGO_*` 環境變數、資料夾與 repo 名稱），文件裡出現這些地方照舊寫 `wego`。 名稱與標誌的寫法在 `docs/ui-design-guide.md` 6.8。

## 回覆規則
**永遠使用繁體中文回覆使用者。** 程式碼、檔名、技術術語可保留英文,但所有對話、說明、註解、commit message 描述等面向使用者的文字皆須使用繁體中文。

## Context7 MCP 使用規則
Always use Context7 MCP when I need library/API documentation, code generation, setup or configuration steps without me having to explicitly ask.

---

## 快速參考

| 指令 | 說明 |
|------|------|
| `./mvnw spring-boot:run` | 啟動開發伺服器 |
| `./mvnw test` | 執行測試 |
| `./mvnw jacoco:report` | 測試覆蓋率報告 |
| `cd src/main/frontend && npm run build` | 建置 CSS 與 JS（`package.json` 在這個資料夾，不在根目錄） |

---

## 技術棧

| 層級 | 技術 |
|------|------|
| 後端 | Spring Boot 4.1 (Java 17+)；JSON 是 Jackson 3（`tools.jackson.*`），測試標註的套件見 `docs/CONTRIB.md`「Spring Boot 4 的寫法」 |
| 前端 | Thymeleaf + Tailwind CSS 4 + htmx 4；JS 由 esbuild 打包（`src/main/frontend/`） |
| 資料庫 | Supabase (PostgreSQL 15+) |
| 外部 API | Google Maps, OpenWeatherMap, ExchangeRate-API, Gemini（助手）；地圖圖磚是 OpenStreetMap |

---

## UI 開發規則

介面重構（設計語言「航廈」）在 2026-11-28 完成：每一頁都是新介面，舊的樣式、舊的腳本、`templates/demo/` 都已移除。下面是常態規則，不是過渡期的規則。

| 要找什麼 | 看哪裡 |
|----------|--------|
| 設計規則 | `docs/ui-design-guide.md`（v4.0「旅誌航廈」；第 11 節「常態規則」是一定要守的；產品名稱與標誌在 6.8） |
| 每個元件的每種狀態（實作以它為準） | `/dev/ui`（`dev`、`e2e` profile） |
| 頁面、元件、抽屜怎麼寫 | `docs/CONTRIB.md` |
| 為什麼這樣做 | `docs/software-design-document.md` 的 ADR-004～011；`openspec/changes/ui-refactor/design.md`、`baseline.md` |
| 設計提案頁（形狀、字體、動效數值的來源；2026-12-09 換成 v4.0 的版本，帶色票的對比驗證；色值仍以 `tokens.css` 為準） | `docs/design-system/wego-ui-kit.html`（用瀏覽器開啟） |

**做任何 UI 工作前**：先 invoke `/ui-ux-pro-max`，再讀 `docs/ui-design-guide.md`。

**範例頁面**：待辦頁是其他頁面的範例；有網址的細節抽屜、排序、一頁多個片段看路線頁；欄位多、有第二層選項的表單看花費頁；伺服器輸出的 SVG 圖表看 `ExpenseChartViewHelper`；要自己送請求的表單（有進度的上傳）看文件頁的 `js/pages/documents.js`；一個抽屜有好幾種內容、做完不關抽屜看成員的 `MemberWebController`；帶檔案的 htmx 表單、存檔後抽屜底下整頁跟著換、沒有 JavaScript 時也要先問的刪除看行程的 `TripController`；只讀、每一列連到行程裡對應頁面的全站頁看 `GlobalExpenseController` 與 `GlobalDocumentController`；自己送請求、把回覆一則一則加進對話的面板看 `js/pages/assistant.js`；沒有導覽的頁面看首頁、登入、錯誤頁（`components/public.css`、`controller/web/ErrorPage`）；只用 CSS 與伺服器輸出的 SVG 做的動態看首頁的短片（`fragments/reel.html`、`components/reel.css`、`js/pages/home.js`；章節底下的航線是例外中的例外：路徑要跟著寬度，所以由腳本依頁面的像素畫、動作仍然是 CSS 的 `offset-path`；它是「每頁一個自動播放」的唯一例外，條件在 `docs/ui-design-guide.md` 第 8 節）。

**一定要守的**：
- ❌ 不用 `location.reload()`：寫入之後用 htmx 換掉受影響的區塊
- ❌ 不新增外部來源（CDN、第三方腳本與樣式）；套件用 npm 安裝、由 esbuild 打包。不用 Lottie、anime.js、Chart.js、flatpickr
- ❌ 不建 `templates/demo/`：demo 用正式模板，差異用 `isDemo` 判斷
- ❌ 不在模板或元件裡直接寫色碼（一律用 token）
- ❌ CSP 只能收緊、不能放寬（`SecurityConfig.CONTENT_SECURITY_POLICY`）
- ✅ 新增的互動元素加 `data-testid`
- ✅ 顯示文字用「路線、花費、待辦」（不用「分帳、代辦」）；URL 與類別命名不改
- ✅ 改了模板、JS 或 `src/main/frontend/src/` 之後在 `src/main/frontend/` 執行 `npm run build`，輸出一起提交

**已定案、不需要再問使用者的事**：設計方向、用詞、瀏覽器下限（Safari 16.4／Chrome 111／Firefox 128）、助手入口放頁首、「今天」用看的人的時區、離線只存開過的行程頁（不存文件的檔案）、地圖用開放街圖（Leaflet）。

**已經上線**：介面重構（含付款紀錄、Spring Boot 4.1）在 2026-12-02 上線，分享連結與首頁短片的航線在 2026-12-08 上線。正式站在 Railway，連著 GitHub 的 `main`：push 到 `main` 之後，CI（build、E2E 五份、docker）全過 Railway 才會建置部署，失敗就不部署；`.github/workflows/deploy.yml` 是停用的，不是它在部署。所以 **push 到 `main` 就是上線**，只有使用者開口才做。正式資料庫的 `payments` 表（2026-12-02）、`share_links` 表（2026-12-08）已建好，全部的資料表都開了 RLS（2026-12-08）；之後加資料表一樣先在正式資料庫建好、打開 RLS，再部署。

**上線後還沒做的**（要使用者本人）：實機與螢幕閱讀器的驗收（iOS Safari、桌機 Safari 與 Firefox、VoiceOver）、上線後用瀏覽器確認的項目（登入與登入逾時、助手串流、兩個裝置的即時更新、離線可讀、地圖的圖磚、結算的舊資料、用分享連結看行程；啟動 log 與腳本檔的壓縮已在 2026-12-08 看過）、觀察一週。清單在 `openspec/changes/ui-refactor/tasks.md` 的 5.4 與第 6 節、`docs/RUNBOOK.md`「這一次上線」。

**做法**（寫新頁面或改頁面時照做）：
- 每個頁面都用 `fragments/layout :: page`，不自己寫 `<head>`、通知區、導覽列；對話框放 `overlays` 區塊
- 導覽只有兩條，用版面的 `nav`（`'global'`／`'trip'`）與 `navItem`（這一頁屬於哪一項）指定；行程內的每一頁（含表單）都掛行程導覽。頁面不自己留底部的空間（不加 `pb-20`），也不放固定在底部的送出列（新增與編輯都在抽屜裡）。細節見 `docs/CONTRIB.md`「導覽」
- 登入後的首頁是 `/trips`（`/dashboard` 只剩轉向）
- 不新增手寫的對話框與 `window.confirm()`：確認用 `WeGo.ui.confirm({…})` 或 `fragments/ui/dialog`，新增與編輯用 `fragments/ui/sheet`，「更多」用 `fragments/ui/menu`（範例在 `/dev/ui`，寫法見 `docs/CONTRIB.md`）
- 頁面用 `fragments/ui/` 的片段，不自己拼按鈕、欄位、清單列的 class：按鈕 `button :: btn`、欄位 `form :: text` 等、金額 `amount`、起訖日 `date-range`、幾選一 `segmented`、排序 `<wego-sortable>`、空／載入／錯誤 `state`。片段不能取跟 HTML 標籤一樣的名字，`th:if`／`th:each` 不能跟 `th:replace` 寫在同一個元素上（規則與寫法見 `docs/CONTRIB.md`「按鈕、表單、清單的片段怎麼用」）
- 換頁轉場由瀏覽器做，頁面不用寫：`layout :: page` 的 `nav`、`navItem` 給對就有方向；卡片與目的頁要共用元素時用 `data-vt-card`／`data-vt-part`／`data-vt-detail`，不在樣式裡寫 `view-transition-name`（見 `docs/CONTRIB.md`「換頁轉場」）
- 要讓使用者看到的訊息，controller 設 `success` 或 `error`（轉向用 flash），版面會顯示；訊息寫給使用者看，不要接 `e.getMessage()`
- 腳本裡要通知使用者用 `toast({ type, title, message })`（從 `elements/wego-toast-region.js` 匯入），頁面不自己畫通知；錯誤通知不會自己消失
- 局部更新用 htmx，規則在 `docs/software-design-document.md` 的 ADR-004；範例是待辦頁（`templates/todo/fragments.html`、`TodoWebController`）
- 寫一個頁面時照待辦頁的寫法（`docs/CONTRIB.md`「頁面怎麼寫」「抽屜有網址」「demo 行程」）：版面傳 `pageId`、新增與編輯是 `#route-sheet` 裡的片段（入口是帶 `data-sheet-link` 的連結，網址照舊）、連結從 `tripBase` 組、demo controller 回正式模板、「今天」從 `ViewerTime` 拿、找不到行程用 `tripNotFound()`
- 新的 JS 寫在 `src/main/frontend/src/js/`（ES module），改完執行 `npm run build` 並把輸出一起提交。模板裡不寫 `<script>`、`<style>`、`onclick=`：CSP 只允許本站的腳本檔與樣式表（`SecurityConfig.CONTENT_SECURITY_POLICY`），CSP 只能收緊、不能放寬
- 重的套件不放進 `app.js`：帶套件的元素各自一個進入點，頁面上有那個元素才下載（`lib/lazy-elements.js`；現有 `sortable`、`date-range`）。這種進入點只匯入沒有狀態的模組，其餘透過 `WeGo.ui`；不開 esbuild 的 `splitting`（做法見 `docs/CONTRIB.md`「需要時才下載的元素」）
- 三個可以關掉的功能（即時更新、離線、助手串流）：後端問 `FeatureFlags`，前端問 `featureOn('…')`；關掉時的行為要有測試（`docs/CONTRIB.md`「功能開關」）
- 桌機 ≥ 1280px 時 `#route-sheet` 與助手是停靠的面板（`data-dock`）：頁面不鎖、照常能點；面板開著時點另一筆是取代、不新增歷史；表單的初始值寫在 HTML 裡（判斷「還沒存」靠它）。1024～1279px 仍是蓋住頁面的右側面板。Playwright 桌機 project 的寬度就是 1280px（`docs/CONTRIB.md`「抽屜有網址」的「停靠」）
- 會改行程的 service 方法最後發 `TripChanged`（`events.publishEvent(new TripChanged(tripId, TripArea.X, userId))`），開著的頁面才會跟著更新；不要從 controller 發。頁面自己送的寫入請求（不經過 htmx 的 `fetch`／XHR）要帶 `tabHeaders()` 並呼叫 `ownWrite()`。事件不帶內容：頁面用 `X-WeGo-Refresh` 重新取自己的片段。E2E 預設不連事件串流，要測的 spec 呼叫 `listenLive(context)`（`docs/CONTRIB.md`「別人修改時即時更新」、ADR-008）
- 離線可讀：行程底下的 GET 頁面會被存在使用者的裝置上，離線時唯讀地顯示。寫入一定要是「不是 GET 的表單」或通往表單的連結（網址結尾是 `new`、`create`、`edit`、`duplicate`、`upload`、`optimize`），離線時才擋得下來、也才不會被存；用腳本直接送的寫入要自己處理離線（`isOffline()`）。只給使用者看一次的訊息放 `success`／`error`（帶這兩個的頁面不會被存）。E2E 全域擋掉 service worker，只有 `offline.spec.ts` 打開（`docs/CONTRIB.md`「離線可讀」、ADR-009）
- 結算＝分攤 − 付款紀錄（`payments`）：誰欠多少只從 `Balances`／`SettlementService#calculateSettlement` 算，不讀 `is_settled`；外幣金額先用 `expense.atFixedRate()`；記付款只走 `SettlementService#recordPayment`。加資料表或欄位要附 SQL 並寫進 RUNBOOK——正式環境是 `ddl-auto: validate`，沒有 migration 工具（`docs/CONTRIB.md`「結算與付款紀錄」）
- 路線頁的地圖是清單的圖，不是另一份資料：畫什麼從清單的 DOM 讀（`data-lat`、`data-lng`），不另開 API；地圖沒有、載不到、沒有 JavaScript 時頁面都要完整。Leaflet 只在 `js/map.entry.js` 匯入，地圖出現在畫面上才下載。第三方套件的樣式一律包進 `@layer components.vendor`（不在層裡的樣式會贏過專案所有樣式）（`docs/CONTRIB.md`「路線頁的地圖」）
- 分享連結（拿到連結的人不登入就能看一個行程，只能看，不是成員）：他看的是正式的頁面，身分是 `ShareViewerPrincipal`（id 是連結的 id，不在 `users` 表裡）。能看由 `PermissionChecker#canView` 決定，寫入全部由 `ShareViewerFilter` 擋掉。讀取的頁面不要假設看的人是成員；只給成員的讀取用 `isMember`；寫入的入口用 `canEdit`／`isOwner` 包，不用 `shareView` 藏；新的讀取頁面在 `share.spec.ts` 加一行（`docs/CONTRIB.md`「分享連結」、ADR-011）
- 串流的回應（`SseEmitter`）：會拒絕請求的檢查都在回 emitter 之前、在請求的執行緒上做完；`SseEmitter` 不出 controller 這一層，service 只收一個輸出介面；對方斷線不算上游失敗（`ListenerGoneException`）。範例是助手（`docs/CONTRIB.md`「助手回覆串流」）

---

## 核心實體與權限

```
User ─┬─< TripMember >─── Trip ──< Activity, Expense, Document, Todo
      └────────────────────────────────────────────────────────────────
```

| 功能 | Owner | Editor | Viewer |
|------|:-----:|:------:|:------:|
| 檢視行程 | ✅ | ✅ | ✅ |
| 編輯景點/支出 | ✅ | ✅ | ❌ |
| 移除成員/刪除行程 | ✅ | ❌ | ❌ |
| 邀請、開關分享連結 | ✅ | ✅ | ❌ |

拿著分享連結、沒有登入的人不是成員：只能看（含花費與文件），其餘都不行。

---

## 編碼規範

### 分層架構
| 層級 | 職責 | 依賴 |
|------|------|------|
| Controller | HTTP 處理 | Service, DTO |
| Service | 業務協調 | Domain, Repository |
| Domain | 核心邏輯 | Entity |
| Repository | 資料存取 | Entity |

### 命名規範
- **Entity**: 單數 (`User`, `Trip`)
- **Service**: `{Domain}Service`
- **Controller**: `{Domain}Controller` (Web) / `{Domain}ApiController` (REST)
- **DTO**: `{Action}{Entity}Request` / `{Entity}Response`

### 方法契約 (必須)
```java
/**
 * @contract
 *   - pre: user != null
 *   - post: Trip 已持久化
 *   - calls: TripRepository#save
 */
public TripResponse createTrip(CreateTripRequest request, User user) { }
```

### 禁止事項
- ❌ 硬編碼 API Key
- ❌ 使用 `System.out.println`
- ❌ 忽略例外
- ❌ Service 層存取 HttpServletRequest

---

## 環境變數

```bash
# 必須
DATABASE_URL=postgresql://...
SUPABASE_URL=https://xxx.supabase.co
SUPABASE_SERVICE_KEY=eyJ...  # 必須是 service_role key (JWT 格式)
GOOGLE_CLIENT_ID=xxx
GOOGLE_CLIENT_SECRET=xxx

# 可選（無則使用 Mock）
GOOGLE_MAPS_API_KEY=
OPENWEATHERMAP_API_KEY=
EXCHANGERATE_API_KEY=
GEMINI_API_KEY=
```

---

## Thymeleaf SpEL 規範

> 完整參考: `~/.claude/skills/thymeleaf-spel.md`
> 檢查工具: `/thymeleaf-check`

### 五種表達式類型

| 類型 | 語法 | 用途 | 範例 |
|------|------|------|------|
| Variable | `${...}` | 存取 model 屬性 | `${user.name}` |
| Selection | `*{...}` | 配合 `th:object` | `*{name}` |
| Message | `#{...}` | i18n 訊息 | `#{welcome.message}` |
| **Link** | `@{...}` | URL 建構 | `@{/users/{id}(id=${user.id})}` |
| Fragment | `~{...}` | 引用片段 | `~{fragments/header :: nav}` |

### ⚠️ CRITICAL: 表達式不可混用

```html
<!-- ❌ 錯誤: 在 ${} 內使用 @{} 會導致 EL1059E -->
<form th:action="${isEdit ? @{/trips/{id}/edit(id=${trip.id})} : @{/trips/create}}">

<!-- ✅ 正確: 使用字串拼接 -->
<form th:action="${isEdit ? '/trips/' + trip.id + '/edit' : '/trips/create'}">

<!-- ✅ 正確: 使用 Literal Substitution -->
<a th:href="|/trips/${tripId}/activities/${activityId}|">Link</a>
```

### ⚠️ Null-Safe 必須

```html
<!-- ❌ 錯誤: 會拋出 EL1007E -->
<span th:text="${user.address.city}">City</span>

<!-- ✅ 正確: 全鏈路 Safe Navigation -->
<span th:text="${user?.address?.city}">City</span>

<!-- ✅ 正確: 數值比較必須加預設值 -->
<span th:if="${(trip?.memberCount ?: 0) > 0}">Members</span>

<!-- ✅ 正確: BigDecimal 比較 -->
<span th:classappend="${(balance ?: T(java.math.BigDecimal).ZERO).compareTo(T(java.math.BigDecimal).ZERO) >= 0} ? 'text-green' : 'text-red'">
```

### 快速參考

| 場景 | 模式 |
|------|------|
| 巢狀屬性 | `${obj?.nested?.prop}` |
| 帶預設值 | `${obj?.prop} ?: 'default'` |
| 數值比較 | `${(obj?.count ?: 0) > 0}` |
| 日期格式 | `${#temporals.format(date, 'yyyy-MM-dd')}` |
| 金額格式 | `${#numbers.formatDecimal(amount, 0, 'COMMA', 2, 'POINT')}` |
| 字串截取 | `${str?.length() > 0 ? #strings.substring(str, 0, 1) : '?'}` |
| 集合迭代 | `th:if="${list != null}" th:each="item : ${list}"` |

### 禁止事項

| 禁止 | 原因 | 替代方案 |
|------|------|----------|
| `th:utext="${userInput}"` | XSS 漏洞 | 用 `th:text` |
| `th:onclick="'fn(' + ${val} + ')'"` | JS injection | 用 `th:data-*` + JS |
| `th:action="${cond ? @{url1} : @{url2}}"` | 語法錯誤 | 用字串拼接 |
| `#dates.format(localDate)` | 類型錯誤 | 用 `#temporals` |
| `${list[0].prop}` 無 null check | NPE | 先檢查 `list != null and #lists.size(list) > 0` |

### 常見錯誤代碼

| 錯誤代碼 | 原因 | 修正 |
|----------|------|------|
| `EL1007E` | 存取 null 物件的屬性 | 使用 `?.` |
| `EL1059E` | `@` 或 `&` 後接非識別符 | 不要在 `${}` 內用 `@{}` |
| `EL1021E` | 找不到類別 | 檢查 `T()` 語法 |
| `EL1030E` | 運算子無法應用 | 檢查 null 值 |

---

## 關鍵錯誤模式

| 錯誤 | 症狀 | 修正 |
|------|------|------|
| **SpEL Null** | `EL1007E: Property cannot be found on null` | 使用 `?.` 或 `?:` |
| **Controller 類型** | `415 Unsupported Media Type` | Web 用 `@RequestParam`，API 用 `@RequestBody` |
| **Supabase Key** | 檔案上傳失敗 | 使用 `service_role` key (JWT 格式) |
| **CSP 阻擋** | Console 顯示 CSP violation | 改頁面，不放寬 CSP：腳本寫進模組、樣式寫進 `components/`；E2E 有違規就失敗 |
| **htmx 沒反應** | 點了沒送出請求，或 console 有 CSP 錯誤 | 屬性寫在元素本身；不用 `hx-on:*`／`js:`（見 ADR-004） |
| **Tailwind 掃不到** | JS 動態組合的 class 無效 | 狀態用 `data-*`／`aria-*`，樣式寫在組件類別；不得已用 `@source inline()` |

---

## 開發前檢查清單

**Thymeleaf**:
- [ ] `${...}` 對 nullable 物件使用 `?.`
- [ ] 數值比較使用 `${(obj?.count ?: 0) > 0}`
- [ ] 日期用 `#temporals`，金額用 `#numbers.formatDecimal`
- [ ] 無 `th:utext` 或 `th:onclick` 拼接

**一般**:
- [ ] 頁面使用 `fragments/layout :: page`
- [ ] Fragment 無循環引用
- [ ] 路由使用複數 (`/trips/`)
- [ ] 沒有新增外部來源；console 沒有 CSP 違規
- [ ] Supabase 使用 service_role key

---

## 相關文件

| 文件 | 內容 |
|------|------|
| `docs/CONTRIB.md` | 專案結構、開發流程 |
| `docs/software-design-document.md` | 架構設計、ADR、API 規範 |
| `docs/testing-guide.md` | TDD 方法論、測試案例、API 端點清單 |
| `docs/setup-guide.md` | 外部 API 設定、編碼標準 |
| `docs/quality-review-report.md` | 品質審查報告（架構/安全/前端/效能/測試）|
| `docs/ui-design-guide.md` | UI 設計指南 v4.0（現行規格） |
| `docs/design-system/wego-ui-kit.html` | 設計提案頁（可操作的原型；形狀、字體、動效數值的來源；2026-12-09 換成 v4.0「旅誌航廈」的版本） |
| `openspec/changes/ui-refactor/tasks.md` | 介面重構的 checklist（含上線前要使用者做的事） |
| `docs/RUNBOOK.md` | 部署、功能開關、上線要看什麼、常見問題 |
| `~/.claude/skills/thymeleaf-spel.md` | Thymeleaf 完整參考 |
| `~/.claude/rules/` | Agent、Git、測試規範 |
