# 重構前的基準

> 對應 `tasks.md` 的 1.1。第 5 階段（5.1.7）用這裡的數字做比較。
> 記錄日：2026-11-18，commit `43bf377` 之後、加上測試標記的版本。

## 記錄狀態

2026-11-18 全部實際執行過，結果在本文件最後的「實際執行的結果」。

| 項目 | 對應 | 狀態 |
|------|------|------|
| `./mvnw test` 與 E2E 的通過數 | 1.1.1 | 已記錄 |
| 12 個頁面的截圖（390px、1280px × 亮、暗） | 1.1.2 | 已錄 48 張 |
| a11y 違規數 | 1.3.3 | 已記錄 |
| demo 流程的補驗證 | 1.1.4 | 完成 |

## 換標記時變成真的會執行的測試

第 1.2 節把綁樣式 class 的選擇器換成測試標記。其中幾個選擇器原本對不到任何元素，測試靠 `if (count > 0)` 靜默跳過；換成對得到的標記之後，這些分支會真的執行。2026-11-18 實際執行，全數通過。

| 測試 | 改了什麼 | 風險 |
|------|----------|------|
| `todo.spec.ts`「toggle」 | 原本找 `input[type=checkbox]`（不存在，整段跳過，且斷言含 `\|\| true`）。現在點 `todo-toggle`，斷言該列的 `data-status` 會改變 | 第一次真的執行 |
| `activity.spec.ts`「activity cards are interactive」 | 原本第一個命中的可能是「建立新行程」連結；現在點 `trip-card` | 流程變成進入真的行程 |
| `activity.spec.ts` 詳情、`expense.spec.ts` 詳情 | 改點 `activity-card-link`、`expense-row` | 花費列點了會開對話框而不是換頁 |
| `document.spec.ts`「can delete a document from list」 | 原本的選擇器對不到，整段跳過。改成實際流程：點卡片 → `document-delete` → `document-delete-confirm` | 行程沒有文件時仍會跳過 |
| `chat.spec.ts` 送出訊息兩則 | 泡泡改用 `chat-message-user`、`chat-message-bot`（歡迎訊息也算一則 bot 訊息，維持原本「第二則是回覆」的寫法） | 載入中的點點不再被算進去 |
| `personal-expense.spec.ts` 預算進度條 | 原本 `div.rounded-full.h-2` 對不到（實際 class 是 `h-2.5`）。改用 `personal-expense-budget-progress` | 原斷言另有備援條件 |

`chat.spec.ts` 原本用 `toHaveClass(/text-red-500/)`、`scale-100` 判斷狀態。已在助手視窗與字數計數加上 `data-state`，開關按鈕加上 `aria-expanded`，測試改斷言這些屬性。

## CSS

| 檔案 | 大小 | gzip |
|------|------|------|
| `static/css/styles.css` | 100,959 bytes | 15,918 bytes |
| `static/css/output.css`（重複的一份） | 100,993 bytes | 15,922 bytes |

## JS（`static/js/`，20 支）

合計 379,419 bytes（gzip 89,248 bytes），9,913 行。行數比盤點時的 9,906 多 7 行，是這次加測試標記的程式碼。

| 檔案 | bytes | gzip | 行數 |
|------|------:|-----:|-----:|
| `app.js` | 56,780 | 14,179 | 1,532 |
| `landing-animation.js` | 44,139 | 8,541 | 1,024 |
| `personal-expense.js` | 35,825 | 7,810 | 839 |
| `expense-statistics.js` | 27,379 | 5,941 | 657 |
| `document-list.js` | 26,280 | 5,381 | 635 |
| `todo.js` | 24,012 | 5,520 | 739 |
| `chat.js` | 22,503 | 5,447 | 569 |
| `expense-list.js` | 19,800 | 4,399 | 511 |
| `activity-form.js` | 17,966 | 3,793 | 464 |
| `expense.js` | 16,367 | 4,341 | 454 |
| `route-optimizer.js` | 14,408 | 3,522 | 436 |
| `common.js` | 13,441 | 4,136 | 357 |
| `demo-chat.js` | 12,790 | 3,109 | 335 |
| `member-management.js` | 12,579 | 2,832 | 373 |
| `activity-list.js` | 11,743 | 2,868 | 317 |
| `ghost-member.js` | 9,044 | 2,110 | 272 |
| `sortable-reorder.js` | 5,578 | 2,027 | 168 |
| `demo.js` | 4,477 | 1,512 | 111 |
| `settlement.js` | 2,175 | 1,022 | 61 |
| `theme-engine.js` | 2,133 | 758 | 59 |

## 每頁載入的資源

**每一頁都有（`fragments/head.html`）**：`/css/styles.css`、`/js/common.js`，以及來自 jsdelivr 的 anime.js 4.0.2、flatpickr 4.6.13（CSS、JS、zh-tw 語系）。

**各頁另外載入的**（CDN 的以斜體標示；「行內」是模板裡沒有 `src` 的 `<script>` 數量）：

| 模板 | 腳本 | 行內 |
|------|------|-----:|
| `index.html` | `landing-animation.js` | 1 |
| `login.html` | — | 0 |
| `dashboard.html` | `theme-engine.js`、`app.js` | 1 |
| `trip/list.html` | `app.js` | 0 |
| `trip/view.html` | `theme-engine.js`、`app.js` | 1 |
| `trip/create.html` | `theme-engine.js`、`app.js` | 1 |
| `trip/members.html` | `app.js`、`member-management.js`、`ghost-member.js` | 0 |
| `trip/invite.html` | — | 0 |
| `activity/list.html` | *lottie*、*SortableJS*、`app.js`、`activity-list.js`、`route-optimizer.js`、`sortable-reorder.js` | 1 |
| `activity/detail.html` | `app.js` | 1 |
| `activity/create.html` | `app.js`、`activity-form.js` | 1 |
| `expense/list.html` | `app.js`、*Chart.js*、`personal-expense.js`、`expense-list.js` | 0 |
| `expense/detail.html` | `app.js` | 1 |
| `expense/create.html` | `app.js`、`expense.js` | 0 |
| `expense/personal-create.html`、`personal-edit.html` | `app.js`、`personal-expense.js` | 0 |
| `expense/settlement.html` | `app.js`、`settlement.js` | 0 |
| `expense/statistics.html` | *Chart.js*、`expense-statistics.js` | 0 |
| `expense/global-overview.html` | `app.js` | 0 |
| `todo/list.html` | `app.js`、`todo.js` | 1 |
| `document/list.html` | *lottie*、`app.js`、`document-list.js` | 0 |
| `document/upload.html` | *lottie* | 1 |
| `document/global-overview.html` | `app.js` | 1 |
| `profile/index.html` | `app.js` | 0 |
| `profile/edit.html` | `app.js` | 1 |
| `error/*.html` | — | 0 |

行內腳本合計 13 段，第 5.2.4 節評估移除 CSP 的 `'unsafe-inline'` 時要處理。

## 測試標記

- 33 個正式模板加上 `data-testid`，共 389 個屬性；連同 `todo.js`、`app.js`、`chat.js` 產生的元素，合計 319 個不同的名稱。
- `templates/demo/**` 沒有加：這些複本在第 3 階段會刪除，改用正式模板。
- 命名規則在 `docs/testing-guide.md` 的 12.0 節。

## 2026-11-18 實際執行的結果

