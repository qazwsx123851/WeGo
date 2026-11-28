## Context

WeGo 是 Spring Boot 3.2.2 + Thymeleaf 伺服器渲染的旅遊協作平台。前端現況（2026-11-18 盤點）：

| 項目 | 現況 |
|------|------|
| 模板 | 44 個檔案、12,371 行；其中 `templates/demo/**` 10 個檔案是正式模板的複本 |
| JS | `static/js/` 20 支、9,906 行，靠全域 `WeGo` 物件互相呼叫 |
| CSS | Tailwind 3.4.1；`static/css/styles.css` 與 `output.css` 兩份內容幾乎相同 |
| CDN | anime.js、flatpickr（每頁載入）；Lottie、Chart.js、SortableJS（個別頁面） |
| 導覽 | `bottom-nav`（14 個模板引用）與 `trip-pill-bar`（正式版只有 3 個模板引用）混掛 |
| 整頁重載 | 10 支 JS 共 22 處 `location.reload()` |
| 伺服器訊息 | 3 個 controller 共 26 則 flash 訊息（20 則 `error`、6 則 `success`），只有少數模板會顯示 |
| 對話框 | 10 個模板內有對話框，只有 `personal-expense.js` 鎖住焦點 |
| 通知 | 13 支 JS 各自呼叫或實作 toast |
| E2E | 12 支 spec、約 280 個選擇器，其中 19 個直接綁樣式 class；模板沒有任何 `data-testid` |

設計提案頁 `docs/design-system/wego-ui-kit.html` 已經定下設計語言、導覽、五個畫面與元件，並附可操作的原型。這份文件說明怎麼把它搬進專案。

**Constraints**

- 每個階段結束時產品都能正常上線，不能有做到一半的畫面。
- 不改資料庫 schema、不改既有 REST API 契約。
- 不和 Spring Boot 升級綁在一起。
- 遵守 `CLAUDE.md` 的 Thymeleaf SpEL 規範與分層架構。

## Goals / Non-Goals

**Goals**

- 一套設計 token、一套元件、一條行程導覽，各只定義一次。
- 行程內每一頁都有同一條導覽，當前頁有標示。
- 新增與編輯在抽屜完成，不離開目前的頁面；`location.reload()` 為 0。
- 伺服器每一則訊息都有畫面出口。
- 正式版與 demo 共用模板。
- WCAG 2.2 AA 成為驗收條件，自動檢查進 CI。
- JS 從 9,906 行降到 3,000 行上下（估計值，不是驗收條件）。

**Non-Goals**

- 改寫成 SPA，或導入 React、Vue、Alpine。
- 更改 URL 結構（`/trips/{id}/activities` 等路徑維持不變，只改顯示文字）。
- 資料庫 schema 變更。
- Spring Boot 版本升級。
- 多語系。
- 原生 App。

## Decisions

### Decision 1：保留伺服器渲染，用 htmx 做局部更新

**選擇**：Thymeleaf 輸出 HTML → htmx 置換局部 → 自訂元素加上行為。

**理由**：產品以內容和表單為主。改成前端框架要重寫 12,371 行模板與整套 OAuth2 登入流程，換不到對等的好處。現有的 22 處整頁重載，本質上都是「送出後重畫一塊」，正是 htmx 處理的情況。

**做法**：同一個 controller 方法依請求標頭決定回整頁或回片段（Thymeleaf 的片段選擇器 `"todo/list :: todo-item"`）。整頁與片段用同一份模板，沒有第二套渲染邏輯。

**替代方案**：
- React／Vue SPA：重寫成本高，且登入、權限、SEO 都要重做。
- Alpine：解決不了「伺服器是資料來源」的問題，只是把全域 JS 換個寫法。
- 維持 `fetch` + 手動改 DOM：就是現在的做法，也是 5 套通知與 22 處重載的來源。

**版本**：htmx 4（2026-08-28 發佈）。第 1 階段用待辦頁做小範圍驗證，驗證項目見 tasks 1.5。不順就退回 2.0.8，其餘設計不受影響。實作前用 Context7 查當下的官方文件。

### Decision 2：自訂元素取代全域 JS 物件

