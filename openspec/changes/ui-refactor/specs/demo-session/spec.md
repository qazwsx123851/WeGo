## ADDED Requirements

### Requirement: demo 與正式版使用同一份模板

系統 SHALL 讓 demo 路徑渲染與正式版相同的模板（model 帶 `isDemo=true`）；`src/main/resources/templates/demo` 目錄 MUST 不存在。

#### Scenario: 沒有複本

- **WHEN** 檢查 `src/main/resources/templates/demo`
- **THEN** 該目錄不存在

#### Scenario: demo 頁面有範例標示

- **WHEN** 訪客瀏覽任何 `/demo/trip/**` 頁面
- **THEN** 頁面顯示「這是範例行程」的提示與註冊入口

### Requirement: Demo Documents — 列表

系統 SHALL 在 `GET /demo/trip/documents` 提供 demo 文件頁，使用正式的文件模板與 `DemoDataProvider` 的範例資料。

#### Scenario: 瀏覽 demo 文件

- **WHEN** 訪客瀏覽 `GET /demo/trip/documents`
- **THEN** 系統回應 200，顯示依站點分組的範例文件
- **AND** 上傳與刪除動作觸發登入提示，不送出請求

## MODIFIED Requirements

### Requirement: Demo 進入點 — Trip Overview

系統 SHALL 在 `GET /demo/trip` 提供無需登入即可瀏覽的 demo 行程總覽頁，渲染正式的 `trip/view.html`，資料來自 `DemoDataProvider`。

#### Scenario: 未登入使用者進入 demo 行程總覽

- **WHEN** 未登入使用者瀏覽 `GET /demo/trip`
- **THEN** 系統回應 200，渲染與正式行程總覽相同的模板
- **AND** 總覽顯示「旅途中」的內容（demo 行程的日期相對於今天產生）

#### Scenario: 已登入使用者瀏覽 demo

- **WHEN** 已登入使用者瀏覽 `GET /demo/trip`
- **THEN** 系統回應 200，渲染同樣的 demo 內容（不重新導向到正式行程）

### Requirement: Demo Activities — 列表與詳情

系統 SHALL 提供 demo 路線頁與單一站點的細節，渲染正式的路線模板。

#### Scenario: 瀏覽 demo activities 列表

- **WHEN** 使用者瀏覽 `GET /demo/trip/activities`
- **THEN** 系統回應 200，顯示 demo 行程每天的路線
- **AND** 不顯示排序把手（訪客視同 Viewer）

#### Scenario: 瀏覽 demo activity 詳情

- **WHEN** 使用者瀏覽 `GET /demo/trip/activities/{activityId}`，且 `activityId` 為 `DemoDataProvider` 提供的有效 UUID
- **THEN** 系統回應 200，顯示路線頁並打開該站點的細節抽屜

#### Scenario: Activity ID 不存在

- **WHEN** 使用者瀏覽 `GET /demo/trip/activities/{activityId}`，且 `activityId` 不存在於 `DemoDataProvider`
- **THEN** 系統回應 404 並渲染錯誤頁

### Requirement: Demo Expenses — 列表、詳情與個人記帳

系統 SHALL 提供 demo 花費頁（團隊與個人）與單筆花費的細節，渲染正式的花費模板。

#### Scenario: 瀏覽 demo expenses 列表

- **WHEN** 使用者瀏覽 `GET /demo/trip/expenses`
- **THEN** 系統回應 200，顯示摘要卡與依日期分組的團隊花費

#### Scenario: 瀏覽 demo expense 詳情

- **WHEN** 使用者瀏覽 `GET /demo/trip/expenses/{expenseId}`，且 `expenseId` 為 `DemoDataProvider` 提供的有效 UUID
- **THEN** 系統回應 200，顯示花費頁並打開該筆花費的細節抽屜

#### Scenario: 瀏覽 demo 個人記帳

- **WHEN** 使用者瀏覽 `GET /demo/trip/personal-expenses`
- **THEN** 系統回應 200，顯示花費頁並切到「個人」，包含預算狀態、分類佔比與每日趨勢（伺服器輸出的 SVG）

### Requirement: Demo Todos — 列表