環境：Homebrew 的 openjdk@17（17.0.21）、Playwright 1.58（Chromium、WebKit 26.0、Firefox 146）。啟動指令：

```bash
./mvnw spring-boot:run -DskipTests -Dspring-boot.run.profiles=e2e -Dspring-boot.run.useTestClasspath=true
```

### 通過數（1.1.1）

| 項目 | 結果 |
|------|------|
| `./mvnw test` | 1206 個全數通過（`43bf377` 是 1203 個；這次補了 3 個單元測試） |
| E2E，`43bf377` 的 spec（chromium + mobile-chrome） | 310 個：130 通過、180 失敗 |
| E2E，修正後（5 個 project） | 325 個：319 通過、0 失敗、6 略過 |

修正後各 project：

| project | 通過 | 略過 |
|---------|------|------|
| chromium | 155 | 3 |
| mobile-chrome | 155 | 3 |
| webkit | 3 | 0 |
| mobile-safari | 3 | 0 |
| firefox | 3 | 0 |

略過的 3 個（兩個 project 各一次）：`chat.spec.ts` 待辦頁的助手入口（`fixme`，等 3.8）；`personal-expense.spec.ts` 的「展開自動帶入項目」（測試資料沒有這種項目時自己略過）；`visual-baseline.spec.ts`（要設 `VISUAL_BASELINE=1` 才跑）。

**之後的比較基準是「319 通過、0 失敗」**（1.9.2）。

### 基準 E2E 為什麼有 180 個失敗

都與測試標記無關，是測試與設定本身的問題。E2E 在這之前沒有辦法在本機跑完。

1. 測試用 `page.fill` 填行程日期，但 flatpickr 把原欄位變成 `type="hidden"`。已加 `fillDate()`（`e2e/fixtures/test-setup.ts`）。
2. `application-e2e.yml`：H2 把欄位名 `day` 當保留字，`activities` 表建不起來。已加 `NON_KEYWORDS=DAY`。
3. H2 是 test scope，`spring-boot:run` 需要 `useTestClasspath=true`。已改 `playwright.config.ts` 的啟動指令。
4. API 每 IP 每分鐘 100 次的限流擋住平行測試。`RateLimitConfig` 改為可設定（`wego.rate-limit.requests-per-minute`，預設仍是 100），e2e 設定檔調高。
5. 測試拿 `XSRF-TOKEN` cookie 的原始值當標頭，Spring Security 6 會回 403。改成讀 `<meta name="_csrf">`。
6. 行程總覽的天氣圖示來自 openweathermap.org，連不到時頁面等不到網路閒置。`e2e/fixtures/test.ts` 在本機回應這些圖示，並把首次造訪的導覽標成已看過（遮罩會擋住點擊）。
7. 景點日期是必填的 `<select>`。`createTestActivity()` 沒選日期就送出，表單被擋下，但輔助函式仍當作成功，所以用它的測試其實沒有景點。已改成預設選第一天，並確實等到離開表單頁。
8. 平行 worker 同時建立測試帳號會回 500。登入輔助函式改成重試。
9. 個別測試：刪除個人記帳要按頁面裡的確認鈕（測試在等瀏覽器的 `confirm()`）；暱稱欄位有 `maxlength`，要繞過才測得到伺服器驗證；儀表板只列最近 10 筆行程，共用帳號的測試找不到剛建立的那筆。

### 找到並修正的程式問題

| 問題 | 影響 | 修正 |
|------|------|------|
| `expense/list.html` 用 `${param.tab == 'personal'}` 判斷分頁。`param.tab` 是陣列，永遠不成立 | 存完個人記帳回到花費頁時，停在團隊分頁 | 改成 `param.tab[0]` |
| `PlaceService.findOrCreate` 把表單送來的空字串存進 `google_place_id`，這個欄位有唯一限制 | 手動輸入（不是從搜尋結果選的）地點，全站只有第一筆存得進去，之後回「新增景點失敗」 | 空白存成 null；補單元測試 |

第二個問題在正式環境是否發生，取決於正式資料庫的 `places.google_place_id` 有沒有唯一限制，這裡沒辦法確認。

### 找到但沒有修的

- ~~`/demo/trip/activities/not-a-uuid` 回 500（應為 404）。~~ 1.8.7 修正：id 格式錯誤現在回 400 的錯誤頁。
- 320px 寬時行程導覽列左右被裁切（第 2 階段會換掉整條導覽）。
- flatpickr 已選日期的底色用了 `var(--color-primary-600)`。這個變數是「R G B」三個數字，不是顏色，所以底色無效。1.4 升級 Tailwind 4 時一起處理。
- 已提交的 `static/css/styles.css` 是舊的：重新建置為 101,881 bytes，比提交的多 15 個 class（`scale-95`、`z-[100]` 等）。正式環境每次重新建置，不受影響。1.4.6 之後只剩一份輸出。
- demo 的天氣顯示今天起算的日期，demo 行程卻是 2026 年 4 月。

### 截圖基準（1.1.2）

48 張：12 頁 × 390px、1280px × 亮、暗。Chromium，用重新建置的 Tailwind 3 樣式（101,881 bytes）。錄完重啟伺服器再比對一次，48 張都一致。

- 位置：`e2e/tests/visual-baseline.spec.ts-snapshots/`（不進版控，3.7 MB）。
- 重錄：在 `43bf377` 之後、Tailwind 4 之前的提交上，重啟伺服器後執行 `VISUAL_BASELINE=1 npx playwright test tests/visual-baseline.spec.ts --project=chromium --update-snapshots`。
- 遮住的區域：邀請連結、儀表板的問候語、行程卡片的倒數、天氣。
- 容許差異：每張 0.2% 的像素。

### a11y 基準（1.3.3）

axe，規則 WCAG 2.2 AA，Chromium，乾淨的資料庫，12 頁。數字是「違規的規則數」，括號內是有問題的元素數。

| 頁面 | 亮色 | 暗色 |
|------|------|------|
| 首頁 | 0 | 1（1） |
| 儀表板 | 1（1） | 1（1） |
| 行程列表 | 2（5） | 2（2） |
| 行程總覽 | 1（6） | 1（1） |
| 景點列表 | 1（6） | 1（2） |
| 景點詳情 | 1（3） | 1（3） |
| 花費 | 1（7） | 1（2） |
| 結算 | 1（1） | 0 |
| 待辦 | 1（2） | 1（1） |
| 文件 | 3（5） | 3（5） |
| 成員 | 1（5） | 1（4） |
| 個人資料 | 1（5） | 1（2） |
| **合計** | **14（46）** | **14（24）** |

違規只有四種規則：

| 規則 | 嚴重度 | 出現在 |
|------|--------|--------|
| `color-contrast` | serious | 除了首頁亮色、結算暗色以外的每一頁 |
| `select-name` | critical | 文件頁（下拉選單沒有名稱） |
| `label-content-name-mismatch` | serious | 行程列表、文件頁 |
| `scrollable-region-focusable` | serious | 行程總覽，只在 WebKit 與 Firefox 出現 |

每頁另有 0～1 項 axe 判定「需要人工檢查」的項目，沒有計入。元素數會隨資料量與動畫時間點小幅變動（首頁暗色在 0～1 之間），比較時看規則數。WebKit、Firefox 的規則數與 Chromium 相同或多 1（上面那條捲動區域）。

### demo 補驗證（1.1.4）

