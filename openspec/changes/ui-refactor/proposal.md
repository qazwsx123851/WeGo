## Why

WeGo 的介面是分好幾個階段疊上去的，有三件事從來沒有被決定過，現在全部反映在使用體驗上。

1. **產品在手上是什麼**：出發前坐著規劃、旅途中單手查看、回來之後結帳，三個時刻要的東西不同，現在是同一個畫面。設計文件規定的內文字級是 14px，旅途中單手看偏小。
2. **導覽長什麼樣**：全站導覽（`bottom-nav`）與行程導覽（`trip-pill-bar`）混著掛。行程內 11 個頁面只有 3 個掛行程導覽（`trip/view`、`activity/list`、`activity/detail`），9 個新增／編輯頁沒有任何導覽，結算與統計只能從按鈕進去，刪除行程有 API 沒有介面入口。
3. **瀏覽器怎麼跟伺服器說話**：JS 裡有 22 處 `location.reload()`；26 則 `addFlashAttribute` 訊息只有少數頁面會顯示；別人修改資料時畫面不會更新；助手回覆是整包收到後假裝打字。

元件層也因此發散：按鈕有 136 種 class 寫法、通知有 5 套實作、約 12 個對話框只有 2 個鎖住焦點、E2E 約 280 個選擇器裡模板沒有任何 `data-testid`。

設計方向、導覽、五個畫面與元件已經做成可操作的提案頁：`docs/design-system/wego-ui-kit.html`。這份 change 把它落地。

## What Changes

- **設計語言換成「航廈」**：實心表面、鈷藍主色、指標黃只給主要動作、路線色做分類、翻牌數字；玻璃效果只留給浮動層。token 的唯一來源是提案頁的 `:root`。
- **導覽收斂成兩條線**：
  - 全站：行程、花費、文件、我的（`/dashboard` 與 `/trips` 合併成「行程」）
  - 行程內：總覽、路線、花費、文件、待辦，每一頁都掛，當前頁有標示
  - 顯示文字改名：「景點」→「路線」、「分帳」→「花費」、「代辦」→「待辦」。**URL 不改**。
  - 成員移到頁首頭像；結算與統計併入「花費」；補上刪除行程的入口
- **行程總覽依時間換內容**：出發前、旅途中、回程後三種狀態。
- **9 個新增／編輯頁改成抽屜**（桌機為側邊面板），網址保留，可直接連結。
- **局部更新取代整頁重載**：導入 htmx，表單送出後只換清單或那一列；`location.reload()` 歸零。
- **伺服器訊息統一出口**：每一則 flash 訊息在任何頁面都會顯示成通知；錯誤通知不自動消失。
- **元件收斂**：約 10 個自訂元素 + Thymeleaf 片段，取代全域 JS 物件與重複實作。
- **正式版與 demo 共用模板**：刪除 `templates/demo/**` 的複本，寫入請求由攔截器統一回登入提示。
- **套件**：
  - 保留：Spring Boot + Thymeleaf、SortableJS（改由 npm 打包）
  - 升級：Tailwind 3.4 → 4
  - 新增：htmx 4、Cally、esbuild、`@axe-core/playwright`
  - 移除：anime.js、Lottie、Chart.js、flatpickr、`theme-engine.js`、重複的 `output.css`
  - 不採用：React、Vue、Alpine
- **BREAKING（瀏覽器下限）**：Safari 16.4、Chrome 111、Firefox 128（Tailwind 4 的需求）。已於 2026-11-18 定案。
- **後段體驗升級**（各自獨立）：離線可讀、別人修改時即時更新、助手回覆串流、桌機雙欄、地圖。

## Capabilities

### New Capabilities

- `navigation`：全站與行程內的導覽模型、當前頁標示、抽屜的網址規則、功能入口的完整性。
- `design-system`：設計 token、元件清單、動效規則、無障礙驗收條件、主題。
- `interaction-feedback`：局部更新、樂觀更新與還原、伺服器訊息出口、載入／空／錯誤狀態、排序的替代操作。