系統 SHALL 在 `GET /demo/trip/todos` 提供 demo 待辦頁，渲染正式的 `todo/list.html`。

#### Scenario: 瀏覽 demo todos 列表

- **WHEN** 使用者瀏覽 `GET /demo/trip/todos`
- **THEN** 系統回應 200，顯示進度與 demo 行程的所有待辦
- **AND** 勾選待辦觸發登入提示，畫面上的狀態不變

### Requirement: Demo Members — 列表

系統 SHALL 在 `GET /demo/trip/members` 顯示 demo 行程的成員，使用正式的成員抽屜。

#### Scenario: 瀏覽 demo 成員列表

- **WHEN** 使用者瀏覽 `GET /demo/trip/members`
- **THEN** 系統回應 200，顯示行程總覽並打開成員抽屜，列出所有成員與角色
- **AND** 不顯示邀請連結與管理動作

### Requirement: 行程導覽支援 Demo 模式

行程導覽片段 SHALL 接受 `isDemo` 參數；為 `true` 時，五個項目的連結指向 `/demo/trip/...`，為 `false` 時指向 `/trips/{tripId}/...`。

#### Scenario: Demo 模式下的導覽連結

- **WHEN** 版面片段以 `isDemo=true` 掛上行程導覽
- **THEN** 「總覽」指向 `/demo/trip`、「路線」指向 `/demo/trip/activities`、「花費」指向 `/demo/trip/expenses`、「文件」指向 `/demo/trip/documents`、「待辦」指向 `/demo/trip/todos`
- **AND** 目前項目帶有 `aria-current="page"`

#### Scenario: 正式模式下的導覽連結

- **WHEN** 版面片段以 `isDemo=false` 掛上行程導覽
- **THEN** 所有項目指向 `/trips/{tripId}/...`

#### Scenario: SpEL 安全性

- **WHEN** 片段渲染時 `tripId` 為 null
- **THEN** 片段不拋出 `EL1007E`、`EL1059E` 錯誤

### Requirement: Demo 寫入動作攔截

demo 的寫入動作 SHALL 由伺服器端的攔截器統一攔下：`/demo/**` 的非 GET 請求一律不寫入資料，並回應登入提示。模板 MUST NOT 依賴逐一標記的 `data-demo-cta` 屬性。

#### Scenario: 點擊 demo 頁面上的「加一站」

- **WHEN** 訪客在 `GET /demo/trip/activities` 點擊「加一站」
- **THEN** 顯示登入提示與註冊入口，不開啟表單、不送出請求

#### Scenario: 直接送出寫入請求

- **WHEN** 任何非 GET 請求送到 `/demo/**`
- **THEN** 系統不寫入資料，回應登入提示

#### Scenario: Demo 頁面不提供寫入路由

- **WHEN** 使用者直接瀏覽 `GET /demo/trip/activities/new` 或 `GET /demo/trip/activities/{id}/edit`
- **THEN** 系統回應 404

### Requirement: 範例行程的助手

demo 的每一頁 SHALL 和正式的行程頁一樣，由版面掛上 `fragments/assistant :: assistant`，入口在頁首右側；系統 MUST NOT 另有一份 demo 專用的助手模板或腳本。問題送到 `POST /api/demo/chat`，由 `ChatService.demoChat()` 處理（每個 HTTP session 3 個問題），不需要登入。

#### Scenario: 在範例行程打開助手

- **WHEN** 訪客在任一 demo 頁面按頁首的助手按鈕
- **THEN** 面板打開，寫出可以問幾個問題、還剩幾個
- **AND** 沒有「查最新資訊」的開關

#### Scenario: 問題問完了

- **WHEN** 訪客在同一個 session 已經得到 3 個回覆
- **THEN** 輸入的地方換成問完了的說明與「登入」的入口，對話仍然可以讀
- **AND** 第 4 個請求若仍然送到伺服器，回應 429

## RENAMED Requirements

- FROM: `### Requirement: Pill-bar 導航支援 Demo 模式`
- TO: `### Requirement: 行程導覽支援 Demo 模式`
- FROM: `### Requirement: AI 聊天 Widget 維持運作`
- TO: `### Requirement: 範例行程的助手`
