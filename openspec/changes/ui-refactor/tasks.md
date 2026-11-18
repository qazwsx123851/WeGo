# WeGo 介面重構 Checklist

> 設計依據：`docs/design-system/wego-ui-kit.html`（可操作的提案頁）、`docs/ui-design-guide.md`（v3）
> 說明文件：同目錄的 `proposal.md`、`design.md`、`specs/`
> 盤點基準日：2026-11-18

## 使用方式

- 依階段順序進行。每個階段的最後一節是「出口條件」，全部打勾才進下一階段。
- 第 3 階段以「頁」為單位，一頁一個 PR；舊模板、舊 JS、demo 複本在同一個 PR 刪除。
- 第 4 階段各項互相獨立，可以調整順序或分批上線。
- 標記：`[ ]` 未開始、`[x]` 完成、`[~]` 不適用（寫明原因）。
- 每個 UI 工作項開始前先 invoke `/ui-ux-pro-max`；用到套件 API 時先用 Context7 查當下的官方文件。
- 這份 change 沒有資料庫 migration。若某一項做到一半發現需要 schema 變更，停下來另開 change。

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

- [ ] 1.1.1 跑一次 `./mvnw test` 與 E2E，記錄通過數；有既存失敗就先列出來，不混進後面的判斷
- [ ] 1.1.2 對 12 個主要頁面在 390px 與 1280px、亮暗主題各截一張圖存檔，當作第 1 階段的比對基準：`/`、`/dashboard`、`/trips`、`/trips/{id}`、`activities`、`activities/{id}`、`expenses`、`settlement`、`todos`、`documents`、`members`、`/profile`
- [ ] 1.1.3 記錄現在的 `styles.css` 大小與每頁載入的 JS 清單，之後用來比較
- [ ] 1.1.4 補做 `demo-full-session` 封存時沒驗證的項目（2026-11-18 封存當下的環境沒有 JDK，測試沒有重跑）：`./mvnw test` 裡 6 個 `Demo*ControllerTest` 與 13 個正式 web controller 測試通過；從首頁進 `/demo/trip`，走訪 activities、expenses、personal-expenses、todos、members；每個寫入按鈕會跳註冊提示；助手第 4 次對話回 429；不存在的 id 回 404；320px、768px 與暗色主題顯示正常

### 1.2 測試掛鉤

- [ ] 1.2.1 訂出 `data-testid` 命名規則並寫進 `docs/testing-guide.md`：`{區域}-{元件}[-{動作}]`，例如 `expense-list`、`expense-row`、`expense-add`
- [ ] 1.2.2 為共用片段加上 `data-testid`：`fragments/components.html`（按鈕、卡片、通知、導覽、空狀態）、`fragments/chat-widget.html`
- [ ] 1.2.3 行程：`trip/list.html`、`trip/view.html`、`trip/create.html`、`trip/members.html`、`trip/invite.html`、`dashboard.html`
- [ ] 1.2.4 路線：`activity/list.html`、`activity/detail.html`、`activity/create.html`
- [ ] 1.2.5 花費：`expense/list.html`、`expense/detail.html`、`expense/create.html`、`expense/personal-tab.html`、`expense/personal-create.html`、`expense/personal-edit.html`、`expense/settlement.html`、`expense/statistics.html`、`expense/global-overview.html`
- [ ] 1.2.6 待辦與文件：`todo/list.html`、`document/list.html`、`document/upload.html`、`document/global-overview.html`
- [ ] 1.2.7 個人：`profile/index.html`、`profile/edit.html`
- [ ] 1.2.8 把 19 個綁樣式 class 的選擇器改掉：`activity.spec.ts`（4）、`todo.spec.ts`（4）、`document.spec.ts`（3）、`trip.spec.ts`（3）、`expense.spec.ts`（2）、`profile.spec.ts`（2）、`personal-expense.spec.ts`（1）
- [ ] 1.2.9 其餘選擇器逐支檢查：優先用角色與名稱（`getByRole`、`getByLabel`），不行再用 `getByTestId`；`e2e/utils/helpers.ts` 與 `e2e/fixtures/test-setup.ts` 一併處理
- [ ] 1.2.10 `trip.spec.ts:161-163` 目前引用模板裡不存在的 `data-testid`，改成真的會命中的寫法
- [ ] 1.2.11 驗證：`grep -nE "locator\(['\"]\.|\[class" e2e/tests/*.ts` 沒有結果；E2E 全數通過

### 1.3 無障礙自動檢查

