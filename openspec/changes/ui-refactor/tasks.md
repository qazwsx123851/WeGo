# WeGo 介面重構 Checklist

> 設計依據：`docs/design-system/wego-ui-kit.html`（可操作的提案頁）、`docs/ui-design-guide.md`（v3）
> 說明文件：同目錄的 `proposal.md`、`design.md`、`specs/`
> 盤點基準日：2026-11-18

## 使用方式

- 依階段順序進行。每個階段的最後一節是「出口條件」，全部打勾才進下一階段。
- 第 3 階段以「頁」為單位，一頁一個 PR；舊模板、舊 JS、demo 複本在同一個 PR 刪除。
- 第 4 階段各項互相獨立，可以調整順序或分批上線。
- **2026-11-23 使用者決定：第 4、5 階段連同 3.12 的修正、`payment-records`、`spring-boot-upgrade` 兩個 change 全部做完、驗證完，再一起上線**（第 6 節）。順序上，清理與 CSP 收緊（5.1、5.2）提前到第 4 階段之前做：新功能一開始就在最後的 CSP 底下開發，也不會疊在要刪的舊樣式上。文件定稿（5.3）留到最後。
- 標記：`[ ]` 未開始、`[x]` 完成、`[~]` 不適用（寫明原因）。
- 每個 UI 工作項開始前先 invoke `/ui-ux-pro-max`；用到套件 API 時先用 Context7 查當下的官方文件。
- 這份 change 沒有資料庫 migration。若某一項做到一半發現需要 schema 變更，停下來另開 change。（結算的「付款紀錄」要加一張表，所以另開 `openspec/changes/payment-records/`。）

## 每個 PR 都要過的檢查（Definition of Done）

- [ ] `./mvnw test` 全數通過
- [ ] `cd e2e && npx playwright test` 全數通過
- [ ] 改到的頁面在 390px 與 1280px、亮與暗主題各看過一次，沒有水平捲動
- [ ] 改到的頁面只用鍵盤走過一次：焦點看得到、順序合理、浮動層鎖得住、Esc 關得掉
- [ ] 開啟「減少動態效果」後功能照常
- [ ] 瀏覽器 console 沒有錯誤，沒有 CSP violation
- [ ] 沒有 Thymeleaf SpEL 反模式（`EL1007E`、`EL1059E`）；nullable 物件都用 `?.`
- [ ] 新增或改動的端點：CSRF 有帶、Owner／Editor／Viewer 三種角色的結果與改版前一致
- [ ] 新增的互動元素有 `data-testid`；沒有新增 `location.reload()`、沒有新增 CDN 來源、沒有直接寫色碼
- [ ] 介面文字使用「路線、花費、待辦」

---

## 0. 設計定案

### 0.1 已完成

- [x] 0.1.1 讀完 git 紀錄、模板、JS、設計文件，整理現況數字（導覽、重載、訊息、元件、測試）
- [x] 0.1.2 定下設計語言「航廈」與 token（顏色、字體、圓角、陰影、動效、層級）
- [x] 0.1.3 定下資訊架構：全站四項、行程內五項、改名、合併、抽屜、補入口
- [x] 0.1.4 做出可操作的手機原型（行程清單、總覽三種狀態、路線、花費與結算、文件、待辦、成員、助手）與桌機雙欄示意
- [x] 0.1.5 做出兩組互動對照（勾選待辦、助手回覆）
- [x] 0.1.6 用 `/ui-ux-pro-max` 複查並修正：點按範圍、排序替代操作、對比、控制項邊框、鎖焦點、錯誤通知、字級
- [x] 0.1.7 Chrome 實測：桌機寬與 390px、亮暗主題、鍵盤、模擬減少動態效果、對比與點按範圍腳本檢查
- [x] 0.1.8 寫成 OpenSpec change（proposal、design、specs、這份 checklist）
- [x] 0.1.9 更新文件：`docs/ui-design-guide.md` v3、`CLAUDE.md`、`openspec/config.yaml`、`README.md`、`CHANGELOG.md`、`docs/CONTRIB.md`、`docs/software-design-document.md`（ADR-004～007，狀態為提案中）

### 0.2 定案（2026-11-18）

使用者把這五項交給 Claude 決定。決定與理由如下；要推翻任何一項，改這裡並同步 `design.md`。

- [x] 0.2.1 **設計方向定案**：設計語言「航廈」、七條原則、兩條導覽、伺服器渲染加 htmx 局部更新。以 `docs/ui-design-guide.md` v3 與提案頁為準
- [x] 0.2.2 **改名定案**：景點→路線、分帳→花費、代辦→待辦。只改顯示文字；URL、controller、entity、資料庫欄位都不動。「景點」保留用來指單一地點
- [x] 0.2.3 **瀏覽器下限定案**：Safari 16.4、Chrome 111、Firefox 128。理由：這是 Tailwind 4 的需求，三者都是 2023 年 3 月以後的版本；配套是登入頁與 README 註明（3.9.2、5.3.5）
- [x] 0.2.4 **`demo-full-session` 現在就封存，不再補完鏡像**。理由：它的實作（第 1～11 節）已經完成並提交，剩下的是人工驗證與已經失效的前置步驟；鏡像出來的 10 個模板在第 3 階段會逐頁刪除，再投入同步成本沒有意義。已執行：規格併入 `openspec/specs/demo-session/`，change 移到 `openspec/changes/archive/2026-11-18-demo-full-session/`，沒驗證完的項目移交給 1.1.4；本 change 新增 `specs/demo-session/spec.md` 描述改成共用模板後的差異
- [x] 0.2.5 **Spring Boot 升級另開 change，不併入這裡**。時機：第 1 階段上線後、第 3 階段開始前（見 3.0.4）。理由：第 1 階段換的是前端建置，同時升後端會分不清是哪一邊造成的問題；第 3 階段會新增大量片段端點與權限測試，寫在還有支援的版本上比較划算。目標版本在開 change 時用 Context7 查

### 0.3 延後到重構完成後（2026-11-18 使用者決定）

提案頁的人工驗證不在現在做，改成重構完成後直接驗證產品本身。

- [~] 0.3.1 iOS Safari 實機 — 移到 5.4.1
- [~] 0.3.2 桌機 Safari 與 Firefox — 移到 5.4.2
- [~] 0.3.3 VoiceOver — 移到 5.4.3
- [x] 0.3.4 助手入口的位置：**改放頁首右側**，不再用浮動按鈕。理由：浮動按鈕靜止時會蓋到清單右下角，而且和「記一筆」搶同一個角落。提案頁的原型仍是浮動按鈕，實作以這一項為準（3.8.2）

延後的代價：Safari 或 iOS 才有的問題要到最後才會被人看到。補救是在重構期間用 Playwright 的 WebKit 與 Firefox 引擎自動跑（1.3.5），它不等於真的 Safari，也測不到螢幕閱讀器，但能提早抓到版面與互動的明顯錯誤。

### 0.4 出口條件

- [x] 0.2 全部定案
- [x] 0.3 的驗證項已排進第 5 階段，自動化的替代檢查已排進第 1 階段

**第 0 階段完成（2026-11-18）。下一步：第 1 階段。**

---

## 1. 地基（外觀不變）

目標：先把「改了會壞」的風險處理掉。這個階段結束時，使用者看到的畫面和現在一樣。

### 1.1 基準線

- [x] 1.1.1 跑一次 `./mvnw test` 與 E2E，記錄通過數；有既存失敗就先列出來，不混進後面的判斷 — 後端 1206 個全過；E2E 5 個 project 共 325 個：319 通過、0 失敗、6 略過。`43bf377` 的 spec 原本是 130 通過、180 失敗，原因與修正列在 `baseline.md`
- [x] 1.1.2 對 12 個主要頁面在 390px 與 1280px、亮暗主題各截一張圖存檔，當作第 1 階段的比對基準：`/`、`/dashboard`、`/trips`、`/trips/{id}`、`activities`、`activities/{id}`、`expenses`、`settlement`、`todos`、`documents`、`members`、`/profile` — 48 張，在 `e2e/tests/visual-baseline.spec.ts-snapshots/`（不進版控）；用 `VISUAL_BASELINE=1` 執行 `visual-baseline.spec.ts`，重啟後比對一致
- [x] 1.1.3 記錄現在的 `styles.css` 大小與每頁載入的 JS 清單，之後用來比較 — 記在 `baseline.md`
- [x] 1.1.4 補做 `demo-full-session` 封存時沒驗證的項目（2026-11-18 封存當下的環境沒有 JDK，測試沒有重跑）：`./mvnw test` 裡 6 個 `Demo*ControllerTest` 與 13 個正式 web controller 測試通過；從首頁進 `/demo/trip`，走訪 activities、expenses、personal-expenses、todos、members；每個寫入按鈕會跳註冊提示；助手第 4 次對話回 429；不存在的 id 回 404；320px、768px 與暗色主題顯示正常 — 全部符合預期，結果與 3 個小發現記在 `baseline.md`

### 1.2 測試掛鉤

- [x] 1.2.1 訂出 `data-testid` 命名規則並寫進 `docs/testing-guide.md`：`{區域}-{元件}[-{動作}]`，例如 `expense-list`、`expense-row`、`expense-add` — `docs/testing-guide.md` 12.0 節
- [x] 1.2.2 為共用片段加上 `data-testid`：`fragments/components.html`（按鈕、卡片、通知、導覽、空狀態）、`fragments/chat-widget.html`
- [x] 1.2.3 行程：`trip/list.html`、`trip/view.html`、`trip/create.html`、`trip/members.html`、`trip/invite.html`、`dashboard.html`
- [x] 1.2.4 路線：`activity/list.html`、`activity/detail.html`、`activity/create.html`
- [x] 1.2.5 花費：`expense/list.html`、`expense/detail.html`、`expense/create.html`、`expense/personal-tab.html`、`expense/personal-create.html`、`expense/personal-edit.html`、`expense/settlement.html`、`expense/statistics.html`、`expense/global-overview.html`
- [x] 1.2.6 待辦與文件：`todo/list.html`、`document/list.html`、`document/upload.html`、`document/global-overview.html`
- [x] 1.2.7 個人：`profile/index.html`、`profile/edit.html`
  - 共 33 個正式模板、389 個屬性；`todo.js`、`app.js`、`chat.js` 產生的元素也加了。`templates/demo/**` 不加（第 3 階段刪除）。模板的變更逐行比對過，只多了 `data-testid`；還沒有實際渲染驗證
- [x] 1.2.8 把 19 個綁樣式 class 的選擇器改掉：`activity.spec.ts`（4）、`todo.spec.ts`（4）、`document.spec.ts`（3）、`trip.spec.ts`（3）、`expense.spec.ts`（2）、`profile.spec.ts`（2）、`personal-expense.spec.ts`（1） — 另外處理了同樣綁 class 但沒被原本的指令算到的 12 處（聊天泡泡、圖表容器、對話框、錯誤訊息等）
- [x] 1.2.9 其餘選擇器逐支檢查：優先用角色與名稱（`getByRole`、`getByLabel`），不行再用 `getByTestId`；`e2e/utils/helpers.ts` 與 `e2e/fixtures/test-setup.ts` 一併處理 — 實際執行後逐支修正：對不到元素的、會被擋住的、命中兩個元素的都已改掉；狀態改斷言 `data-state`、`aria-expanded`、可見性，不再斷言 class。表單欄位維持用 `id`／`name`（它們是表單契約的一部分，不是樣式）；`getByRole`、`getByLabel` 留到各頁重做時（第 3 階段）隨新模板一起換，現在的模板很多控制項沒有可用的名稱（見 a11y 基準）
- [x] 1.2.10 `trip.spec.ts:161-163` 目前引用模板裡不存在的 `data-testid`，改成真的會命中的寫法
- [x] 1.2.11 驗證：`grep -nE "locator\(['\"]\.|\[class" e2e/tests/*.ts` 沒有結果；E2E 全數通過 — 指令無結果；E2E 319 通過、0 失敗

### 1.3 無障礙自動檢查

- [x] 1.3.1 `e2e/` 加入 `@axe-core/playwright` — 版本 4.14
- [x] 1.3.2 新增 `e2e/tests/a11y.spec.ts`：對 1.1.2 的 12 個頁面在亮暗主題各跑一次，規則用 WCAG 2.2 AA — 實際掃 12 頁（含首頁與景點詳情），5 個 project 都執行過
- [x] 1.3.3 第一次跑先記錄違規數當基準（只報告、不擋 CI），把清單附在 PR 說明 — 亮色 14 條規則（46 個元素）、暗色 14 條（24 個）；逐頁清單在 `baseline.md`。還沒有 PR，開 PR 時把那一節貼進說明
- [x] 1.3.4 `package.json` 加 `test:a11y` 指令；`docs/testing-guide.md` 補上說明 — 另有 `test:a11y:strict`、`test:engines`
- [x] 1.3.5 `e2e/playwright.config.ts` 加入 `webkit`（Desktop Safari）、`mobile-safari`（iPhone）、`firefox` 三個 project（目前只有 `chromium` 與 `mobile-chrome`）。先跑 `user-journey.spec.ts` 與 `a11y.spec.ts`，第 2 階段加入 `navigation.spec.ts`。用途：人工的 Safari／iOS 驗證延到第 5 階段，這裡先用自動化頂著 — 瀏覽器要另外安裝：`npx playwright install webkit firefox`；三個 project 的 9 個測試通過（WebKit 26.0、Firefox 146）

### 1.4 建置：Tailwind 4