6 個 `Demo*ControllerTest` 與正式的 web controller 測試通過；首頁可進 `/demo/trip`；6 頁皆 200；43 個可見的寫入按鈕都會跳註冊提示；第 4 次對話回 429；不存在的 id 回 404；320px、768px 無水平捲動，暗色主題正常，console 沒有錯誤。

## 1.4 Tailwind 4 升級後（2026-11-18）

### 大小

| 檔案 | Tailwind 3（重新建置） | Tailwind 4 |
|------|------------------------|------------|
| `static/css/styles.css` | 101,881 bytes（gzip 約 16 KB） | 142,415 bytes（gzip 21,347） |

變大的原因：Tailwind 4 把主題輸出成 CSS 變數、每個 utility 多了 `@property` 與 `@supports` 的寫法，再加上 token 與固定的舊色票。第 3 階段逐頁移除 `dark:` 變體與舊組件類別後會縮小，5.1.7 再比較一次。

### 截圖比對（1.4.8）

用 Tailwind 3 錄的 48 張基準比對 Tailwind 4 的畫面：

| 比對 | 結果 |
|------|------|
| Playwright（容許每張 0.2% 像素） | 48 張通過 |
| 逐像素、沒有固定色票 | 幾乎每張都有差：預設色票換了（紫色 `#9333ea`→`#9810fa`，灰階整體偏移數階） |
| 逐像素、固定 Tailwind 3 色票之後 | 多數頁面只剩 1～5 階的色差（上限 255），出現在漸層背景；肉眼看不出來 |

固定色票後還有差異的四個區塊，逐一裁圖確認都不是樣式造成的：

| 區塊 | 原因 |
|------|------|
| 首頁的示意卡片 | 循環播放的動畫，兩次截圖停在不同位置（同一個建置截兩次也會不同） |
| 頁首的深色模式開關 | SVG 動畫持續在跑 |
| 景點詳情頁底部 | 「建立於」的時間，每次執行不同 |
| 待辦頁一個 6×6 的小點 | 動畫 |

### 截圖基準第二版

為了讓之後的比對（1.5～1.9）可以用嚴格標準，`visual-baseline.spec.ts` 改成：模擬「減少動態效果」（首頁動畫與開關動畫會停）、多遮住深色開關與景點的建立時間、容許值降到 0.1%。基準在 Tailwind 4 的狀態重錄。同一個建置連截兩次，48 張有 42 張完全相同，其餘 6 張差 3～350 個像素（反鋸齒）。

Tailwind 3 的原始基準備份不在版控裡；要重現的話，在 `43bf377` 加上測試修正、還沒升級 Tailwind 的狀態重錄。

### 順帶修好的

flatpickr 已選日期的底色（`var(--color-primary-600)`）現在有效：Tailwind 4 的主題變數是真正的顏色，不再是「R G B」三個數字。日期選擇器打開時，選中的日子會有底色。

### 部署前要確認

- **Docker 建置沒有驗證過**。`Dockerfile` 在 Alpine（加 `gcompat`）裡跑 `./mvnw package`，會下載 Node 並執行 `npm install`、`npm run build`。Tailwind 3 是純 JS；Tailwind 4 的 `@tailwindcss/oxide` 與 `lightningcss` 是原生二進位檔，在 Alpine 上要挑對版本（glibc 或 musl）才載得起來。這台機器沒有 Docker。合併到 `main` 之前先跑一次 `docker build`；如果失敗，最簡單的做法是在 `Dockerfile` 的 `./mvnw package` 加上 `-Dskip.frontend=true`（`styles.css` 有進版控，CI 會檢查它是不是最新的）。
- CI 新增的「提交的 CSS 是不是最新」檢查，是假設 Linux 與 macOS 建置出來的檔案相同。Node 20.11 與 26 在這台機器上相同，Linux 還沒實測。

### 原本就有的問題（與升級無關）

`src/main/frontend/node/` 有進版控（93 MB 的 macOS 版 node 與 npm 的啟動腳本），但 `node/node_modules/npm` 沒有。在這台 Mac 上 `frontend-maven-plugin` 看到 node 已存在就不重新安裝，接著找不到 npm 而失敗，所以不加 `-Dskip.frontend=true` 的 `./mvnw` 在本機跑不了；CI 是 Linux，那個 node 執行不了，會重新下載，所以沒事。建議把 `src/main/frontend/node/` 移出版控並加進 `.gitignore`。這次沒有動它。

## 1.5～1.8 完成後（2026-11-18）

### 大小

| 檔案 | 大小 | 說明 |
|------|------|------|
| `static/css/styles.css` | 142,404 bytes | 與 1.4 相比少 11 bytes |
| `static/js/dist/app.js` | 39,828 bytes（gzip 14,612） | 新增。htmx 4.0.1 佔絕大部分，自己的程式不到 2 KB |

`location.reload()`：`static/js` 22 處 → 21 處（待辦的切換狀態）；模板內嵌的腳本另有 2 處。

### 版面盤點（1.6.1）

轉換前 37 個頁面的狀況：

| 項目 | 數量 |
|------|------|
| 使用 `fragments/layout` 三個版面片段的頁面 | 0（三個片段從來沒有被引用） |
| 掛全站導覽／行程導覽／沒有導覽 | 13／11（3 頁正式 + 8 頁 demo）／13 |
| 有跳至內容連結與通知區（引用片段） | 19 |
| 自己手寫通知容器、沒有跳至內容連結 | 5 |
| 兩者都沒有 | 13 |
| 沒有 `#main-content`（跳至內容連結沒有目的地） | 8 |

轉換後 37 頁都經過 `fragments/layout :: page`，上面四項都只定義一次。

### 伺服器訊息盤點（1.7.1）

| 項目 | 數量 |
|------|------|
| `addFlashAttribute` 的訊息 | 26 則（景點 14、花費 9、邀請 3） |
| 寫在 `Model` 上就轉向、永遠不會送達的錯誤（新增景點） | 5 則 |
| 轉換前會顯示這些訊息的頁面 | 0 |
| 把例外內文接在訊息後面的 | 13 則（景點：flash 9 則、`Model` 4 則），另有邀請頁遇到未知錯誤代碼時的 1 則 |

現在 31 則都有畫面出口，文字都改成給使用者看的說明。

### 通過數（1.9.2）

| 項目 | 1.1.1 的基準 | 現在 |
|------|--------------|------|
| `./mvnw test` | 1206 | 1252，全數通過 |
| E2E（5 個 project） | 319 通過、0 失敗、6 略過 | 400 個：394 通過、0 失敗、6 略過 |

新增的 75 個：`frontend-build.spec.ts`（3）、`server-messages.spec.ts`（3）、`todo-htmx.spec.ts`（9），各在 5 個 project 執行。略過的 6 個與基準相同。

a11y（`a11y.spec.ts`，Chromium）重跑：亮色 14 條規則、43 個元素，暗色 13 條規則、23 個元素；基準是 14（46）與 14（24）。版面補上跳至內容連結與通知區之後沒有新增違規。暗色少的那一條是首頁，本來就在 0～1 之間變動。

### 截圖比對（1.9.1）

用第二版基準（Tailwind 4、還沒動版面時錄的）比對現在的畫面，容許值 0.1%：同一個建置跑四次，兩次 48 張全數通過，兩次只有「文件清單、1280px、亮色」一張不同。

那一張的差異是清單卡片整塊上移 1px。排序選單那一列的高度是 24.5px，半個像素進位到哪一邊每次不一定相同；同一頁的暗色版與 390px 版都沒有差異，量測八次的版面數值也都相同。判定為截圖的抖動，不是版面改變。