- [ ] 1.3.1 `e2e/` 加入 `@axe-core/playwright`
- [ ] 1.3.2 新增 `e2e/tests/a11y.spec.ts`：對 1.1.2 的 12 個頁面在亮暗主題各跑一次，規則用 WCAG 2.2 AA
- [ ] 1.3.3 第一次跑先記錄違規數當基準（只報告、不擋 CI），把清單附在 PR 說明
- [ ] 1.3.4 `package.json` 加 `test:a11y` 指令；`docs/testing-guide.md` 補上說明
- [ ] 1.3.5 `e2e/playwright.config.ts` 加入 `webkit`（Desktop Safari）、`mobile-safari`（iPhone）、`firefox` 三個 project（目前只有 `chromium` 與 `mobile-chrome`）。先跑 `user-journey.spec.ts` 與 `a11y.spec.ts`，第 2 階段加入 `navigation.spec.ts`。用途：人工的 Safari／iOS 驗證延到第 5 階段，這裡先用自動化頂著

### 1.4 建置：Tailwind 4

- [ ] 1.4.1 用 Context7 查 Tailwind 4 的升級指南與官方升級工具，確認 Node 版本需求（`pom.xml` 目前鎖 `v20.11.0`）
- [ ] 1.4.2 在獨立分支執行升級：`package.json`、`postcss.config.js`、`tailwind.config.js` → CSS 內的 `@theme`、`src/input.css` 的 `@import`
- [ ] 1.4.3 新增 `src/main/frontend/src/tokens.css`，把提案頁 `:root` 的變數搬進來（亮、暗兩組）
- [ ] 1.4.4 `@theme` 引用 token 產生 utility；舊色名 `primary-*`、`adventure-*` 與既有的組件類別（`.glass-card`、`.btn-primary`、`.btn-cta`…）原樣保留
- [ ] 1.4.5 處理 JS 裡動態組合的 class（現在靠 safelist 或組件類別），確認升級後仍會產生
- [ ] 1.4.6 建置只輸出一份 CSS；刪除 `static/css/output.css`，確認沒有模板引用它
- [ ] 1.4.7 `frontend-maven-plugin` 的 `npm run build` 把成品直接輸出到 `static/css/`，不再需要手動複製（更新 `docs/CONTRIB.md` 的說明）
- [ ] 1.4.8 驗證：和 1.1.2 的截圖逐頁比對，沒有看得出來的差異；`./mvnw compile -Dskip.frontend=true` 仍可用

### 1.5 建置：esbuild 與 JS 模組

- [ ] 1.5.1 `src/main/frontend` 加入 esbuild；訂出原始碼位置（`src/main/frontend/src/js/`）與輸出位置（`static/js/dist/`）
- [ ] 1.5.2 建一個入口檔 `app.entry.js`，先只打包新寫的模組；既有 20 支 JS 這個階段不搬
- [ ] 1.5.3 `fragments/head.html` 以 `type="module"` 載入打包結果；確認和既有 `defer` 腳本的執行順序沒有衝突
- [ ] 1.5.4 檔名帶內容雜湊或版本參數，避免快取到舊檔；確認 `Dockerfile` 與 `railway.toml` 的建置流程會跑到
- [ ] 1.5.5 `npm run watch` 同時監看 CSS 與 JS
- [ ] 1.5.6 CSP：打包後的 JS 由本站提供，確認不需要新增任何來源

### 1.6 單一版面

- [ ] 1.6.1 盤點 `fragments/layout.html` 的三個版面（`app-layout`、`simple-layout`、`dashboard-layout`）各被哪些模板使用，以及哪些模板完全沒用版面片段
- [ ] 1.6.2 收斂成一個版面片段，參數為：標題、導覽種類（全站／行程／無）、行程 id
- [ ] 1.6.3 每個模板改用同一個版面；`<head>`、skip link、通知區域、助手掛載點都只在版面裡出現一次
- [ ] 1.6.4 檢查片段沒有循環引用
- [ ] 1.6.5 `@WebMvcTest`：每個 web controller 的主要頁面回 200，且回應內含版面的標記（`data-testid="app-shell"`）

### 1.7 伺服器訊息的統一出口

- [ ] 1.7.1 列出 26 則 flash 訊息（20 則 `error`、6 則 `success`）：`ExpenseWebController`、`ActivityWebController`、`InviteController`，各自轉向到哪一頁
- [ ] 1.7.2 在版面片段加入通知區域，讀取 `error`、`success` 兩個 flash 屬性並顯示；既有通知樣式這個階段不改
- [ ] 1.7.3 逐則確認：轉向後的頁面真的看得到訊息；原本就有自己顯示邏輯的頁面（`profile/*`、`trip/invite.html`、`error/error.html`）移除重複
- [ ] 1.7.4 訊息文字檢查：說明發生什麼事與怎麼處理，不只是「操作失敗」
- [ ] 1.7.5 `@WebMvcTest`：每個會設 flash 的路徑，驗證轉向目標與 flash 屬性
- [ ] 1.7.6 E2E：挑 3 則（一則成功、兩則錯誤）驗證畫面上看得到

### 1.8 htmx 驗證（只做待辦頁）