- [x] 1.4.1 用 Context7 查 Tailwind 4 的升級指南與官方升級工具，確認 Node 版本需求（`pom.xml` 目前鎖 `v20.11.0`） — 需要 Node 20 以上，`pom.xml` 鎖的 v20.11.0 可用（實測與 Node 26 的輸出相同）。官方升級工具改的 class 名可用，但它產生的 `input.css` 不能用（主色變數自我參照），設定檔是手動搬的
- [x] 1.4.2 在獨立分支執行升級：`package.json`、`postcss.config.js`、`tailwind.config.js` → CSS 內的 `@theme`、`src/input.css` 的 `@import` — 直接在 `ui-refactor` 分支做。`tailwindcss`、`@tailwindcss/cli` 4.3.5；`postcss.config.js`、`tailwind.config.js` 已刪除；40 個模板與 JS 的 26 種 class 改名（`shadow-sm`→`shadow-xs`、`bg-gradient-to-*`→`bg-linear-to-*`、`focus:outline-none`→`focus:outline-hidden`…）
- [x] 1.4.3 新增 `src/main/frontend/src/tokens.css`，把提案頁 `:root` 的變數搬進來（亮、暗兩組） — 亮色在 `:root`，暗色在 `:root.dark`（沿用專案切換主題的方式）。字級與動效曲線和 Tailwind 預設同名但值不同，直接放進 `:root` 會改到舊頁面，所以只在 `[data-ui="v3"]` 範圍內生效；重做的頁面在 `<html>` 加這個屬性，第 5 階段再移到 `:root`
- [x] 1.4.4 `@theme` 引用 token 產生 utility；舊色名 `primary-*`、`adventure-*` 與既有的組件類別（`.glass-card`、`.btn-primary`、`.btn-cta`…）原樣保留 — `@theme inline` 對應出 `bg-paper`、`text-ink`、`rounded-card`、`shadow-e2`、`font-ui`、`ease-spring` 等；層級與時長用變數寫法 `z-(--z-sheet)`、`duration-(--t2)`。舊色名改由 `--rgb-primary-*` 三元組組成（`theme-engine.js` 同步改）。另外新增 `legacy-palette.css` 固定 Tailwind 3 的色票：Tailwind 4 的預設色票比較鮮豔（紫色 `#9333ea`→`#9810fa`），不固定的話舊頁面顏色會變；第 5 階段移除（已併入 5.1.5 的範圍）
- [x] 1.4.5 處理 JS 裡動態組合的 class（現在靠 safelist 或組件類別），確認升級後仍會產生 — 原本就沒有 safelist，JS 靠掃描；`static/js/**/*.js` 仍在掃描範圍。JS 字串裡原本會產生 class 的 273 個 token，新建置全部都有
- [x] 1.4.6 建置只輸出一份 CSS；刪除 `static/css/output.css`，確認沒有模板引用它 — `output.css` 已刪除，沒有模板引用它
- [x] 1.4.7 `frontend-maven-plugin` 的 `npm run build` 把成品直接輸出到 `static/css/`，不再需要手動複製（更新 `docs/CONTRIB.md` 的說明） — `npm run build` 直接寫到 `static/css/styles.css`；`pom.xml` 的複製步驟與 CI、部署流程的複製步驟已移除；CI 加了一步檢查提交的 `styles.css` 是不是最新的。`docs/CONTRIB.md`、`docs/RUNBOOK.md` 已更新
- [x] 1.4.8 驗證：和 1.1.2 的截圖逐頁比對，沒有看得出來的差異；`./mvnw compile -Dskip.frontend=true` 仍可用 — 48 張截圖全部在容許範圍內；逐像素比對後，樣式造成的差異只剩漸層背景 1～5 階的色差（看不出來），其餘是動畫時間點的雜訊，細節在 `baseline.md`。`-Dskip.frontend=true` 可用。E2E 319 通過、0 失敗。**還沒驗證**：Docker（Alpine）裡的前端建置——Tailwind 4 用原生二進位檔，這台機器沒有 Docker，見 `baseline.md`「部署前要確認」

### 1.5 建置：esbuild 與 JS 模組

- [x] 1.5.1 `src/main/frontend` 加入 esbuild；訂出原始碼位置（`src/main/frontend/src/js/`）與輸出位置（`static/js/dist/`） — esbuild 0.28；`build.mjs` 一次建 CSS 與 JS。`.gitignore` 原本忽略所有 `dist/`，已為 `static/js/dist/` 開例外（輸出要進版控，沒有 Node 的建置才能用）
- [x] 1.5.2 建一個入口檔 `app.entry.js`，先只打包新寫的模組；既有 20 支 JS 這個階段不搬 — 目前只有 `boot.js`：在 `<html>` 標上 `data-app-js="ready"`，讓測試與除錯能確認打包檔有執行。htmx 在 1.8 加入
- [x] 1.5.3 `fragments/head.html` 以 `type="module"` 載入打包結果；確認和既有 `defer` 腳本的執行順序沒有衝突 — 放在 `common.js` 之後。module 與 `defer` 腳本依文件順序執行，都在 `DOMContentLoaded` 之前；E2E 在 Chromium、WebKit、Firefox 確認兩者並存
- [x] 1.5.4 檔名帶內容雜湊或版本參數，避免快取到舊檔；確認 `Dockerfile` 與 `railway.toml` 的建置流程會跑到 — 檔名不帶雜湊，由 Spring 既有的內容雜湊機制處理（`/js/dist/app-<hash>.js`，快取一年），E2E 有驗證。`Dockerfile`（Railway 用它）跑 `./mvnw package`，會執行同一個 `npm run build`。順手把 4 個錯誤頁的 `/css/styles.css` 改成帶雜湊的網址：原本是固定網址配一年快取，樣式更新後回訪者會拿到舊檔
- [x] 1.5.5 `npm run watch` 同時監看 CSS 與 JS — `npm run watch` 同時啟動 esbuild 與 Tailwind 的監看，實測改檔會重建。監看模式的 JS 帶 inline source map，提交前要跑 `npm run build`
- [x] 1.5.6 CSP：打包後的 JS 由本站提供，確認不需要新增任何來源 — 沒有新增來源；E2E 檢查載入時 console 沒有 CSP 違規

### 1.6 單一版面

- [x] 1.6.1 盤點 `fragments/layout.html` 的三個版面（`app-layout`、`simple-layout`、`dashboard-layout`）各被哪些模板使用，以及哪些模板完全沒用版面片段 — 三個版面片段**沒有任何模板在用**，37 個頁面各自手寫外殼。導覽：13 頁掛全站導覽、11 頁掛行程導覽（3 頁正式 + 8 頁 demo）、13 頁沒有。跳至內容連結與通知區：19 頁有、5 頁自己寫了通知容器（沒有跳至內容連結）、13 頁都沒有。8 頁沒有 `#main-content`，跳至內容連結會跳到不存在的位置
- [x] 1.6.2 收斂成一個版面片段，參數為：標題、導覽種類（全站／行程／無）、行程 id — `fragments/layout :: page`。除了標題、導覽種類、行程 id，還有 `bodyClass`、`demo`、`assistant`、`serverMessages`，以及 `content`、`overlays`、`scripts` 三個內容區塊；舊的三個片段已刪除
- [x] 1.6.3 每個模板改用同一個版面；`<head>`、skip link、通知區域、助手掛載點都只在版面裡出現一次 — 37 頁全部改用（`expense/personal-tab.html` 是片段不是頁面）。轉換前後逐頁比對伺服器輸出的 HTML：除了 `<body>` 多了 `data-testid`／`data-nav`、18 頁補上跳至內容連結與通知區、8 頁補上 `#main-content` 之外，內容沒有增減。對話框放 `overlays`（在導覽列之後），因為文件頁的對話框與導覽列同為 z-50，靠文件順序決定誰在上面——第一版漏了這點，手機版的上傳按鈕被導覽列蓋住，E2E 抓到後修正
- [x] 1.6.4 檢查片段沒有循環引用 — 版面只引用 `head`、`components`、兩個助手片段，這些片段都不引用版面；37 頁在 E2E 與 `@WebMvcTest` 都實際輸出過
- [x] 1.6.5 `@WebMvcTest`：每個 web controller 的主要頁面回 200，且回應內含版面的標記（`data-testid="app-shell"`） — `LayoutAssertions.usesPageLayout(nav)`：19 個 controller 測試類別、32 個頁面，除了 `app-shell` 也驗證導覽種類與通知區

### 1.7 伺服器訊息的統一出口

- [x] 1.7.1 列出 26 則 flash 訊息（20 則 `error`、6 則 `success`）：`ExpenseWebController`、`ActivityWebController`、`InviteController`，各自轉向到哪一頁 — 26 則確認無誤，轉向目標：路線清單 9、景點編輯頁 5、花費清單 6、花費新增／編輯頁 2、`/dashboard` 2、行程頁 1、邀請頁 1。另外發現新增景點的 5 則錯誤是寫在 `Model` 上再轉向，根本不會送達，已改成 flash（共 31 則）
- [x] 1.7.2 在版面片段加入通知區域，讀取 `error`、`success` 兩個 flash 屬性並顯示；既有通知樣式這個階段不改 — 放在通知區（`components :: toast-container`），標記與 `app.js` 產生的通知相同。讀 `success`、`error` 兩個屬性，flash 與一般 model 屬性都會顯示。成功訊息 5 秒後自動關閉，錯誤要手動關閉；沒有 JS 時訊息照樣顯示
- [x] 1.7.3 逐則確認：轉向後的頁面真的看得到訊息；原本就有自己顯示邏輯的頁面（`profile/*`、`trip/invite.html`、`error/error.html`）移除重複 — 所有頁面都經過版面，所以每個轉向目標都看得到（`@WebMvcTest` 逐頁驗證 9 個頁面）。`profile/index` 自己的成功提示已移除改用版面的；`profile/edit`（錯誤顯示在欄位旁）、`trip/invite`（整頁的錯誤狀態）、`error/*` 保留自己的顯示並以 `serverMessages=false` 關掉版面的，避免顯示兩次
- [x] 1.7.4 訊息文字檢查：說明發生什麼事與怎麼處理，不只是「操作失敗」 — 原本有 9 則（加上新增景點的 4 則、邀請頁遇到未知錯誤代碼時的 1 則）會把例外的內部訊息直接接在後面（例如 `Activity not found with id: …`），因為從來沒顯示過所以沒人發現；全部改寫成說明原因與下一步的文字。找不到景點、沒有權限時改轉向到路線清單（原本轉向到編輯頁，但那一頁也開不了）
- [x] 1.7.5 `@WebMvcTest`：每個會設 flash 的路徑，驗證轉向目標與 flash 屬性 — `ActivityWebControllerTest`、`ExpenseWebControllerTest`、`InviteControllerTest` 的 `ServerMessageTests`：31 則全部驗證轉向目標與 flash 屬性，錯誤訊息另外驗證不含例外內文
- [x] 1.7.6 E2E：挑 3 則（一則成功、兩則錯誤）驗證畫面上看得到 — `e2e/tests/server-messages.spec.ts`：儲存景點成功、景點被別人刪除、邀請連結格式錯誤；在 Chromium、WebKit、Firefox 執行

### 1.8 htmx 驗證（只做待辦頁）

- [x] 1.8.1 用 Context7 查 htmx 4 的官方文件：安裝方式、局部置換、一次更新多個目標、事件、與 2.x 的差異 — 已查 `/bigskysoftware/htmx/v4.0.0`，並對照安裝後的原始碼確認。與 2.x 的差異中影響到我們的：4xx／5xx 預設也會置換、屬性不再從父層繼承、事件改名（`htmx:config:request` 等）、改用 `fetch`
- [x] 1.8.2 htmx 由 npm 安裝、esbuild 打包，不走 CDN — `htmx.org@4.0.1`（鎖定確切版本；4.0.2 當天才發佈，先不用）。打包後 `app.js` 39.8 KB（gzip 14.6 KB）
- [x] 1.8.3 CSRF：每個 htmx 請求自動帶 `X-XSRF-TOKEN`（讀 `XSRF-TOKEN` cookie），沿用 `WeGo.getCsrfToken()` 的邏輯 — `src/js/htmx-setup.js` 在 `htmx:config:request` 加標頭。token 來自 `<meta name="_csrf">`，不是 cookie——`WeGo.getCsrfToken()` 實際就是讀 meta（Spring Security 6 不接受 cookie 的原始值）。E2E 驗證每個請求都帶標頭，`@WebMvcTest` 驗證沒有 token 會回 403
- [x] 1.8.4 把 `todo/list.html` 的單一待辦列抽成片段；`TodoWebController` 新增回傳該片段的處理（htmx 請求回片段、一般請求回整頁） — 片段在 `templates/todo/fragments.html`（待辦列、進度、分頁計數）。新增 `POST /trips/{tripId}/todos/{todoId}/status`：帶 `HX-Request` 回片段，否則轉向回清單——所以勾選鈕是真的表單，沒有 JS 也能用
- [x] 1.8.5 勾選待辦改成局部置換；`todo.js` 對應的 `location.reload()` 先移除這一處 — `todo.js` 的 `toggleStatus` 連同它的 `location.reload()` 移除（`static/js` 22 處 → 21 處；模板內嵌的腳本另有 2 處）；順手刪掉沒有人呼叫的 `renderTodos`／`renderTodoItem`。套用篩選時勾選的那一列會留在原位，切換分頁後才重新篩選：連按兩下才會到「已完成」，中途消失會按不到
- [x] 1.8.6 驗證項目逐一記錄結果：（`e2e/tests/todo-htmx.spec.ts`，九個測試）
  - 片段回應正確置換，焦點與捲動位置不變 — ✅ 沒有重新載入頁面；焦點留在勾選鈕（按鈕要有 `id`，htmx 才會還原焦點）；捲動位置不變
  - 伺服器回 4xx／5xx 時畫面有錯誤回饋 — ✅ 顯示錯誤通知，清單不變。要設定 `noSwap`，否則 htmx 4 會把錯誤頁塞進清單
  - 登入過期時（回 302 到登入頁）不會把登入頁塞進清單 — ✅ 實測伺服器回 302，`fetch` 會自動跟隨；在 `htmx:before:response` 檢查 `response.redirected`，改成整頁導向登入頁
  - 一次回應能同時更新清單與上方的進度數字 — ✅ 用 `hx-swap-oob`（依 id 置換），一次更新待辦列、進度與四個分頁計數
  - CSP 沒有新的違規（特別是 inline script 與 `eval`） — ✅ 沒有違規。條件是模板不用 `hx-on:*`、`js:`、觸發條件運算式（htmx 用 `new Function` 執行它們，CSP 不允許）
  - 瀏覽器返回鍵行為正常 — ✅ 勾選不會新增歷史紀錄，返回一次就離開；前進回來時狀態正確
  - （追加）沒有 JavaScript 時勾選鈕仍可用 — ✅ 表單送出後轉向回清單
- [x] 1.8.7 `@WebMvcTest`：片段端點的 200、403（Viewer）、404；整頁端點結果不變 — `TodoWebControllerTest` 新增 7 個：片段 200、一般表單轉向、403、404、未知狀態 400、沒有 CSRF 403、整頁含表單。順便修正：參數格式錯誤（例如網址的 id 不是 UUID）原本被當成 500，現在回 400
- [x] 1.8.8 `todo.spec.ts` 全數通過 — `todo.spec.ts` 與新增的 `todo-htmx.spec.ts` 全數通過
- [x] 1.8.9 做決定並寫進 `docs/software-design-document.md` 的 ADR-004：採用 htmx 4，或退回 2.0.8（寫明原因） — 採用 htmx 4，鎖定 4.0.1；理由與退路見 ADR-004

### 1.9 出口條件

- [x] 1.9.1 既有畫面與 1.1.2 的截圖比對沒有差異（待辦頁的勾選行為除外） — 48 張通過（容許 0.1%）。「文件清單、1280px、亮色」那一張有 1px 的抖動（四次裡出現兩次），原因是一列 24.5px 的高度進位不固定，不是版面改變；細節在 `baseline.md`
- [x] 1.9.2 `./mvnw test` 與 E2E 全數通過，通過數不低於 1.1.1 — `./mvnw test` 1252 個通過（基準 1206）；E2E 394 通過、0 失敗、6 略過（基準 319／0／6）
- [x] 1.9.3 a11y 基準已記錄 — 基準在 `baseline.md`（1.3.3）。版面改動後重跑：規則數沒有增加（亮色 14、暗色 13）
- [x] 1.9.4 26 則 flash 訊息全部看得到 — 26 則加上原本送不到的 5 則，共 31 則；`@WebMvcTest` 逐則驗證，E2E 抽三則實際看到畫面
- [x] 1.9.5 htmx 版本已決定 — htmx 4，鎖定 4.0.1（ADR-004）
- [~] 1.9.6 上線，觀察一週沒有回報樣式或建置問題 — **併到第 6 節（2026-11-23）**。2026-11-18 使用者決定：第 2 階段接著在同一個分支做，兩個階段一起上線；這一項併到 2.7.5 一起完成。本機沒有 Docker，Dockerfile 的建置（Alpine 上的 Tailwind 4）仍未驗證，上線前要先試一次

