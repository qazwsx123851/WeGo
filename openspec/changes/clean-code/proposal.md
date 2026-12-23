## Why

2026-12-23 用《Clean Code》（Robert C. Martin）的規則把整個專案掃過一次：腳本量了 `src/main/java` 的 265 個檔、1,234 個方法（長度、參數、巢狀、注入的依賴、套件之間的 import、重複區塊），再分三路讀 HTTP 層、服務與領域層、測試與前端。

結論是架構本身是對的（分層方向只有 6 處不尋常的 import、外部服務都有介面與 mock、方法長度的中位數是 8 行），問題集中在四個地方：

1. **同一條規則寫在好幾處，而且已經寫得不一樣**（書的 G5）。換算成行程貨幣有三份、交通的跳過規則三份、斷路器三份、清快取三份、自訂分攤驗證兩份。掃描時找到的缺陷多半是這樣來的。
2. **Web controller 的開場白重複**：57 個 handler 用同一段「取使用者、載入行程、檢查權限」開頭，而 `loadTrip` 把任何例外都變成「找不到行程」。
3. **少數 service 有好幾個改動的理由**：`TripService` 注入 16 個依賴，其中 8 個 repository 只有 `deleteTrip` 用。
4. **套件名稱沒說出角色**：`service/` 有 45 個檔，其中 13 個是畫面用的 ViewHelper，另有事件、demo 資料、一次性的資料搬移。

使用者 2026-12-23 的決定：照整理出來的順序全部做完；方法契約保留 `pre`／`post`，拿掉 `calledBy` 與 `calls`（最容易過期、IDE 查得到）。

## What Changes

順序照書第 14–16 章的做法：先有測試，再小步改，每一步測試都要過。

- **規則**：`CLAUDE.md` 的方法契約只寫 `pre`／`post`（以及 `throws`、`invariant`）；現有的 `calls`、`calledBy` 行全部刪掉。
- **缺陷**：掃描時順帶找到的錯，各補一個會失敗的測試再修（`tasks.md` 第 1 節）。
- **測試支援**：共用的測試資料與 web 測試的輔助方法收進一個套件。
- **一條規則只寫一次**：行程貨幣換算、分攤金額（`SplitCalculator`）、交通「算一段」、`CircuitBreaker`、清快取、`requireView`／`requireEdit`、外部服務錯誤的原因（enum）、429 回應。
- **HTTP 層**：`openTrip` 取代 57 個 handler 的開場白、「不能編輯」統一成一種回答、基底類別的「存好了」與「抽屜或整頁」、流程搬進 service。
- **拆類別**：`TripService`（刪除、封面圖）、`ExpenseService`、`ChatService`、`DocumentService`、`GoogleMapsClientImpl`；刪掉沒人呼叫的程式。
- **套件**：`view/`、`events/`、`demo/`、`migration/`，web 層的 filter 與例外處理放一起；兩個改名；一個檢查套件依賴方向的測試。
- **前端與 E2E**：頁面自己送寫入的共用函式、`assistant.js` 分檔、抽屜表單的按鈕列、E2E 的共用 helper。

## Impact

- 資料表**不變**；沒有任何一項需要改 schema。
- 行為會變的只有缺陷那一節（每項在 `tasks.md` 寫明前後差別）與「不能編輯」的回答統一。其餘是搬動與收攏，行為不變。
- 不做的事：不改成依功能分套件、不做泛用的 CRUD 基底 controller、不合併 `Expense` 與 `PersonalExpense`、不追「每個方法 20 行」。不動 `Balances`、`DebtSimplifier`、`RouteOptimizer`、`TripPhase`、`ParticipantResolver`、`ActivityService`、`SettlementService` 的主體、`SecurityConfig#securityFilterChain`、JS 的 `*-core` 拆法與三個自訂元素。
- 分支 `refactor/clean-code`（接在 `chore/prompt-audit` 之後），不 push；push 到 `main` 就是上線，由使用者決定。