- [ ] 1.8.1 用 Context7 查 htmx 4 的官方文件：安裝方式、局部置換、一次更新多個目標、事件、與 2.x 的差異
- [ ] 1.8.2 htmx 由 npm 安裝、esbuild 打包，不走 CDN
- [ ] 1.8.3 CSRF：每個 htmx 請求自動帶 `X-XSRF-TOKEN`（讀 `XSRF-TOKEN` cookie），沿用 `WeGo.getCsrfToken()` 的邏輯
- [ ] 1.8.4 把 `todo/list.html` 的單一待辦列抽成片段；`TodoWebController` 新增回傳該片段的處理（htmx 請求回片段、一般請求回整頁）
- [ ] 1.8.5 勾選待辦改成局部置換；`todo.js` 對應的 `location.reload()` 先移除這一處
- [ ] 1.8.6 驗證項目逐一記錄結果：
  - 片段回應正確置換，焦點與捲動位置不變
  - 伺服器回 4xx／5xx 時畫面有錯誤回饋
  - 登入過期時（回 302 到登入頁）不會把登入頁塞進清單
  - 一次回應能同時更新清單與上方的進度數字
  - CSP 沒有新的違規（特別是 inline script 與 `eval`）
  - 瀏覽器返回鍵行為正常
- [ ] 1.8.7 `@WebMvcTest`：片段端點的 200、403（Viewer）、404；整頁端點結果不變
- [ ] 1.8.8 `todo.spec.ts` 全數通過
- [ ] 1.8.9 做決定並寫進 `docs/software-design-document.md` 的 ADR-004：採用 htmx 4，或退回 2.0.8（寫明原因）

### 1.9 出口條件

- [ ] 1.9.1 既有畫面與 1.1.2 的截圖比對沒有差異（待辦頁的勾選行為除外）
- [ ] 1.9.2 `./mvnw test` 與 E2E 全數通過，通過數不低於 1.1.1
- [ ] 1.9.3 a11y 基準已記錄
- [ ] 1.9.4 26 則 flash 訊息全部看得到
- [ ] 1.9.5 htmx 版本已決定
- [ ] 1.9.6 上線，觀察一週沒有回報樣式或建置問題

---

## 2. 元件與導覽

目標：把提案頁的元件做成專案裡真的能用的片段與自訂元素，接上唯一的兩條導覽。

### 2.1 共用工具（ES module）

- [ ] 2.1.1 `motion.js`：彈簧、可帶初速度的補間、FLIP；從提案頁搬過來並補上單元測試（數值收斂、可中途停止）
- [ ] 2.1.2 `focus.js`：鎖焦點、關閉後焦點返回、背景設為 `inert`
- [ ] 2.1.3 `announce.js`：`aria-live` 播報區，供排序、送出結果使用
- [ ] 2.1.4 `reduced-motion`：統一判斷，所有元件共用
- [ ] 2.1.5 JS 單元測試怎麼跑要先決定（建議 Playwright component 或 `node --test` + jsdom），寫進 `docs/testing-guide.md`

### 2.2 自訂元素

每個元素都要：Thymeleaf 片段、`data-testid`、鍵盤操作、亮暗主題、減少動態效果、a11y 檢查通過、活的元件頁上有範例。

- [ ] 2.2.1 `wego-toast-region`：成功與提示自動消失、錯誤不消失並用 `role="alert"`、堆疊、可滑掉；接上 1.7 的 flash 出口與 htmx 回應
- [ ] 2.2.2 `wego-sheet`：底部抽屜（手機）／側邊面板（≥ 1024px）、拖曳關閉接續速度、鎖焦點、Esc、焦點返回、內容可捲動
- [ ] 2.2.3 `wego-dialog`：確認對話框，危險動作的按鈕用危險樣式；取代模板裡約 12 個各自實作的對話框
- [ ] 2.2.4 `wego-menu`：下拉與更多選單，方向鍵移動、Esc 關閉、焦點看得到
- [ ] 2.2.5 `wego-segmented`：分段選擇與分頁，指示片滑動，方向鍵切換
- [ ] 2.2.6 `wego-nav`：見 2.4
- [ ] 2.2.7 `wego-sortable`：包住 SortableJS（改由 npm 安裝）；點把手出現上移下移；方向鍵；播報「移到第 N 站，共 M 站」
- [ ] 2.2.8 `wego-amount`：金額優先的大輸入框、千分位、小數位數依幣別、`inputmode`
- [ ] 2.2.9 `wego-date-range`：包住 Cally（先用 Context7 查文件）；單一日期維持原生輸入框
- [ ] 2.2.10 `wego-flap`：翻牌數字；每頁最多一個自動播放

### 2.3 Thymeleaf 片段