待辦頁的截圖沒有差異：勾選鈕從 `<button>` 變成表單裡的 `<button>`，表單用 `display: contents`，不佔版面。

### 過程中發現、已修正的

- 文件頁的對話框與導覽列同為 `z-50`，靠文件順序決定誰在上面。版面把導覽列移到內容之後，手機版上傳對話框的送出按鈕被導覽列蓋住（E2E `document.spec.ts` 兩個測試失敗）。版面加了 `overlays` 區塊（排在導覽列之後），五個頁面的對話框搬進去。
- 新增景點的 5 則錯誤訊息從未送達（見上表）。
- 網址的 id 不是 UUID、缺少必填參數時回 500，現在回 400。

### 找到但沒有修的

- **51 處 `?error=…` 轉向沒有頁面會顯示**。controller 用查詢參數帶錯誤代碼（例如 `?error=update_failed`），但沒有模板讀它。第 3 階段逐頁改成 flash 訊息。
- `npm audit` 回報 3 個 high：`picomatch` 的 ReDoS，經由 `@parcel/watcher` ← `@tailwindcss/cli`。只在建置與 watch 時執行，不進瀏覽器；等 Tailwind 更新相依套件。
- 景點詳情與路線清單的對話框（`z-50`）在行程導覽列（`z-51`）下面，重構前就是這樣。第 2 階段換導覽時一起處理。
- 待辦的新增對話框（`z-50`）在文件中排在全站導覽之前，重構前就是這樣；目前沒有按鈕被蓋住。
- htmx 4 在 npm 還是 `next` 標籤（`latest` 是 2.0.11）。處理方式見 ADR-004。
- `todo-htmx.spec.ts` 的返回鍵測試曾經逾時一次（`goForward` 等不到 load 事件），已改成不等 load 事件、只等內容。之後如果再出現，先看是不是同一個原因。

---

## 第 2 階段（元件與導覽）

每一批結束時記錄一次。比較對象是「1.5～1.8 完成後」那一節。

### 批 1：共用工具、JS 測試、元件頁（2026-11-18）

| 項目 | 之前 | 現在 |
|------|------|------|
| `static/css/styles.css` | 142,404 bytes | 144,745 bytes（gzip 21,837）：新增 `components/` 的基底與圖示樣式、`/dev/ui` 用到的 token utility |
| `static/js/dist/app.js` | 39,828 bytes（gzip 14,612） | 44,725 bytes（gzip 16,634）：`lib/motion`、`focus`、`announce` |
| JS 單元測試 | 沒有 | 9 個（`npm test`） |
| `./mvnw test` | 1252 | 1257，全數通過 |
| E2E（5 個 project） | 394 通過、0 失敗、6 略過 | 434 通過、0 失敗、6 略過 |

新增的 40 個 E2E：`components.spec.ts` 6 個 × 5 個 project、`a11y.spec.ts` 的 `/dev/ui` 亮暗各 1 個 × 5 個 project。

截圖比對：48 張裡 47 張沒有差異，剩下一張是已知的 1px 抖動（文件清單、1280px、亮色）。這一批沒有改到既有畫面。

a11y（Chromium）：首頁以外的 11 頁逐頁與上次相同（亮色 14 條規則、暗色 13 條）。首頁有進場動畫，掃到的對比違規數隨時機變動，連跑三次是 0～5 個元素；不是這一批造成的。`/dev/ui` 亮暗都是 0。

過程中發現的：

- macOS 的 Safari 按 Tab 預設不會停在按鈕與連結上。浮動層裡如果把 Tab 交給瀏覽器，焦點會直接離開浮動層；`lib/focus.js` 因此自己移動焦點（WebKit 上的 E2E 抓到）。
- WebKit 會在 console 回報不認得 `<meta name="viewport">` 的 `interactive-widget`。Chrome 與 Firefox 用它在螢幕鍵盤出現時調整版面，Safari 忽略；每一頁都有這則訊息，不影響功能。

找到但沒有修的：

- `src/main/frontend/node/` 底下的 Node 執行檔（約 94 MB）在很早的提交就被加進版控，`.gitignore` 沒有排除。它是 `frontend-maven-plugin` 下載的，不需要進版控。移除要動到 git 追蹤的檔案，留給使用者決定。
- 本機沒有 Docker，Dockerfile 的建置仍未驗證。

### 批 2：通知（2026-11-21）

| 項目 | 批 1 | 現在 |
|------|------|------|
| `static/css/styles.css` | 144,745 bytes（gzip 21,837） | 145,691 bytes（gzip 22,256）：通知的樣式 |
| `static/js/dist/app.js` | 44,725 bytes（gzip 16,634） | 49,779 bytes（gzip 18,369）：`wego-toast-region`、全域 `Toast` |
| `static/js/dist/dev-ui.js` | 沒有 | 187 bytes，只有 `/dev/ui` 載入 |
| `static/js/app.js`（舊腳本） | 1,532 行 | 1,404 行：移除自己的 `Toast` 實作 |
| JS 單元測試 | 9 | 13 |
| `./mvnw test` | 1257 | 1257，全數通過 |
| E2E（5 個 project） | 434 通過、6 略過 | 500 個裡 493 通過、6 略過、1 失敗；失敗的那個重跑通過（見下） |

新增的 60 個 E2E：`components.spec.ts` 的通知 8 個、`a11y.spec.ts` 開著通知掃 `/dev/ui` 亮暗 2 個、`server-messages.spec.ts` 2 個（個人檔案的成功訊息、上傳頁的錯誤通知），各 × 5 個 project。

那一個失敗：Firefox 的 `E2E-UI-024` 在 `page.goto('/dev/ui')` 等 `load` 事件逾時 30 秒，還沒走到任何斷言。同一個測試在 Firefox 連跑 8 次都通過，改完後重跑相關的四支 spec 是 170 個全過。版面的 `<head>` 會向 Google Fonts 與 jsDelivr 載入字體與腳本，測試沒有攔截這些請求，外部連線一慢 `load` 就不會觸發。CDN 在第 5 階段移除後這個來源會消失；在那之前同樣的逾時可能再出現。

截圖比對：48 張全部沒有差異（通知區沒有訊息時不佔空間）。

a11y（Chromium）：既有頁面與批 1 相同（首頁以外逐頁一致）。`/dev/ui` 亮暗都是 0，開著四則通知、展開的狀態也是 0。

看得到的改變：

- 通知的樣子與位置：手機在上方置中，640px 以上在右上；毛玻璃底、圖示放在圓底裡。
- 錯誤通知不再 4 秒後消失，要按關閉。同時最多留四則，超過時先收掉最舊的非錯誤通知。
- 一句話的訊息如果有兩句以上，第一句變成粗體標題（去掉句號），其餘是說明。伺服器訊息、`Toast.*`、htmx 的錯誤都一樣。
- 成功訊息的停留時間從 5 秒（伺服器訊息）與 4 秒（`Toast`）統一成 4.5 秒。

過程中發現並修掉的：

- 儲存個人檔案後的成功訊息從來沒出現過：顯示它的腳本寫在編輯頁，但儲存後轉向的是個人檔案頁。改成 controller 設 flash `success`。
- 文件上傳頁沒有載入 `app.js`，所以自己寫了一套通知。全域 `Toast` 改由打包檔提供後，每一頁都有。