**選擇**：約 10 個自訂元素（不使用 Shadow DOM），以 ES module 撰寫，esbuild 打包。

| 元素 | 取代 |
|------|------|
| `wego-toast-region` | 5 套通知實作、flash 訊息的顯示 |
| `wego-sheet` | 底部抽屜、9 個新增／編輯頁 |
| `wego-dialog` | 約 12 個確認對話框 |
| `wego-menu` | 下拉選單、更多選單 |
| `wego-segmented` | 分段選擇、分頁的滑動指示片 |
| `wego-nav` | `bottom-nav`、`trip-pill-bar` |
| `wego-sortable` | `sortable-reorder.js`（包住 SortableJS，補上移下移與播報） |
| `wego-amount` | 金額輸入、幣別、小數位數 |
| `wego-date-range` | flatpickr（包住 Cally） |
| `wego-flap` | 翻牌數字（倒數、看板） |

**理由**：自訂元素直接接在伺服器輸出的 HTML 上，htmx 換進來的片段會自動啟用，不需要「重新綁定事件」。不用 Shadow DOM，樣式仍由 Tailwind 與 token 控制。

**共用工具**：`motion.js`（彈簧、FLIP，約 250 行，取代 anime.js）、`focus.js`（鎖焦點、焦點返回）、`announce.js`（給螢幕閱讀器的播報）。

### Decision 3：token 的唯一來源

**選擇**：`src/main/frontend/src/tokens.css` 定義所有 CSS 變數（值取自提案頁的 `:root`），Tailwind 4 的 `@theme` 引用這些變數產生 utility。

**理由**：亮暗主題只是重新定義變數，不需要每個 class 寫 `dark:` 變體，`theme-engine.js` 可以刪除。提案頁與正式產品共用同一組值。

**過渡**：第 1 階段保留舊色名（`primary-*`、`adventure-*`）的對應，既有頁面外觀不變；第 3 階段逐頁改用新 token；第 5 階段刪掉舊色名。

### Decision 4：兩條導覽，一個轉乘站

**選擇**：

- 全站：行程、花費、文件、我的
- 行程內：總覽、路線、花費、文件、待辦
- 進入行程時全站導覽換成行程導覽，頁首的返回鍵回到全站
- 手機為底部浮動列（圖示在上、標籤在下，標籤一直看得到）；≥ 1024px 為左側直欄

**理由**：五項以內才放得進拇指範圍。成員、設定、結算屬於「偶爾用」，放頁首或併入所屬頁面。

**改名只改顯示文字**：景點→路線、分帳→花費、代辦→待辦。URL、controller、entity 命名都不動，避免書籤失效與大規模重新命名。

### Decision 5：抽屜有網址

**選擇**：新增與編輯改在 `wego-sheet` 完成，但原本的網址保留（例如 `/trips/{id}/expenses/create`）。

- 從清單頁點「記一筆」：htmx 取回表單片段放進抽屜，並把網址推進瀏覽器歷史。
- 直接開啟該網址：伺服器回清單頁並自動打開抽屜。
- 沒有 JS 時：退回整頁表單（同一份模板）。

**理由**：書籤、分享連結、E2E 測試、瀏覽器返回鍵都照常運作。

### Decision 6：樂觀更新只用在可還原的小動作

**選擇**：勾選待辦、標記已付、排序，先更新畫面再送出；失敗時還原並用錯誤通知說明原因。新增、編輯、刪除等待伺服器回應，但只換局部。

**理由**：樂觀更新的前提是失敗機率低、還原成本低。金額相關的寫入以伺服器結果為準。

### Decision 7：demo 與正式版共用模板

**選擇**：demo controller 回傳正式模板，model 多一個 `isDemo`。寫入請求由一個攔截器（`HandlerInterceptor`）統一攔下，回登入提示的片段。模板裡不再散落 `data-demo-cta`。

**理由**：現在的 demo 是 10 個複製出來的模板，正式版每改一次就要同步一次。

**與 `demo-full-session` 的關係**：那份 change 採鏡像複本，方向相反。它已在 2026-11-18 封存，不再補完鏡像；這份 change 在第 3 階段逐頁刪除複本，差異寫在 `specs/demo-session/spec.md`。demo 原本沒有的文件頁用正式模板補上，讓行程導覽的五項在 demo 都走得通。