- [ ] 2.3.1 按鈕：5 種變體（行動、主要、一般、文字、危險）× 3 種尺寸；送出中與完成狀態不推動旁邊元素
- [ ] 2.3.2 文字輸入、選單、開關、勾選、類別選擇、檔案上傳
- [ ] 2.3.3 頁首（返回鍵、標題、右側動作、成員頭像）
- [ ] 2.3.4 行程卡（登機證）、頭像與頭像堆疊、標記
- [ ] 2.3.5 路線的一站（含到下一站的交通）
- [ ] 2.3.6 花費列、花費摘要卡、預算條
- [ ] 2.3.7 待辦列、結算卡（含結清章）
- [ ] 2.3.8 文件列
- [ ] 2.3.9 空狀態、骨架、錯誤區塊（含「再試一次」）
- [ ] 2.3.10 SVG 圖示集中成一份 sprite，尺寸只用 16／20／24

### 2.4 兩條導覽

- [ ] 2.4.1 `wego-nav` 的片段接受：種類（全站／行程）、目前項目、行程 id、是否 demo
- [ ] 2.4.2 全站四項：行程 `/trips`、花費 `/expenses`、文件 `/documents`、我的 `/profile`
- [ ] 2.4.3 行程五項：總覽 `/trips/{id}`、路線 `…/activities`、花費 `…/expenses`、文件 `…/documents`、待辦 `…/todos`
- [ ] 2.4.4 目前項目帶 `aria-current="page"`；子頁面（結算、統計、個人花費、成員、各種新增編輯）對應到所屬項目
- [ ] 2.4.5 手機為底部浮動列（標籤一直顯示，往下捲時收成圖示）；≥ 1024px 為左側直欄
- [ ] 2.4.6 版面片段依參數掛上導覽；移除 14 個模板裡的 `bottom-nav` 引用與 3 個模板裡的 `trip-pill-bar` 引用，以及 `dashboard.html`、`activity/detail.html` 內手寫的導覽
- [ ] 2.4.7 `/dashboard` 轉向 `/trips`（`HomeController`）；問候語等內容併入 `/trips`
- [ ] 2.4.8 導覽與頁首的顯示文字改名：路線、花費、待辦
- [ ] 2.4.9 內容區底部留出導覽的高度，最後一列不被遮住；含安全區域
- [ ] 2.4.10 `@WebMvcTest`：行程內每個頁面的回應都含行程導覽且 `aria-current` 正確；全站頁面含全站導覽
- [ ] 2.4.11 E2E 新增 `navigation.spec.ts`：從每個行程頁都能到另外四個；返回鍵回到 `/trips`；390px 與 1280px 各跑一次

### 2.5 換頁轉場

- [ ] 2.5.1 用 Context7／MDN 確認跨文件 View Transitions 在目標瀏覽器的支援度；不支援時直接換頁
- [ ] 2.5.2 行程卡 → 行程頁首的共享元素轉場
- [ ] 2.5.3 行程內分頁之間的方向性轉場
- [ ] 2.5.4 減少動態效果時停用

### 2.6 活的元件頁

- [ ] 2.6.1 新增 `/dev/ui`（只在 `dev` 與 `e2e` profile 啟用），用真的片段與自訂元素渲染每個元件的每種狀態
- [ ] 2.6.2 a11y spec 把這一頁納入
- [ ] 2.6.3 `docs/design-system/wego-ui-kit.html` 保留為設計提案；`docs/ui-design-guide.md` 註明實作以 `/dev/ui` 為準

### 2.7 出口條件

- [ ] 2.7.1 行程內每一頁都有同一條導覽，當前頁有標示（`navigation.spec.ts` 通過）
- [ ] 2.7.2 10 個自訂元素與 2.3 的片段都在 `/dev/ui` 上，a11y 檢查沒有違規
- [ ] 2.7.3 這個階段新增的檔案沒有引用任何 CDN
- [ ] 2.7.4 `./mvnw test` 與 E2E 全數通過
- [ ] 2.7.5 上線。此時頁面內容還是舊樣式，但導覽、版面、通知已經統一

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
- [ ] 3.0.2 新增 demo 寫入攔截器：`/demo/**` 的非 GET 請求與帶 `isDemo` 的寫入動作，一律回登入提示片段；補 `@WebMvcTest`
- [ ] 3.0.3 版面片段在 `isDemo` 時顯示「這是範例行程」提示與註冊按鈕
- [ ] 3.0.4 確認 Spring Boot 升級 change 的狀態：已完成，或明確決定延到重構之後。不可以和第 3 階段的 PR 同時進行

### 3.1 行程總覽

範圍：`trip/view.html`（483 行）、`TripController`、`demo/trip/view.html`（446 行）