### 批 3：導覽（2026-11-21）

| 項目 | 批 2 | 現在 |
|------|------|------|
| `static/css/styles.css` | 145,691 bytes（gzip 22,256） | 143,750 bytes（gzip 22,270）：加入導覽的樣式，舊導覽用到的 utility 與 `.bottom-nav*` 不再輸出 |
| `static/js/dist/app.js` | 49,779 bytes（gzip 18,369） | 51,411 bytes（gzip 18,874）：`wego-nav`、`lib/slide.js` |
| JS 單元測試 | 13 | 13 |
| `./mvnw test` | 1257 | 1256，全數通過（儀表板的 2 個測試併成 1 個轉向測試、`calculateDaysUntilMap` 的 5 個換成問候語的 3 個、元件頁 +2、行程編輯頁與問候語的斷言加在既有測試裡） |
| E2E（5 個 project） | 500 個：494 通過、6 略過 | 555 個：549 通過、6 略過、0 失敗 |
| a11y（Chromium，既有頁面） | 亮 14 條規則、暗 13 | 亮 12、暗 11（少了儀表板一頁；行程列表少一條 `label-content-name-mismatch`）。違規節點數：亮 48 → 34、暗 30 → 21，舊導覽的對比問題跟著消失 |
| a11y（`/dev/ui`） | 0 | 0（這一頁現在掛著導覽） |

新增的 55 個 E2E：`navigation.spec.ts` 的 E2E-NAV-001～011 × 5 個 project。

**每一頁掛哪一條**（`@WebMvcTest` 的 `usesPageLayout(nav, item)` 與 E2E-NAV-002 逐頁檢查）：

| 頁面 | 原本 | 現在 |
|------|------|------|
| 行程列表、建立行程、全站花費、全站文件、個人檔案與編輯 | 全站（建立行程沒有導覽；「行程」在 `/trips` 上不會亮） | 全站，各自的項目是目前頁 |
| 行程總覽、路線清單、景點詳情 | 行程（沒有「總覽」、沒有目前頁標示、不是 `<nav>`） | 行程 |
| 花費清單／詳情／結算／統計、待辦、文件、成員 | 全站 | 行程（花費／待辦／文件／總覽） |
| 行程內的 9 個表單頁（編輯行程、新增景點、新增花費、個人花費新增與編輯、上傳文件…） | 沒有導覽 | 行程，標示所屬項目 |
| demo 的 8 頁 | 行程（demo） | 行程（demo），標示所屬項目 |

截圖比對的做法：換導覽之前，先用「遮住導覽」（`VISUAL_HIDE_NAV=1`）在舊程式上錄一份；換完後同樣遮住導覽比對。

- 390px：22 張裡 18 張沒有差異。有差異的是行程列表（亮暗各一，重寫成登入後的首頁）與文件頁（亮暗各一，標題從「檔案管理」改成「文件」，差 570 與 2,165 個像素）。
- 1280px：登入後的 20 張都有差異，逐張看過，都是內容區往右讓出 176px 的左欄，以及桌機底部留白從 80px 變成 32px；沒有版面壞掉。首頁 2 張沒有差異。
- 另外在 1024px 與 1440px、亮暗主題看過 12 個頁面，沒有橫向捲動，console 沒有錯誤。
- 第三版基準已重錄（44 張，少了儀表板的 4 張），在重啟後的伺服器上再跑一次沒有差異。第二版留在暫存目錄，沒有進版控（截圖本來就不進版控）。

看得到的改變：

- 導覽的樣子與位置：手機是底部置中的浮動列（毛玻璃底、圖示加文字、目前頁是實心底），往下捲時收成圖示；1024px 以上是左側 176px 的直欄，上面有 WeGo 標誌。
- 行程內的每一頁都看得到五個項目，目前所在的那一項有標示。點一項，指示片會先滑過去，再換頁。
- 登入後到 `/trips`，不再有另一個儀表板。`/dashboard` 轉向 `/trips`。
- 用詞：景點列表 → 路線、分帳 → 花費、檔案管理 → 文件（導覽、頁面標題、返回鍵）。
- 開對話框時，導覽不再蓋在對話框上面（舊的行程導覽 z-index 是 51，對話框是 50；原本靠 `expense-list.js` 在開對話框時把導覽藏起來）。

沒有保留的：

- 儀表板的「即將出發」區塊（最近三個未出發的行程加倒數天數）。行程列表本來就列出全部行程，計畫裡這一步只搬問候語與第一次使用的導覽說明。第 3 階段重做行程列表時再決定。跟著刪掉的 `TripViewHelper#calculateDaysUntilMap` 只有儀表板在用。

過程中發現並修掉的：

- 手機導覽的項目一開始被擠成和文字一樣窄：項目用 `flex-basis` 給寬度，但外層是依內容決定寬度的容器，只認 `width`。
- 新增花費、個人花費新增與編輯三頁的送出列固定在畫面底部，會和導覽重疊。新增 `ui-page-bar`：送出列留在底部，手機上把按鈕墊高到導覽上方，桌機上避開左欄（E2E-NAV-006）。
- `LayoutAssertions` 原本只比對 `data-nav` 屬性；行程內 7 個頁面掛錯導覽時測試是通過的。現在逐項檢查導覽的項目與 `aria-current`。

找到但沒有修的：

- 手機上有送出列的三個表單，底部被送出列加導覽佔去約 150px。第 3 階段這些表單改成抽屜後就沒有這個問題。
- 頁面內文還有舊用詞（例如路線頁的「新增景點」是指單一地點，不改；花費頁的分頁「團隊分帳」隨第 3 階段改）。

### 批 4：浮動層元件（2026-11-21）

抽屜、確認對話框、選單。只在 `/dev/ui`，既有頁面沒有使用，所以畫面沒有變。

| 項目 | 批 3 | 現在 |
|------|------|------|
| `static/css/styles.css` | 143,750 bytes（gzip 22,270） | 152,159 bytes（gzip 23,979）：按鈕、選單、抽屜、對話框的樣式 |
| `static/js/dist/app.js` | 51,411 bytes（gzip 18,874） | 61,082 bytes（gzip 21,332）：`wego-sheet`、`wego-dialog`（含 `confirm`）、`wego-menu` |
| `static/js/dist/dev-ui.js` | 187 bytes | 1,324 bytes（元件頁範例的事件處理，只有 `/dev/ui` 載入） |
| JS 單元測試 | 13 | 13 |
| `./mvnw test` | 1256 | 1256，全數通過 |
| E2E（5 個 project） | 555 個：549 通過、6 略過 | 635 個：629 通過、6 略過、0 失敗 |
| a11y（Chromium，既有頁面） | 亮 12 條規則、暗 11 | 亮 12、暗 11（節點數亮 34、暗 21，沒有變） |
| a11y（`/dev/ui`） | 0 | 0，另外在選單開著、抽屜開著、抽屜上的對話框開著時各掃一次，亮暗主題都是 0 |
| 截圖基準（第三版，44 張） | — | 沒有差異 |

新增的 80 個 E2E：`components.spec.ts` 的選單 E2E-UI-030～033、抽屜 040～045、對話框 050～053（14 個 × 5 個 project），`a11y.spec.ts` 的 E2E-A11Y-007、008（× 5）。

做法上的決定：