### Modified Capabilities

- `chat-ui`：助手面板改用共用的浮動層元件（鎖焦點、Esc 關閉、焦點回到開啟按鈕）；第 4 階段改為串流顯示。requirement 層級的變更在第 3、4 階段實作時以 delta spec 補上。
- `demo-session`：demo 路徑改為渲染正式模板（`isDemo=true`），寫入由攔截器統一攔下；行程導覽換成五項；新增 demo 文件頁；成員與單筆細節改在抽屜顯示。delta 見 `specs/demo-session/spec.md`。
- `personal-expense`：行為不變，新增與編輯改在抽屜完成；每日趨勢圖改由伺服器輸出 SVG（取代 `PLAN.md` 裡以 Chart.js 為前提的優化方案）。

## Impact

**Affected layers**

- **Template**：`templates/` 下 34 個正式模板（含 4 個片段檔）全部會動；`templates/demo/**` 10 個檔案（約 2,470 行）刪除；`fragments/components.html`、`fragments/layout.html`、`fragments/head.html` 重寫。
- **Static JS**：20 支檔案（9,906 行）改寫成 ES module 與自訂元素，預估降到 3,000 行上下（估計值）。
- **Frontend build**：`src/main/frontend`（Tailwind 4、esbuild）；`pom.xml` 的 `frontend-maven-plugin` 設定。
- **Controller (Web)**：新增回傳模板片段的端點變體（htmx 請求回片段、一般請求回整頁）；`HomeController` 的 `/dashboard` 轉向；demo controller 改用正式模板。
- **Service / ViewHelper**：新增行程時間狀態（出發前／旅途中／回程後）的判斷；統計圖的 SVG 資料整理。
- **Config**：`SecurityConfig.java` 的 CSP（第 5 階段移除 `unpkg.com`、`cdn.jsdelivr.net`、`lottie.host`）；demo 寫入攔截器。
- **E2E**：`e2e/tests/` 12 支 spec 的選擇器改用 `data-testid` 與角色；新增無障礙檢查。

**Unaffected**

- **Repository / Entity / Database**：第 0–3、5 階段沒有 schema 變更，不需要 migration。文件依站點分組使用既有的 `Document.relatedActivityId` 與 `relatedDay`。
- **REST API**：既有 `/api/**` 端點的契約不變。
- **Permission / Role**：Owner／Editor／Viewer 的判定不變；抽屜與片段端點沿用原頁面的權限檢查，必須逐一確認。

**UI/UX**

- 整份 change 都是 UI/UX 工作。實作每一階段前**必須先 invoke `/ui-ux-pro-max` skill**，並以 `docs/ui-design-guide.md`（v3）與 `docs/design-system/wego-ui-kit.html` 為準。

**Risks**

- **htmx 4 還很新**（2026-08-28 發佈）。用到的功能是從官方文件查證的，沒有實戰經驗。第 1 階段先用一頁小範圍驗證，不順就退回 2.0.8。
- **Spring Boot 3.2.2 已過開源支援期**。升級會動到後端相依套件，排成獨立的後端工作，不和這份 change 綁在一起。
- **測試抓的是外觀**。動模板之前必須先補測試掛鉤，否則改樣式就會讓 E2E 失敗。
- **片段端點的權限與 CSRF**。新增的片段回應要走和整頁相同的 `PermissionChecker` 與 CSRF 設定。
- **`demo-full-session` change** 採「demo 模板鏡像正式模板」的做法，和這裡的「共用模板」方向相反。它已在 2026-11-18 封存（規格併入 `openspec/specs/demo-session/`），沒驗證完的項目移交給 `tasks.md` 的 1.1.4。
- **Thymeleaf SpEL**：所有模板改寫都要遵守 `CLAUDE.md` 的規範（`?.`、不在 `${}` 內用 `@{}`）。