- [ ] 3.1.1 ViewHelper 新增行程時間狀態的判斷（出發前／旅途中／回程後）；先決定時區規則（見 design.md 的 Open Questions 1）；單元測試涵蓋開始日當天、結束日當天、跨日
- [ ] 3.1.2 出發前：倒數（`wego-flap`）、還沒完成的待辦（前 2 項＋總數）、每天排了幾站（還沒排的日子標示）、還沒加入的受邀者
- [ ] 3.1.3 旅途中：現在這一站與下一站、到下一站的交通、今天要用的文件、記一筆、今天的花費
- [ ] 3.1.4 回程後：還沒結清的帳與結算入口、總花費、每人平均、分類佔比（SVG）
- [ ] 3.1.5 每一列都能點，直接到對應分頁
- [ ] 3.1.6 頁首：成員頭像（開成員抽屜）、行程設定入口
- [ ] 3.1.7 `@WebMvcTest`：三種狀態各一個案例；`trip.spec.ts` 更新
- [ ] 3.1.8 刪除 `demo/trip/view.html`
- [ ] 3.1.9 `DemoDataProvider` 的行程日期改成相對於今天產生，讓 demo 的總覽固定落在「旅途中」（內容最完整的狀態）；補單元測試

### 3.2 路線

範圍：`activity/list.html`（643）、`activity/detail.html`（548）、`activity/create.html`（613）、`activity-list.js`（317，重載 1 處）、`activity-form.js`（464）、`sortable-reorder.js`（168，重載 1 處）、`route-optimizer.js`（436，重載 1 處）、`demo/activity/*`

- [ ] 3.2.1 日期切換用 `wego-segmented`；每天顯示站數
- [ ] 3.2.2 路線圖：景點是站、交通是線段、步行畫成虛線；交通時間為估算時標示「估算」
- [ ] 3.2.3 排序用 `wego-sortable`；排序後只更新交通資訊，不重載；Viewer 不顯示把手
- [ ] 3.2.4 站點細節改成抽屜（原 `activity/detail.html`）；網址 `…/activities/{activityId}` 保留
- [ ] 3.2.5 新增與編輯改成抽屜（原 `activity/create.html`）；網址 `…/activities/new`、`…/{id}/edit` 保留；複製 `…/{id}/duplicate` 行為不變
- [ ] 3.2.6 路線最佳化：計算中的狀態改用 CSS 動畫（移除 Lottie 的 `route-loading.json`）；結果先預覽、確認後才套用
- [ ] 3.2.7 重新計算交通 `POST …/recalculate-transport` 改成局部更新
- [ ] 3.2.8 空狀態：這一天還沒有排路線
- [ ] 3.2.9 `ActivityWebController` 的 flash 訊息改走通知出口；補 `@WebMvcTest`
- [ ] 3.2.10 `activity.spec.ts` 更新，新增：鍵盤排序、上移下移、抽屜網址直接開啟
- [ ] 3.2.11 刪除 `demo/activity/list.html`、`demo/activity/detail.html`；舊 JS 併入模組後刪除

### 3.3 花費

範圍：`expense/list.html`（492）、`detail.html`（195）、`create.html`（460）、`personal-tab.html`（378）、`personal-create.html`（281）、`personal-edit.html`（282）、`settlement.html`（283）、`statistics.html`（158）、`expense-list.js`（511，重載 1 處）、`expense.js`（454）、`personal-expense.js`（839，重載 3 處）、`settlement.js`（61，重載 1 處）、`expense-statistics.js`（657）、`demo/expense/*`

- [ ] 3.3.1 摘要卡：總支出、我的結餘（可以收回／還要付）、結算入口與未結清筆數
- [ ] 3.3.2 團隊與個人用 `wego-segmented` 切換，網址跟著變，可直接連結
- [ ] 3.3.3 清單依日期分組，每組有小計
- [ ] 3.3.4 「記一筆」抽屜：金額優先、品項可之後補、類別、誰先付、預設全員均分；進階分攤方式收在第二層
- [ ] 3.3.5 存檔後新的一列插進清單、總額與結餘更新，不重載
- [ ] 3.3.6 花費細節改成抽屜；編輯沿用同一個抽屜
- [ ] 3.3.7 個人花費的新增與編輯改成抽屜
- [ ] 3.3.8 結算：誰付給誰一筆一張卡、標記已付用樂觀更新、失敗還原；全部結清的狀態
- [ ] 3.3.9 統計併入「花費」的摘要與行程總覽的「回程後」；`…/expenses/statistics` 轉向到新位置
- [ ] 3.3.10 分類佔比與每日趨勢改由伺服器輸出 SVG：ViewHelper 算座標並補單元測試；圖例顯示金額；不只用顏色區分
- [ ] 3.3.11 移除這幾頁的 Chart.js 載入
- [ ] 3.3.12 金額顯示：等寬數字、小數位數依幣別
- [ ] 3.3.13 `ExpenseWebController` 的 flash 訊息改走通知出口
- [ ] 3.3.14 `expense.spec.ts`、`personal-expense.spec.ts` 更新；新增：樂觀更新失敗還原（用 Playwright 攔截請求模擬）
- [ ] 3.3.15 刪除 `demo/expense/list.html`、`detail.html`、`personal-tab.html`
- [ ] 3.3.16 `PLAN.md`（個人記帳每日趨勢圖優化）的需求併入 3.3.10 後，把 `PLAN.md` 移到 `docs/archive/`