- 抽屜與對話框用 `lib/focus.js` 管焦點，不用 `<dialog>.showModal()`：`showModal()` 會讓通知區也不能操作，而錯誤通知必須在對話框開著時還能關。
- 層可以疊。抽屜裡開選單、選單的「刪除」再開對話框，Esc 一次只關最上面一層。對話框的層級在抽屜之上、通知之下。
- 有層開著時頁面不捲動（`html[data-layer-open]`），捲軸的寬度補在 `body` 的右內距，畫面不會橫向跳一下。
- 抽屜的位置由彈簧每一幀寫進 CSS 變數 `--sheet-offset`，拖曳放手時接續手指的速度；往下拖超過高度的 35% 或速度超過 0.5 px/ms 就關閉。1024px 以上是右側面板，不能拖。
- 確認對話框打開時焦點在「取消」。Esc、點背景都算取消。
- 從選單項目打開抽屜或對話框時，關閉後焦點回到選單的按鈕（項目那時已經隨選單收起來了）。
- 按鈕的樣式（`components/button.css`）跟著這一批進來，因為對話框與抽屜要用；按鈕的片段與元件頁上的展示在批 5。

過程中發現並修掉的：

- 桌機的側邊面板裡，表單尾端的選單往下開會被面板的內容區裁掉。面板的內容區改成佔滿剩餘高度；選單決定往上或往下開時，把會裁切它的捲動容器也算進去。
- 對話框關閉、而打開它的元素已經不在畫面上時，焦點原本會落到頁面內容（那時還是 `inert`）；改成留在下面那一層裡。
- 新測試在 WebKit 滿載時偶發失敗，兩個原因都在測試這一邊：舊樣式的 `html { scroll-behavior: smooth }` 讓 Playwright 在捲動動畫還沒結束時就點擊或量位置（元件頁的測試裡關掉平滑捲動）；「抽屜停住了」原本用前後兩次位置相同來判斷，掉幀時會誤判（改看 `--sheet-offset` 是否回到 0）。修正後這幾個測試在 WebKit 的兩個 project 各重複 10 次都通過。

找到但沒有修的：

- 選單在捲動容器裡仍然可能被左右裁切，或在上下都沒有空間時被裁切。目前的用法（一列尾端的 ⋯、抽屜裡的更多動作）不會遇到；遇到再把清單移到最上層。
- 模板裡各自實作的約 12 個對話框與 `confirm()` 還在，隨第 3 階段各頁一起換。

### 批 5：輸入與清單元件、片段（2026-11-21）

分段選擇、金額、日期範圍、排序、翻牌五個自訂元素，以及按鈕、表單欄位、頁首、卡片、清單列、狀態的片段。只在 `/dev/ui`，既有頁面沒有使用，所以畫面沒有變。到這一批為止 10 個自訂元素與 2.3 的片段都在元件頁上。

| 項目 | 批 4 | 現在 |
|------|------|------|
| `static/css/styles.css` | 152,159 bytes（gzip 23,979） | 184,571 bytes（gzip 29,421）：表單、分段、金額、月曆、卡片、清單、翻牌、狀態的樣式 |
| `static/js/dist/app.js` | 61,082 bytes（gzip 21,332） | 140,715 bytes（gzip 48,456）：五個元素加上 SortableJS 與 Cally |
| `static/js/dist/dev-ui.js` | 1,324 bytes | 5,112 bytes（gzip 1,924；只有 `/dev/ui` 載入） |
| JS 單元測試 | 13 | 28（金額的格式規則、日期範圍） |
| `./mvnw test` | 1256 | 1257，全數通過 |
| E2E（5 個 project） | 635 個：629 通過、6 略過 | 775 個：767 通過、6 略過、2 個載入逾時（見下，單獨重跑都通過） |
| a11y（Chromium，既有頁面） | 亮 12 條規則、暗 11 | 亮 12、暗 11（節點數亮 34、暗 21，沒有變） |
| a11y（`/dev/ui`） | 0 | 0：剛載入、通知、三種浮動層、控制項的其他狀態，亮暗主題各掃一次 |
| 截圖基準（第三版，44 張） | 沒有差異 | 沒有差異 |

新增的 140 個 E2E：`components-controls.spec.ts` 的 E2E-UI-060～086（26 個 × 5 個 project），`a11y.spec.ts` 的 E2E-A11Y-009、010（× 5）。

打包檔的大小：`app.js` gzip 後 48.5 KB。壓縮前的 140 KB 裡，自己寫的模組 42 KB、htmx 37 KB、SortableJS 37 KB、Cally 24 KB。計畫裡訂的界線是 60 KB，還沒到，所以維持單一檔案；第 3 階段移除 CDN 上的 SortableJS、flatpickr、anime.js 之後，每頁實際下載的量會比現在少。

做法上的決定：

- 每個輸入元件都從能用的原生控制項開始：金額是文字欄位、日期範圍是兩個日期欄位、翻牌是文字、排序的清單沒有腳本時就是清單。元素連上之後才加上行為，沒有 JavaScript 時表單照樣能送（E2E-UI-065）。
- 金額：看得到的欄位只管顯示（千分位），送出的是隱藏欄位裡的值（`4500`、`12.50`）。輸入中只過濾不能有的字元並保持游標位置，離開欄位時才補滿小數位。幣別沒有小數（JPY、TWD、KRW…）時不接受小數點。
- 日期範圍：月曆接手之後，兩個日期欄位改成 `type="hidden"`（名稱與值不變）。必填由元素自己檢查，訊息顯示在月曆下方。月曆的標題自己寫成「2026年4月」（Cally 的標題只有年份）。
- 排序：拖曳、上移／下移按鈕、把手上的方向鍵三種做法送出同一個事件，播報同一句話。上移／下移按鈕平常不顯示，點把手才出現，一次只有一站。事件帶 `revert()`，存檔失敗時放回原位。
- 分段選擇是 `radiogroup`、分頁是 `tablist`，共用一個元素；整組一個 Tab 停駐點，選擇跟著焦點走。
- 行程卡是一個連結，名稱就是卡片上看得到的字（標題在最前面），不另外寫 `aria-label`：名稱裡少了看得到的字，語音控制就叫不到它。
- 片段的名字避開 HTML 標籤名稱（`btn`、`multiline`、`dropdown`、`total`、`budget`），原因與其他 Thymeleaf 規則寫在 `docs/CONTRIB.md`。

過程中發現並修掉的：

- WebKit 上，被腳本清空的隱藏日期欄位仍然參與瀏覽器的驗證而且被判定無效，表單送不出去、也沒有任何訊息。改成隱藏欄位之後不再參與驗證。
- 送出鍵的「送出中」原本在 `submit` 事件當下就設定，如果後面的監聽器（驗證、htmx）擋下了送出，按鈕會一直停在送出中。改成事件跑完之後再看有沒有被擋下。
- 類別選擇的觸控範圍只有 42px（多出來的範圍是從邊框內側算的），補到 44px。
- 看板（深色底）上的文字按鈕用的是一般的強調色，對比只有 2.76:1；看板上改用看板的訊號色。
- 行程卡在 390px 讓頁面多出 55px 的橫向捲動（飛機圖示位移到軌道外）；軌道改成裁切。
- 翻牌的字在 `data-ui="v3"` 的元素上會變成一般文字的顏色而看不見；選擇器的權重調整，片段不再帶 `data-ui`。

找到但沒有修的：