### Decision 8：圖表由伺服器輸出 SVG

**選擇**：分類佔比、每日趨勢改由 ViewHelper 算好座標，Thymeleaf 輸出 SVG。移除 Chart.js。

**理由**：資料量小（一趟行程最多幾十天、不到十個分類），不需要 60KB 的圖表庫。SVG 可以直接套 token、支援亮暗主題、可列印、無 JS 也看得到。

### Decision 9：階段切法

| 階段 | 內容 | 完成條件 |
|------|------|----------|
| 0 設計定案 | 提案頁、文件、這份 change | 方向經確認 |
| 1 地基 | 測試掛鉤、Tailwind 4、esbuild、單一版面、訊息出口、htmx 驗證 | 既有畫面外觀不變，E2E 全數通過 |
| 2 元件與導覽 | 自訂元素、片段、兩條導覽、轉場、活的元件頁 | 行程內每一頁都有同一條導覽 |
| 3 逐頁替換 | 一次一頁，同步刪 demo 複本 | `location.reload()` 為 0；demo 模板全刪 |
| 4 體驗升級 | 離線、即時、串流、桌機雙欄、地圖 | 每一項單獨驗收 |
| 5 清理 | 移除 CDN 與舊 JS、收緊 CSP、文件定稿 | CSP 不再允許三個 CDN 網域 |

第 1 階段刻意不改外觀：先把「改了會壞」的風險（測試、建置、訊息）處理掉，再開始動畫面。

## Risks / Trade-offs

| 風險 | 影響 | 對策 |
|------|------|------|
| htmx 4 行為與文件不符 | 第 2、3 階段的做法要調整 | 第 1 階段先驗證；退路是 2.0.8 |
| Tailwind 4 升級改變既有樣式 | 第 1 階段外觀跑掉 | 升級前後對 12 個主要頁面截圖比對 |
| 片段端點漏掉權限檢查 | 越權讀寫 | 片段與整頁走同一個 controller 方法；每個端點補 `@WebMvcTest` 的 403 案例 |
| 新舊樣式並存期間畫面不一致 | 第 3 階段中途的觀感 | 以「頁」為單位替換，導覽與版面在第 2 階段先統一 |
| 瀏覽器下限提高 | 舊裝置無法使用 | README 與登入頁註明；上線前看一次實際流量的瀏覽器分布 |
| Spring Boot 3.2.2 過支援期 | 安全修補 | 獨立的後端 change，不在這裡處理 |
| JS 行數目標達不到 | 無 | 行數是估計值，不是驗收條件 |

## Migration Plan

- 每個階段一個以上的 PR，每個 PR 都能單獨上線與回復。
- 第 1 階段的 Tailwind 4 與 esbuild 用獨立 PR，出問題可以單獨 revert。
- 第 3 階段每替換一頁就上線；舊模板與舊 JS 在同一個 PR 刪除，不留開關。
- 沒有資料遷移。

## Open Questions

1. ~~行程的「旅途中」判斷用哪個時區？~~ 2026-11-21 定案：看的人的時區（見下方「已定案（2026-11-21）」）
2. ~~離線可讀的範圍：只有路線與文件，還是包含花費？~~ 2026-11-23 定案：開過的行程頁都能看，含花費；文件只有清單（見下方）
3. ~~即時更新用 SSE 是否足夠，或需要 WebSocket？~~ 2026-11-23 定案：SSE（見下方）

## 已定案（2026-11-23，第 4 階段開始前）

第 3 階段做完、還沒上線。使用者決定把剩下的全部做完、驗證完，再一起上線。