### 3.4 待辦

範圍：`todo/list.html`（465）、`todo.js`（739，重載 3 處）、`demo/todo/list.html`

- [ ] 3.4.1 進度條與完成數
- [ ] 3.4.2 勾選用樂觀更新；完成的項目滑到下方；焦點留在原處（1.8 已完成一部分）
- [ ] 3.4.3 新增與編輯改成抽屜；日期用原生輸入框（移除 flatpickr 的使用）
- [ ] 3.4.4 逾期標示、指派對象
- [ ] 3.4.5 顯示文字「代辦」全部改成「待辦」：`grep -rn "代辦" src/main/resources` 沒有結果
- [ ] 3.4.6 `todo.spec.ts` 更新
- [ ] 3.4.7 刪除 `demo/todo/list.html`

### 3.5 文件

範圍：`document/list.html`（470）、`document/upload.html`（568）、`document-list.js`（635，重載 6 處）

- [ ] 3.5.1 依站點分組：用既有的 `relatedActivityId` 與 `relatedDay`；沒有關聯的放「出發前」
- [ ] 3.5.2 上傳改成抽屜；進度、成功、失敗（檔案太大、格式不符）都有回饋；成功後新的一列插進清單
- [ ] 3.5.3 上傳成功的動畫改用 CSS（移除 Lottie 的 `Success.json`）
- [ ] 3.5.4 刪除文件：確認對話框、局部移除
- [ ] 3.5.5 預覽：PDF 與圖片（確認 CSP 的 `frame-src` 仍涵蓋 Supabase）
- [ ] 3.5.6 行程總覽「旅途中」引用同一份資料顯示今天要用的文件
- [ ] 3.5.7 `document.spec.ts` 更新
- [ ] 3.5.8 demo 補上文件頁 `/demo/trip/documents`：用正式模板與 `DemoDataProvider` 的範例資料（票券、訂房確認）。理由：行程導覽固定五項，其中一項點了只跳登入提示等於斷線

### 3.6 成員與行程設定

範圍：`trip/members.html`（554）、`trip/create.html`（306）、`trip/invite.html`（156）、`member-management.js`（373，重載 2 處）、`ghost-member.js`（272，重載 3 處）、`demo/trip/members.html`

- [ ] 3.6.1 成員改成抽屜，從頁首頭像開啟；`…/members` 網址保留
- [ ] 3.6.2 成員列表：角色標記、還沒加入的受邀者、邀請連結（複製、有效期限）
- [ ] 3.6.3 角色變更、移除成員、離開行程：確認對話框、局部更新；只有 Owner 看得到管理動作
- [ ] 3.6.4 虛擬成員（ghost member）的新增、合併、刪除改成局部更新
- [ ] 3.6.5 建立與編輯行程改成抽屜；日期區間用 `wego-date-range`
- [ ] 3.6.6 行程設定加入「刪除行程」（既有 `DELETE /api/trips/{tripId}`）；只有 Owner 看得到；執行前要求確認，並說明無法復原
- [ ] 3.6.7 `trip/invite.html`（邀請落地頁）維持獨立頁面，改用新樣式；`InviteController` 的 flash 訊息改走通知出口
- [ ] 3.6.8 `@WebMvcTest`：Owner／Editor／Viewer 對每個管理動作的結果
- [ ] 3.6.9 `trip.spec.ts` 更新；新增刪除行程的案例
- [ ] 3.6.10 刪除 `demo/trip/members.html`

### 3.7 全站頁

範圍：`trip/list.html`（94）、`dashboard.html`（243）、`expense/global-overview.html`（171）、`document/global-overview.html`（372）、`profile/index.html`（174）、`profile/edit.html`（138）

- [ ] 3.7.1 行程清單：登機證卡片、進行中／即將出發／已結束分組、空狀態
- [ ] 3.7.2 刪除 `dashboard.html`（2.4.7 已轉向）
- [ ] 3.7.3 全站花費：跨行程的結餘摘要，每一列連到該行程的花費
- [ ] 3.7.4 全站文件：依行程分組
- [ ] 3.7.5 我的：個人資料、主題切換、登出；編輯改成抽屜
- [ ] 3.7.6 `profile.spec.ts`、`dark-mode.spec.ts`、`user-journey.spec.ts` 更新

### 3.8 助手

範圍：`fragments/chat-widget.html`（171）、`chat.js`（565）、`demo-chat.js`（335）、`demo/fragments/chat-widget.html`

- [ ] 3.8.1 面板改用共用的浮動層行為：鎖焦點、Esc、焦點返回
- [ ] 3.8.2 入口改放頁首右側（0.3.4 的決定），移除浮動按鈕；面板從頁首展開，手機為底部抽屜
- [ ] 3.8.3 等待回覆時顯示狀態並設 `aria-busy`；建議問題；錯誤與對話上限的提示
- [ ] 3.8.4 `chat.js` 與 `demo-chat.js` 合併成一個模組，差異只在端點
- [ ] 3.8.5 補 `openspec/specs/chat-ui` 的 delta spec
- [ ] 3.8.6 `chat.spec.ts` 更新
- [ ] 3.8.7 刪除 `demo/fragments/chat-widget.html`