- 完整 E2E 這一次有 2 個頁面載入逾時：`dark-mode.spec.ts`（mobile-chrome，`/login` 等不到 `load`）與 `server-messages.spec.ts`（webkit，建立行程後已經到了行程頁，仍然等不到 `load`）。兩個都與這一批的改動無關，單獨重跑 5 次與 3 次都通過。原因是頁面還從外部載入字體與三個 CDN 腳本，其中一個慢了，`load` 事件就晚到；第 5 階段移除 CDN 並自行託管字體之後才會消失。
- `fragments/components.html` 還留著三個舊片段（深色模式切換、通知區的轉接、空狀態的行動按鈕），舊頁面還在用，第 3 階段換完頁面後刪除。

### 批 6：換頁轉場與收尾（2026-11-21）

換頁轉場（2.5）是這一批唯一看得到的改變，而且只在支援的瀏覽器上。第 2 階段的出口條件 2.7.1～2.7.4 都達成；2.7.5「上線」需要部署。

| 項目 | 批 5 | 現在 |
|------|------|------|
| `static/css/styles.css` | 184,571 bytes（gzip 29,421） | 186,393 bytes（gzip 29,715）：換頁轉場的樣式 |
| `static/js/dist/app.js` | 140,715 bytes（gzip 48,456） | 沒有變 |
| `static/js/dist/page-transition.js` | — | 1,725 bytes（gzip 839）；`<head>` 裡唯一沒有 `defer` 的腳本 |
| JS 單元測試 | 28 | 33（換頁的方向） |
| `./mvnw test` | 1257 | 1257，全數通過（`LayoutAssertions` 多檢查每頁在導覽上的位置） |
| E2E（5 個 project） | 775 個 | 805 個：798 通過、7 略過、0 失敗 |
| a11y（Chromium，既有頁面） | 亮 12 條規則、暗 11 | 亮 12、暗 11（節點數亮 34、暗 21，沒有變） |
| a11y（`/dev/ui`） | 0 | 0 |
| 截圖基準（第三版，44 張） | 沒有差異 | 沒有差異 |

新增的 30 個 E2E：`page-transitions.spec.ts` 的 E2E-VT-001～006（× 5 個 project）。略過的 7 個：原本的 6 個（助手按鈕、個人記帳的展開、截圖比對，各在兩個 project），加上 Firefox 的 E2E-VT-004（Firefox 沒有跨文件轉場，共享元素無從測起）。

瀏覽器支援（2026-11-21 查 MDN 的相容性資料）：

| 功能 | Chrome | Safari | Firefox |
|------|--------|--------|---------|
| `@view-transition`（跨文件轉場） | 126 | 18.2 | 只在預覽版 |
| `pagereveal` 事件（它的 `viewTransition` 屬性） | 123（126） | 18.2 | 只在預覽版 |
| `:active-view-transition-type()` | 125 | 18.2 | 147 |

專案的下限是 Chrome 111、Safari 16.4、Firefox 128。下限以上、這張表以下的瀏覽器直接換頁，其餘都一樣。Playwright 的 Chromium 與 WebKit 有轉場，Firefox 沒有，三種情況測試都有跑到。

做法上的決定：

- 轉場由瀏覽器做（CSS 的 `@view-transition`），不是腳本接管換頁。腳本只做 CSS 不知道的兩件事：這次換頁在導覽上是往前還是往後、清單上哪一張卡片是這次要共用的。
- 這段腳本放在 `<head>`、沒有 `defer`。`pagereveal` 在頁面第一次畫出來時觸發，比 module 與 `defer` 的腳本早；放在打包檔裡會來不及。檔案 1.7 KB，有內容雜湊可以長期快取。
- 這一頁在導覽上的位置由版面寫在 `<html>`（`data-nav-kind`、`data-nav-item`），前一頁的位置在離開時存進 `sessionStorage`。不用網址去猜：子頁面（花費詳情、新增景點）才能算在它所屬的項目。
- 方向跟著導覽的排列：手機的導覽是橫的，內容左右移；桌機是直的，內容上下移。位移 28px，離開 160ms、進入 360ms（離開比進入快）。
- 導覽列有自己的轉場名稱，換頁時留在原地。
- 共享元素的名稱只在轉場的那一刻掛上、結束就拿掉：清單上有很多張卡片，同名的元素超過一個瀏覽器會取消整個轉場。
- 減少動態效果時，`@view-transition` 整個不生效（寫在 media query 裡），不是把動畫時間設成 0。

過程中發現並修掉的：

- `head.html` 原本的 `<meta name="view-transition" content="same-origin">` 是早期草案的寫法，現在的瀏覽器不認得；也就是說，在這一批之前換頁從來沒有轉場。`input.css` 裡對應的淡入淡出樣式一併移除。
- E2E 的測試帳號用 `Date.now()` 組電子郵件，平行的 worker 在同一毫秒開始時會組出同一個帳號，兩個測試共用一個帳號、互相看到對方的行程。這一批的新測試一起開始，所以馬上撞到；既有的 `navigation`、`todo-htmx`、`server-messages`、`trip` 也是同樣的寫法，只是機率低。全部改用 `uniqueEmail()`（`e2e/fixtures/auth-helper.ts`）。
- `e2e/tsconfig.json` 少了 `DOM.Iterable`，`tsc --noEmit` 有 6 個型別錯誤（其中 1 個在既有的 `components.spec.ts`；Playwright 執行時不做型別檢查，所以沒被發現）；補上後是 0。

找到但沒有修的：

- 瀏覽器在很忙的時候會略過一次轉場（拍舊頁面或畫新頁面超過時限），頁面照常換。完整 E2E 滿載時遇過（這一批第一次完整執行時有 1 次）；測試遇到時從同一頁重做那一步，最多兩次。使用者的機器上不太會發生，發生了也只是那一次沒有動畫。
- 行程列表與行程頁還是舊樣式，卡片的標題與頁首的標題字級差很多，移動時看得出縮放。第 3 階段換成新的行程卡與頁首之後會順很多；標記（`data-vt-*`）已經在新的片段上。
- demo 行程的入口在首頁，不是卡片，沒有共享元素；demo 行程內的分頁之間有方向（版面寫的位置與正式頁面相同，沒有另外寫 E2E）。
- Firefox 使用者沒有換頁轉場，要等 Firefox 支援。


## 第 3 階段（逐頁替換）

### 批 1：地基與待辦（2026-11-21）

待辦頁是第一個換成新介面的頁面；順序上把它提前到總覽之前，用最小的一頁把三套共用做法走通：抽屜有網址、demo 共用正式模板、「今天」用看的人的時區。`tasks.md` 的 3.0 與 3.4 完成。

| 項目 | 第 2 階段結束 | 現在 |
|------|---------------|------|
| `static/css/styles.css` | 186,393 bytes（gzip 29,715） | 187,761 bytes（gzip 30,422） |
| `static/js/dist/app.js` | 140,715 bytes（gzip 48,456） | 146,572 bytes（gzip 50,374）；拆成動態載入的門檻是 gzip 60 KB |
| `static/js/todo.js` | 739 行（含整頁重載與 `confirm()`） | 刪除 |
| `templates/demo/` | 10 個複本 | 9 個（`demo/todo/list.html` 刪除） |
| `location.reload`（`grep -c`，`static/js/*.js`） | 21 行 | 19 行 |
| JS 單元測試 | 33 | 39（時區 cookie） |
| `./mvnw test` | 1257 | 1333，全數通過 |
| E2E（5 個 project） | 805 個：798 通過、7 略過 | 882 個：875 通過、7 略過、0 失敗（見下方「偶發」） |
| a11y（Chromium，還沒重構的頁面） | 亮 12 條規則／34 個節點、暗 11／21 | 亮 11／32、暗 10／20（待辦頁原本的違規沒了） |
| a11y（重構過的頁面，每一種狀態） | — | 0（E2E-A11Y-011、012：空、有資料、沒有項目的分頁、新增的抽屜、欄位有錯誤、編輯的抽屜、刪除前的確認、demo、demo 的登入提示；五個引擎） |
| a11y（`/dev/ui`） | 0 | 0 |
| 截圖基準（44 張） | 第三版 | 待辦頁 4 張重錄，其餘 40 張沒有差異 |