| 項目 | 決定 |
|------|------|
| 範圍 | 第 4 階段五項全做、第 5 階段、`tasks.md` 3.12 的修正、結算的「付款紀錄」、Spring Boot 升級 |
| 順序 | 清理與 CSP 收緊（5.1、5.2）提前到第 4 階段之前；Spring Boot 升級排最後；文件定稿最後做 |
| 離線可讀 | 開過的行程頁都能看，含花費。文件只有清單，不存檔案：檔案的簽名網址一小時就失效，存下來的連結離線時也打不開 |
| 即時更新 | SSE：瀏覽器的 `EventSource` 加 Spring 的 `SseEmitter`。事件只說「哪一區有人改了」，不帶內容；收到的頁面用自己的權限重新取那一區。單一執行個體才成立（Railway 現在是一個） |
| 地圖 | Leaflet 加開放街圖，不用 Google 的金鑰（金鑰只在伺服器端，放到瀏覽器要另外設定網域限制與計費） |
| 結算 | 上線前修掉：另開 change `payment-records`，新增付款紀錄的資料表 |
| 分支與提交 | 照舊：每一批驗證通過後本機提交，不 push |

做法上的決定（都對照過程式碼）：

- **不開 esbuild 的 `splitting`**。試過：會切出 6 個共用小檔，首次載入變成兩層請求；頁面模組變成晚載入之後，72 處等 `data-app-js="ready"` 的 E2E 會有競態。改成另外的進入點（`sortable`、`date-range`、`map`），網址由模板的 `<meta>` 給（Spring 加版本雜湊），頁面上出現那個元素時才 `import()`。
- **即時更新的事件從 service 發出**，web 層在交易提交之後接（`@TransactionalEventListener`）。各 controller 的 `saved()`／`changed()` 是各自的私有方法，從那裡發會漏掉待辦勾選、路線排序、行程編輯與刪除、接受邀請、離開行程、沒有 JavaScript 的寫入，以及全部 REST 寫入端點。
- **重新取一區用自訂標頭 `X-WeGo-Refresh`**，不用 `HX-Request`（路線頁的那個條件已經代表「換天」），也不用查詢參數（會被記成登入後的落地頁）。
- **桌機面板停靠的門檻是 1280px**。導覽 176px 加面板 440px 之後，1024px 寬的內容只剩約 408px。1024～1279px 維持鎖住頁面的右側面板。
- **離線的快取只在按下登出、換人登入時清**，另設 14 天上限。不在「被帶到登入頁」時清（登入逾時是常態，那樣隔天出門就什麼都沒有）；不用 `Clear-Site-Data`（會連主題設定與 worker 本身一起清掉，Safari 17 才支援）。
- **沒登入開不存在的網址**：授權規則不放寬，只換 `AuthenticationEntryPoint`——對不上任何 controller 路徑的網址回 404，其他照舊帶去登入。判斷錯的結果是多看到一次登入頁或 404，不會讓沒登入的人進到頁面。
- **三個功能開關**（`wego.features.live-updates`、`offline`、`assistant-streaming`）：一次上線的變動大，出問題時可以只關掉一項，不必退版。

### 助手回覆串流的做法（2026-11-28，4.1）