### 3.9 首頁、登入、錯誤頁

範圍：`index.html`（76）、`login.html`（51）、`error/*.html`（4 個）、`landing-animation.js`（1,024）

- [ ] 3.9.1 首頁改用新設計語言；動畫改用 CSS 與 `motion.js`，移除對 anime.js 的依賴；只保留一個自動播放
- [ ] 3.9.2 登入頁；註明瀏覽器下限
- [ ] 3.9.3 403／404／500／通用錯誤頁：說明發生什麼事與下一步；不使用 Lottie
- [ ] 3.9.4 `auth.spec.ts`、`health.spec.ts` 更新

### 3.10 demo 收尾

- [ ] 3.10.1 刪除 `demo/fragments/cta-modal.html` 與 `demo.js` 的 `data-demo-cta` 邏輯，改由 3.0.2 的攔截器處理
- [ ] 3.10.2 `templates/demo/` 目錄已不存在
- [ ] 3.10.3 demo controller 只剩「提供範例資料並回傳正式模板」
- [ ] 3.10.4 demo 的 `@WebMvcTest` 全數通過；手動走一次未登入的 demo 流程

### 3.11 出口條件

- [ ] 3.11.1 `grep -rn "location.reload" src/main/resources/static/js` 沒有結果
- [ ] 3.11.2 `ls src/main/resources/templates/demo` 不存在
- [ ] 3.11.3 `grep -rnE "分帳|代辦" src/main/resources/templates` 沒有結果
- [ ] 3.11.4 9 個新增／編輯網址直接開啟都會打開抽屜：`/trips/create`、`/trips/{id}/edit`、`…/activities/new`、`…/activities/{id}/edit`、`…/expenses/create`、`…/expenses/{id}/edit`、`…/personal-expenses/create`、`…/personal-expenses/{id}/edit`、`…/documents/new`
- [ ] 3.11.5 a11y spec 改成會擋 CI，且沒有違規
- [ ] 3.11.6 `./mvnw test` 與 E2E 全數通過
- [ ] 3.11.7 E2E 的 `mobile-safari` 與 `webkit` project 跑完整流程通過：建立行程 → 排路線 → 記一筆 → 上傳文件 → 勾待辦 → 結算（實機驗證移到 5.4.1）

---

## 4. 體驗升級（各項獨立）

### 4.1 助手回覆串流

- [ ] 4.1.1 用 Context7 查 Gemini API 的串流回應與 Spring MVC 的串流輸出方式
- [ ] 4.1.2 `ChatService` 新增串流方法；既有的非串流端點保留為退路
- [ ] 4.1.3 前端收到多少顯示多少；移除假打字
- [ ] 4.1.4 中途失敗：保留已收到的內容並提示可重試
- [ ] 4.1.5 rate limit 與對話上限的行為不變；補單元測試
- [ ] 4.1.6 CSP 的 `connect-src` 確認
- [ ] 4.1.7 補 `openspec/specs/ai-chat` 與 `chat-ui` 的 delta spec

### 4.2 別人修改時即時更新

- [ ] 4.2.1 決定用 SSE 或 WebSocket（見 design.md 的 Open Questions 3）；寫 ADR
- [ ] 4.2.2 事件端點：以行程為單位訂閱；`PermissionChecker` 檢查成員身分
- [ ] 4.2.3 寫入成功後發出事件（路線、花費、待辦、文件、成員）
- [ ] 4.2.4 前端收到事件後局部更新；正在編輯中的抽屜不被覆蓋，改為提示「有人剛改過」
- [ ] 4.2.5 斷線重連與背景分頁的處理
- [ ] 4.2.6 Railway 上的連線逾時與同時連線數確認
- [ ] 4.2.7 E2E：兩個瀏覽器情境，一邊新增、另一邊看到

### 4.3 離線可讀

- [ ] 4.3.1 決定範圍（見 design.md 的 Open Questions 2）
- [ ] 4.3.2 service worker：快取版面、CSS、JS、最近開過的行程頁與文件
- [ ] 4.3.3 CSP 加上 `worker-src 'self'`
- [ ] 4.3.4 離線時頁面有明確標示；寫入動作停用並說明原因
- [ ] 4.3.5 登出時清除快取
- [ ] 4.3.6 版本更新時的快取汰換

### 4.4 桌機雙欄

- [ ] 4.4.1 ≥ 1024px：左側導覽直欄、清單、右側細節面板（抽屜改為側邊面板）
- [ ] 4.4.2 路線頁右側放地圖
- [ ] 4.4.3 1024、1280、1440px 各看一次

### 4.5 地圖