---

## 2. 元件與導覽

目標：把提案頁的元件做成專案裡真的能用的片段與自訂元素，接上唯一的兩條導覽。

### 2.1 共用工具（ES module）

- [x] 2.1.1 `motion.js`：彈簧、可帶初速度的補間、FLIP；從提案頁搬過來並補上單元測試（數值收斂、可中途停止） — `src/main/frontend/src/js/lib/motion.js`；`test/motion.test.js` 9 個測試（收斂、過衝、帶初速度、中途停止、背景分頁回來不暴衝、減少動態時直接到終點）
- [x] 2.1.2 `focus.js`：鎖焦點、關閉後焦點返回、背景設為 `inert` — `lib/focus.js` 的 `openLayer()`。可以疊層；通知區與播報區（`data-layer-keep`）不會被關掉；開啟它的元素不見時焦點落在 `#main-content`。Tab 由程式移動：macOS 的 Safari 預設不會停在按鈕上，交給瀏覽器會直接跳出浮動層。`components.spec.ts` E2E-UI-010～012，五個引擎通過
- [x] 2.1.3 `announce.js`：`aria-live` 播報區，供排序、送出結果使用 — `lib/announce.js`；播報區 `#live-region` 在版面片段裡，每頁一個。E2E-UI-013
- [x] 2.1.4 `reduced-motion`：統一判斷，所有元件共用 — `lib/reduced-motion.js`
- [x] 2.1.5 JS 單元測試怎麼跑要先決定（建議 Playwright component 或 `node --test` + jsdom），寫進 `docs/testing-guide.md` — 決定：不需要瀏覽器的邏輯用 Node 內建的 `node --test`（`npm test`，不加套件，CI 會跑）；元件在頁面上的行為用 Playwright 在 `/dev/ui` 上測（`components.spec.ts`，五個引擎）。不用 jsdom：它沒有 `inert`、版面與 Web Animations

### 2.2 自訂元素

每個元素都要：Thymeleaf 片段、`data-testid`、鍵盤操作、亮暗主題、減少動態效果、a11y 檢查通過、活的元件頁上有範例。

- [x] 2.2.1 `wego-toast-region`：成功與提示自動消失、錯誤不消失並用 `role="alert"`、堆疊、可滑掉；接上 1.7 的 flash 出口與 htmx 回應 — 版面的通知區換成這個元素（`id`、testid 不變）。原本的三套通知（`app.js` 的 `Toast`、上傳頁、個人檔案頁各寫一套）都移除：全域 `Toast` 改由打包檔提供，約 70 處呼叫不用改，沒載入 `app.js` 的頁面也能用。個人檔案儲存成功的訊息原本寫在編輯頁的腳本裡、轉向後到不了，改走 flash。行為上的改變：錯誤通知不再 4 秒後消失
- [x] 2.2.2 `wego-sheet`：底部抽屜（手機）／側邊面板（≥ 1024px）、拖曳關閉接續速度、鎖焦點、Esc、焦點返回、內容可捲動 — `fragments/ui/sheet.html`、`elements/wego-sheet.js`、`components/sheet.css`；在 `/dev/ui`，還沒有頁面使用（第 3 階段）
- [x] 2.2.3 `wego-dialog`：確認對話框，危險動作的按鈕用危險樣式；取代模板裡約 12 個各自實作的對話框 — `fragments/ui/dialog.html`、`elements/wego-dialog.js`（含給腳本用的 `WeGo.ui.confirm`）、`components/dialog.css`；在 `/dev/ui`。元件完成；模板裡各自實作的對話框依設計指南 §11「不把一頁改一半」，隨第 3 階段各頁一起換（3.1～3.6 各頁的項目）
- [x] 2.2.4 `wego-menu`：下拉與更多選單，方向鍵移動、Esc 關閉、焦點看得到 — `fragments/ui/menu.html`、`elements/wego-menu.js`、`components/menu.css`；在 `/dev/ui`。這一版是動作選單（`role="menu"`）；選值用的下拉（付款人）屬於表單欄位，在 2.3.2 做
- [x] 2.2.5 `wego-segmented`：分段選擇與分頁，指示片滑動，方向鍵切換 — `fragments/ui/segmented.html`（`choice`、`choice-sm`、`tabs`）、`elements/wego-segmented.js`、`components/segmented.css`；指示片與導覽共用 `lib/slide.js`。整組只有一個 Tab 停駐點，←→↑↓ 首尾相接、Home／End；選擇放在隱藏欄位裡隨表單送出。在 `/dev/ui`
- [x] 2.2.6 `wego-nav`：見 2.4 — `js/elements/wego-nav.js`、`components/nav.css`；滑動指示片抽成 `lib/slide.js`（之後 `wego-segmented` 共用）
- [x] 2.2.7 `wego-sortable`：包住 SortableJS（改由 npm 安裝）；點把手出現上移下移；方向鍵；播報「移到第 N 站，共 M 站」 — `elements/wego-sortable.js`（npm 的 `sortablejs`）；拖曳、點把手後的上移／下移（44px）、把手上的 ↑↓ 三種做法送出同一個事件 `wego-sortable:change`，`detail.revert()` 用來在存檔失敗時放回原位。在 `/dev/ui`；舊頁面上 CDN 載入的 SortableJS 在第 3 階段隨路線頁換掉
- [x] 2.2.8 `wego-amount`：金額優先的大輸入框、千分位、小數位數依幣別、`inputmode` — `fragments/ui/amount.html`、`elements/wego-amount.js`、`components/amount.css`；格式規則是純函式 `lib/amount.js`（`npm test` 測）。看得到的欄位只管顯示，送出的是隱藏欄位裡不含千分位的值。在 `/dev/ui`
- [x] 2.2.9 `wego-date-range`：包住 Cally（先用 Context7 查文件）；單一日期維持原生輸入框 — `fragments/ui/date-range.html`、`elements/wego-date-range.js`（npm 的 `cally` 0.9.2）、`components/date-range.css`、`lib/date-range.js`。沒有 JavaScript 時就是兩個原生日期欄位；有的時候換成一張月曆，兩個欄位改成隱藏欄位留在表單裡。在 `/dev/ui`；舊頁面的 flatpickr 在第 3 階段隨各頁換掉
- [x] 2.2.10 `wego-flap`：翻牌數字；每頁最多一個自動播放 — `fragments/ui/flap.html`、`elements/wego-flap.js`、`components/flap.css`。值是元素裡的文字（沒有 JavaScript、螢幕閱讀器都讀得到），翻牌的格子是裝飾；一頁只有第一個帶 `autoplay` 的會在進入畫面時翻。在 `/dev/ui`

### 2.3 Thymeleaf 片段

- [x] 2.3.1 按鈕：5 種變體（行動、主要、一般、文字、危險）× 3 種尺寸；送出中與完成狀態不推動旁邊元素 — `fragments/ui/button.html`（`btn`、`link-btn`、`icon-btn`）；送出中與完成由 `lib/button-state.js` 處理（表單送出時自動、腳本用 `WeGo.ui.busy(button, promise)`）
- [x] 2.3.2 文字輸入、選單、開關、勾選、類別選擇、檔案上傳 — `fragments/ui/form.html`（`text`、`multiline`、`dropdown`、`switch`、`checkbox`、`radio`、`chips`／`chip`、`file`）、`components/form.css`；字數計數由 `lib/field.js` 更新。全部是原生控制項
- [x] 2.3.3 頁首（返回鍵、標題、右側動作、成員頭像） — `fragments/ui/page-header.html`
- [x] 2.3.4 行程卡（登機證）、頭像與頭像堆疊、標記 — `fragments/ui/card.html`（`pass`、`avatar`、`avatars`、`tag`）、`components/card.css`
- [x] 2.3.5 路線的一站（含到下一站的交通） — `fragments/ui/list.html :: stop`，放在 `<wego-sortable>` 裡就能排序
- [x] 2.3.6 花費列、花費摘要卡、預算條 — `fragments/ui/list.html :: expense`、`total`、`budget`（預算條是 `role="progressbar"`，狀態用文字說，不只靠顏色）
- [x] 2.3.7 待辦列、結算卡（含結清章） — `fragments/ui/list.html :: todo`、`settle`
- [x] 2.3.8 文件列 — `fragments/ui/list.html :: doc`
- [x] 2.3.9 空狀態、骨架、錯誤區塊（含「再試一次」） — `fragments/ui/state.html`（`empty`、`skeleton`、`error`）。`fragments/components.html` 裡沒有人用的舊片段一併刪除，只留舊頁面還在用的三個
- [x] 2.3.10 SVG 圖示集中成一份 sprite，尺寸只用 16／20／24 — `static/images/icons.svg`（34 個，取自提案頁）、片段 `fragments/ui/icon :: icon(name, size)`、腳本用 `lib/icon.js`。舊頁面裡的 453 個內嵌 SVG 在第 3 階段隨各頁改用 sprite

### 2.4 兩條導覽

- [x] 2.4.1 `wego-nav` 的片段接受：種類（全站／行程）、目前項目、行程 id、是否 demo — `fragments/nav.html :: nav(kind, current, tripId, demo)`
- [x] 2.4.2 全站四項：行程 `/trips`、花費 `/expenses`、文件 `/documents`、我的 `/profile`
- [x] 2.4.3 行程五項：總覽 `/trips/{id}`、路線 `…/activities`、花費 `…/expenses`、文件 `…/documents`、待辦 `…/todos`
- [x] 2.4.4 目前項目帶 `aria-current="page"`；子頁面（結算、統計、個人花費、成員、各種新增編輯）對應到所屬項目 — 由頁面用版面參數 `navItem` 明確指定，不用網址比對
- [x] 2.4.5 手機為底部浮動列（標籤一直顯示，往下捲時收成圖示）；≥ 1024px 為左側直欄
- [x] 2.4.6 版面片段依參數（`nav`、`navItem`）掛上導覽；刪除 `fragments/components.html` 的 `bottom-nav` 與 `trip-pill-bar` 片段、`input.css` 的 `.bottom-nav*` 樣式、`trip/view.html` 與 `demo/trip/view.html` 裡控制舊導覽的內嵌腳本、`expense-list.js` 開對話框時藏導覽的程式 —（原本寫的「14 個模板的引用」與「`dashboard.html`、`activity/detail.html` 內手寫的導覽」在第 1 階段統一版面後已經不存在：兩條導覽只在 `fragments/layout.html` 被引用。）行程內原本掛全站導覽的 7 頁與沒有導覽的 9 個表單頁，現在都掛行程導覽
- [x] 2.4.7 `/dashboard` 轉向 `/trips`（`HomeController`）；問候語等內容併入 `/trips` — 問候語、建立行程按鈕、第一次使用的導覽說明搬到 `trip/list.html`；登入成功、各 controller 的 `redirect:/dashboard`、模板連結都改指 `/trips`。儀表板的「即將出發」區塊沒有搬（行程列表本來就列出全部行程），第 3 階段重做行程列表時再決定要不要有
- [x] 2.4.8 導覽與頁首的顯示文字改名：路線、花費、待辦 — 導覽項目、頁面標題、`<h1>`、返回鍵的 `aria-label`；頁面內文的用詞隨第 3 階段各頁一起改
- [x] 2.4.9 內容區底部留出導覽的高度，最後一列不被遮住；含安全區域 — `components/nav.css` 依 `<body data-nav>` 留白，頁面的 `pb-20` 已移除；底部有固定送出列的三個表單用 `ui-page-bar`
- [x] 2.4.10 `@WebMvcTest`：行程內每個頁面的回應都含行程導覽且 `aria-current` 正確；全站頁面含全站導覽 — `LayoutAssertions.usesPageLayout(nav, item)`，39 處
- [x] 2.4.11 E2E 新增 `navigation.spec.ts`：從每個行程頁都能到另外四個；返回鍵回到 `/trips`；390px 與 1280px 各跑一次 — E2E-NAV-001～011，五個引擎

### 2.5 換頁轉場

- [x] 2.5.1 用 Context7／MDN 確認跨文件 View Transitions 在目標瀏覽器的支援度；不支援時直接換頁 — 2026-11-21 查 MDN 的相容性資料：`@view-transition` 與 `pagereveal` 是 Chrome 126、Safari 18.2；Firefox 還沒有（只在預覽版）。下限（Safari 16.4、Chrome 111、Firefox 128）以上、支援以下的瀏覽器直接換頁，功能不受影響。原本 `head.html` 的 `<meta name="view-transition">` 是早期草案的寫法，現在的瀏覽器都不認，已移除
- [x] 2.5.2 行程卡 → 行程頁首的共享元素轉場 — 封面與標題從卡片移到頁首，返回時移回去。卡片標 `data-vt-card`、頁首標 `data-vt-detail`，共用的部分標 `data-vt-part`；`js/page-transition.entry.js` 只替被點的那張卡片命名。新的行程卡片段（`fragments/ui/card :: pass`）已帶這些標記
- [x] 2.5.3 行程內分頁之間的方向性轉場 — 往導覽上較後面的項目，內容從後面進來；往前面的項目則相反（手機左右、桌機上下，跟導覽的排列方向一致）。全站導覽的四項同樣處理。子頁面算它所屬的項目。導覽列自己是獨立的一層，換頁時留在原地
- [x] 2.5.4 減少動態效果時停用 — `@view-transition` 寫在 `@media (prefers-reduced-motion: no-preference)` 裡，開啟減少動態效果時直接換頁（E2E-VT-005）

### 2.6 活的元件頁

- [x] 2.6.1 新增 `/dev/ui`（只在 `dev` 與 `e2e` profile 啟用），用真的片段與自訂元素渲染每個元件的每種狀態 — 頁面與 `DevUiController` 已建立（色彩、字級、圖示）；其他 profile 回 404 有測試。元件隨各批加入；2026-11-21 批 5 完成後 10 個自訂元素與 2.3 的片段都在這一頁
- [x] 2.6.2 a11y spec 把這一頁納入 — `E2E-A11Y-003/004`（亮、暗），這一頁一律嚴格：有違規就失敗。操作後才出現的元件另外在那個狀態下掃（通知：`E2E-A11Y-005/006`；選單、抽屜、對話框：`007/008`；控制項的其他狀態：`009/010`）
- [x] 2.6.3 `docs/design-system/wego-ui-kit.html` 保留為設計提案；`docs/ui-design-guide.md` 註明實作以 `/dev/ui` 為準 — 設計指南的開頭、第 6 節與第 8 節

### 2.7 出口條件

- [x] 2.7.1 行程內每一頁都有同一條導覽，當前頁有標示（`navigation.spec.ts` 通過） — E2E-NAV-001～011 在五個引擎通過；39 處 `@WebMvcTest` 斷言每頁的導覽種類與目前項目
- [x] 2.7.2 10 個自訂元素與 2.3 的片段都在 `/dev/ui` 上，a11y 檢查沒有違規 — E2E-A11Y-003～010，亮暗主題、含操作後的狀態，都是 0
- [x] 2.7.3 這個階段新增的檔案沒有引用任何 CDN — 2026-11-21 檢查第 2 階段新增的 72 個檔案（不含建置輸出），沒有任何 CDN 網址；SortableJS 與 Cally 由 npm 安裝後打包。`head.html` 的 Google Fonts 連結多了 Sofia Sans（既有的來源，第 5 階段改成自行託管）
- [x] 2.7.4 `./mvnw test` 與 E2E 全數通過 — 2026-11-21：Java 1257 個、JS 33 個、E2E 805 個（798 通過、7 略過、0 失敗），截圖基準沒有差異。數字與略過的原因在 `baseline.md`「批 6」
- [~] 2.7.5 上線。此時頁面內容還是舊樣式，但導覽、版面、通知已經統一 — **併到第 6 節（2026-11-23）**。需要使用者部署（連同 1.9.6）。上線前要先確認 Dockerfile 的建置：本機沒有 Docker，Alpine 上的 Tailwind 4 還沒試過