新增的 77 個 E2E：`sheet-route.spec.ts` 11 個 × 5 個 project、`todo-htmx.spec.ts` 多 2 個 × 5、`a11y.spec.ts` 多 2 個 × 5、`todo.spec.ts` 11 → 13 個 × 2（原本的 11 個多半是「有這個或有那個就算過」的寬鬆斷言，全部重寫）。

做法上的決定：

- **抽屜的網址由自己的模組管**（`lib/sheet-route.js`），不用 htmx 的 `hx-push-url`。htmx 4 在載入時就讀設定並接管歷史，按返回鍵會重新抓整頁；所以用 `<meta name="htmx-config">` 把它的歷史功能關掉。五個引擎的返回、往前、重新整理、直接開啟都通過，計畫裡準備的退路（抽屜不推歷史）沒有用到。
- **直接開啟、重新整理、沒有 JavaScript 是同一條路**：伺服器回清單頁加上已經展開的抽屜（`<wego-sheet open>`，CSS 直接放在定位上），取消與 ✕ 是回清單的連結。
- **驗證沒過回 200**。htmx 不置換 4xx 的回應，回 422 的話使用者只會看到通用的錯誤通知，看不到是哪個欄位。
- **成功時一次回應做三件事**：`HX-Retarget`／`HX-Reswap` 把回應改放到清單、`hx-swap-oob` 更新進度與四個計數、`HX-Trigger` 關閉抽屜並顯示訊息。訊息是中文，標頭只能放 ASCII，所以 JSON 裡的非 ASCII 字元全部跳脫（`BaseWebController#jsonAscii`，有測試確認讀回來一樣）。
- **每次變動都換整份清單**，不是只換一列：完成的項目要移到最後，順序由伺服器決定。換之前記下每一列的位置，換之後讓它們滑到新位置（減少動態效果時不滑）。被置換的勾選鈕有固定的 `id`，鍵盤焦點留在同一項。
- **勾選只有兩種狀態**（還沒完成 ↔ 已完成）。原本點一下是「進行中」、再點一下才完成，「勾起來」這個動作的意思不清楚。「進行中」改在編輯裡設定，列上顯示標記；四個分頁（全部、還沒開始、進行中、已完成）不變。
- **分頁篩選只靠 CSS**（`data-filter` 加 `:has()`），清單被置換後不用重新套用。
- **demo 的寫入**：計畫寫的是 `HandlerInterceptor`，實作改成 servlet filter（`DemoWriteFilter`）。攔截器只在找得到對應的 controller 方法時才執行，而 demo 沒有寫入的路由，請求會先變成 405。回應不是片段，是讓頁面顯示登入提示的事件；瀏覽器裡 `lib/demo.js` 在送出前就攔下，所以正常情況下根本沒有請求。
- **demo 的 `canEdit` 是 true**（計畫寫的是 false）：demo 要讓人看到產品能做什麼，所以畫面與正式版一樣有新增、編輯、勾選的入口，點了才出現登入提示。`isOwner` 是 false。
- **`/demo/**` 沒有加進 CSRF 的例外**：demo 頁面的表單本來就帶 token，沒有必要放寬。
- **逾期用看的人的今天算**（`ViewerTime`）。到期日當天不算逾期；做完的不算逾期。

過程中發現並修掉的：

- 22 處 `redirect:/trips?error=trip_not_found`（7 個 controller）：沒有任何頁面讀這個參數，使用者被送回行程列表卻不知道為什麼。改成 flash 訊息「找不到這個行程，或你沒有權限查看。」
- 待辦列上「誰負責」只有一個字的頭像加 `title`，螢幕閱讀器讀不到是誰。加上看不見的文字「負責：小美」。
- `ui-board` 這個 class 名稱已經是行程頁首的深色看板，待辦的篩選容器撞名後整塊變成深色。改名 `ui-todo-board`。
- 元件樣式在 `components` 層，Tailwind 的 utility 在它後面：元件的 `display: none` 蓋不過模板上的 `grid`。要被元件規則隱藏的元素不要同時掛 `display` 的 utility。
- `static/js/landing-animation.js` 還有一個「代辦」。
- E2E 的 fixture 等行程網址用的是 `/trips\/[a-f0-9-]+/`，`/trips/create` 的 `c` 就符合，所以送出後還沒轉向就往下跑，偶爾把 `c` 當成行程 ID（完整執行時在 mobile-safari 遇到 2 次）。37 處改成比對完整的 36 個字元。
- `E2E-NAV-008` 用「名字包含待辦的連結」找導覽項目；待辦列的標題現在也是連結，改成完全相符。

找到但沒有修的：

- **通知會蓋住頁首的「新增」**。通知在手機是上方置中、桌機是右上（設計指南 6.5），頁首的主要動作也在右上。存完一項之後的 4.5 秒內按不到「新增」（可以先把通知關掉或滑掉）。連續新增好幾項待辦時會遇到，之後每個頁首有動作的頁面（記一筆、新增一站）都一樣。要改的話是通知的位置（例如手機放在導覽上方），屬於設計指南的決定，留給使用者決定。
- demo 的待辦到期日寫死在 2026 年 4 月，現在全部顯示「過期」。批 2 把 `DemoDataProvider` 的日期改成相對於今天時一起解決。
- 一次造訪的第一個請求還沒有時區 cookie，用的是台北時間；人在其他時區、又剛好在換日前後時，第一頁的「過期」可能差一天，下一頁就對了。
- 沒有 JavaScript 時刪除沒有確認的步驟（按了就刪）。
- Viewer 看待辦頁只有伺服器端的測試（`TodoWebControllerTest`），E2E 的 fixture 還沒有「以 Viewer 加入行程」的做法。

偶發（都與這一批的改動無關，重跑就過）：

- 還沒重構的頁面從 CDN 載入字型與套件，外部連線慢的時候 `/trips/create` 會超過 30 秒才觸發 `load`。第二次完整執行時有 4 個測試因此逾時（都在 chromium、同一分鐘內），單獨重跑 48 個全過。第 5 階段把字型與套件搬回本機後才會根治。
- 截圖比對：文件頁（暗色）的空狀態偶爾整塊差 1px，三次執行裡出現兩次、剛重啟伺服器的那一次沒有。原因是外部字型的子集載入時機。基準圖沒有重錄。
- 沒有 JavaScript 的 E2E 在換頁轉場進行中點擊，Playwright 會一直被擋到逾時（真人的點擊不會）。測試先等轉場結束（`transitionOver()`）。
- `E2E-TODO-003`（mobile-chrome）在只跑待辦三份 spec 的那一輪失敗過一次，單獨重跑 12 次與兩次完整執行都通過，原因沒有查到。