- [ ] 4.5.1 路線頁顯示當天的站點與路線（既有 Google Maps API key；沒有 key 時顯示示意圖與外部連結）
- [ ] 4.5.2 CSP 與載入時機：進入路線頁才載入
- [ ] 4.5.3 地圖上的站點與清單互相對應（點一邊、另一邊標示）
- [ ] 4.5.4 地圖不是唯一的資訊來源：清單本身就完整

---

## 5. 清理

### 5.1 移除套件與舊檔

- [ ] 5.1.1 `fragments/head.html`：移除 anime.js、flatpickr（CSS 與 2 支 JS）的 CDN 載入
- [ ] 5.1.2 確認沒有任何模板載入 Lottie、Chart.js、SortableJS 的 CDN：`grep -rn "unpkg.com\|cdn.jsdelivr.net" src/main/resources/templates` 沒有結果
- [ ] 5.1.3 刪除 `static/animations/`（`route-loading.json`、`Success.json`）
- [ ] 5.1.4 刪除 `theme-engine.js`、`app.js` 與其餘已被模組取代的舊 JS；`static/js/` 只剩打包輸出
- [ ] 5.1.5 `tokens.css` 移除舊色名對應；`input.css` 移除舊的組件類別（`.glass-card`、`.btn-cta`、`.bottom-nav`…）
- [ ] 5.1.6 `grep -rnE "primary-[0-9]|adventure-[0-9]|glass-card" src/main/resources` 沒有結果
- [ ] 5.1.7 記錄 CSS 與 JS 的大小與行數，和 1.1.3 比較，寫進 `CHANGELOG.md`

### 5.2 收緊 CSP

- [ ] 5.2.1 `SecurityConfig.java`：`script-src` 移除 `https://unpkg.com`、`https://cdn.jsdelivr.net`
- [ ] 5.2.2 `style-src` 移除 `https://cdn.jsdelivr.net`
- [ ] 5.2.3 `connect-src` 移除 `https://unpkg.com`、`https://lottie.host`、`https://cdn.jsdelivr.net`
- [ ] 5.2.4 評估移除 `script-src` 的 `'unsafe-inline'`（需要先確認沒有 inline script；做不到就記錄原因）
- [ ] 5.2.5 每個頁面走一次，console 沒有 CSP violation
- [ ] 5.2.6 補上或更新驗證 CSP 標頭的測試

### 5.3 文件定稿

- [ ] 5.3.1 `docs/ui-design-guide.md`：移除「過渡期」一節；元件清單與實作核對；版本升到 3.1
- [ ] 5.3.2 `docs/software-design-document.md`：ADR-004～007 的狀態改為已採納（或依實際結果修正）；前端架構圖更新
- [ ] 5.3.3 `docs/CONTRIB.md`：技術棧版本、前端建置流程、JS 模組的寫法、新增元件的步驟
- [ ] 5.3.4 `docs/testing-guide.md`：`data-testid` 規則、a11y 檢查、JS 單元測試、E2E 案例清單
- [ ] 5.3.5 `README.md`：功能特色與技術架構的描述、瀏覽器下限
- [ ] 5.3.6 `CLAUDE.md`：移除「重構期間」的規則，改成常態的 UI 開發規則
- [ ] 5.3.7 `openspec/config.yaml`：`context` 的技術棧與 Key Files 更新
- [ ] 5.3.8 `docs/quality-review-report.md`：前端一節重新評估，或註明已過期
- [ ] 5.3.9 三份文件（`ui-design-guide.md`、`CONTRIB.md`、`README.md`）對導覽的描述一致
- [ ] 5.3.10 `CHANGELOG.md` 寫入這次重構

### 5.4 使用者驗收（從 0.3 延後）

需要使用者本人操作。發現的問題修完才封存。

- [ ] 5.4.1 iOS Safari 實機走完整流程：建立行程 → 排路線 → 記一筆 → 上傳文件 → 勾待辦 → 結算。特別看抽屜拖曳、路線排序、安全區域、輸入框不自動放大
- [ ] 5.4.2 桌機 Safari 與 Firefox 各走一次：版面、換頁轉場、亮暗主題
- [ ] 5.4.3 用 VoiceOver 走一次：導覽、抽屜、排序播報、錯誤通知
- [ ] 5.4.4 上面三項發現的問題已修正，並補上對應的 E2E 或 a11y 案例

### 5.5 封存

- [ ] 5.5.1 把 `specs/` 的規格併入 `openspec/specs/`（三份新增，`demo-session` 為修改）
- [ ] 5.5.2 這份 change 移到 `openspec/changes/archive/`

### 5.6 出口條件

- [ ] 5.6.1 CSP 不再允許 `unpkg.com`、`cdn.jsdelivr.net`、`lottie.host`
- [ ] 5.6.2 `./mvnw test`、E2E、a11y 全數通過
- [ ] 5.6.3 文件與實作一致
- [ ] 5.6.4 5.4 的使用者驗收完成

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