---

## 3. 逐頁替換

順序：總覽 → 路線 → 花費 → 待辦 → 文件 → 成員與設定 → 全站頁 → 助手 → 首頁與錯誤頁 → demo 收尾。

### 每一頁共用的步驟

- [ ] a. invoke `/ui-ux-pro-max`；對照提案頁的對應畫面
- [ ] b. 模板改用第 2 階段的片段與 token，移除舊的 class 與 `dark:` 變體
- [ ] c. 定義載入中、空、錯誤、有資料四種狀態
- [ ] d. 新增與編輯改成抽屜，網址保留；直接開啟網址會打開抽屜
- [ ] e. 寫入改成局部更新；移除這一頁的 `location.reload()`
- [ ] f. controller 補上片段回應；`@WebMvcTest` 補 200／403／404
- [ ] g. 對應的 E2E spec 更新並通過
- [ ] h. demo controller 改回傳正式模板（`isDemo=true`）；刪除對應的 demo 複本
- [ ] i. 刪除這一頁不再使用的 JS
- [ ] j. 過一次「每個 PR 都要過的檢查」

### 3.0 開始之前

- [x] 3.0.1 `demo-full-session` 已封存（2026-11-18，見 0.2.4）
- [x] 3.0.2 新增 demo 寫入攔截器：`/demo/**` 的非 GET 請求與帶 `isDemo` 的寫入動作，一律回登入提示片段；補 `@WebMvcTest`
  - 做成 servlet filter（`DemoWriteFilter`），不是 `HandlerInterceptor`：攔截器只在找得到對應的 controller 方法時才執行，demo 沒有寫入的路由，請求會先變成 405
  - 回的不是片段：htmx 請求回 200 與 `HX-Trigger: wego:demo-prompt`，頁面用自己的對話框顯示登入提示；一般請求轉向 `/login?demo`。瀏覽器裡 `lib/demo.js` 會在送出前就攔下
  - `/demo/**` 沒有加進 CSRF 的例外清單（demo 頁面的表單本來就帶 token）
- [x] 3.0.3 版面片段在 `isDemo` 時顯示「這是範例行程」提示與註冊按鈕
- [x] 3.0.4 確認 Spring Boot 升級 change 的狀態：**2026-11-21 使用者決定延到介面重構結束之後**（目前 3.2.2，已過支援期；change 還沒開）。重構結束後第一件事
- [x] 3.0.5（新增）共用做法先在待辦頁走通：抽屜有網址（`lib/sheet-route.js`、`#route-sheet`、`BaseWebController#openSheet`／`sheetDone`）、demo 共用模板（`DemoWebController`、`tripBase`）、「今天」用看的人的時區（`ViewerTime`、cookie `wego_tz`；2026-11-21 使用者決定）、`TripPhase`、帶訊息的轉向（22 處 `?error=trip_not_found` 改成 flash）。寫法在 `docs/CONTRIB.md`
- [x] 3.0.6（新增）ADR-004 重新評估：維持 htmx 4.0.1（4.0.2 發佈未滿兩週）；使用規則補上 `hx-confirm`、三個回應標頭、驗證錯誤回 200、歷史功能關閉

### 3.1 行程總覽

範圍：`trip/view.html`（483 行）、`TripController`、`demo/trip/view.html`（446 行）

- [x] 3.1.1 ViewHelper 新增行程時間狀態的判斷（出發前／旅途中／回程後）；先決定時區規則（見 design.md 的 Open Questions 1）；單元測試涵蓋開始日當天、結束日當天、跨日。`TripPhase`（批 1）加上 `TripOverviewViewHelper`：三種狀態各一個 view record；時區用看的人的（`ViewerTime`），`TripControllerTest` 用相差 26 小時的兩個時區確認同一個行程對兩個人是不同狀態
- [x] 3.1.2 出發前：倒數（`wego-flap`）、還沒完成的待辦（前 2 項＋總數）、每天排了幾站（還沒排的日子標示）、還沒加入的受邀者。「還沒加入的人」是還沒合併的虛擬成員（邀請連結不記錄邀了誰）
- [x] 3.1.3 旅途中：現在這一站與下一站、到下一站的交通、今天要用的文件、記一筆、今天的花費。今天的站都走完之後顯示明天的第一站；今天的花費依幣別各自加總、不換算
- [x] 3.1.4 回程後：還沒結清的帳與結算入口、總花費、每人平均、分類佔比（SVG）。總花費用結算的總額（含換算後的外幣；原本的總覽只加了本幣的花費）
- [x] 3.1.5 每一列都能點，直接到對應分頁（E2E-OV-003、004、006）
- [x] 3.1.6 頁首：成員頭像（開成員抽屜）、行程設定入口。這一批先連到現有的成員頁與編輯頁，3.6 改成抽屜
- [x] 3.1.7 `@WebMvcTest`：三種狀態各一個案例；`trip.spec.ts` 更新。新增 `e2e/tests/trip-overview.spec.ts`（E2E-OV-001～012）
- [x] 3.1.8 刪除 `demo/trip/view.html`
- [x] 3.1.9 `DemoDataProvider` 的行程日期改成相對於今天產生，讓 demo 的總覽固定落在「旅途中」（內容最完整的狀態）；補單元測試。`DemoDataProvider#on(today)`：今天永遠是第 2 天
- [x] 3.1.10（新增）天氣從總覽拿掉，3.2 接到路線頁（提案頁的位置）；這一批到 3.2 完成之間，產品裡看不到天氣

### 3.2 路線

範圍：`activity/list.html`（643）、`activity/detail.html`（548）、`activity/create.html`（613）、`activity-list.js`（317，重載 1 處）、`activity-form.js`（464）、`sortable-reorder.js`（168，重載 1 處）、`route-optimizer.js`（436，重載 1 處）、`demo/activity/*`

- [x] 3.2.1 日期切換用 `wego-segmented`；每天顯示站數。一次顯示一天，分頁是連結（`?day=2`，沒有 JavaScript 也能用）；有 JS 時只換「這一天」的區塊、網址跟著變。旅途中預設開在今天；天數取「行程天數」與「最後一站在第幾天」較大的那個，行程縮短後原本排在後面的站還找得到
- [x] 3.2.2 路線圖：景點是站、交通是線段、步行畫成虛線；交通時間為估算時標示「估算」。文字由 `RouteText` 決定（總覽與路線頁同一份）；`TransportSource#getBadgeClass`（Java 裡寫死的 Tailwind class）刪除
- [x] 3.2.3 排序用 `wego-sortable`；排序後只更新交通資訊，不重載；Viewer 不顯示把手。清單本身不置換（正在用的把手不會失去焦點），存檔後只把每一站到下一站的交通換掉；存不進去會還原並通知。demo 也沒有把手
- [x] 3.2.4 站點細節改成抽屜（原 `activity/detail.html`）；網址 `…/activities/{activityId}` 保留。抽屜裡的「編輯」「複製」是通往抽屜另一個網址的連結：內容換掉、網址跟著換，但不多一筆歷史（返回一次就關閉）
- [x] 3.2.5 新增與編輯改成抽屜（原 `activity/create.html`）；網址 `…/activities/new`、`…/{id}/edit` 保留；複製 `…/{id}/duplicate` 行為不變。表單物件是 `StopForm`；驗證沒過時輸入的內容留著、錯誤在欄位旁。時間與停留清空會真的清掉（原本清不掉）。複製照舊是一份照原本那一站填好的新增表單，表單上多一行說明內容是照哪一站填的
- [x] 3.2.6 路線最佳化：計算中的狀態改用 CSS 動畫（移除 Lottie 的 `route-loading.json`）；結果先預覽、確認後才套用。預覽是抽屜（`…/activities/optimize?day=N`），顯示新的順序與少走多少；計算在本機（直線距離）不到一秒，等待的樣子就是連結的載入狀態，沒有另外的動畫
- [x] 3.2.7 重新計算交通 `POST …/recalculate-transport` 改成局部更新。先問再做（`hx-confirm`），回這一天的片段與結果的訊息（有幾段只能估算、是否到了查詢上限）
- [x] 3.2.8 空狀態：這一天還沒有排路線。能編輯的人看到「新增第一站」，Viewer 看到說明
- [x] 3.2.9 `ActivityWebController` 的 flash 訊息改走通知出口；補 `@WebMvcTest`。整支重寫：沒有 `?error=`，每個端點都有 htmx／一般請求、403、404 的測試（63 個）；`RouteViewHelper`、`RouteText`、`StopForm` 各有單元測試。新增、編輯、複製、最佳化、重新計算的入口只給能編輯的人
- [x] 3.2.10 `activity.spec.ts` 更新，新增：鍵盤排序、上移下移、抽屜網址直接開啟。重寫成 E2E-ROUTE-001～018（明確的斷言，含排序失敗還原、demo、沒有 JavaScript）；`sheet-route.spec.ts` 新增 E2E-SHEET-012（抽屜裡的連結，五個引擎）
- [x] 3.2.11 刪除 `demo/activity/list.html`、`demo/activity/detail.html`；舊 JS 併入模組後刪除。刪除 `activity-list.js`、`activity-form.js`、`sortable-reorder.js`、`route-optimizer.js`（共 1,385 行，3 處整頁重載）、`animations/route-loading.json`、`ActivityViewHelper`；新的是 `js/pages/route.js`
- [x] 3.2.12（新增）天氣接到路線頁（3.1.10 留下的）：這一天在 5 天的預報範圍內、而且有一站有座標時，頁面載入後再去拿預報（伺服器輸出的片段，`hx-trigger="load"`），不拖慢頁面；更遠的日子說明什麼時候會有

### 3.3 花費

範圍：`expense/list.html`（492）、`detail.html`（195）、`create.html`（460）、`personal-tab.html`（378）、`personal-create.html`（281）、`personal-edit.html`（282）、`settlement.html`（283）、`statistics.html`（158）、`expense-list.js`（511，重載 1 處）、`expense.js`（454）、`personal-expense.js`（839，重載 3 處）、`settlement.js`（61，重載 1 處）、`expense-statistics.js`（657）、`demo/expense/*`

- [x] 3.3.1 摘要卡：總支出、我的結餘（可以收回／還要付）、結算入口與未結清筆數。數字來自 `SettlementService`（換算成行程的幣別）；有幣別換不了時用一句話說明。還沒有花費時只有總額與一句說明，主要按鈕留給空狀態。demo 沒有結算頁，所以只顯示筆數、不是連結
- [x] 3.3.2 團隊與個人用 `wego-segmented` 切換，網址跟著變，可直接連結。分頁是連結（`…/expenses`、`…/expenses?tab=personal`；demo 是 `/demo/trip/personal-expenses`），方向鍵也會跟著走。個人那一頁在 3.3.7 換成新介面（`expense/personal.html`）
- [x] 3.3.3 清單依日期分組，每組有小計。新的日子在上面、同一天裡後記的在上面；小計一種幣別一個數字，不同幣別不相加（原本直接加在一起）
- [x] 3.3.4 「記一筆」抽屜：金額優先、品項可之後補、類別、誰先付、預設全員均分；進階分攤方式收在第二層。只填金額就能存（沒填品項時用類別當名稱）。分攤收在 `<details>` 裡：均分（可以只勾幾個人）、百分比、各自金額，邊填邊說明每人多少或還差多少（`js/pages/expenses.js` 的 `sharing()`，13 個單元測試）。表單物件是 `ExpenseForm`；網址 `…/expenses/create`（`/new` 是同一個表單），帶 `?activityId=` 時記在那一站、日期跟著那一站
- [x] 3.3.5 存檔後新的一列插進清單、總額與結餘更新，不重載。回應是清單加上摘要（`hx-swap-oob`）；剛存的那一列淡淡亮一下。驗證沒過時留在抽屜、輸入的內容都在（原本轉向回空白的表單）
- [x] 3.3.6 花費細節改成抽屜；編輯沿用同一個抽屜。網址 `…/expenses/{id}`、`…/{id}/edit` 保留。細節列出誰分攤多少、已付清的人、記在哪一站（可以點回去）。編輯時只有分攤真的變了才送出分攤：改品項或日期不會把「已付清」的標記洗掉（原本每次存檔都重建）。刪除先問（`hx-confirm`），清單與摘要局部更新
- [x] 3.3.7 個人花費的新增與編輯改成抽屜。整頁重寫（`expense/personal.html`、`personal-fragments.html`）：摘要（總額、預算的進度與一句話）、分類佔比與每天花多少、依日期分組的清單。新增、編輯、預算都在抽屜裡，網址 `…/personal-expenses/create`、`…/{id}/edit`、`…/budget/edit` 可以直接開啟；存檔後清單與摘要局部更新。只填金額就能存；刪除先問。團隊花費裡自己分攤的部分是唯讀的列，寫出誰先付，點了到那一筆花費。`PersonalExpenseWebController` 重寫（沒有 `?error=`、不接 `e.getMessage()`），表單物件 `PersonalExpenseForm`，畫面資料 `PersonalExpenseViewHelper`
- [x] 3.3.8 結算：誰付給誰一筆一張卡、標記已付用樂觀更新、失敗還原；全部結清的狀態。`expense/settlement.html` 重寫，會變的部分是 `expense/fragments :: settle-board`；四種狀態（還沒有帳、還有幾筆要付、全部結清、沒有人欠誰）；付清的可以改回未付（`SettlementService#getPaidBetweenMembers`）。按下去先蓋章，伺服器拒絕就拿掉並說明（`js/pages/settlement.js`）。demo 有了結算頁（`DemoSettlementController`）。**已知限制**：畫面上的一筆是簡化過的轉帳，標記的是兩個人之間直接的帳，兩者不一定相等——見 `baseline.md`「批 5」找到但沒有修的第一條
- [x] 3.3.9 統計併入「花費」的摘要與行程總覽的「回程後」。統計是花費頁的一個抽屜（錢花在哪裡、每天花多少、誰先付了多少），入口在分頁那一列；`…/expenses/statistics` **沒有轉向，保留為這個抽屜的網址**（直接開啟會看到花費頁與打開的抽屜），因為 `design.md` Decision 5 要每個抽屜都有網址。總覽「回程後」的分類佔比與它是同一個片段。`expense/statistics.html` 刪除；demo 也有（`/demo/trip/expenses/statistics`）
- [x] 3.3.10 分類佔比與每日趨勢改由伺服器輸出 SVG：ViewHelper 算座標並補單元測試；圖例顯示金額；不只用顏色區分。`ExpenseChartViewHelper`（16 個單元測試）：分類是一條分段的橫條加圖例（圖示、名稱、金額、百分比）；每天花多少是長條圖，SVG 有 `role="img"` 與一句話的說明，每條有 `<title>`，下面用文字寫出平均與最多的那一天。`PLAN.md` 的需求都在：只畫到今天（或回程日）、沒花錢的日子不畫長條、平均線、超過 14 天隔一個標一次日期、今天的日期加粗
- [x] 3.3.11 移除這幾頁的 Chart.js 載入。`grep -rn "chart" src/main/resources/templates` 只剩 `dev/ui.html` 的說明文字；沒有任何頁面再載入 Chart.js
- [x] 3.3.12 金額顯示：等寬數字、小數位數依幣別。伺服器端是 `MoneyFormat`（批 2 加的，¥4,500／NT$1,200／$60.00），頁面上的每個金額都經過它；表單裡即時的說明用 `lib/amount.js` 的同一套規則
- [x] 3.3.13 `ExpenseWebController` 的 flash 訊息改走通知出口。整支重寫：沒有 `?error=`、不接 `e.getMessage()`，每個端點都有 htmx／一般請求、403、404 的測試（`ExpenseWebControllerTest`）；`ExpenseViewHelper`、`ExpenseForm` 各有單元測試。`expense.spec.ts` 重寫成 E2E-EXPENSE-001～017（3.3.14 的團隊部分先做了）；刪除 `expense/detail.html`、`expense/create.html`、`expense.js`、`expense-list.js`、`demo/expense/list.html`、`demo/expense/detail.html`（3.3.15 的前兩個）
- [x] 3.3.14 `expense.spec.ts`、`personal-expense.spec.ts` 更新；新增：樂觀更新失敗還原（用 Playwright 攔截請求模擬）。`personal-expense.spec.ts` 重寫成 E2E-PE-001～010；新增 `settlement.spec.ts`（E2E-SETTLE-001～009，003 是攔截請求後還原）；`expense.spec.ts` 加 E2E-EXPENSE-016～018（統計）
- [x] 3.3.15 刪除 `demo/expense/list.html`、`detail.html`、`personal-tab.html`。`templates/demo/expense/` 不存在了；`templates/demo/` 剩 3 個檔案（`trip/members.html` 與兩個助手的片段）
- [x] 3.3.16 `PLAN.md`（個人記帳每日趨勢圖優化）的需求併入 3.3.10 後，把 `PLAN.md` 移到 `docs/archive/`。檔名改成 `docs/archive/personal-expense-daily-chart-plan.md`（`docs/archive/plan.md` 已經有人用了，macOS 的檔案系統不分大小寫）

