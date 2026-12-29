# Changelog

所有專案的重要變更都會記錄在這個檔案中。

格式基於 [Keep a Changelog](https://keepachangelog.com/zh-TW/1.0.0/)，
版本號遵循 [Semantic Versioning](https://semver.org/lang/zh-TW/)。

## [Unreleased]

### 助手在手機上是一整頁（2026-12-29）

- 1024px 以下，助手不再是從底部升起的抽屜：打開時滿版淡入，用右上角的 ✕ 關閉（外接鍵盤的 Esc 也可以）。把手、往下拖曳關閉、點遮罩關閉都拿掉了。1024px 以上的側邊面板與其他抽屜（花費、待辦等）不變
- 打開後，背景的頁面完全不顯示：滑動時不會再看到它在動。手指只能捲動對話與「可以這樣問」那一列
- 點輸入框時標題留在原位，輸入列與對話跟著鍵盤往上移；送出後鍵盤收起，輸入列回到原位。iPhone 不再把整個畫面往上推
- 打字時按「查最新資訊」不會收起鍵盤
- 每一頁的鍵盤設定從 `resizes-content` 改成 `resizes-visual`：Safari 27.3 開始支援前者，但會讓頁面滑動、跳動。Android 上其他抽屜因此不再隨鍵盤縮短，改由瀏覽器把欄位捲到看得見的地方

### 助手在手機上跟著鍵盤（2026-12-28）

- 1024px 以下打開助手改為 100% 滿版對話視窗，且在手機上打開時不再自動跳出鍵盤：先完整呈現對話與單行橫滑的「可以這樣問」，點擊輸入框後鍵盤才由下往上長出
- iPhone（Safari／Chrome）鍵盤出來時，底層頁面捲動鎖死不外露，助手面板對齊 iOS 原生鍵盤曲線（`280ms cubic-bezier(0.32, 0.72, 0, 1)`）絲滑推升並佔滿鍵盤以上可見範圍；「可以這樣問」在打字時平滑收合，字數統計平時隱藏、達 70%（350 字）才提示
- 手機上送出問題、點選「可以這樣問」或「再問一次」後自動收起鍵盤，把完整畫面讓給串流回覆閱讀
- 鍵盤出現、收起時，對話原本停在最後一則的話仍然停在最後一則

### 助手的模型（2026-12-23）

- 助手的模型從 `gemini-4-hydrogen` 換成 `gemini-helium`（Google 2026-12-18 推出；ID 沒有世代數字）。價格相同（每百萬 token 輸入 $1.50、輸出 $7.50），預設的思考等級下輸出的 token 較少。請求的內容沒有改。Railway 上如果設了 `GEMINI_MODEL`，要改的是那個變數；要退回去就把它設成 `gemini-4-hydrogen`

### 安全（2026-12-15）

- 行程裡「還沒加入的人」的名單與備註（`GET /api/trips/{tripId}/ghost-members`）只給這個行程的成員：之前只要登入、知道行程的 ID 就讀得到，離開或被移除的人也是。拿分享連結看行程的人讀不到備註
- 登入時的 log 只記使用者的 ID，不再記 email（已經寫進去的要等 Railway 的 log 過期）
- 邀請連結的 token、還沒加入的人的名字不再寫進 log

### 外觀的切換先收起來（2026-12-10）

- 「我的」不再顯示「外觀」（淺色／深色／跟著裝置）的選擇，頁面一律是淺色
- 只收起入口：暗色主題的樣式與程式都還在，之後可以再打開。之前在自己的瀏覽器選過深色或跟著裝置的人，仍然照當時選的顯示

### 設計升級成 4.0「旅誌航廈」（2026-12-09）

- 配色從「日落海岸」換成「旅誌航廈」，亮暗兩個主題都換。亮色：和紙米白的底、炭墨黑的字、朱柿紅主色、柚子黃行動色；暗色：燒杉炭黑、暖新聞紙白、燈籠柿橘、黃銅，表面不再帶藍青色
- 亮色主題的主要按鈕與選取狀態改成暖白字（朱柿紅放得了白字，4.65:1）；暗色主題維持深色字
- 看板（首頁的那一塊、行程總覽的頁首、短片的畫面）：亮色從淺潟湖色改成旅券亞麻紙、暗色改成暖胡桃炭；多一圈細框，陰影換成自己的、較輕的 `--board-elev`（原本用抽屜等級的陰影，看起來浮腫）；留白 22px → 24px。看板上的文字按鈕（「先看範例行程」）改成一小塊面板的樣子
- 翻牌格改成烤漆炭黑，上半格受光、下半格在接縫底下有陰影，看起來是立體的
- 字：`h1`、`h2` 的字距從 0.01em 改成 −0.015em；行程卡上的行程名稱、抽屜標題、對話框標題從 900 降到 700（小尺寸的中文字用 900 會糊）；看板數字的小標與登機證兩端的小字改成 600、字距 0.04em
- 登機證兩側的缺口在卡片內側多一條細線；暗色主題的地圖底圖帶一點暖色；首頁短片裡畫的河川有自己的顏色
- 錯誤、提醒、成功、八個分類色都換成同一個色溫的值；分頁圖示、手機瀏覽器上下列的顏色一起換
- 新增 token：`--flap-lit`、`--board-elev`、`--map-water`。色值與用途在 `docs/ui-design-guide.md`（4.0）第 2 節；`docs/design-system/wego-ui-kit.html` 換成 4.0 的版本
- 版面、導覽、動效、常態規則沒有變

### 設計指南補齊成目前的實作（2026-12-09）

- `docs/ui-design-guide.md` 3.2.2：只改文件，介面沒有變。補上每個色彩 token 的值（含 hover、淺底、玻璃、遮罩、陰影）、哪個顏色用在哪裡、固定比例的混色、token 以外寫著色碼的地方、字重與行高、元件自己的圓角與尺寸、每個元件用的顏色，新增 6.9「看板與翻牌」、6.10「首頁、登入、錯誤頁」
- `docs/design-system/wego-ui-kit.html`（當初的設計提案頁）跟著正式站更新：色值換成「日落海岸」（亮暗都換）、看板跟著主題走而翻牌格與手機外框維持深色、主題預設淺色（不再跟著裝置）、色票多一組「看板與翻牌」、畫面上的名稱改成 Plan Pin。版面與元件仍是提案當時的樣子

### 主題預設改成淺色（2026-12-09）

- 沒有在「我的」選過外觀的瀏覽器，原本跟著裝置（裝置是深色就顯示深色），現在一律顯示淺色
- 「我的」的外觀選項順序改成：淺色、深色、跟著裝置。想跟著裝置的人要自己選一次；已經選過淺色或深色的人不受影響
- 手機瀏覽器上下列的顏色改成跟著實際顯示的主題，不再只看裝置

### 配色換成「日落海岸」（2026-12-09）

- 全站的顏色從鈷藍配冷灰藍，換成沙色的紙、深海色的墨、珊瑚主色，指標黃不變；亮暗兩個主題都換。原本幾乎所有顏色都在同一個藍紫色相上，看起來像 AI／SaaS 產品，不像旅遊
- 主要按鈕、選取狀態是珊瑚色，上面的字是深色（珊瑚放不了白字）；連結用較深的珊瑚
- 首頁的看板、短片的畫面、行程總覽的頁首在亮色主題不再是整塊深色，改成淺潟湖色；暗色主題是深海色。翻牌格維持深色，兩個主題都一樣
- 跟著動的顏色：錯誤與「需支付」改成莓紅、提醒改成偏金的棕、餐飲的分類色從橘改成琥珀（都是為了不跟珊瑚混在一起）；標誌的圖釘是紅色
- 分頁圖示、手機瀏覽器上下列的顏色一起換
- 新增 token：`--flap`、`--flap-ink`、`--flap-seam`、`--flap-lamp`（翻牌格）、`--board-paper`、`--board-print`（短片裡的紙張）；移除 `--board-seam`。色值與用途在 `docs/ui-design-guide.md` 第 2 節

### 首頁短片：章節底下的進度改成航線（2026-12-08）

- 五個章節底下原本各有一條會填滿的細線，換成一條貫穿五章的航線：虛線上下交替地從一站彎到下一站，目前這一章的那段有一架飛機沿著線飛，飛過的變成實線，飛到下一站就換下一章
- 暫停、滑鼠停在章節上、分頁在背景時飛機停在半路；「減少動態效果」時飛機停在這一章的中間、不飛也不換場
- 沒有新增套件與外部來源：線由 `js/pages/home.js` 依章節的寬度畫，動作全部是 `components/reel.css` 的 CSS

### 首頁：右邊整欄留給短片（2026-12-08）

- 右上角的範例行程卡（登機證）移除。看範例行程的入口是看板上的「先看範例行程」，照舊
- 桌機（≥ 1024px）：看板與短片左右各半、等高，在視窗中間；整頁最寬從 1120px 改成 1280px，短片的畫面最大 572×350（原本 444×272）。畫面固定是 360：220 的比例，任何寬度都不會拉伸或裁切
- 1024px 附近看板上的名稱原本會折成兩行，現在縮小字級排成一行
- 手機：看板下面直接是短片，第一個畫面就看得到
- 首頁不再讀範例行程的資料（`HomeController` 只剩 `signedIn`）

### 分享連結：不用登入就能看行程（2026-12-08）

- **新功能**：行程的建立者與編輯者可以在成員抽屜「開啟分享」，得到一個連結。拿到連結的人不用登入、不用帳號，就能看這個行程的每一頁——總覽、路線、花費、結算、文件（含檔案）、待辦、成員名單——但不能修改，也不會成為成員
- 一個行程一個連結，沒有期限；「停止分享」之後連結立刻失效，正在看的人下一頁會看到「這個分享連結已經停止」。再分享是新的連結，舊的不會復活
- 分享中的行程，總覽的看板上有「連結分享中」（成員都看得到）；連結本身只有建立者與編輯者拿得到
- 透過連結看的人：每一頁最上面有一句「這是分享給你的行程，只能看，不能修改。」；沒有助手、沒有「個人」花費、不會即時更新（重新整理才是最新的）、不能離線看。已經是成員的人開連結，照自己的身分進行程
- 和邀請連結是兩回事：邀請是「加入」（要登入、成為成員、有期限），分享是「給人看」
- **資料庫**：新增 `share_links` 表（`docs/sql/share_links.sql`；只有新增、可以重複執行）。正式資料庫已在 2026-12-08 執行；沒有這張表時啟動失敗（`docs/RUNBOOK.md` 第 25 項）
- 做法與考慮過的其他做法在 `docs/software-design-document.md` 的 ADR-011；寫頁面時要注意的在 `docs/CONTRIB.md`「分享連結」
- 測試：Java 新增 `ShareLinkServiceTest`、`ShareLinkRepositoryTest`、`ShareViewerFilterTest`、`ShareAccessTest`、`ShareLinkIntegrationTest`，並補了權限、成員抽屜的案例；JS 新增 `share.test.js`；E2E 新增 `share.spec.ts`（7 個案例，五個瀏覽器設定都跑）

### 產品改名為 Plan Pin（2026-12-02）

- **名稱**：畫面上的 WeGo 都改成 Plan Pin——每一頁的標題、首頁、登入頁、導覽、行程清單的說明、助手的自我介紹（提示詞）、`/api/health` 的 `application`、範例行程的機票、訂房確認與兩張票券
- **標誌**：看板上的一格翻牌，做成地圖上的圖釘，中間一顆指標黃的燈（`fragments/ui/brand.html`、`components/brand.css`、`--brand` 三個 token）。分頁圖示換成同一張圖
- **首頁的看板**：字樣是 `PLAN·PIN`，中間那一格是燈（`<wego-flap>` 的值裡寫間隔號；`flap.css` 的 `[data-lamp]`）；320px 起八格排成一行
- **導覽與登入頁**：桌機導覽的頂端是標誌加名稱；登入頁是標誌，名稱在標題裡
- 瀏覽器上方的顏色（`theme-color`）從重構前的天空藍改成頁面的底色，亮暗各一個
- **沒有改的**：網址、Railway 的網域、資料庫、程式裡的識別字（`com.wego`、`<wego-*>`、`WeGo.ui`、`X-WeGo-*`、cookie 與快取的名字、`wego.*` 設定、`WEGO_*` 環境變數）。已經登入的人、存在裝置上的離線頁面都不受影響
- 要另外手動做的：Google OAuth 同意畫面上的應用程式名稱（在 Google Cloud Console 改）

### 這一版的重點（介面重構，2026-11-18～28；還沒上線）

整個介面重寫了一次。既有的頁面網址照常能用（`/dashboard` 轉到 `/trips`）；資料庫只多一張 `payments` 表，既有的資料表沒有改；沒有頁面使用的四個結算 API 移除了。細節在下面各節；每一批做了什麼、量到什麼數字在 `openspec/changes/ui-refactor/baseline.md`。

- **新的介面**：設計語言「航廈」。兩條導覽（全站四項：行程、花費、文件、我的；行程內五項：總覽、路線、花費、文件、待辦），手機是底部的浮動列、桌機是左側直欄。顯示文字改成「路線、花費、待辦」
- **新增與編輯在抽屜裡**，每個抽屜有自己的網址（返回鍵、書籤、分享連結照常）；桌機 ≥ 1280px 時細節與助手停靠在頁面右側
- **寫入之後不再重新載入整頁**：只換掉受影響的區塊（htmx）；`location.reload()` 從 22 處到 0。伺服器的訊息有唯一的出口
- **新功能**：助手的回覆一段一段出現；別人修改時開著的頁面自己更新；開過的行程頁離線時也看得到；路線頁的地圖（開放街圖）；結算改成付款紀錄（付多少記多少，抵銷出來的轉帳也標得了）
- **修正**：登入不再蓋掉自己改的暱稱；登入的 session 真的保留 7 天（原本的設定沒有作用，實際是 30 分鐘）；沒登入開不存在的網址是 404；助手失敗時回錯誤狀態
- **前端的做法**：設計 token 加 Tailwind 4；10 個自訂元素；JS 是 ES module、由 esbuild 打包；移除 anime.js、Lottie、Chart.js、flatpickr 與所有 CDN。CSP 收緊到腳本與連線都只允許本站，沒有行內腳本
- **無障礙**：每一頁的每種狀態都過 axe（WCAG 2.2 AA），有違規測試就失敗；浮動層鎖住焦點、Esc 關閉、焦點返回；尊重「減少動態效果」；每一頁沒有 JavaScript 時仍然完整
- **Spring Boot 3.2.2 → 4.1.3**（開源支援到 2027-07-31）
- **瀏覽器下限**：Safari 16.4、Chrome 111、Firefox 128
- **首頁的短片**（2026-11-29）：「一個行程裡有」是五個場景的輪播，用縮小的介面演出路線、花費、文件、待辦、助手各一段操作；可以暫停、可以點章節，「減少動態效果」時是靜止的圖，沒有 JavaScript 時是清單。純 CSS 與 SVG，沒有動畫套件
- **部署時要做的**：先在 Supabase 建 `payments` 表；Railway 不要另外填 Start Command。順序在 `docs/RUNBOOK.md`「這一次上線」
- 測試：Java 1206 → 2033、JS 單元測試 0 → 158、E2E 130 個通過（另有 180 個原本就失敗）→ 五個瀏覽器設定 1452 個

### Tests - 測試
- 介面重構第 1 階段（進行中）：33 個正式模板與 JS 產生的元素加上 `data-testid`（命名規則見 `docs/testing-guide.md` 12.0）；E2E 不再使用樣式 class 當選擇器
- 新增 `e2e/tests/a11y.spec.ts`（`@axe-core/playwright`，WCAG 2.2 AA，預設只報告）與 `test:a11y`、`test:a11y:strict`、`test:engines` 指令
- `e2e/playwright.config.ts` 新增 `webkit`、`mobile-safari`、`firefox` 三個 project（只跑 `user-journey` 與 `a11y`）
- E2E 現在可以在本機跑完：5 個 project 共 319 個通過、0 失敗（原本的 spec 是 130 通過、180 失敗，原因列在 `openspec/changes/ui-refactor/baseline.md`）。修正包含日期欄位的填法、CSRF token 的取法、`e2e` 設定檔的 H2 保留字與限流、測試帳號建立的競爭
- 新增共用的測試基底 `e2e/fixtures/test.ts`（在本機回應第三方圖片、略過首次造訪導覽）與 `fillDate()`、`setActivityDate()`
- 新增 `e2e/tests/visual-baseline.spec.ts`（12 頁 × 2 種寬度 × 亮暗的截圖比對，設 `VISUAL_BASELINE=1` 才執行）
- 助手視窗與字數計數加上 `data-state`，開關按鈕加上 `aria-expanded`，測試不再斷言樣式 class
- 新增 `e2e/tests/frontend-build.spec.ts`、`server-messages.spec.ts`、`todo-htmx.spec.ts`（打包檔載入、伺服器訊息、htmx 局部置換的九項驗證），三支都在 Chromium、WebKit、Firefox 執行
- 新增 `LayoutAssertions`（`@WebMvcTest` 用）：驗證頁面經過共用版面、導覽種類正確、伺服器訊息只顯示一次；19 個 controller 測試類別套用
- Java 測試 1206 → 1252 個；E2E 319 → 394 個通過（5 個 project，0 失敗）
- 介面重構第 2 階段：新增 JS 單元測試（`cd src/main/frontend && npm test`，Node 內建的測試執行器，CI 會跑）與 `e2e/tests/components.spec.ts`（在元件頁 `/dev/ui` 上測元件的焦點與鍵盤行為，五個引擎）；`a11y.spec.ts` 掃 `/dev/ui`，有違規就失敗
- 新增 `e2e/tests/navigation.spec.ts`（E2E-NAV-001～011，五個引擎）；`LayoutAssertions.usesPageLayout(nav, item)` 讓每個頁面的 controller 測試都檢查導覽種類與目前項目
- `components.spec.ts` 新增選單、抽屜、對話框的 14 個測試（鍵盤、焦點、拖曳、疊層、減少動態效果）；`a11y.spec.ts` 在選單、抽屜、抽屜上的對話框開著時各掃一次 `/dev/ui`
- 新增 `e2e/tests/page-transitions.spec.ts`（E2E-VT-001～006，五個引擎）與換頁方向的單元測試（JS 單元測試 28 → 33）；`LayoutAssertions` 另外檢查每一頁標出自己在導覽上的位置
- 測試帳號的電子郵件改用 `uniqueEmail()` 產生：原本用時間組，平行的 worker 偶爾會組出同一個帳號而互相干擾
- 新增 `e2e/tests/components-controls.spec.ts`（E2E-UI-060～086，26 個，五個引擎）：按鈕、表單欄位、分段選擇與分頁、金額、日期範圍、排序、翻牌、卡片與清單、空狀態／骨架／錯誤區塊，含沒有 JavaScript 時的樣子。`a11y.spec.ts` 新增 E2E-A11Y-009／010（控制項的其他狀態）。JS 單元測試 13 → 28 個（金額與日期範圍的規則）
- 介面重構第 3 階段批 1：新增 `e2e/tests/sheet-route.spec.ts`（E2E-SHEET-001～011，五個引擎：抽屜的網址、返回與往前、直接開啟、重新整理、沒有 JavaScript、焦點）；`todo.spec.ts` 重寫成明確的斷言（E2E-TODO-001～011，含 demo）；`todo-htmx.spec.ts` 新增樂觀更新與分頁篩選；`a11y.spec.ts` 新增 E2E-A11Y-011、012（重構過的頁面的每一種狀態，有違規就失敗）。Java 測試 1257 → 1333
- 介面重構第 3 階段批 2：新增 `e2e/tests/trip-overview.spec.ts`（E2E-OV-001～012：三個階段各自的內容、每一列通往哪裡、長文字不會撐寬頁面、demo）；`a11y.spec.ts` 的嚴格清單加入總覽的八種狀態；新增 fixture `createTripThroughApi()`（可以建立已經出發或已經結束的行程）、`addStopThroughForm()`、`localDay()`
- 介面重構第 3 階段批 3：`activity.spec.ts` 重寫成 E2E-ROUTE-001～018（一天一頁的分頁、抽屜的網址、搜尋地點、驗證、複製、刪除、鍵盤與上移下移排序、排序失敗還原、最短順序的預覽與套用、重新計算、天氣、demo、沒有 JavaScript）；`sheet-route.spec.ts` 新增 E2E-SHEET-012；`a11y.spec.ts` 的嚴格清單加入路線頁的十一種狀態；`ActivityWebControllerTest` 重寫（63 個），新增 `RouteViewHelperTest`、`RouteTextTest`、`StopFormTest`。fixture `createTestActivity()`、`addStopThroughForm()` 改成直接送出表單（不開頁面），`setActivityDate()` 移除
- 介面重構第 3 階段批 4：`expense.spec.ts` 重寫成 E2E-EXPENSE-001～017（空狀態與第一筆、只填金額、依日期分組與各幣別小計、驗證沒過再改正、三種分攤方式的即時說明、抽屜的網址、編輯、刪除、從一站記一筆、分頁、demo、沒有 JavaScript、長文字）；`user-journey.spec.ts` 的「記一筆」改在抽屜裡完成；`a11y.spec.ts` 的嚴格清單加入花費頁的十四種狀態；`ExpenseWebControllerTest`、`ExpenseViewHelperTest` 重寫，新增 `ExpenseFormTest`；新增 fixture `addPersonWithoutAccount()`、`addExpenseThroughApi()`。Java 測試 1425 → 1497、JS 單元測試 39 → 52、E2E 923 → 929（922 通過、7 略過）
- 介面重構第 3 階段批 5：`personal-expense.spec.ts` 重寫成 E2E-PE-001～010（空狀態與第一筆、驗證沒過、預算的三種程度、分攤的部分、編輯與刪除、伺服器畫的圖、抽屜的網址、沒有 JavaScript、demo、手機寬度）；新增 `settlement.spec.ts`（E2E-SETTLE-001～009，含標記失敗還原）；`expense.spec.ts` 新增 E2E-EXPENSE-016～018（統計）；`a11y.spec.ts` 的嚴格清單加入統計、結算、個人花費共二十二種狀態；新增 `ExpenseChartViewHelperTest`、`SettlementViewHelperTest`、`PersonalExpenseViewHelperTest`、`PersonalExpenseFormTest`、`DemoSettlementControllerTest`，`SettlementWebControllerTest`、`PersonalExpenseWebControllerTest` 重寫
- 介面重構第 3 階段批 6：`document.spec.ts` 重寫成 E2E-DOC-001～010（空狀態與第一份、上傳的進度、送出前與伺服器的錯誤、依站點與日期分組、圖片與 PDF 的細節、刪除、抽屜的網址、沒有 JavaScript、總覽的今日文件、demo、手機寬度），加入跨引擎清單；`a11y.spec.ts` 的嚴格清單加入文件頁的十一種狀態；新增 `DocumentViewHelperTest`、`DemoDocumentControllerTest`，`DocumentWebControllerTest` 重寫；JS 單元測試 52 → 61（`upload.test.js`）；`e2e` profile 的檔案改存在記憶體（原本上傳一定失敗，舊的測試沒有發現）；等換頁轉場結束的寫法收成 `fixtures/test-setup.ts` 的 `transitionOver()` 一份（原本六份，有競爭，沒有 JavaScript 的測試偶爾點不到東西）

- 介面重構第 3 階段批 7a：新增 `member.spec.ts`（E2E-MEM-001～013：成員抽屜的開關與網址、邀請連結的產生與複製、還沒有帳號的人、邀請頁與加入、改角色、移出、合併、成員自己離開、沒有 JavaScript、demo、手機寬度、不能用的連結），兩個人的情況用兩個瀏覽器 context 實際跑，加入跨引擎清單；新的 fixture `joinTrip()` 讓第二個帳號以 Editor 或 Viewer 加入行程；`a11y.spec.ts` 的嚴格清單加入成員抽屜與邀請頁的九種狀態；新增 `MemberViewHelperTest`，`MemberWebControllerTest`、`InviteControllerTest` 重寫（Owner／Editor／Viewer 對每個動作的結果）
- 介面重構第 3 階段批 7b：`trip.spec.ts` 重寫成 E2E-TRIP-001～012（清單的三個分組、空狀態、在抽屜裡建立行程並在日曆上選日期、欄位旁的錯誤、不是圖片的封面、行程設定存檔後總覽與分頁標題跟著變、刪除前的確認、設定與刪除只有建立者能做、沒有 JavaScript 的整條路徑），加入跨引擎清單；原本的斷言多半是「還在表單頁或有錯誤訊息就算過」。`navigation.spec.ts` 的首次造訪導覽改測說明卡；fixture `fillDate()`（flatpickr）換成 `setTripDates()`，`prepareContext` 改用 cookie 關掉說明卡；`a11y.spec.ts` 的嚴格清單加入行程清單與行程表單的八種狀態；新增 `TripListViewHelperTest`，`TripControllerTest` 的清單、表單、刪除重寫（Owner／Editor／Viewer）。E2E 偶發的「開頁面等 `load` 逾時」找到原因（外部字型的請求卡住）：`prepareContext` 替 Google Fonts 與 jsDelivr 的請求加上期限與快取
- 介面重構第 3 階段批 8：新增 `across-trips.spec.ts`（E2E-ALL-001～006：每個幣別各自的可以收回與還要付、行程列上的數字和行程花費頁一樣、文件依行程分組與「看全部」、用名稱搜尋、看不到別人行程的文件、手機版面）；`profile.spec.ts` 重寫成 E2E-PROFILE-001～007、`dark-mode.spec.ts` 重寫成 E2E-DARK-001～006，都加入跨引擎清單。原本的斷言多半是「畫面上有 main 就算過」。新增 `GlobalExpenseViewHelperTest`、`theme.test.js`；`GlobalExpenseServiceTest` 與三個 controller 的測試重寫
- 介面重構第 3 階段批 9：`chat.spec.ts` 重寫成 E2E-CHAT-001～012（入口只在行程的頁面、焦點與 Esc、等待中與回覆、Enter／Shift+Enter／輸入法、建議問題、字數與空白、每一種失敗與「再問一次」、查最新資訊與來源連結、回覆一律是文字、範例行程的三個問題、手機版面、真的端點），回覆由測試回答，加入跨引擎清單；新增 `assistant.test.js`（8 個）；`LayoutAssertions#usesPageLayout` 檢查助手只出現在行程的頁面；a11y 的嚴格清單加七種狀態
- 介面重構第 3 階段批 10：新增 `public-pages.spec.ts`（E2E-PUB-001～010：首頁通往登入與範例行程、看板上的名字是唯一的動畫、已登入的人看到「回到我的行程」、手機與桌機版面、除了字型不載入任何外部資源、登入頁的三種訊息與瀏覽器下限、404 與 400 的錯誤頁、沒有 JavaScript 也能用），加入跨引擎清單；新增 `ErrorPageTest`（每個狀態碼的說法、什麼時候可以再試一次、再試一次不會連到站外）；`HomeControllerTest` 改成實際渲染首頁、登入頁、錯誤頁；a11y 的嚴格清單加六種狀態
- 介面重構第 3 階段批 11：新增 `demo.spec.ts`（E2E-DEMO-001～003：沒登入的訪客從首頁走完整個範例行程、每個連結都留在範例裡、沒有請求失敗；新增用的網址不存在、直接送出的寫入被拒絕；沒有 JavaScript 也走得完），加入跨引擎清單；`user-journey.spec.ts` 補成完整流程（建立行程 → 排路線 → 記一筆 → 上傳文件 → 新增並勾掉待辦 → 標記已付到全部結清 → 改暱稱），並新增「九個新增／編輯網址直接開啟都是清單加抽屜」；a11y 檢查預設有違規就失敗（`npm run test:a11y`；只報告改用 `npm run test:a11y:report`）
- 上線前的修正（2026-11-28）：CI 新增 `e2e` 工作（Chromium 上跑全部 Playwright spec，含無障礙檢查）與 `docker` 工作（建置部署用的映像檔）；「建置輸出是不是最新」的檢查現在看得到沒加進版控的新檔；`npm install` 改成 `npm ci`
- 新增 `UnknownPageEntryPointTest`、`SessionSettingsTest`（從跑起來的伺服器讀回 session 設定）、`SignedInSuccessHandlerTest`、`DemoChatApiControllerTest`；`ChatServiceTest` 補上範例行程助手的案例、`RateLimitServiceTest` 補上額度的預留與歸還（含同時送出）。`public-pages.spec.ts` 的 E2E-PUB-009 改寫、新增 E2E-PUB-011。Java 測試 1786 → 1816
- 修正一個偶發失敗的測試：`DocumentWebControllerTest` 斷言頁面上沒有「503」，但頁面帶著隨機的 id，幾百次裡有一次剛好含這三個數字
- 清理與 CSP（2026-11-28）：E2E 的每個測試現在都監聽 CSP 違規（`e2e/fixtures/test.ts`），任何一頁有東西被擋下，測試就失敗；測試要替頁面加樣式改用 `addStyles()`（`page.addStyleTag` 會被擋）。新增 `ContentSecurityPolicyTest`（逐項斷言 CSP，多一個來源就失敗）、`LayoutAssertions#obeysContentSecurityPolicy`（每個頁面測試順帶檢查沒有行內腳本、事件屬性、`<style>`、CDN）、E2E-BUILD-004（行內腳本與樣式不會執行）、`csrf.test.js`。Java 測試 1816 → 1829、JS 單元測試 76 → 79、E2E 1233 → 1238 通過（5 個 project，0 失敗）
- 打包檔與功能開關（2026-11-28）：新增 `lazy-elements.test.js`、`features.test.js`、`FeatureFlagsTest`、E2E-BUILD-005～007（需要時才下載的檔案只在用得到的頁面下載、載不到時頁面照樣能用並且會再試、頁面列出開著的功能）。Java 測試 1829 → 1837、JS 單元測試 79 → 91
- 助手回覆串流（2026-11-28）：新增 `sse.test.js`、`ChatStreamServiceTest`、`ChatStreamApiControllerTest`、`ChatStreamApiControllerDisabledTest`、`AssistantStreamIntegrationTest`、`GeminiClientImplTest` 與 `ChatServiceTest` 的串流案例、E2E-CHAT-013～015 與兩個打真端點的案例；`a11y.spec.ts` 加上「回覆到一半中斷」。Java 測試 1837 → 1886、JS 單元測試 91 → 107、E2E 1256 → 1281
- 桌機面板停靠（2026-11-28）：新增 `e2e/tests/dock.spec.ts`（E2E-DOCK-001～009，五個引擎）與 `dock.test.js`。Playwright 桌機 project 的視窗寬度正好是 1280px，所以桌機上開抽屜的測試現在跑的是停靠的面板；E2E-SHEET-011、E2E-CHAT-002 改成看寬度。E2E-CHAT-006 改成等面板停好再強制點擊（原本靠瀏覽器把抽屜外框捲過去才點得到）。截圖基準加上 1440px（44 → 66 張）。JS 單元測試 107 → 114；E2E 1281 → 1326 個（1323 通過、3 略過）
- 路線頁的地圖（2026-11-28）：新增 `e2e/tests/map.spec.ts`（E2E-MAP-001～009，五個引擎；底圖在 fixture 裡用假圖磚，不連外）、`route-stops.test.js`、`RouteViewHelperTest` 與 `ActivityWebControllerTest` 的位置案例。截圖基準重錄路線頁的 8 張。JS 單元測試 114 → 121，Java 測試 1886 → 1888
- 別人修改時即時更新（2026-11-28）：新增 `e2e/tests/live.spec.ts`（E2E-LIVE-001～008，五個引擎，兩個瀏覽器互相看）、`live.test.js`、`TripEventHubTest`、`TripEventsControllerTest`、`TripEventsControllerDisabledTest`、`TripChangeRelayTest`、`LiveUpdatesAdviceTest`、`EmitterListenerTest`、`LiveUpdatesIntegrationTest`；六個 service 的測試斷言寫入之後發了哪一區的通知，六個頁面的 controller 測試加上「只重新取這一區」。E2E 的 fixture 預設不連事件串流，要測的 spec 用 `listenLive(context)`。Java 測試 1888 → 1941、JS 單元測試 121 → 131、E2E 1371 → 1411 個
- 離線可讀（2026-11-28）：新增 `e2e/tests/offline.spec.ts`（E2E-OFFLINE-001～012，Chromium 的兩個 project；其他 spec 全域擋掉 service worker）、`offline.test.js`（worker 的邏輯，不需要瀏覽器）、`OfflineReadingTest`、`OfflineReadingIntegrationTest`、`OfflineReadingDisabledTest`。Java 測試 1941 → 1975、JS 單元測試 131 → 155、E2E 1411 → 1435 個
- 付款紀錄（2026-11-28）：`SettlementServiceTest` 重寫（改用真的抵銷演算法；付款、固定匯率、暫存與權限）；新增 `BalancesTest`、`PaymentRepositoryTest` 與 `PaymentBackfillTest`（真的資料庫，轉換前後每個人的結餘相同）、`GhostMemberServicePaymentsTest`；`settlement.spec.ts` 的 004、005 改寫、新增 010（頁面過期時不記錄）。Java 測試 1975 → 2018、E2E 1435 → 1437 個

### Changed - 變更
- 助手的模型從 `gemini-2.5-flash` 換成 `gemini-4-hydrogen`（2026-11-29）：2.5 Flash 已被 Google 棄用，最早 2026-12-01 下架。可以用 `GEMINI_MODEL` 換別的模型，不用改程式
- 三個功能開關（介面重構 4.0）：即時更新、離線可讀、助手回覆串流各有一個環境變數（`WEGO_FEATURE_LIVE_UPDATES`、`WEGO_FEATURE_OFFLINE`、`WEGO_FEATURE_ASSISTANT_STREAMING`，預設開），設成 `false` 後重啟就能單獨關掉，不用退版。這三個功能本身在後面幾批
- 助手的回覆邊寫邊顯示（介面重構 4.1）：不用等整段寫完。寫到一半斷掉時，已經出現的部分會留著並標示不是完整的回答，可以再問一次。新端點 `POST /api/trips/{id}/chat/stream`、`POST /api/demo/chat/stream`（`text/event-stream`）；原本的端點保留，串流用不了時頁面自己退回去。可以用 `WEGO_FEATURE_ASSISTANT_STREAMING=false` 關掉
- 桌機的面板停靠在頁面旁邊（介面重構 4.4）：視窗 ≥ 1280px 時，新增、編輯、細節與助手的面板站在頁面右邊，不再蓋住頁面——清單照常能捲、能點，點另一筆就換成那一筆（返回鍵仍然是關掉面板）。細節與助手一次只開一個；表單填了東西還沒存時，換另一筆或開助手會先問。1024～1279px 與手機不變
- 路線頁的地圖（介面重構 4.5）：當天有位置的站畫在開放街圖上，標記是和清單同一個站號（清單的節點也改成顯示站號），站與站之間是直線、步行是虛線，並註明直線不是實際走的路線。手機是清單上方收合的「地圖」區塊，展開才下載地圖；視窗 ≥ 1280px 固定在右側，細節與助手的面板開在它前面，清單不會因此移動。點標記會捲到清單上的那一站，滑到或聚焦清單的一站會標出地圖上的標記。換天、排序、新增、刪除之後地圖跟著清單更新。沒有位置的站列在地圖下方；地圖或底圖載不到時說明原因，清單照常能用。Leaflet 1.9.4 用 npm 安裝、打包成獨立的 `map.js`（169 KB，gzip 48 KB），只有路線頁、地圖要顯示時才下載；不需要 Google 的金鑰，CSP 不變
- 開過的行程頁沒有網路時也能看（介面重構 4.3）：在一台裝置上開過的行程頁（總覽、路線、花費、文件清單、待辦，以及打開過的細節）會存在那台裝置上，連不上時顯示存下來的那一份，頁面底部寫「離線中，這是 11/22 10:00 的內容。」。收訊很差、等了 4 秒還沒回應時也會先顯示存檔。離線時不能修改：按新增、編輯、勾選會說明原因，排序的把手不顯示。恢復連線後提示換成「已恢復連線。載入最新內容」。沒開過的頁面顯示「這一頁還沒存下來」。登出、或另一個人在同一個瀏覽器登入時清掉；登入過期不清，所以**共用的裝置要登出**。文件的檔案不保存。用 service worker（`/sw.js`），存什麼由伺服器的 `X-WeGo-Offline` 標頭決定（ADR-009）。可以用 `WEGO_FEATURE_OFFLINE=false` 關掉，各裝置下次連線時會清掉存的內容
- 別人修改時，開著的頁面自己更新（介面重構 4.2）：行程的總覽、路線、花費、結算、文件、待辦開著時，其他成員的修改一兩秒內出現在頁面上，並通知「小明剛改了待辦」；頁面不重新載入，篩選、開著的那一天、捲動位置都不變。有抽屜或對話框蓋著時等關掉再換；正在排序或打字時不換，改在頁面底部顯示「小明剛改過這一頁。」與「更新」鈕。自己的修改不會觸發。分頁到背景一分鐘後斷線，回來時補抓。用 SSE（`GET /trips/{id}/events`），事件不帶內容，頁面用自己的權限重新取（ADR-008）；只支援一個執行個體。可以用 `WEGO_FEATURE_LIVE_UPDATES=false` 關掉
- 使用者在助手回覆到一半時關掉面板，伺服器會停止讀取 Gemini 的回覆，而且不算成 Gemini 失敗（斷路器連續三次失敗會讓所有人的助手停用 5 分鐘，不能讓「關掉面板」觸發它）
- 回應已經開始送出之後才發生的錯誤，不再試著把錯誤頁或錯誤 JSON 寫進同一個回應
- 待辦頁換成新介面（介面重構 3.4），是第一個重構完成的頁面：進度條與完成數；勾選馬上生效、失敗會還原，完成的項目移到清單最後；新增與編輯在抽屜裡完成（網址 `…/todos/new`、`…/todos/{id}/edit` 可以直接開啟、加書籤、按返回鍵關閉）；可以指定誰負責、什麼時候要完成，過期的會標示；編輯時可以改成「進行中」；刪除前會問。**勾選現在只在「還沒完成／已完成」之間切換**（原本點一下是「進行中」、再點一下才完成）；「進行中」改在編輯裡設定。沒有 JavaScript 時整頁都能用
- 「今天」改用看的人的時區（瀏覽器把時區存在 cookie `wego_tz`；沒有時用台北時間）。目前用在待辦的「過期」，之後的行程倒數與「旅途中」也用它
- demo 的待辦頁改用正式頁面（刪除 `templates/demo/todo/list.html`）。demo 的每一頁最上面說明「這是範例行程」並有註冊按鈕；在 demo 裡勾選、新增、編輯會顯示登入提示，不會送出任何寫入。伺服器另外擋下 `/demo/**` 的所有寫入請求（`DemoWriteFilter`）；沒有 JavaScript 時會到登入頁並說明原因
- 找不到行程或沒有權限時，回到行程列表會看到原因（原本 22 處帶的是 `?error=trip_not_found`，沒有任何頁面顯示它）
- 重構過的頁面不再載入 anime.js 與 flatpickr；刪除 `static/js/todo.js`（739 行，含整頁重載與 `confirm()`）
- 首頁動畫裡剩下的一個「代辦」改成「待辦」
- 行程總覽換成新介面（介面重構 3.1）：同一頁依行程的時間顯示三種內容。**出發前**：還有幾天、最急的兩項待辦、每天排了幾站（還沒排的日子有標示）、還沒有帳號的成員。**旅途中**：現在這一站與下一站、到下一站的交通、今天要用的文件、「記一筆」、今天的花費；今天走完之後顯示明天的第一站。**回程後**：誰還要付給誰與結算入口、總花費、每人平均、錢花在哪裡。每一列都能點到對應的頁面。出發日與回程日當天都算旅途中，用看的人的時區判斷
- 總覽的總花費改用結算的總額：原本只加了本幣的花費，有外幣花費的行程總額偏低
- 天氣暫時從總覽拿掉，下一批放到路線頁（跟「這一天要去哪」放在一起）
- demo 的總覽改用正式頁面（刪除 `templates/demo/trip/view.html`）。demo 行程的日期改成相對於今天：今天永遠是第 2 天，所以總覽固定是「旅途中」，待辦的期限也不再全部過期
- 重構過的頁面在手機上，助手的浮動按鈕改放在導覽列正上方，頁尾留出按鈕的高度：原本會蓋住頁面最後一列右邊的內容（總覽的「邀請」點不到）
- Tailwind CSS 3.4 → 4.3（介面重構 1.4）：設定從 `tailwind.config.js` 搬進 `src/main/frontend/src/input.css`；建置直接輸出 `static/css/styles.css`，刪除重複的 `output.css` 與 `pom.xml`、CI 的複製步驟；40 個模板與 JS 的 class 依新版改名。既有頁面外觀不變（固定 Tailwind 3 色票，48 張截圖比對通過）
- 新增 esbuild（介面重構 1.5）：`src/main/frontend/src/js/` 的 ES module 打包成 `static/js/dist/app.js`，由 `fragments/head.html` 載入；`npm run build`、`npm run watch` 同時處理 CSS 與 JS。既有的 20 支腳本不受影響
- 錯誤頁（403、404、500）的樣式改用帶內容雜湊的網址，樣式更新後不會被瀏覽器快取到舊檔
- 新增 `src/main/frontend/src/tokens.css`：新設計語言的 token（亮暗兩組），可用 `bg-paper`、`text-ink`、`rounded-card` 等 class；還沒有頁面使用
- API 限流的上限可用 `wego.rate-limit.requests-per-minute` 設定（預設仍是每分鐘 100 次）
- 所有頁面改用同一個版面 `fragments/layout :: page`（介面重構 1.6）：37 個頁面不再各自寫 `<head>`、通知區與導覽列；每頁都有「跳至主要內容」連結與 `#main-content`。外觀不變
- 伺服器的成功與錯誤訊息現在會顯示在畫面上（介面重構 1.7）：儲存、刪除、加入行程之後的 31 則訊息原本沒有任何頁面顯示。成功訊息 5 秒後自動關閉，錯誤訊息要手動關閉
- 待辦頁切換狀態不再重新載入整頁（介面重構 1.8）：用 htmx 4.0.1 只更新那一列、進度與分頁計數；新增 `POST /trips/{tripId}/todos/{todoId}/status`，沒有 JavaScript 時同一顆按鈕以表單送出
- 找不到景點或沒有編輯權限時，儲存景點會回到路線清單並顯示原因（原本轉向到同樣打不開的編輯頁）
- 通知換成新的樣式與行為（介面重構 2.2.1）：手機在上方置中、桌機在右上；成功與提示 4.5 秒後消失，滑鼠移上去或聚焦時暫停；**錯誤通知不再自動消失**，要手動關閉；多則會疊起來，可以展開、可以往旁邊滑掉。原本三套各自實作的通知（`app.js`、文件上傳頁、個人檔案頁）合併成一個元素 `<wego-toast-region>`，`Toast.success()` 等寫法不變
- 導覽換成新的兩條（介面重構 2.4）：全站「行程、花費、文件、我的」與行程內「總覽、路線、花費、文件、待辦」。**行程內的每一頁都掛行程導覽**（原本花費、待辦、文件、成員等 7 頁掛的是全站導覽，9 個表單頁沒有導覽），目前所在的項目有標示。手機是底部的浮動列，往下捲時收成圖示；1024px 以上是左側直欄。開啟對話框時導覽不再蓋在對話框上面
- `/dashboard` 併入 `/trips`：登入後直接到行程列表，問候語、建立行程按鈕與第一次使用的導覽說明搬到這一頁；`/dashboard` 會轉向 `/trips`，舊連結仍然能用。儀表板的「即將出發」區塊沒有保留
- 用詞：導覽、頁面標題與返回鍵改用「路線、花費、待辦、文件」（原本是景點列表、分帳、代辦、檔案管理）；網址不變
- 新增三個浮動層元件（介面重構 2.2.2～2.2.4），目前只在元件頁 `/dev/ui`，既有頁面還沒使用：抽屜 `<wego-sheet>`（手機從底部升起、可往下拖，1024px 以上是右側面板）、確認對話框 `<wego-dialog>` 與給腳本用的 `WeGo.ui.confirm()`、選單 `<wego-menu>`。三者可以疊，Esc 一次關一層，開著時背景不能操作也不會捲動
- 換頁有轉場了（介面重構 2.5；Chrome 126、Safari 18.2 起，其他瀏覽器照舊直接換頁）：同一條導覽的項目之間，內容往導覽排列的方向移動；從行程列表點進行程，卡片的封面與標題移到頁首，返回時移回去；其他換頁淡入淡出。導覽列留在原地。系統開啟「減少動態效果」時不做轉場。原本 `<head>` 裡的 `<meta name="view-transition">` 是早期草案的寫法，沒有瀏覽器認得，已移除
- 新增輸入與清單的元件（介面重構 2.2.5、2.2.7～2.2.10、2.3.1～2.3.9），目前只在元件頁 `/dev/ui`，既有頁面還沒使用：分段選擇與分頁 `<wego-segmented>`、金額 `<wego-amount>`、日期範圍 `<wego-date-range>`（Cally）、排序 `<wego-sortable>`（SortableJS，改由 npm 安裝）、翻牌 `<wego-flap>`；片段有按鈕、表單欄位、頁首、行程卡、頭像與標記、路線的一站、花費列、摘要卡、預算條、待辦列、結算卡、文件列、空狀態、骨架、錯誤區塊（`templates/fragments/ui/`）。`fragments/components.html` 裡沒有頁面使用的舊片段已刪除
- 介面重構第 2 階段的地基：共用工具 `lib/motion.js`（彈簧、FLIP）、`lib/focus.js`（浮動層的焦點）、`lib/announce.js`（給螢幕閱讀器的播報）；圖示集中成一份 sprite（`static/images/icons.svg`）；新增元件頁 `/dev/ui`（只在 `dev`、`e2e` profile 存在）。既有頁面外觀不變
- 路線頁換成新介面（介面重構 3.2）：一次顯示一天，上方的分頁切換日期並顯示每天排了幾站（旅途中預設開在今天）；景點是站、交通是線段，步行畫成虛線，用直線距離估的標「估算」；站點細節、新增、編輯、複製都在抽屜裡完成，網址照舊（`…/activities/{id}`、`/new`、`/{id}/edit`、`/{id}/duplicate`）可以直接開啟；排序可以拖曳、用上移／下移或方向鍵，存不進去會還原；刪除前會問。沒有 JavaScript 時整頁都能用
- **找最短的順序先給你看再套用**：抽屜裡列出新的順序與少走多少，按「換成這個順序」才會改；原本的順序已經最短時會直接說。永遠算的是畫面上這一天（原本只算網址上 `?day=` 那一天，沒帶就是第一天）
- 編輯一站時把時間或停留時間清空，現在會真的清掉（原本清空後存檔，舊的值還在）
- 只有檢視權限的成員不再看到新增、編輯、複製、刪除的入口（原本看得到，按了才被伺服器擋下），也沒有排序的把手
- 天氣預報移到路線頁：顯示在那一天的站點下方，位置取當天第一個有座標的站；出發前 5 天內才有預報，更早的日子會說明
- 重新計算交通時間會先問；做完只更新這一天的畫面並說明結果（有幾段只能用直線距離估算、是否到了查詢上限）
- demo 的路線頁改用正式頁面（刪除 `templates/demo/activity/`）：可以切換日期、看每一站的細節；新增、編輯、排序、找最短順序會顯示登入提示
- 路線頁不再載入 Lottie 與 CDN 上的 SortableJS；刪除 `activity-list.js`、`activity-form.js`、`sortable-reorder.js`、`route-optimizer.js`（共 1,385 行，含 3 處整頁重載）與 `animations/route-loading.json`
- 花費頁（團隊）換成新介面（介面重構 3.3.1～3.3.6）：上方的摘要是總支出、每人平均、自己可以收回或還要付多少、還有幾筆沒結清；清單依日期分組，每天有小計（不同幣別分開算）；一筆花費的細節、記一筆、編輯都在抽屜裡完成，網址照舊（`…/expenses/{id}`、`/create`、`/{id}/edit`）可以直接開啟；存檔後清單與摘要直接更新，不重新載入。沒有 JavaScript 時整頁都能用
- **記一筆只要填金額**：品項可以之後補（沒填時用類別當名稱），日期預設今天、先付的人預設自己、預設全部的人均分。要改分給誰時展開「分給誰」：均分（可以只勾幾個人）、百分比、各自金額，邊填邊告訴你每人多少、還差多少
- 從路線頁的一站按「記一筆」，花費會記在那一站、日期跟著那一站；花費的細節可以點回那一站
- demo 的花費頁改用正式頁面（刪除 `templates/demo/expense/list.html`、`detail.html`）：可以看清單與每一筆的細節；記一筆、編輯、刪除會顯示登入提示
- 花費頁不再載入舊的 `app.js`；刪除 `expense.js`、`expense-list.js`（共 957 行，含 1 處整頁重載）、`expense/detail.html`、`expense/create.html`
- 個人花費換成新介面（介面重構 3.3.7）：總額與預算的進度、錢花在哪裡、每天花多少、依日期分組的清單；新增、編輯、設定預算都在抽屜裡（網址 `…/personal-expenses/create`、`…/{id}/edit`、`…/budget/edit` 可以直接開啟），存檔後不重載。只填金額就能存。預算快到上限或超出時用一句話說明，不只靠顏色。團隊花費裡自己分攤的部分寫出誰先付，點了到那一筆花費
- 結算頁換成新介面（3.3.8）：誰付給誰一筆一張卡；標記已付馬上蓋章，伺服器拒絕時還原並說明；付清的可以改回未付；全部付清、沒有人欠誰、還沒有帳各有自己的畫面
- 統計變成花費頁的一個抽屜（3.3.9，網址仍是 `…/expenses/statistics`）：錢花在哪裡、每天花多少、誰先付了多少。圖表由伺服器輸出 SVG（3.3.10），有文字說明、圖例寫出金額
- demo 新增結算頁與統計（`/demo/trip/settlement`、`/demo/trip/expenses/statistics`）；demo 的個人花費改用正式頁面（刪除 `templates/demo/expense/personal-tab.html`）
- 沒有任何頁面再載入 Chart.js；刪除 `personal-expense.js`、`settlement.js`、`expense-statistics.js`（共 1,557 行，含 4 處整頁重載）、`expense/statistics.html`、`personal-tab.html`、`personal-create.html`、`personal-edit.html`
- 桌機上側邊的抽屜打開時，通知移到抽屜旁邊，不再蓋住抽屜的標題與關閉鈕
- 文件頁換成新介面（介面重構 3.5）：文件依「什麼時候用」分組——出發前、某一天、某一站，照行程的順序排；上傳在抽屜裡（`…/documents/new`），看得到進度，傳完新的一列出現在清單裡，不重載。沒選檔案、超過 10 MB、格式不符在送出前就說；伺服器拒絕時表單與填的內容都留著
- 文件有自己的細節抽屜（`…/documents/{id}`，可以直接開啟）：圖片直接顯示；PDF 在瀏覽器能在頁面裡顯示時直接顯示，不能時說明並提供「在新分頁開啟」；刪除在這裡，先問
- 上傳時可以取名稱（沒填就用檔名），「什麼時候用」從一個選單選某一天或某一站；檔案選擇器只列出伺服器收的格式（PDF、JPG、PNG、HEIC）
- 行程總覽「今天要用的文件」每一列連到那份文件
- demo 新增文件頁（`/demo/trip/documents`）與四份範例文件；行程導覽的「文件」不再是登入提示
- 沒有任何頁面再載入 Lottie；刪除 `document-list.js`（635 行，含 6 處整頁重載）、`document/upload.html`、`static/animations/`；CSP 的 `connect-src` 拿掉 `https://lottie.host`

- 成員換成新介面（介面重構 3.6.1～3.6.4）：成員是行程總覽上的抽屜，從頁首的頭像打開（網址仍是 `…/members`，可以直接開啟）。建立者排第一，接著是已經加入的人、還沒加入的人；邀請連結在抽屜裡產生與複製，寫出到什麼時候有效；加一位還沒有帳號的人、改角色、移出、合併紀錄、離開行程都不重載，抽屜底下的總覽跟著更新
- 建立者管理一個人在抽屜的第二層（`…/members/{id}`）：改成編輯者或檢視者、移出行程；還沒加入的人可以把紀錄併給一位成員。移出、合併、離開都先問
- 邀請頁換成新介面（3.6.7）：寫出是哪個行程、日期、幾個人、加入後能做什麼、連結到什麼時候有效（24 小時內到期會標出來）；連結不能用時頁面本身說明，不再另外跳通知
- demo 的成員改用正式頁面（`/demo/trip/members`）；刪除 `trip/members.html`、`demo/trip/members.html`、`member-management.js`、`ghost-member.js`（共 1,346 行，含 5 處整頁重載）。`static/js/` 裡不再有 `location.reload()`
- 介面重構第 3 階段（逐頁替換）完成：每一頁都換成新介面，新增與編輯都在抽屜裡、存檔後只更新受影響的地方（`location.reload()` 從 23 處變成 0），範例行程直接使用正式的模板（`templates/demo/` 的 10 個複本全部刪除）
- 刪除 `templates/demo/fragments/cta-modal.html` 與 `static/js/demo.js`（範例行程舊的登入提示，已經沒有頁面使用）
- 首頁換成新介面（介面重構 3.9）：一塊看板寫 WeGo 是什麼、登入與範例行程的入口；旁邊是範例行程的登機證卡片（就是登入後行程清單上的那種卡片，點了進範例行程）與一個行程裡有的五樣東西。原本右半邊輪播四個場景的動畫拿掉了，只留看板上的名字翻牌一次
- 已經登入的人打開首頁，看到的是「回到我的行程」，不是登入按鈕
- 登入頁換成新介面，寫明需要 Safari 16.4、Chrome 111、Firefox 128 以上；多一個「先看範例行程」的入口
- 錯誤頁換成新介面：每一種狀況說發生什麼事、下一步做什麼。伺服器出錯時「再試一次」是連結（原本是 `location.reload()`）；「返回上一頁」的按鈕拿掉了。不再顯示錯誤代碼、時間與例外訊息
- 刪除 `landing-animation.js`（1,024 行）、`error/403.html`、`error/404.html`、`error/500.html`（沒有任何程式用到）。所有頁面都不再從 CDN 載入 anime.js 與 flatpickr
- 助手換成新介面（介面重構 3.8）：入口從右下角的浮動按鈕搬到頁首右側，行程的每一頁都在同一個位置（待辦頁原本沒有，補上了）。面板是共用的抽屜：手機從底部出來，桌機是右側面板；Esc 關閉，焦點回到入口
- 助手的回覆不再逐字打出來，收到就完整顯示；等待的時候輸入框還是可以打字
- 助手沒有回覆時在對話裡說明發生什麼事，逾時、連不上、太頻繁、伺服器錯誤可以按「再問一次」；不再顯示伺服器回傳的訊息
- 助手剛打開時有三個可以直接問的問題；「即時搜尋」改叫「查最新資訊」
- 範例行程的助手寫出可以問幾個問題、還剩幾個；問完之後輸入的地方換成說明與「登入」（原本是蓋住整個面板的提示）。數量會跟著訪客到下一頁
- 刪除 `fragments/chat-widget.html`、`demo/fragments/chat-widget.html`、`chat.js`、`demo-chat.js`（共 1,254 行），換成一份模板與打包檔裡的一個模組
- 全站花費換成新介面（介面重構 3.7.3）：最上面是所有行程加起來你可以收回與還要付的錢，下面每個行程一列，寫花了多少、幾筆與你的數字，點進去是那個行程的花費頁。不同幣別各自一組，不換算、不互相抵銷
- 全站文件換成新介面（3.7.4）：依行程分組，每個行程顯示最新的五份與「看全部」；點一份文件會到它的行程並在抽屜裡打開。可以用名稱搜尋，搜尋是網址的一部分。原本的行程與類型下拉選單、分頁、這一頁自己的預覽對話框拿掉了
- 「我的」換成新介面（3.7.5）：是誰、外觀、登出。修改暱稱是抽屜（`/profile/edit`），存檔後頁面跟著變、不重載。「快速操作」拿掉了（和導覽列重複）
- 主題的選擇搬到「我的」，從開關變成三選一：跟著裝置、淺色、深色。以前按過開關就回不去「跟著裝置」
- 刪除 `profile/edit.html`，以及 `fragments/components.html` 裡沒有頁面在用的主題開關與舊的空狀態
- 行程清單換成新介面（介面重構 3.7.1）：行程是登機證卡片，兩端是出發日與回程日，分成「進行中」「即將出發」「已結束」三組，最快要發生的排最前面；卡片上寫幾天幾夜與「還有 12 天」「明天出發」「第 2 天」。今天是看的人的今天
- 建立行程與行程設定改成抽屜（3.6.5）：「新增行程」開在行程清單上（`/trips/create`），行程設定開在總覽上（`/trips/{id}/edit`），網址照舊、可以直接開啟。日期在一個日曆上點兩下；名稱、日期、封面的問題寫在欄位旁，輸入的內容留著。行程設定存檔後抽屜關閉，底下的總覽與分頁標題跟著變，不重載
- 行程設定裡可以刪除行程（3.6.6）：只有建立者看得到，先問、寫明哪些東西會一起刪除而且無法復原；刪除後回行程清單並說明刪了哪一個。沒有 JavaScript 時由伺服器先回一頁確認
- 第一次使用的三步驟導覽改成行程清單上方一張可以關掉的說明卡；關掉之後由伺服器記住（cookie），不再出現
- 行程設定只有建立者能開（原本編輯者也看得到入口、開得了表單，按儲存才被擋下）
- 建立行程的表單拿掉「AI 建議名稱」按鈕（它只是從幾個寫死的名稱裡隨機挑一個）
- 刪除 `trip/create.html` 與行程清單頁內嵌的導覽腳本；沒有頁面再用 flatpickr 選日期
- 沒登入時開一個不存在的網址，直接看到 404 錯誤頁；原本會先被帶去登入，登入之後才知道那一頁不存在。存在的頁面（行程、邀請連結…）照舊帶去登入，登入後回到原本要去的地方
- 助手沒辦法回答時，伺服器回 503（等太久是 504），頁面顯示「助手現在沒辦法回答」與「再問一次」；原本回的是 200 加一句道歉，看起來像助手的回答。問得太快回 429（原本 400）
- 範例行程的三個問題：助手沒答出來的那一題不算（原本失敗也扣一題）
- 登入狀態保留 7 天沒有使用才過期（原本設定檔寫 7 天，實際是 30 分鐘——見「修正」）；沒登入的訪客 30 分鐘
- `Dockerfile` 建置映像檔時不再跑前端建置，直接用提交的 CSS 與 JS
- 清理（介面重構 5.1，2026-11-28）：刪除舊的 `static/js/app.js`、`common.js`、`theme-engine.js`（共 1,804 行；`static/js/` 只剩打包輸出）、全域的 `Toast`、`legacy-palette.css`；`input.css` 從 1,125 行變成 124 行（舊色名、舊組件類別、flatpickr、time picker 等段落）；`<head>` 不再載入 anime.js、flatpickr 與 `common.js`。`styles.css` 150,799 → 106,680 bytes（gzip 26,435 → 20,491）；每頁的本站 JS 是 `app.js` 170,326 bytes（gzip 57,586）加 `first-paint.js` 2,076 bytes，其他網域的腳本是 0。Tailwind 的預設色票（`gray-*` 等）與 `primary-*`、`adventure-*` 不再存在，顏色只有 token
- 英文與數字全站改用設計的字型（Sofia Sans）：原本只有導覽、頁首等元件裡是，其餘內容是 Noto Sans TC，同一種清單列在不同頁面還不一樣。中文字不變；部分文字的位置上下差 1～2px
- 模板上的 `data-ui="v3"` 與版面的 `ui='v3'` 參數移除：新規格是全站的，不需要標記
- 深色主題改由 `first-paint.js`（`<head>` 裡唯一沒有 `defer` 的腳本，同時負責換頁轉場）在第一次繪製前套用，取代行內腳本
- 跳到主要內容的連結改用 token 的顏色
- 每一頁載入的 `app.js` 從 170 KB 降到 102 KB（gzip 57.6 KB → 33.8 KB）：拖曳排序與日曆各自是一個檔案，頁面上有清單可以排序、有行程表單時才下載。檔案載不到時，日期是兩個原生的日期欄位，清單維持原順序
- 結算改成「付款紀錄」（2026-11-28，change `payment-records`，ADR-010）：按「標記已付」記下的就是畫面上那一筆的金額；互相抵銷出來、兩個人之間沒有直接花費的轉帳也標得了；編輯花費不會再洗掉已付的紀錄。頁面載入之後花費被改過（或同一筆剛被標過）時不記錄，顯示最新的結果並說明。「改回未付」刪掉那一筆紀錄
- 外幣花費換算成行程幣別的金額，從記帳那一刻起固定（匯率存在那筆花費上）；原本每次都用當天的匯率，結餘天天在變。改幣別會重新取匯率，只改金額不會
- 花費細節不再逐份顯示「已付清」（付了什麼看結算頁）；有付款紀錄的虛擬成員不能移除，合併時付款紀錄跟著換人
- **資料庫**：新增資料表 `payments`。正式環境不會自動建表——部署前要先執行 `openspec/changes/payment-records/payments.sql`（`docs/RUNBOOK.md`「上線前要建的資料表」）。升級前標過「已付」的帳在啟動時自動轉成付款紀錄（`PaymentBackfill`，可以用 `WEGO_PAYMENTS_BACKFILL=false` 關掉）
- **API（不相容）**：移除 `PUT /api/expense-splits/{id}/settle`、`/unsettle`、`PUT /api/trips/{id}/settlement/settle`、`/unsettle`（沒有頁面使用）；花費回應裡每一份分攤的 `isSettled`、`settledAt` 移除
- Spring Boot 3.2.2 → 3.5.16（2026-11-28，change `spring-boot-upgrade` 的第一步；3.x 的最後一版）：行為不變。測試的 `@MockBean` 換成 `@MockitoBean`；連線逾時搬到連線池的設定；`Dockerfile` 解開 jar 的方式換成 `-Djarmode=tools`（舊的 `layertools` 在 4.1 移除），啟動改成 `java -jar application.jar`；移除沒有作用的 `spring.mvc.throw-exception-if-no-handler-found`。升級前後 Hibernate 產生的 PostgreSQL 建表語法逐字相同
- Spring Boot 3.5.16 → 4.1.3（2026-11-28，change `spring-boot-upgrade` 的第二步；開源支援到 2027-07-31）：Spring Framework 7、Spring Security 7.1、Hibernate 7.4、Jackson 3、Tomcat 11。頁面與資料表不變。starter 改名（`spring-boot-starter-webmvc`、`-security-oauth2-client`），測試改用每個技術各自的測試 starter；五個外部服務的 client 換到 Jackson 3（`tools.jackson.*`），取值一律帶預設值；API 的 JSON 規則維持 Jackson 2 的預設（`spring.jackson.use-jackson2-defaults`）；`server.error.*` 改名 `spring.web.error.*`；`Activity.startTime` 寫明秒數精度（Hibernate 7 的預設變了）；`spring-dotenv` 換成 `springboot4-dotenv` 5.1.0；移除沒有用到的 `thymeleaf-extras-springsecurity6`。除了 check 條件多一層括號，Hibernate 產生的 PostgreSQL 建表語法和升級前逐字相同；另外在本機的 PostgreSQL 上，用升級前的資料表實際跑過正式環境的 `validate` 與 `prod` 設定檔。寫新程式要注意的在 `docs/CONTRIB.md`「Spring Boot 4 的寫法」，上線要看的在 `docs/RUNBOOK.md` 第 24 項
- **API**：讀不懂的請求內容（不是 JSON、空的、欄位型別不對）回 400 `VALIDATION_ERROR`，原本是 500 `INTERNAL_ERROR`

### Fixed - 修正
- 檢視者不能再從 API 讀到邀請連結（2026-11-29，上線前的資安審查發現，原本就有的問題）：`GET /api/trips/{id}/invites` 原本只要求看得到行程，回應裡帶著連結的 token；檢視者拿到「編輯者」連結的 token 後離開行程再加入，就變成編輯者。現在要有邀請權（擁有者或編輯者）才讀得到
- 正式環境的腳本檔沒有被壓縮：壓縮清單寫的是 `application/javascript`，而 Spring Framework 6.2 起 `.js` 的 Content-Type 是 `text/javascript`（從升到 3.5.16 那一步開始；還沒上線過）。清單補上，並加了 `ProductionSettingsTest` 拿設定檔對照伺服器實際給的 Content-Type
- API 收到讀不懂的內容時記一整段 stack trace 並回 500
- 被移出行程（或被改角色）的人，在接下來的 5 秒內還能用原本的權限讀取與操作：成員身分的檢查結果會被記住 5 秒，而且變動時沒有清掉。現在加入、改角色、移除之後立刻失效（`PermissionChecker#forget`）
- 抽屜滑進來的途中聚焦裡面的欄位時，面板會停在偏左（手機是偏上）的位置：外框從 `overflow: hidden` 改成 `overflow: clip`
- 行程總覽的封面圖在桌機寬的卡片裡沒有填滿
- 範例行程裡 `/demo/trip/activities/new`、`/demo/trip/expenses/create`、`/demo/trip/documents/new` 回的是 400「網址的格式不對」，現在和其他不存在的網址一樣回 404
- 錯誤頁會把例外的訊息顯示在「技術詳情」裡（任何人都看得到）
- 請求在進到登入檢查之前就失敗時（例如網址被防火牆規則擋下），錯誤頁自己也會出錯，變成一片空白
- 規則擋下來的動作漏到錯誤頁時，寫的是「您的請求格式不正確」
- 在助手用輸入法打中文時，按 Enter 選字會把還沒打完的問題送出去（Safari 會這樣；舊的程式沒有分辨這個 Enter）
- 助手回覆的來源連結，標題裡的 `&` 會顯示成 `&amp;`
- 全站花費的數字和行程花費頁對不起來：原本把不同幣別的金額直接相加、再當成台幣顯示。現在和行程花費頁是同一個計算
- 改了暱稱之後，自己看到的還是舊名字（要重新登入才會變）
- 只有標籤的暱稱（例如 `<b></b>`）會被存成空白
- 邀請連結的有效期限現在真的是 7 天（頁面送的欄位名稱和伺服器的不一樣，期限設定一直被忽略）
- 沒有 JavaScript 時，通知關不掉、也不會自己消失，在手機上蓋住頁首右上角的按鈕。現在這種情況下通知不擋點擊、沒有關閉鈕，成功的 4.5 秒後、錯誤的 20 秒後自己消失
- 封面圖片太大或格式不對時，原本是行程先建立、再帶一個沒有頁面會顯示的 `?warning=` 轉向；現在在建立之前就檢查，寫在欄位旁
- 沒有權限編輯行程時的 `?error=access_denied` 沒有頁面會顯示；改成回總覽並說明原因
- 行程卡片上的倒數從來不會出現（`daysUntil` 沒有被設值）；現在由 `TripListViewHelper` 依看的人的今天計算
- htmx 送出的動作需要轉向時，轉向後的訊息不再不見（例如在抽屜裡操作時行程已經被刪除：以前回到行程清單什麼都沒說）
- 沒有 JavaScript 時，通知不再蓋住側邊抽屜的關閉鈕
- 編輯一筆花費現在可以改分給誰（原本的編輯表單不會送出分攤，改了也沒有用）
- 只改品項、日期或備註時，不再把這筆花費的分攤重建一次：已經標成「已付清」的人不會變回未付
- 每天的小計不再把不同幣別的金額直接加在一起
- 記一筆時有欄位沒填對，表單會留著你輸入的內容並在欄位旁說明（原本轉向回空白的表單）
- 刪除花費之後會看到「已刪除這筆花費」（原本的訊息沒有任何頁面顯示）
- 個人花費裡，由還沒有帳號的成員先付的花費，付款人顯示成那個人的名字（原本顯示「Unknown」）
- 結算頁上標記一筆之後，如果剩下要付的被重新計算（那一筆包含替別人轉付的部分），畫面會說明；兩個人之間沒有直接的帳、標不了的時候也會說明（原本什麼都不說）
- 內容只有文字與圖、沒有按鈕的抽屜（統計）現在可以用鍵盤捲動
- demo 的個人預算用了 69% 卻顯示成「快到上限」的顏色
- 日期選擇器選中的日子沒有底色（主色變數原本不是有效的顏色值）
- 存完個人記帳回到花費頁時停在團隊分頁：`expense/list.html` 判斷 `?tab=personal` 的寫法永遠不成立
- 手動輸入的地點只有第一筆存得進去：空白的 Google 地點 ID 改存成 null（`PlaceService.findOrCreate`）
- 新增景點失敗時的錯誤訊息從未送達：訊息寫在 `Model` 上就轉向，改用 flash
- 錯誤訊息不再夾帶程式內部的例外文字（例如 `Activity not found with id: …`），改寫成說明原因與下一步的文字
- 儲存個人檔案後沒有任何成功訊息：訊息寫在編輯頁的腳本裡，轉向到個人檔案頁後不會執行。改由伺服器訊息顯示「個人檔案已更新」
- 網址或參數格式錯誤（例如 id 不是 UUID、缺少必填參數）回 400 的錯誤頁，原本回 500
- 重新登入會把自己改過的暱稱蓋回 Google 帳號的名字。現在暱稱只在第一次登入時從 Google 帶入，之後只更新頭像
- Google 帳號的名字超過 50 個字時第一次登入會失敗（超過欄位長度）；現在截到 50 個字
- 登入逾時與 session cookie 的設定寫在 `spring.session.*`，但專案沒有使用 Spring Session，那些設定從來沒有生效：實際上 30 分鐘沒操作就要重新登入，cookie 也沒有 `SameSite`。改到 `server.servlet.session.*`
- 新 session 的第一個頁面，每個連結都被加上 `;jsessionid=…`，點下去會被防火牆規則擋掉。session id 現在只放在 cookie 裡
- 結算結果被暫存的那一分鐘內，不是成員的登入使用者只要知道行程 id，就能從 `GET /api/trips/{id}/settlement` 讀到結算（暫存命中時跳過了權限檢查）。現在每一次都先檢查權限
- 按下「標記已付」之後偶爾還看到那一筆沒付：暫存只在交易裡清除，別人在提交之前讀到的舊結果會被放回去。現在交易提交之後再清一次
- `docs/RUNBOOK.md` 寫「Migration 透過 `ddl-auto: update` 自動執行」，和設定不符（正式環境是 `validate`，不會建表也不會改表）；已更正並寫明 schema 變更要先手動執行 SQL
- 測試用的資料庫建不出 `activities` 表（欄位 `day` 是 H2 的保留字，建表語法被拒絕、只留在 log 裡），所以 `@SpringBootTest` 打不到會讀站點的頁面。`test` 設定檔現在讓 H2 接受這個欄位名

### Docs - 文件
- 文件定稿（2026-11-28，重構收尾批 11）：`docs/ui-design-guide.md` 升到 3.1（「過渡期」改成「常態規則」）；`docs/software-design-document.md` 新增 2.4「前端架構」、ADR-004～007 寫上實際結果、統計更新；`docs/CONTRIB.md` 改成現在的做法並加上「新增一個元件的步驟」；`docs/testing-guide.md` 新增現有 32 支 spec 的清單；`README.md` 的功能與數字；`CLAUDE.md` 的「重構期間的規則」改成常態的 UI 開發規則；`openspec/config.yaml`；`docs/quality-review-report.md` 註明前端一章已過期；`docs/RUNBOOK.md` 新增「這一次上線」的順序與退路。實機驗收的步驟寫在 `openspec/changes/ui-refactor/tasks.md`「驗收步驟」
- 新增 `docs/design-system/wego-ui-kit.html`：可操作的介面重構提案頁（現況、原則、導覽地圖、手機原型、互動對照、設計系統、技術與階段）
- 新增 `openspec/changes/ui-refactor/`：proposal、design、三份規格（navigation、design-system、interaction-feedback）與詳細 checklist
- `docs/ui-design-guide.md` 改版為 v3.0.0（目標規格）；上一版移至 `docs/archive/ui-design-guide-v2.1.md`
- `docs/software-design-document.md` 新增 ADR-004～007（狀態：提案中）
- ADR-004 定案：採用 htmx 4（鎖定 4.0.1），附驗證結果、退路與模板使用規則
- `docs/CONTRIB.md` 新增「頁面版面」與打包模組的說明；`CLAUDE.md` 新增第 1 階段留下的做法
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
- CSP 收緊（介面重構 5.2，2026-11-28）：`script-src 'self'`（沒有行內腳本、沒有 CDN）；`style-src` 只剩本站與 Google Fonts，行內的 `<style>` 不允許，只有 `style` 屬性允許（`style-src-attr`）；`connect-src 'self'`；`frame-src` 拿掉 Google；`font-src` 拿掉 `data:`；新增 `object-src 'none'`、`base-uri 'self'`、`form-action 'self'`、`worker-src 'self'`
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
