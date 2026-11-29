## Why

結算頁上「標記已付」記下來的，和畫面上寫的不是同一件事。

- 畫面上的一筆轉帳（「大輝付給美香 ¥34,370」）是所有人的帳互相抵銷之後的結果。
- 按下「標記已付」時，系統做的是把這兩個人之間每一筆花費的分攤打勾（`expense_splits.is_settled`）。系統裡沒有「付款」這種資料。

兩者對不上的時候：

1. **金額不同**。上面那筆 ¥34,370 裡，只有 ¥28,900 是大輝直接欠美香的，另外 ¥5,470 是大輝欠小明、經由美香轉付的。標記之後畫面變成「已付 ¥28,900，還有 ¥5,470 要付」，並附一句「剩下要付的重新算過了」。
2. **標不了**。兩個人之間沒有直接的花費時（美香欠小明、大輝欠美香，抵銷後是大輝付給小明），按了沒有任何分攤可以打勾，畫面只能說「沒辦法單獨標成已付」。這一筆永遠結不清。
3. **編輯花費會把已付的紀錄洗掉**。改一筆花費的金額會重建分攤，打過的勾就不見了。

使用者 2026-11-23 的決定：上線前修掉（`ui-refactor` 的 3.12.6）。

## What Changes

- **新增「付款紀錄」**：資料表 `payments`（行程、誰付、付給誰、金額、幣別、誰記的、時間）。**BREAKING（資料庫）**：正式環境要先建表，見 `payments.sql`。
- **結算的算法**：每個人的結餘＝花費的分攤算出來的欠款 − 付款紀錄；再做抵銷，得到要付的轉帳。`is_settled` 不再讀取。
- **「標記已付」照畫面上的金額記一筆付款**；「改回未付」刪掉那一筆。伺服器會確認這一筆還在目前的結算結果裡才記——別人剛改過花費、或同一筆剛被標過時，不記，回最新的結果並說明。
- **外幣花費的匯率在記帳當下固定**（存進已經有的 `expenses.exchange_rate`）。原因見下方。
- **舊資料在啟動時轉換一次**（可以重跑）：打過勾的分攤依兩個人合計成付款紀錄後取消打勾；沒有匯率的外幣花費補上當下的匯率。轉換前後每個人的結餘相同。
- 跟著改的：
  - 花費細節每一份的「已付清」標記拿掉（付了什麼看結算頁）
  - 合併虛擬成員時，付款紀錄跟著換人；有付款紀錄的虛擬成員不能移除
  - 刪除行程時付款紀錄一起刪
  - 統計的未結清金額改用同一個算法
  - **移除四個沒有頁面使用的 API**：`PUT /api/expense-splits/{id}/settle`、`/unsettle`、`PUT /api/trips/{id}/settlement/settle`、`/unsettle`。**BREAKING（API）**
  - `GET /api/trips/{id}/expenses` 等回應裡每一份分攤的 `isSettled`、`settledAt` 欄位移除。**BREAKING（API）**
- **順帶修掉的漏洞**：結算結果有一分鐘的快取，快取命中時原本會跳過「這個人能不能看這個行程」的檢查——知道行程 id 的登入使用者，在成員看過結算頁的一分鐘內可以從 `GET /api/trips/{id}/settlement` 讀到結算結果。現在每次都先檢查。

### 為什麼要固定匯率

現在外幣花費每次都用當天的匯率換算，所以結餘天天在變。以前這只是數字會跳；有了付款紀錄之後，它會讓一個「全部結清」的行程，隔天因為匯率變動又冒出幾塊錢要付。付款是固定的金額，欠款也必須是固定的金額，兩者才能相減。

這改變了使用者會看到的東西：**外幣花費換算成行程幣別的金額，從記帳那一刻起不再變動**。個人花費本來就是這樣（`personal_expenses.exchange_rate`）。

## Impact

- 程式：`entity/Payment`、`repository/PaymentRepository`、`domain/settlement/Balances`、`service/PaymentBackfill`（新增）；`SettlementService`、`SettlementWebController`、`SettlementViewHelper`、`ExpenseService`、`ExchangeRateService`、`GhostMemberService`、`TripService`、`StatisticsCacheDelegate`、`ExpenseAggregator`、`ExpenseApiController`、`ExpenseSplitRepository`、`expense/fragments.html`（修改）；`SettleUsersRequest`（刪除）
- 資料庫：新表 `payments`。`expense_splits.is_settled`、`settled_at` 留著不再使用（之後的 change 再移除）。專案沒有 Flyway，正式環境是 `ddl-auto: validate`：**部署前要先在 Supabase 執行 `payments.sql`**，否則應用程式啟動不了
- 規格：新增 `settlement`。`personal-expense` 的行為不變，但自動帶入的那幾筆（來自團隊花費的分攤）現在有固定匯率可以用
- 測試：`SettlementServiceTest` 重寫；`SettlementWebControllerTest`、`SettlementViewHelperTest`、`ExpenseAggregatorTest` 改寫；新增 `BalancesTest`、`PaymentRepositoryTest`、`PaymentBackfillTest`、`GhostMemberServicePaymentsTest`；`settlement.spec.ts` 的 004、005 改寫，新增 010