### 3.4 待辦

範圍：`todo/list.html`（465）、`todo.js`（739，重載 3 處）、`demo/todo/list.html`

- [x] 3.4.1 進度條與完成數
- [x] 3.4.2 勾選用樂觀更新；完成的項目滑到下方；焦點留在原處（1.8 已完成一部分）
  - 勾選只在「還沒完成／已完成」之間切換；「進行中」在編輯的抽屜裡設定，列上顯示標記
- [x] 3.4.3 新增與編輯改成抽屜；日期用原生輸入框（移除 flatpickr 的使用）
- [x] 3.4.4 逾期標示、指派對象
- [x] 3.4.5 顯示文字「代辦」全部改成「待辦」：`grep -rn "代辦" src/main/resources` 沒有結果
- [x] 3.4.6 `todo.spec.ts` 更新（重寫成 E2E-TODO-001～011）；`todo-htmx.spec.ts` 更新；新增 `sheet-route.spec.ts`
- [x] 3.4.7 刪除 `demo/todo/list.html`
- [x] 3.4.8（新增）刪除 `static/js/todo.js`；刪除用頁面的對話框；四個分頁的篩選不靠內嵌事件

### 3.5 文件

範圍：`document/list.html`（470）、`document/upload.html`（568）、`document-list.js`（635，重載 6 處）

- [x] 3.5.1 依站點分組：用既有的 `relatedActivityId` 與 `relatedDay`；沒有關聯的放「出發前」 — `DocumentViewHelper#board`：出發前 → 每一天（「第 N 天」那一組在前，接著那一天的站點依順序）。站點被刪掉的文件退回它的那一天或「出發前」。原本的分類篩選與排序拿掉（分組已經回答「什麼時候用」）
- [x] 3.5.2 上傳改成抽屜；進度、成功、失敗（檔案太大、格式不符）都有回饋；成功後新的一列插進清單 — 網址 `…/documents/new` 不變。表單由 `js/pages/documents.js` 用 `XMLHttpRequest` 送出（htmx 4 用 fetch，沒有上傳進度），回應是伺服器渲染的片段，由 `lib/fragment.js#placeAnswer` 照 htmx 的方式放進頁面。沒選檔案、太大、格式不符在送出前就說（訊息與伺服器同一份）；伺服器拒絕時表單留著、訊息在檔案欄位旁。「什麼時候用」是一個下拉選單（出發前／某一天／某一站）。檔案選擇器的格式改成與伺服器一致
- [x] 3.5.3 上傳成功的動畫改用 CSS（移除 Lottie 的 `Success.json`） — 進度條旁的勾（`.doc-progress`）；`static/animations/` 整個刪除，沒有任何頁面再載入 Lottie，CSP 的 `connect-src` 拿掉 `https://lottie.host`
- [x] 3.5.4 刪除文件：確認對話框、局部移除 — 在文件的細節抽屜裡（`…/documents/{id}`，新的網址）；只有上傳的人與 Owner 看得到。回應是清單加上摘要（`hx-swap-oob`）
- [x] 3.5.5 預覽：PDF 與圖片（確認 CSP 的 `frame-src` 仍涵蓋 Supabase） — 在細節抽屜裡。圖片直接顯示；PDF 放在 `<iframe>` 裡，只在瀏覽器說自己能在頁面裡顯示 PDF 時才載入（`navigator.pdfViewerEnabled`；手機瀏覽器多半不行，空的框會是一片白或開始下載），不行時寫出原因；兩種情況都有「在新分頁開啟」。HEIC 沒有頁面內的預覽。`frame-src` 仍有 `'self'` 與 `https://*.supabase.co`（簽名網址與本機 API 兩條路都驗證過）
- [x] 3.5.6 行程總覽「旅途中」引用同一份資料顯示今天要用的文件 — 名稱、種類、圖示用 `DocumentViewHelper` 的同一組方法，每一列連到那份文件（`…/documents/{id}`）；demo 的總覽也有
- [x] 3.5.7 `document.spec.ts` 更新 — 重寫成 E2E-DOC-001～010，並加入跨引擎清單（五個 project 都跑）；`server-messages.spec.ts` 的 E2E-MSG-005 改成「欄位的錯誤說在欄位旁，不出通知」
- [x] 3.5.8 demo 補上文件頁 `/demo/trip/documents`：用正式模板與 `DemoDataProvider` 的範例資料（票券、訂房確認）。理由：行程導覽固定五項，其中一項點了只跳登入提示等於斷線 — `DemoDocumentController`；四份範例文件（機票、訂房確認、兩張門票），檔案放在 `static/images/demo/`、標明是範例。細節抽屜 `/demo/trip/documents/{id}` 可以開，上傳顯示登入提示

### 3.6 成員與行程設定

範圍：`trip/members.html`（554）、`trip/create.html`（306）、`trip/invite.html`（156）、`member-management.js`（373，重載 2 處）、`ghost-member.js`（272，重載 3 處）、`demo/trip/members.html`

- [x] 3.6.1 成員改成抽屜，從頁首頭像開啟；`…/members` 網址保留
- [x] 3.6.2 成員列表：角色標記、還沒加入的受邀者、邀請連結（複製、有效期限）。「還沒加入的人」是還沒有帳號的佔位成員（邀請連結不記錄邀了誰）；邀請連結固定給編輯者、7 天
- [x] 3.6.3 角色變更、移除成員、離開行程：確認對話框、局部更新；只有 Owner 看得到管理動作
- [x] 3.6.4 虛擬成員（ghost member）的新增、合併、刪除改成局部更新
- [x] 3.6.5 建立與編輯行程改成抽屜；日期區間用 `wego-date-range`。`/trips/create` 開在行程清單上、`/trips/{id}/edit` 開在總覽上；行程設定只有建立者能開（原本編輯者開得了表單，存檔才被擋）
- [x] 3.6.6 行程設定加入「刪除行程」（web 端點 `POST /trips/{id}/delete`，呼叫同一個 `TripService#deleteTrip`）；只有 Owner 看得到；執行前要求確認，並說明無法復原。沒有 JavaScript 時由伺服器先回一頁確認，確認後才刪
- [x] 3.6.7 `trip/invite.html`（邀請落地頁）維持獨立頁面，改用新樣式；`InviteController` 的 flash 訊息改走通知出口
- [x] 3.6.8 `@WebMvcTest`：Owner／Editor／Viewer 對每個管理動作的結果（成員：`MemberWebControllerTest`；行程的設定與刪除：`TripControllerTest`）
- [x] 3.6.9 `trip.spec.ts` 更新；新增刪除行程的案例（成員：`member.spec.ts`；行程：`trip.spec.ts` 重寫成 E2E-TRIP-001～012，加入跨引擎清單）
- [x] 3.6.10 刪除 `demo/trip/members.html`

### 3.7 全站頁

範圍：`trip/list.html`（94）、`dashboard.html`（243）、`expense/global-overview.html`（171）、`document/global-overview.html`（372）、`profile/index.html`（174）、`profile/edit.html`（138）

- [x] 3.7.1 行程清單：登機證卡片、進行中／即將出發／已結束分組、空狀態。卡片兩端是出發日與回程日（行程沒有出發地、目的地的欄位）；第一次使用的導覽改成清單上方可以關掉的說明卡（伺服器用 cookie `wego_intro` 記住）
- [x] 3.7.2 刪除 `dashboard.html`（2.4.7 已轉向）— 提前在 2.4.7 一起刪除
- [x] 3.7.3 全站花費：跨行程的結餘摘要，每一列連到該行程的花費。數字和行程花費頁是同一個計算；不同幣別各自一組，不換算
- [x] 3.7.4 全站文件：依行程分組，每個行程最新五份加「看全部」；用名稱搜尋（GET 表單）。行程與類型的下拉選單、分頁拿掉了
- [x] 3.7.5 我的：個人資料、主題切換（跟著裝置／淺色／深色）、登出；修改暱稱改成抽屜
- [x] 3.7.6 `profile.spec.ts`、`dark-mode.spec.ts`、`user-journey.spec.ts` 更新；新增 `across-trips.spec.ts`

### 3.8 助手

範圍：`fragments/chat-widget.html`（171）、`chat.js`（565）、`demo-chat.js`（335）、`demo/fragments/chat-widget.html`

- [x] 3.8.1 面板改用共用的浮動層行為：鎖焦點、Esc、焦點返回。面板就是 `<wego-sheet id="assistant">`
- [x] 3.8.2 入口改放頁首右側（0.3.4 的決定），移除浮動按鈕；手機為底部抽屜，1024px 以上是右側面板（和其他抽屜一樣，不另外做「從頁首展開」的浮動卡）
- [x] 3.8.3 等待回覆時顯示狀態並設 `aria-busy`；建議問題；錯誤（可以再問一次）與範例行程問題數量的提示
- [x] 3.8.4 `chat.js` 與 `demo-chat.js` 合併成一個模組（`js/pages/assistant.js`），差異只在元素上的端點與問題數量
- [x] 3.8.5 補 `openspec/specs/chat-ui` 的 delta spec（`specs/chat-ui/spec.md`；`specs/demo-session` 也改了助手那一條）
- [x] 3.8.6 `chat.spec.ts` 更新（重寫成 E2E-CHAT-001～012，五個引擎）
- [x] 3.8.7 刪除 `demo/fragments/chat-widget.html`（連同 `fragments/chat-widget.html`、`chat.js`、`demo-chat.js`）

### 3.9 首頁、登入、錯誤頁

範圍：`index.html`（76）、`login.html`（51）、`error/*.html`（4 個）、`landing-animation.js`（1,024）

- [x] 3.9.1 首頁改用新設計語言；動畫改用 CSS 與 `motion.js`，移除對 anime.js 的依賴；只保留一個自動播放 — 看板上的名字（`<wego-flap autoplay>`）是唯一的動畫，頁面沒有自己的腳本；`landing-animation.js`（1,024 行）刪除。範例行程以登機證卡片出現在首頁
- [x] 3.9.2 登入頁；註明瀏覽器下限 — 三種來到這一頁的原因（登入失敗、過期、範例行程）各有一則訊息
- [x] 3.9.3 403／404／500／通用錯誤頁：說明發生什麼事與下一步；不使用 Lottie — 只剩一份模板（`error/error.html`），內容由 `ErrorPage` 依狀態碼決定；`error/403.html`、`404.html`、`500.html` 沒有任何程式會用到，刪除。「再試一次」是連結，兩處 `location.reload()` 與 `onclick` 消失；不再顯示例外訊息
- [x] 3.9.4 `auth.spec.ts`、`health.spec.ts` 更新 — 另新增 `public-pages.spec.ts`（E2E-PUB-001～010，五個引擎）

### 3.10 demo 收尾

- [x] 3.10.1 刪除 `demo/fragments/cta-modal.html` 與 `demo.js` 的 `data-demo-cta` 邏輯，改由 3.0.2 的攔截器處理 — 兩個檔案都已經沒有頁面引用；`lib/demo.js` 裡為舊提示留的分支一起拿掉，模板裡沒有任何 `data-demo-cta`
- [x] 3.10.2 `templates/demo/` 目錄已不存在
- [x] 3.10.3 demo controller 只剩「提供範例資料並回傳正式模板」 — 七個 controller 回傳的都是正式 controller 的 view 常數；共同的部分在 `DemoWebController`。順帶修正：`/demo/trip/activities/new`、`…/expenses/create`、`…/documents/new` 回的是 400，spec 要的是 404
- [x] 3.10.4 demo 的 `@WebMvcTest` 全數通過；手動走一次未登入的 demo 流程 — 「走一次」寫成 `demo.spec.ts`（E2E-DEMO-001～003，五個引擎）：從首頁進去、走過每一頁、每個連結都留在 demo 裡、沒有任何請求失敗、沒有 JavaScript 也走得完

### 3.11 出口條件

- [x] 3.11.1 `grep -rn "location.reload" src/main/resources/static/js` 沒有結果 — 打包檔的原始碼與模板也是 0
- [x] 3.11.2 `ls src/main/resources/templates/demo` 不存在
- [x] 3.11.3 `grep -rnE "分帳|代辦" src/main/resources/templates` 沒有結果
- [x] 3.11.4（`user-journey.spec.ts` 的第二個案例，五個引擎：每個網址回 200、底下是它的清單頁、抽屜開著、裡面是表單、Esc 之後回到清單的網址）9 個新增／編輯網址直接開啟都會打開抽屜：`/trips/create`、`/trips/{id}/edit`、`…/activities/new`、`…/activities/{id}/edit`、`…/expenses/create`、`…/expenses/{id}/edit`、`…/personal-expenses/create`、`…/personal-expenses/{id}/edit`、`…/documents/new`
- [x] 3.11.5 a11y spec 改成會擋 CI，且沒有違規 — 有違規就失敗現在是預設（`A11Y_REPORT_ONLY=1` 才只報告）；`npm run test:a11y` 24 個案例全過。**CI 目前沒有跑 E2E 的工作**（`.github/workflows/ci.yml` 只跑 Java 與 JS 單元測試），所以「擋 CI」要等 CI 加上 E2E 才成立——見 `baseline.md` 批 11
- [x] 3.11.6 `./mvnw test` 與 E2E 全數通過 — 2026-11-22：Java 1786、JS 單元 76、E2E 1231 個（1228 通過、3 略過、0 失敗）
- [x] 3.11.7 E2E 的 `mobile-safari` 與 `webkit` project 跑完整流程通過：建立行程 → 排路線 → 記一筆 → 上傳文件 → 勾待辦 → 結算（實機驗證移到 5.4.1） — `user-journey.spec.ts` 補上了上傳文件、在畫面上新增並勾掉待辦、標記已付到全部結清（原本待辦是用 API 建的、結算只看頁面有沒有出來）