- **會拒絕問題的檢查都在串流開始之前**（功能開關、輸入、成員、頻率、名額），在請求的執行緒上做完，結果是和原本端點一樣的 JSON 錯誤。串流一開始狀態碼就是 200，之後的失敗只能寫在串流裡（`error` 事件）；所以能在前面知道的都放在前面。
- **`SseEmitter` 只在 controller 這一層**（`EmitterSink`）。service 拿到的是 `ChatStreamSink`（`text`／`done`／`failed`），不知道回應怎麼送出去。
- **三種事件**：`delta {"text"}`、`done {"reply","sources"}`、`error {"status"}`。`done` 帶完整的回覆：頁面最後以它為準，中間漏掉一段也不會留下殘缺的內容；來源只有最後才知道，不另外開一種事件。`error` 只帶 503 或 504，不帶底層的訊息。
- **專用的 executor，8 條、不排隊**。Gemini 的連線池每個目的地 10 條，留兩條給一次回覆的端點。排隊的問題在使用者看來是沒有反應的等待，不如立刻說「現在沒辦法回答」。範例行程另外限 3 個，訪客佔不滿會員的名額。
- **聽的人離開不是模型失敗**。斷路器的門檻是 3：把「使用者關掉面板」算進去，三個人關掉就會讓所有人的助手停 5 分鐘。寫不出去時丟 `ListenerGoneException`，`GeminiClientImpl` 停止讀取、關閉連線、不記失敗。
- **範例行程的額度**：開始時預留。模型沒寫完 → 歸還；一個字都還沒送出對方就離開 → 歸還；已經送出內容之後對方離開 → 算用掉（否則看一半就關掉可以無限問）。
- **頁面用 `fetch` 讀串流，不用 `EventSource`**：`EventSource` 只能 GET、不能帶 CSRF 標頭與請求內容。事件的解析是純函式（`lib/sse.js`）。
- **退路**：串流的網址回 404 或 405（功能關掉、或舊版的伺服器）時改問原本的端點，這一頁之後都不再試。其他錯誤（429、403、503）就是這個問題的結果，不重問。
- **`aria-busy` 維持到回覆完整**：邊收邊重畫時每一段都播報會很吵；完成時播報一次。
- **串流收尾的 dispatch 不再做一次授權**（`dispatcherTypeMatchers(ASYNC).permitAll()`）：ASYNC 只有容器會發，對象是已經通過檢查的請求。不加的話，串流期間登出或 session 逾時，收尾會被當成沒登入的新請求，在已經送出的回應上轉向登入頁而丟例外。即時更新（4.2）也需要它。
- **這台機器驗證不了的**：Railway 的代理會不會把串流緩衝起來（回應帶了 `X-Accel-Buffering: no` 與 `Cache-Control: no-store`）、真的 Gemini 送來的格式。測試用的是照文件寫的串流內容與 `MockGeminiClient`。上線後要看；有問題時關掉 `WEGO_FEATURE_ASSISTANT_STREAMING`。

## 已定案（2026-11-21，第 3 階段開始前）

| 項目 | 決定 |
|------|------|
| Spring Boot 升級 | 延到介面重構結束之後（原本排在第 3 階段開始前）。目前 3.2.2 已過支援期，重構結束後第一件事 |
| 「今天」與「旅途中」 | 用看的人的時區。瀏覽器把時區存在 cookie `wego_tz`，伺服器用它算今天（`ViewerTime`）；沒有 cookie 時用台北時間。出發日與回程日當天都算旅途中（`TripPhase`） |
| 分支與提交 | 繼續疊在 `ui-refactor`；每一批驗證通過後本機提交，不 push |
| htmx | 維持 4.0.1（ADR-004 的重新評估） |

實作時對 Decision 5、7 的補充：

- Decision 5（抽屜有網址）：沒有 JavaScript 時不是「退回整頁表單」，而是同一個回應——清單頁加上已經展開的抽屜，取消與 ✕ 是回清單的連結。直接開啟網址、重新整理、沒有 JavaScript 三種情況因此是同一條路。歷史紀錄由 `lib/sheet-route.js` 自己管，htmx 的歷史功能關閉。
- Decision 7（demo 共用模板）：攔下寫入的是 servlet filter（`DemoWriteFilter`），不是 `HandlerInterceptor`；回應不是片段，而是讓頁面顯示登入提示的事件。demo 的 model 是 `canEdit=true`、`isOwner=false`：畫面與正式版一樣看得到寫入的入口，點了才出現登入提示（`canEdit=false` 的話 demo 會變成唯讀的樣子，看不出產品能做什麼）。

## 已定案（2026-11-18）

使用者把第 0 階段的確認項交給 Claude 決定，並決定人工驗證延到重構完成後。

| 項目 | 決定 |
|------|------|
| 設計方向 | 照 `docs/ui-design-guide.md` v3 與提案頁 |
| 改名 | 景點→路線、分帳→花費、代辦→待辦；只改顯示文字 |
| 瀏覽器下限 | Safari 16.4、Chrome 111、Firefox 128 |
| `demo-full-session` | 立即封存，不補完鏡像 |
| Spring Boot 升級 | 另開 change，排在第 1 階段上線後、第 3 階段開始前 |
| 助手入口 | 改放頁首右側，不用浮動按鈕（提案頁原型尚未跟著改） |
| Safari／iOS 實機與螢幕閱讀器驗證 | 延到第 5 階段（`tasks.md` 5.4）；期間用 Playwright 的 WebKit、Firefox project 自動檢查 |