### 3.12 第 3 階段記下、上線前修掉的（2026-11-23 新增）

第 3 階段各批「找到但沒有修」的事情裡，使用者決定這次一起修的。

- [x] 3.12.1 重新登入不再把改過的暱稱蓋回 Google 的名字：`CustomOAuth2UserService` 對既有帳號只更新頭像；Google 的名字只在建立帳號時帶入（截到 50 字，欄位長度） — 測試 U-002 改成斷言暱稱不變，新增 U-002b（截斷時不切斷表情符號）。E2E 測不到：測試用的登入不經過這個 service
- [x] 3.12.2 助手失敗時回錯誤狀態，不是 200 加一句道歉（`AssistantUnavailableException`、`RateLimitedException`；回應不帶底層的錯誤文字；前端把 504 當成逾時）：Gemini 失敗回 503（逾時 504）；行程端點超過頻率回 429（原本 400）；demo 的 3 題額度改成「開始時預留、沒有答完就歸還」；補 `demoChat`、`DemoChatApiController`、`RateLimitService` 的測試
- [x] 3.12.3 沒登入時開不存在的網址回 404 錯誤頁，不是帶去登入：`.anyRequest().authenticated()` 不動，只換 `AuthenticationEntryPoint`；存在的頁面照舊帶去登入、登入後回到原本的網址（邀請連結靠這個） — `UnknownPageEntryPoint`、`KnownPages`；`/api/**` 不變；為了記下網址而開的 session 一併丟掉。E2E-PUB-009 改寫、新增 E2E-PUB-011。做的時候發現並修掉：新 session 的第一頁，連結會被加上 `;jsessionid=…`，點下去被防火牆擋掉（`tracking-modes: cookie`）
- [x] 3.12.4 登入逾時的設定生效：`application.yml` 把逾時與 cookie 屬性寫在 `spring.session.*`，但專案沒有 Spring Session，實際是預設的 30 分鐘；改到 `server.servlet.session.*` — 在跑起來的伺服器上確認過：cookie 只有 `HttpOnly`，沒有 `SameSite`。改成兩段：訪客的 session 30 分鐘，登入之後 7 天（`SignedInSuccessHandler`、`wego.session.signed-in-timeout`）——session 存在記憶體裡，不替每個沒登入的請求留 7 天。`Secure` 只在 prod。`SessionSettingsTest` 從跑起來的伺服器讀回設定
- [x] 3.12.5 CI 跑 E2E（Chromium，含 a11y）與 Docker 建置；「建置輸出是不是最新」的檢查看得到沒加進版控的新檔；`npm ci` — `ci.yml` 新增 `e2e`、`docker` 兩個工作。本機用 `CI=1` 模擬過 E2E 那一段（數字在 `baseline.md`）；**runner 上的結果要 push 之後才知道**（6.2.1），這台機器沒有 Docker
- [x] 3.12.6 結算的「標記已付」照畫面上的金額記錄 — change `openspec/changes/payment-records/`（2026-11-28 完成，項目在那邊的 `tasks.md`）：新增 `payments` 表，結算＝分攤 − 付款；抵銷出來的轉帳也標得了；外幣花費的匯率在記帳時固定；舊的打勾在啟動時轉成付款紀錄；順帶修掉「結算結果的快取命中時跳過權限檢查」。**部署前要先在 Supabase 執行 `payments.sql`**（6.2.2）
- [x] 3.12.7 Spring Boot 升級 — change `openspec/changes/spring-boot-upgrade/`（2026-11-28 完成，項目在那邊的 `tasks.md`）：3.2.2 → 3.5.16 → **4.1.3**（開源支援到 2027-07-31），兩步各一個提交。資料表不變（建表語法比對，加上在本機的 PostgreSQL 上用升級前的資料表實際跑過 `validate`）。順帶發現並修掉：正式環境的腳本檔沒有被壓縮、三個已經搬家的錯誤頁設定、API 讀不懂請求內容時回 500。**上線時要看的在 `docs/RUNBOOK.md` 第 24 項**

---

## 4. 體驗升級（各項獨立）

### 4.0 開始之前（2026-11-23 新增）

- [x] 4.0.1 兩個 Open Question 定案並寫進 `design.md`（「已定案（2026-11-23）」）：即時更新用 SSE；離線可讀包含花費、不含文件的檔案；地圖用 Leaflet 加開放街圖；桌機面板停靠的門檻
- [x] 4.0.2 打包檔：SortableJS 與 Cally 從 `app.js` 移到各自的進入點（`sortable`、`date-range`），頁面上有那個元素時才下載；載入失敗時元素維持原生的樣子。不開 esbuild 的 `splitting`（原因見 `design.md`）。`app.js` 的大小記進 `baseline.md`
  - 完成（2026-11-28）：`app.js` 170,326 → 102,382 bytes（gzip 57,586 → 33,804）。「載入失敗時維持原生的樣子」對日期成立（兩個原生欄位照樣能用）；對清單是「維持原順序、不能排序」——上移、下移也是這個元素處理的，沒有不靠腳本的排序方式。失敗後下次頁面有變動時會再試（E2E-BUILD-006）
- [x] 4.0.3 功能開關 `wego.features.live-updates`、`offline`、`assistant-streaming`（預設開，可用環境變數關掉）；關掉時頁面與端點的行為各有測試
  - 開關本身完成（2026-11-28）：`FeatureFlags`、`application.yml`、`<meta name="wego-features">`、`lib/features.js`，從環境變數到頁面輸出都有測試（`FeatureFlagsTest`、E2E-BUILD-007）。「關掉時頁面與端點的行為」跟著各功能寫（4.1、4.2、4.3），三個都有了再打勾
  - 三個都有了（2026-11-28）：助手串流 `ChatStreamApiControllerDisabledTest` 與 E2E-CHAT 的退路；即時更新 `TripEventsControllerDisabledTest`、`LiveUpdatesAdviceTest`；離線 `OfflineReadingDisabledTest`（頁面不註冊、回應不標示、`/sw.js` 送出註銷的版本、`/offline` 是 404）
  - `assistant-streaming` 關掉時的行為有了（2026-11-28）：兩個串流端點回 404（`ChatStreamApiControllerDisabledTest`），頁面不試串流、直接問原本的端點（E2E-CHAT-015）

### 4.1 助手回覆串流

- [x] 4.1.1 用 Context7 查 Gemini API 的串流回應與 Spring MVC 的串流輸出方式
  - 完成（2026-11-28）：Gemini 的 `:streamGenerateContent?alt=sse` 回一串 `data: {json}`，每一段和一次回覆的格式相同；Spring 這邊 `SseEmitter.send` 丟 `IOException` 時不要再呼叫 `complete`，容器會自己收尾。寫在 `design.md`「助手回覆串流的做法」
- [x] 4.1.2 `ChatService` 新增串流方法；既有的非串流端點保留為退路
  - 完成：`ChatService` 拆成 `prepare`／`prepareDemo`（檢查、組內容，在請求的執行緒上）與 `answer`（問模型，可以邊寫邊交出）；`ChatStreamService` 在專用的 executor 上跑；端點 `POST /api/trips/{id}/chat/stream`、`POST /api/demo/chat/stream`（`ChatStreamApiController`，`SseEmitter` 只在 controller 這一層：`EmitterSink`）。原本兩個端點沒有動
- [x] 4.1.3 前端收到多少顯示多少（假打字在第 3 階段批 9 已經移除）；閒置逾時取代固定的 35 秒；對話區在串流期間維持 `aria-busy`，完成時才播報
  - 完成：`pages/assistant.js` 用 `fetch` 讀串流（`lib/sse.js` 解析，純函式）；35 秒從上一段算起；`aria-busy` 到完成才放掉；回覆的開頭捲進畫面一次，之後不跟著捲
- [x] 4.1.4 中途失敗：保留已收到的內容並提示可重試
  - 完成：留下的半段標示 `data-state="partial"`（虛線框、次要文字色），下面是「回覆到一半就斷了，上面不是完整的回答。」與「再問一次」；再問一次用新的回答取代那半段
- [x] 4.1.5 rate limit 與對話上限的行為不變；補單元測試
  - 完成：檢查都在串流開始前，結果是和原本端點一樣的 JSON（400／403／429／503）。demo 的額度：模型失敗、或一個字都還沒送出對方就離開 → 歸還；送出過內容之後對方離開 → 算用掉。`ChatServiceTest`、`ChatStreamServiceTest`、`ChatStreamApiControllerTest`、`AssistantStreamIntegrationTest`（第四題在串流開始前就被擋）
- [x] 4.1.6 CSP 的 `connect-src` 確認
  - 確認：`connect-src 'self'` 不用改，串流是同一個來源的 `fetch`。E2E 每個測試都監聽 CSP 違規，打真的串流端點的案例沒有違規
- [x] 4.1.7 補 `openspec/specs/ai-chat` 與 `chat-ui` 的 delta spec
  - 完成：`specs/ai-chat/spec.md`（新增三項、修改「Gemini API 整合」）、`specs/chat-ui/spec.md`（「等待與回覆」改寫、新增「回覆到一半中斷」「沒有串流時退回一次回覆」）
- [x] 4.1.8（新增）斷路器只計算讀 Gemini 失敗；使用者中途關掉面板不算
  - 完成：聽的人離開時 `GeminiClientImpl` 停止讀取、不呼叫 `recordFailure()`（`ListenerGoneException`）。測試：連續五個人中途離開，下一題照常回答
- [x] 4.1.9（新增）串流逾時與對方斷線有明確的處理，不會把錯誤頁寫進還開著的串流
  - 完成：`GlobalExceptionHandler`、`WebExceptionHandler` 的 catch-all 在回應已經送出時不再寫任何東西；`AsyncRequestTimeoutException` 另外處理；串流自己的時間上限（120 秒）到了就正常結束。`SecurityConfig` 的授權規則最前面加了 `dispatcherTypeMatchers(ASYNC).permitAll()`（串流收尾的那一次 dispatch 不再檢查一次；有測試，拿掉這條規則測試會失敗）
- [x] 4.1.10（新增）串流專用的 executor 與同時數量的上限；demo 另外限制
  - 完成：`chatStreamExecutor` 8 條執行緒、不排隊，滿了立刻回 503；demo 同時最多 3 個（`ChatStreamService.DEMO_STREAMS`），被擋下的 demo 問題不扣額度
- [x] 4.1.11（新增）`chat.spec.ts` 的假回應涵蓋串流端點；串流、中途失敗、退回原本端點各有 E2E
  - 完成：`chat.spec.ts` 的假回應攔兩個網址；E2E-CHAT-013（邊收邊顯示）、014（中途失敗與再問一次）、015（退回原本的端點、功能關掉時不試串流），另有兩個打真端點的案例；`a11y.spec.ts` 加上「回覆到一半中斷」的狀態。五個引擎都跑

### 4.2 別人修改時即時更新

- [x] 4.2.1 **2026-11-23 定案：SSE**（瀏覽器的 `EventSource` 加 Spring 的 `SseEmitter`）；寫 ADR-008，含單一執行個體的限制
- [x] 4.2.2 事件端點：以行程為單位訂閱；`PermissionChecker` 檢查成員身分
- [x] 4.2.3 寫入成功後發出事件（路線、花費、待辦、文件、成員、結算、行程本身）。事件從 service 發出、交易提交之後才送，所以 REST 寫入端點與沒有 JavaScript 的寫入也涵蓋；事件不帶內容
- [x] 4.2.4 前端收到事件後局部更新；正在編輯中的抽屜、拖曳中的排序、還沒回來的寫入不被覆蓋，改為提示「有人剛改過」加「更新」鈕。自己這個分頁的修改不會觸發（`X-WeGo-Tab`）；更新不重設頁面狀態（待辦的篩選、路線的那一天）
- [x] 4.2.5 斷線重連與背景分頁的處理（每次連上比對行程的「位置」，不同就補抓；不重播事件）
- [ ] 4.2.6 Railway 上的連線逾時與同時連線數確認。**本機做完的部分**（2026-11-28）：心跳 25 秒、連線 10 分鐘正常結束、重連間隔 3～7 秒隨機、每人最多 4 條、背景分頁 60 秒後斷線、`X-Accel-Buffering: no`；Railway 上的實際行為要上線後確認（`docs/RUNBOOK.md` 第 21 項，併入第 6 節）
- [x] 4.2.7 E2E：兩個瀏覽器情境，一邊新增、另一邊看到；抽屜開著時不被蓋掉；斷線重連（`live.spec.ts` E2E-LIVE-001～008，五個引擎；另有被移出行程、排序中的提示條、停靠的面板）
- [x] 4.2.8（新增）串流期間登出或登入逾時，不會在已經送出的回應上丟例外（ASYNC dispatch）

### 4.3 離線可讀

- [x] 4.3.1 **2026-11-23 定案：開過的行程頁都能看，含花費；文件只有清單，不存檔案**（簽名網址一小時就失效）
- [x] 4.3.2 service worker：快取版面、CSS、JS、開過的行程頁（含片段）；只存伺服器標示「可以離線保存」的回應；其他網域、事件串流、所有寫入不經過它（`sw.entry.js`、`lib/offline-worker.js`；標示在 `OfflineReading`，標頭 `X-WeGo-Offline`。頁面與片段先連線，有存檔時連線只等 4 秒；帶版本雜湊的靜態檔案先用存的）
- [x] 4.3.3 CSP 加上 `worker-src 'self'`（批 2 已加；`OfflineReadingIntegrationTest` 斷言）
- [x] 4.3.4 離線時頁面有明確標示；寫入動作停用並說明原因（`.ui-offline-note`「離線中，這是 11/22 10:00 的內容。」；寫入用 `lib/block-writes.js` 擋下並說明，排序的把手用 CSS 藏起來）
- [x] 4.3.5 登出時清除快取；換人登入時清掉前一個人的；存活上限 14 天。登入逾時被帶到登入頁時**不清**（登出是 worker 看到 `POST /logout`；換人是標頭的摘要不同。另外：連線時回 403／404 的行程，存的頁面一起清掉）
- [x] 4.3.6 版本更新時的快取汰換（worker 本身：內容不同瀏覽器就換上，立刻接手；靜態檔案：21 天沒有頁面用到才刪，舊頁面引用的舊檔案活得比頁面久；快取結構改變時換名字，舊的在啟用時刪掉）
- [x] 4.3.7（新增）`/sw.js` 由 controller 提供、列入公開路徑；功能關掉時送出「清掉快取並註銷自己」的版本（`ServiceWorkerController`；另外 `/offline` 是沒存過的頁面顯示的說明頁，也是公開路徑）
- [x] 4.3.8（新增）恢復連線時的提示；從快取送出的頁面不重新開放寫入（從裝置拿出來的頁面：「已恢復連線。」加「載入最新內容」，按下之前仍然唯讀；自己斷線的頁面：直接恢復）
- [x] 4.3.9（新增）E2E：全域擋掉 service worker，`offline.spec.ts` 自己開（Chromium）；Safari 的行為列入 5.4（`offline.spec.ts` E2E-OFFLINE-001～012，chromium 與 mobile-chrome；Playwright 的 `setOffline` 管不到 worker 的請求，斷線是「攔下所有請求並中斷」加 `setOffline`）

### 4.4 桌機雙欄

- [x] 4.4.1 桌機：細節與助手的面板停靠在右側，不鎖住頁面、沒有遮罩，內容區讓出面板的寬度。左側導覽直欄（第 2 階段）與右側面板的外觀（≥ 1024px，第 2 階段）已經有了，還沒做的是「停靠」。門檻是 **1280px**（1024px 時導覽加面板之後內容只剩約 408px）；1024～1279px 維持現在鎖住頁面的右側面板
  - 完成（2026-11-28）：`#route-sheet` 與助手標 `data-dock`，≥ 1280px 時停靠（`lib/dock.js`、`wego-sheet.js`、`components/sheet.css`）。內容區讓出 400px（面板 440px 裡有 40px 在視窗外，是彈簧回彈用的）；沒有遮罩；`role="dialog"` 保留、`aria-modal` 拿掉。伺服器直接輸出成打開的抽屜（含沒有 JavaScript）也是停靠的版面
- [x] 4.4.2 路線頁右側放地圖
  - 完成（2026-11-28）：≥ 1280px 時地圖固定在頁面右側，寬 400px、和視窗一樣高——正好是停靠的面板站的位置。路線頁在這個寬度一直讓出這 400px，所以打開一站的細節時面板蓋在地圖前面，清單不動（E2E-MAP-007）。門檻用 1280px 而不是計畫寫的 1024px，理由和面板停靠相同（1024px 時清單只剩約 448px）；1024～1279px 與手機是清單上方一個可以展開的區塊
- [x] 4.4.3 1024、1280、1440px 各看一次；截圖基準加上 1440px；a11y 加上停靠的狀態
  - 完成：1024（實際用 1100）、1280、1440px 都看過——路線、花費、文件、待辦、總覽各開一次面板。截圖基準加上 1440px（44 → 66 張）；1280px 的細節與成員 4 張因為停靠而重錄。a11y：`dock.spec.ts` E2E-DOCK-009（停靠與蓋住頁面兩種），另外 `a11y.spec.ts` 在桌機 project 的寬度正好是 1280px，原本各種抽屜打開的狀態現在就是停靠的狀態。順便修掉：總覽的封面圖在寬的卡片裡沒有填滿（`justify-self: stretch`）
- [x] 4.4.4（新增）停靠時的歷史紀錄、Esc、一次只有一個面板、表單有還沒存的內容時換另一筆、視窗跨過門檻
  - 完成：開著的面板換另一筆時取代同一筆歷史（返回鍵關掉面板，不會一筆一筆退）；Esc 關面板，上面有確認框時先關確認框；細節與助手一次只開一個，助手的按鈕再按一次是關閉；表單填了東西還沒存時換另一筆或開助手先問「要放棄還沒儲存的內容嗎？」；視窗跨過 1280px 時在原地換成另一種（`matchMedia` 的事件）。測試：E2E-DOCK-001～008（五個引擎）、`dock.test.js`

### 4.5 地圖

- [x] 4.5.1 路線頁顯示當天的站點與連線。**2026-11-23 定案：Leaflet 加開放街圖**，不用 Google 的金鑰。連線是站與站之間的直線（資料庫沒有路徑），畫面上註明；圖磚載不到時仍畫出站點與連線；沒有位置的站另外列出
  - 完成：`js/map.entry.js`（Leaflet 1.9.4）、`js/pages/route-map.js`、`js/lib/route-stops.js`、`components/map.css`。標記是站號（和清單同一個號碼——清單的節點這次也改成顯示站號，CSS counter）；連線是直線，步行是虛線，畫了連線時地圖下方註明「不是實際走的路線」；同一個位置的站並排；沒有位置的站列在地圖下方、保留自己的站號，線不穿過它。圖磚一張都載不到時站點與連線照畫，並說明「底圖載入不了」（E2E-MAP-005）。這一天沒有可畫的站時只顯示一句話，不下載地圖
- [x] 4.5.2 CSP 與載入時機：Leaflet 用 npm 安裝、獨立的進入點，地圖要顯示時才下載（手機預設收合）；圖磚來自 `tile.openstreetmap.org`，標示出處
  - 完成：`leaflet` 用 npm 安裝（devDependency，版本固定 1.9.4），獨立的進入點 `map`（`static/js/dist/map.js`，168,690 bytes，gzip 48,421）。地圖第一次出現在畫面上才下載：手機與平板要按「地圖」展開；≥ 1280px 進路線頁就會下載；其他頁面不下載（E2E-MAP-001、002）。Leaflet 的樣式跟著同一個檔案來（`adoptedStyleSheets`，放進 `components.vendor` 這一層），沒有第二個請求、不用 CDN。CSP 不用改：圖磚是 `img-src https:`。圖磚來自 `tile.openstreetmap.org`，地圖右下角標示「© OpenStreetMap 貢獻者」並連到授權頁；referrer 用 Leaflet 的預設
- [x] 4.5.3 地圖上的站點與清單互相對應（點一邊、另一邊標示）
  - 完成：點地圖上的站 → 清單捲到那一站、標示約 2 秒、焦點移到那一列的連結；滑到或聚焦清單的一站 → 地圖上的站變色放大（E2E-MAP-003）。換天、排序、新增、刪除之後地圖跟著清單（看清單的 DOM，不靠各處發事件；E2E-MAP-004）；同一批站只是換順序時不重新對焦
- [x] 4.5.4 地圖不是唯一的資訊來源：清單本身就完整
  - 完成：地圖要 JavaScript，沒有時整塊不顯示、頁面不讓位（E2E-MAP-008）；地圖的檔案載不到時說明並給「再試一次」，清單照常能用（E2E-MAP-005）。地圖上的站不是鍵盤的停駐點（鍵盤從清單走），縮放鈕是 44px、名稱是中文；`a11y.spec.ts` 與 E2E-MAP-009 在亮、暗、手機展開三種狀態都是 0 違規

---

## 5. 清理

### 5.1 移除套件與舊檔

- [x] 5.1.1 `fragments/head.html`：移除 anime.js、flatpickr（CSS 與 2 支 JS）的 CDN 載入 — 完成（2026-11-28）
- [x] 5.1.2 確認沒有任何模板載入 Lottie、Chart.js、SortableJS 的 CDN：`grep -rn "unpkg.com\|cdn.jsdelivr.net" src/main/resources/templates` 沒有結果 — 沒有結果（2026-11-28）
- [x] 5.1.3 刪除 `static/animations/`（`route-loading.json`、`Success.json`） — 第 3 階段已經刪掉（2026-11-23 核對：目錄不存在）
- [x] 5.1.4 刪除 `theme-engine.js`、`app.js`、`common.js`；`static/js/` 只剩打包輸出。`common.js` 的 `getCsrfToken`／`getCsrfHeader` 還有三個模組在用，先搬進 `lib/csrf.js` — 完成：`lib/csrf.js` 的 `csrfHeaders()`；`static/js/` 只剩 `dist/`。全域的 `Toast`（`legacy-toast.js`）一起移除，已經沒有打包檔以外的腳本會用它
- [x] 5.1.5 `input.css` 移除舊色名對應（舊的 `@theme`）與舊的組件類別（`.glass-card`、`.btn-cta`、`.bottom-nav`…）、flatpickr、time picker、stagger 的段落；刪除 `legacy-palette.css`；把 `tokens.css`、`base.css`、`nav.css` 裡 `[data-ui="v3"]` 的內容移到 `:root`／`.dark`，模板上的 `data-ui` 屬性與 `ui='v3'` 參數一併移除 — 完成：`input.css` 1,125 行 → 124 行。`data-ui` 的規則搬到 `:root` 時保留原本的權重（`:root :focus-visible`），元件之間誰蓋過誰不變
- [x] 5.1.6 `grep -rnE "primary-[0-9]|adventure-[0-9]|glass-card" src/main/resources` 沒有結果 — 沒有結果（2026-11-28）
- [x] 5.1.7 記錄 CSS 與 JS 的大小與行數，和 1.1.3 比較，寫進 `CHANGELOG.md` — 完成，數字在 `baseline.md`「批 2」與 `CHANGELOG.md`

### 5.2 收緊 CSP

- [x] 5.2.1 `SecurityConfig.java`：`script-src` 移除 `https://unpkg.com`、`https://cdn.jsdelivr.net` — 完成
- [x] 5.2.2 `style-src` 移除 `https://cdn.jsdelivr.net` — 完成
- [x] 5.2.3 `connect-src` 移除 `https://unpkg.com`、`https://lottie.host`、`https://cdn.jsdelivr.net` — 完成：`connect-src 'self'`
- [x] 5.2.4 移除 `script-src` 的 `'unsafe-inline'`：模板裡只剩深色模式那一段行內腳本，搬到同步載入的外部檔案 — 完成：`first-paint.js`（深色主題＋換頁轉場），`script-src 'self'`
- [x] 5.2.5 每個頁面走一次，console 沒有 CSP violation — 由 5.2.8 取代人工走一次：E2E 每個測試都監聽，五個 project 全部通過
- [x] 5.2.6 補上或更新驗證 CSP 標頭的測試 — `ContentSecurityPolicyTest`（標頭的內容，以及頁面、範例行程、錯誤頁、API、轉向都帶著它）；`LayoutAssertions#obeysContentSecurityPolicy`（每個用共用版面的頁面：沒有行內腳本、事件屬性、`<style>`、CDN）
- [x] 5.2.7（新增）`frame-src` 移除沒人用的 Google；加上 `object-src 'none'`、`base-uri 'self'`、`form-action 'self'`、`worker-src 'self'`。`style-src` 的 `'unsafe-inline'` 保留並記錄原因 — 完成，而且比原訂的嚴：`style-src` 沒有 `'unsafe-inline'`，行內的 `<style>` 不允許；只有 `style` 屬性允許（`style-src-attr`，進度條帶入比例用）。`font-src` 拿掉 `data:`
- [x] 5.2.8（新增）E2E 每一頁都監聽 CSP 違規，有就失敗 — `e2e/fixtures/test.ts`：`securitypolicyviolation` 事件；測試要加樣式用 `addStyles()`（`page.addStyleTag` 會被擋）

### 5.3 文件定稿

- [x] 5.3.1 `docs/ui-design-guide.md`：移除「過渡期」一節；元件清單與實作核對；版本升到 3.1 — 第 11 節改成「常態規則」（每一條的原因與怎麼被擋下來）；第 6 節的對照表和 `fragments/ui/` 的 14 個片段、`js/elements/` 的 10 個元素逐一核對，一致
- [x] 5.3.2 `docs/software-design-document.md`：ADR-004～007 的狀態改為已採納（或依實際結果修正）；前端架構圖更新 — 四個 ADR 都是「已採納，已實作」，各加一段「實際結果」（和當初決策不同或沒想到的地方：不開 `splitting`、停靠的門檻是 1280px、主題仍需要一小段同步的腳本…）；新增 2.4「前端架構」（圖與表）；9.2 的統計重新數過
- [x] 5.3.3 `docs/CONTRIB.md`：技術棧版本、前端建置流程、JS 模組的寫法、新增元件的步驟 — 開頭的「進行中」與「重構期間／舊腳本」的說法拿掉；技術棧加上前端的套件與版本；新增「新增一個元件的步驟」七步；專案結構與數字更新
- [x] 5.3.4 `docs/testing-guide.md`：`data-testid` 規則、a11y 檢查、JS 單元測試、E2E 案例清單 — 前三項各批已寫，這次拿掉「第幾階段」的說法；新增 12.1「現有的 spec」（32 支、各自的編號字首與測什麼）；移除 `pom.xml` 裡沒有的 testcontainers 與 failsafe
- [x] 5.3.5 `README.md`：功能特色與技術架構的描述、瀏覽器下限 — 功能特色照現在的介面重寫（用詞、付款紀錄、地圖、即時更新、離線、串流、抽屜與停靠）；專案規模與結構的數字重新數過
- [x] 5.3.6 `CLAUDE.md`：移除「重構期間」的規則，改成常態的 UI 開發規則 — 「UI 重構（進行中）」改成「UI 開發規則」；做法的清單保留
- [x] 5.3.7 `openspec/config.yaml`：`context` 的技術棧與 Key Files 更新
- [x] 5.3.8 `docs/quality-review-report.md`：前端一節重新評估，或註明已過期 — 註明已過期（報告開頭與第 2 章各一段，附「當時的問題／現在」的對照）。沒有重新評分：那需要一次獨立的審查
- [x] 5.3.9 三份文件（`ui-design-guide.md`、`CONTRIB.md`、`README.md`）對導覽的描述一致 — 三份都是全站四項（行程、花費、文件、我的）、行程內五項（總覽、路線、花費、文件、待辦），和 `fragments/nav.html` 相同；順帶更正 `CLAUDE.md` 裡已經移除的 `ui-page-bar`
- [x] 5.3.10 `CHANGELOG.md` 寫入這次重構 — 各批的細節原本就逐批寫入；這次把開頭「規劃中」的三行換成「這一版的重點」

### 5.4 使用者驗收（從 0.3 延後）

需要使用者本人操作。發現的問題修完才封存。

- [ ] 5.4.1 iOS Safari 實機走完整流程：建立行程 → 排路線 → 記一筆 → 上傳文件 → 勾待辦 → 結算。特別看抽屜拖曳、路線排序、安全區域、輸入框不自動放大、助手（打開時滿版、不跳鍵盤，滑動時看不到背景的頁面；點輸入框後標題不動、輸入列跟著鍵盤往上，送出後回到原位；Safari 與 Chrome 各看一次）
- [ ] 5.4.2 桌機 Safari 與 Firefox 各走一次：版面、換頁轉場、亮暗主題
- [ ] 5.4.3 用 VoiceOver 走一次：導覽、抽屜、排序播報、錯誤通知
- [ ] 5.4.4 上面三項發現的問題已修正，並補上對應的 E2E 或 a11y 案例

步驟寫在第 6 節之後的「驗收步驟（5.4）」：每一步要做什麼、要看到什麼。

### 5.5 封存

- [ ] 5.5.1 把 `specs/` 的規格併入 `openspec/specs/`（三份新增，`demo-session` 為修改）
- [ ] 5.5.2 這份 change 移到 `openspec/changes/archive/`

### 5.6 出口條件

- [x] 5.6.1 CSP 不再允許 `unpkg.com`、`cdn.jsdelivr.net`、`lottie.host` — `script-src 'self'`、`connect-src 'self'`；`ContentSecurityPolicyTest` 逐字斷言
- [x] 5.6.2 `./mvnw test`、E2E、a11y 全數通過 — 2026-11-28：Java 2033、JS 155、E2E 1437（1432 通過、5 略過、0 失敗；a11y 是其中的 `a11y.spec.ts`，有違規就失敗）
- [x] 5.6.3 文件與實作一致 — 5.3 的十項；寫進文件的每一句都對照過程式（片段與元素的清單、導覽的項目、頁面上的字、端點與類別的數量、`Dockerfile` 與 `railway.toml`）
- [ ] 5.6.4 5.4 的使用者驗收完成

---

## 6. 上線（2026-11-23 新增；1.9.6、2.7.5 併到這裡）

### 6.1 上線前的準備

- [x] 6.1.1 `Dockerfile` 的建置不再跑前端建置（建置輸出已經進版控，CI 會檢查是不是最新） — `./mvnw package` 加上 `-Dskip.frontend=true`：映像檔裡不需要 Node，也不必替 Alpine 找 Tailwind 4 的原生檔案。由 CI 的 `docker` 工作驗證
- [x] 6.1.2 `docs/RUNBOOK.md`：三個功能開關、service worker 的關閉方式、SSE 與串流在 Railway 上要看什麼、`payments` 的建表步驟；更正「`ddl-auto: update`」的說明 — 各項在各批寫好（「功能開關」、第 19、21、22、23 項、「上線前要建的資料表」）。總檢查（2026-11-28）：新增「這一次上線」一節，把九個步驟、上線後用瀏覽器確認的八件事、三種退路放在一個地方；新增第 24 項（Spring Boot 4 升級後第一次上線）；更正「JVM 參數」（原本寫的 Start Command 在現在的映像檔裡跑不起來）與「部署架構」（Railway 用 Dockerfile）
- [x] 6.1.3 最後一輪完整驗證：Java、JS 單元、E2E 五個 project、a11y、截圖比對 — 2026-11-28，在最後一個改到程式的提交（批 10 之二）上：Java 2033、JS 155、E2E 1437（1432 通過、5 略過、0 失敗）、截圖比對 66 張相符。批 11 只改文件，沒有再改程式或測試。另外在本機的 PostgreSQL 上跑過正式環境的 `validate` 與 `prod` 設定檔（`baseline.md`「批 10 之二」）

### 6.2 需要使用者本人做的

- [ ] 6.2.1 push 分支、開 PR；GitHub Actions 上的 E2E 與 Docker 建置通過（這兩項在本機驗證不了）。整個順序與每一步出問題時看哪裡：`docs/RUNBOOK.md`「這一次上線」
- [ ] 6.2.2 備份正式資料庫；在 Supabase 執行 `openspec/changes/payment-records/payments.sql`（正式環境是 `ddl-auto: validate`，少一張表會啟動失敗；只有新增、可以重複執行，所以可以在部署之前任何時候做）。步驟在 `docs/RUNBOOK.md`「上線前要建的資料表」 — **建表已在 2026-12-02 做完**（migration `create_payments_table`，表開了 RLS）；**備份還沒做**，要在部署之前做：第一次啟動會把 18 筆打勾的分攤轉成付款紀錄，轉換之後只有備份能還原
- [ ] 6.2.3 部署。部署前：Railway 的服務設定如果填了 Start Command，清掉（`docs/RUNBOOK.md`「JVM 參數」）
- [ ] 6.2.4 上線後確認：啟動 log（4.1.3、沒有 `Schema validation`）、登入與登入逾時、助手串流、兩個裝置的即時更新、離線可讀、結算的舊資料轉換結果、地圖的圖磚、腳本檔有壓縮（`docs/RUNBOOK.md`「這一次上線」的表）
- [ ] 6.2.5 觀察一週沒有回報樣式、建置或資料的問題

---

## 驗收步驟（5.4）

三項都在**上線後的正式網址**做（service worker 與登入需要 https；本機用 `http://localhost` 也能看版面，但離線與登入看不到真的行為）。每一步後面是「要看到什麼」。不對的地方記下：哪一步、哪台裝置、螢幕截圖或錄影。全部走完大約 40 分鐘。

自動測試已經涵蓋的（不用再驗）：每個功能做不做得到、鍵盤操作、axe 的無障礙規則、五個瀏覽器引擎的版面。這裡驗的是自動測試**測不到**的：真的手指、真的 Safari、真的螢幕閱讀器、真的網路。

### 5.4.1 iPhone 的 Safari（約 20 分鐘）

準備：iPhone（iOS 16.4 以上），用 Safari 開正式網址，登入。

| # | 做什麼 | 要看到什麼 |
|---|--------|------------|
| 1 | 在行程清單新增一個行程：填名稱、在月曆上選起訖日、存檔 | 表單從底部升起；點欄位時**畫面不會自動放大**；鍵盤出來時送出鍵沒有被擋住；存檔後到新行程的總覽 |
| 2 | 抽屜開著時，按住上緣往下拖一小段再放開；再拖超過一半放開 | 拖一小段會彈回去；拖超過一半會關掉。拖的時候底下的頁面不跟著捲 |
| 3 | 看底部的導覽列 | 沒有被 Home 指示條壓到；往下捲時收成圖示、往上捲回來；最後一列內容沒有被導覽列遮住 |
| 4 | 把手機橫過來再轉回來 | 左右沒有被瀏海或圓角切到；沒有水平捲動 |
| 5 | 到「路線」，同一天新增三站（其中兩站用搜尋選有地點的） | 每一站出現在清單裡，不用重新整理；站與站之間有交通時間 |
| 6 | 按住一站的把手拖到另一個位置 | 拖得動、放開後順序留著；拖的時候頁面不會亂捲；重新整理後順序不變 |
| 7 | 展開「地圖」 | 有底圖、有編號的站點與連線；點一個站點，清單捲到那一站 |
| 8 | 到「花費」記一筆：只填金額與說明 | 金額欄位出來的是數字鍵盤；存檔後清單上方的合計跟著變 |
| 9 | 再記一筆外幣的（例如 JPY），分攤方式改成自訂 | 切換分攤方式時說明文字跟著變；存得進去 |
| 10 | 到「文件」上傳一張照片（從相簿選） | 有進度；完成後出現在清單；點開看得到圖 |
| 11 | 到「待辦」新增一項，再把它勾掉 | 勾了馬上有反應，不用等 |
| 12 | 回「花費」→ 結算（要有第二個成員才有東西可結；沒有的話在總覽的成員裡加一個還沒有帳號的人，再記一筆兩人分攤的） | 看得到誰付給誰多少；按「標記已付」後那一筆移到已付清的；可以改回來 |
| 13 | 點頁首的助手，問「第二天怎麼排？」 | 面板從底部升起；回覆**一段一段出現**；用中文輸入法選字時按 Enter 不會把問題送出去 |
| 14 | 切到深色主題（「我的」），把上面走過的頁面各看一眼 | 文字都看得清楚；沒有白底的殘留區塊 |
| 15 | 開飛航模式，重新開剛剛看過的路線頁與花費頁 | 看得到內容，上方寫離線中與存的時間；新增的入口點了會說明現在做不了。關掉飛航模式後出現「已恢復連線」 |
| 16 | 請另一個人（或另一台裝置）在同一個行程的待辦頁新增一項 | 幾秒內出現在你的畫面上，並有一句誰改了什麼 |

### 5.4.2 桌機的 Safari 與 Firefox（各約 5 分鐘）

準備：Mac 的 Safari（16.4 以上）與 Firefox（128 以上），視窗寬度拉到 1280px 以上。

| # | 做什麼 | 要看到什麼 |
|---|--------|------------|
| 1 | 登入後依序點左側導覽的每一項，再進一個行程點行程導覽的每一項 | 導覽在左側直欄、目前的項目有標示；Safari 18.2 以上換頁有方向的轉場，Firefox 與較舊的 Safari 是直接換頁——**兩種都算對**，重點是沒有閃一下白畫面、沒有版面跳動 |
| 2 | 在路線頁點一站 | 細節停靠在頁面右側，左邊的清單照常能捲、能點；點另一站是換內容，按一次返回就關掉面板 |
| 3 | 面板開著時把視窗縮到 1100px 左右，再拉寬 | 縮窄後面板變成蓋住頁面的右側面板（有遮罩）；拉寬後回到停靠。內容沒有不見 |
| 4 | 路線頁的地圖 | 固定在右側；面板開著時蓋在地圖前面 |
| 5 | 把視窗縮到手機寬度（約 390px） | 導覽變成底部的浮動列；沒有水平捲動 |
| 6 | 切換亮、暗主題；再把系統的外觀切換一次（主題設成跟隨系統時） | 馬上切換，重新整理時不會先閃一下另一個主題 |
| 7 | 只用鍵盤：Tab 走過一頁，開一個新增的抽屜、填完、送出；開一個刪除的確認框再按 Esc | 焦點一直看得到；抽屜開著時 Tab 不會跑到底下的頁面；Esc 關掉後焦點回到打開它的那顆按鈕。（Safari 要先在「設定 → 進階」打開「按 Tab 鍵以標明網頁上的每個項目」） |
| 8 | Firefox：問助手一個問題；在路線頁拖曳排序 | 回覆一段一段出現；拖得動 |
| 9 | Safari：開過幾頁之後，在開發選單把網路關掉（或拔網路）再重新整理 | 看得到存下來的內容與離線的標示。**這一項自動測試完全沒有涵蓋**（Playwright 只能在 Chromium 上擋 service worker 的請求） |

### 5.4.3 VoiceOver（約 10 分鐘）

準備：iPhone 的 VoiceOver（設定 → 輔助使用），或 Mac 的 VoiceOver（⌘F5）配 Safari。用聽的，不看畫面更好。

| # | 做什麼 | 要聽到什麼 |
|---|--------|------------|
| 1 | 進一個行程，滑過導覽 | 每一項唸出名稱；目前的那一項唸得出是「目前頁面」；頁面開頭有「跳至主要內容」 |
| 2 | 開新增待辦的抽屜 | 開啟時唸出抽屜的標題；滑動時只在抽屜裡面，滑不到底下的頁面；每個欄位唸得出標籤 |
| 3 | 不填就送出 | 唸出錯誤，焦點到第一個有問題的欄位，欄位旁的錯誤訊息唸得到 |
| 4 | 關掉抽屜 | 焦點回到打開它的按鈕 |
| 5 | 路線頁：用「上移」「下移」調整一站的順序 | 每移一次都播報新的位置（例如第幾站、共幾站） |
| 6 | 勾掉一個待辦 | 唸出狀態改變 |
| 7 | 做一件會失敗的事（例如上傳一個不是圖片也不是 PDF 的檔案） | 錯誤通知會被唸出來，而且不會自己消失；找得到關閉它的按鈕 |
| 8 | 請另一個人在同一頁改一樣東西 | 播報一句有人改了什麼，不會把你的焦點搶走 |
| 9 | 問助手一個問題 | 回覆寫完時才唸，不是每一段都唸一次 |
| 10 | 路線頁的地圖 | 地圖不會困住焦點；地圖上的資訊在清單裡都有 |

### 5.4.4 發現問題之後

每個問題：先寫一個會失敗的 E2E 或 a11y 案例（真的重現不了的，在 `docs/testing-guide.md` 12.0「跨引擎」那一段記下「這一項只能實機看」與原因），再修，再回到那台裝置確認。全部處理完才做 5.5 的封存。

---

## 附錄：上線後再處理（2026-11-23）

第 3 階段各批記下、這次不做的。上線後再決定要不要做、怎麼排。

- 虛擬成員不能併到 Owner
- 邀請連結不能撤銷
- 行程封面不能移除（只能換）
- 縮短行程日期時不檢查有沒有站點落在範圍外
- 行程清單上限 50 筆、全站文件上限 300 筆
- 行程的基準幣別只能用 API 改
- 搜尋的 `%`／`_` 沒有跳脫
- 助手的對話不跨頁保留
- 分享連結的 Open Graph 預覽
- `<meta name="theme-color">` 還是舊的天藍色（`#0EA5E9`）：瀏覽器工具列的顏色要跟著主題（亮 `--paper`、暗 `--paper`），而且要跟使用者在「我的」選的主題，不只是裝置的設定（2026-11-28 批 2 記下）
- 登入失敗時不說明原因
- 錯誤頁的「再試一次」不帶查詢參數
- 字型改成自己託管（現在是 Google Fonts）
- 離線保存文件的檔案；安裝到主畫面
- 引入 Flyway（現在 schema 變更要手動在 Supabase 執行）
- 停靠的面板裡有還沒存的內容時，點導覽離開這一頁不會問（換另一筆、開助手會問）；整頁表單的時代也不問
- 即時更新只換「清單那一區」：別人把你的角色改掉之後，頁首的按鈕（設定、成員的操作）要等下次載入才跟著變；伺服器照樣會擋（2026-11-28 批 7 記下）
- 即時更新不涵蓋：統計頁、個人花費、全站的行程清單／花費／文件；封面換了、行程剛建立也不通知
- 即時更新只支援一個執行個體（ADR-008）；要開第二個之前得換成跨執行個體的通知
- 離線時字型是系統字型（Google Fonts 不在保存的範圍）；和「字型改成自己託管」一起處理（2026-11-28 批 8 記下）
- 被移出行程之後，已經存在裝置上的那個行程的頁面，離線時還看得到，直到 14 天到期或下一次連線時打開它（ADR-009）
- 行程以外的頁面（全站的花費、文件、我的）離線時不保存；範例行程也不保存
- 行程的基準幣別在記過外幣花費之後被改掉：花費上固定的匯率是對舊幣別的，換算會錯；付款紀錄帶自己的幣別，會用當天匯率換算。要做「在介面上改幣別」之前，得先決定改的時候要不要重取匯率（2026-11-28 批 9 記下）
- `expense_splits.is_settled`、`settled_at` 與索引 `idx_split_user` 已經不用，欄位還在；下一次有 schema 變更時一起移除（要先確認每個行程都轉換完：`select count(*) from expense_splits where is_settled = true` 是 0）
- 付款只能記「結算要求的那一筆、那個金額」：沒有部分付款、自訂金額、備註。匯率小於 0.0001 的幣別組合（例如越南盾對美元）存不了固定匯率，會一直用當天的
- 結算頁「已經付清的」不顯示是誰記的、什麼時候記的（資料有存：`recorded_by`、`created_at`）
- ~~測試用的 H2 建不出 `activities` 表~~ — 2026-11-28 批 10 修掉：`test` 設定檔加 `NON_KEYWORDS=DAY` 與 `hibernate.auto_quote_keyword`（`openspec/changes/spring-boot-upgrade/design.md` 第 6 點）

---

## 附錄：盤點數字的來源

| 數字 | 怎麼算的 |
|------|----------|
| 模板 44 個、12,371 行 | `find src/main/resources/templates -name "*.html" \| xargs wc -l` |
| JS 20 支、9,906 行 | `wc -l src/main/resources/static/js/*.js` |
| 22 處整頁重載 | `grep -rn "location.reload" src/main/resources/static/js` |
| 26 則 flash 訊息 | `grep -rn "addFlashAttribute" src/main/java` |
| 行程導覽只掛 3 頁 | `grep -rln "trip-pill-bar" src/main/resources/templates`，扣掉 demo 與片段定義 |
| 9 個新增／編輯頁 | web controller 裡回傳表單模板的 `@GetMapping` |
| 19 個綁 class 的選擇器 | `grep -cE "locator\(['\"]\.|\[class" e2e/tests/*.ts` |
| CDN 來源 | `grep -rhn "https://" src/main/resources/templates`，以及 `SecurityConfig.java` 的 CSP |
