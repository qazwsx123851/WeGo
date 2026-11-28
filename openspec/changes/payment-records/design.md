## Context

- 結算現在由兩樣東西算出來：`expenses`（誰付了多少）與 `expense_splits`（每個人該出多少，`is_settled` 表示這一份付清了）。`SettlementService` 只加總沒打勾的分攤，再交給 `DebtSimplifier` 抵銷。
- 專案沒有 migration 工具。正式環境 `ddl-auto: validate`，本機與測試是自動建表。
- 外幣花費的 `exchange_rate` 欄位已經存在，團隊花費從來沒有填。

## Goals / Non-Goals

**Goals**
- 畫面上寫多少，按「標記已付」就記多少
- 任何一筆畫面上的轉帳都標得了，包含抵銷出來的
- 結清的行程保持結清
- 既有的行程升級之後，每個人的結餘不變

**Non-Goals**
- 部分付款（付一半）、自訂金額的付款、付款的備註或憑證
- 多人行程的「誰付給誰」讓使用者自己調整
- 移除 `is_settled` 欄位（要另一次 schema 變更，這次不做）
- 引入 Flyway

## Decisions

### 1. 付款是一筆獨立的紀錄，結餘＝分攤 − 付款

`balance(p) = Σ 別人欠 p 的分攤 − Σ p 欠別人的分攤 + Σ p 付出去的 − Σ p 收到的`

算法放在 `domain/settlement/Balances`（純函式），結算頁、統計、總覽都用它。之後的抵銷（`DebtSimplifier`）不變。

**為什麼不是「把分攤拆開來打勾」**：一筆轉帳可能橫跨好幾個人的帳（A 付給 C，其實是 A 欠 B、B 欠 C），要對應回分攤就得拆金額、建立「這一份的這一部分付了」的紀錄，而且編輯花費會重建分攤。付款和花費是兩件事，分開記最簡單。

**後果**：付款之後又刪掉花費，付多了的錢會以反方向的轉帳出現（「小明付給美香 ¥40」）。這是對的——錢確實要還。

### 2. 只能記「目前結算結果裡的那一筆」

表單送 `from`、`to`、`amount`。`SettlementService#recordPayment` 在交易裡鎖住行程那一列（`TripRepository#findByIdForUpdate`）、重新算一次結算、確認有一筆 from → to、金額相同的轉帳，才寫入。不在就回 `false`，頁面顯示「這一筆已經不在要付的清單裡」加最新的結果。

- **為什麼要驗證**：頁面可能是舊的（別人剛加了一筆花費）。照舊金額記下去，會留下一筆零頭或反方向的帳，使用者不會知道為什麼。
- **為什麼要鎖**：兩個人同時按同一筆，沒有鎖就會記兩次。鎖行程那一列最簡單，結算頁的寫入頻率很低。
- **為什麼不讓使用者輸入金額**：這次要修的是「記下來的和畫面不同」。自訂金額是另一個功能。

「改回未付」送付款紀錄的 id，刪掉那一筆。已經不在的 id 不算錯誤（另一個分頁按過了）。

### 3. 外幣花費的匯率在記帳時固定

`ExpenseService#createExpense` 在花費的幣別和行程不同時，把當下的匯率存進 `expenses.exchange_rate`（`ExchangeRateService#rateToFix`）。改幣別時重新取；只改金額不動匯率。之後換算一律用這個匯率（`Expense#atFixedRate`）；沒有的（當時查不到）才用當天的，結算頁照舊顯示「有外幣現在查不到匯率」。

- 匯率存 6 位小數（欄位既有的精度，個人花費也是）。小於 0.0001 的匯率（例如越南盾對美元）既有的程式就不接受，照舊走「查不到」的路。
- **行程的幣別之後被改掉**（目前只有 API 能改）：固定的匯率是對舊幣別的，會算錯。這次不處理，記在 `ui-refactor/tasks.md` 的附錄。付款紀錄自己帶幣別，幣別和行程不同時用當天匯率換算。

### 4. 舊資料在啟動時轉換（`PaymentBackfill`）

`ApplicationRunner`，每次啟動都跑，已經轉換過的不會再動：

1. 沒有匯率的外幣花費 → 補上當下的匯率
2. 還有打勾分攤的行程，一個行程一個交易：每兩個人之間，A 替 B 打勾的 − B 替 A 打勾的 → 一筆付款（剛好抵銷的不產生）；然後把勾全部取消

**結餘不變的理由**：轉換前只算沒打勾的分攤。轉換後算全部分攤、減掉付款；每一份打過勾的分攤（d 欠 p 金額 a）在「全部分攤」裡讓 d −a、p +a，在付款裡讓 d +a、p −a，剛好抵銷。`PaymentBackfillTest` 用真的資料庫比對前後的結餘。

- **行程有外幣花費、當下又查不到匯率**：整個行程這次不轉換，下次啟動再試。在那之前，那個行程打過勾的帳會顯示成還沒付（因為 `is_settled` 已經不讀了）。寧可這樣，也不要用 1:1 的金額記成付款。
- **失敗不擋啟動**：記錄錯誤、下次再跑。可以用 `wego.payments.backfill=false` 關掉。
- **為什麼不是 SQL 腳本**：要換算匯率、要抵銷，而且專案沒有跑 migration 的機制。寫成程式可以測試、可以重跑。
- 轉換出來的付款 `recorded_by` 是空的，時間用那些分攤打勾的時間。

### 5. 資料表

```sql
create table payments (
    id uuid not null,
    amount numeric(12,2) not null,
    created_at timestamp(6) with time zone not null,
    currency varchar(3) not null,
    payee_id uuid not null,
    payer_id uuid not null,
    recorded_by uuid,
    trip_id uuid not null,
    primary key (id)
);
create index idx_payment_trip_id on payments (trip_id);
```

這是 Hibernate 用 PostgreSQL 方言從 `Payment` 產生的語法（`validate` 檢查的就是這個）。沒有外鍵，和專案其他資料表一致（`payer_id`、`payee_id` 可能是成員，也可能是虛擬成員，和 `expenses.paid_by` 一樣）。

### 6. 快取與權限

`calculateSettlement` 原本用 `@Cacheable`，快取命中時整個方法（包含權限檢查）都不會執行。改成方法裡先檢查權限、再自己讀寫快取。

清快取改成「現在清一次、交易提交之後再清一次」：只在交易裡清的話，別人在提交之前讀到舊資料並放回快取，按下「標記已付」的人下一個畫面會看到那筆還沒付。

## Risks / Trade-offs

| 風險 | 對策 |
|------|------|
| 沒建表就部署，應用程式啟動不了 | `payments.sql`、RUNBOOK 的上線步驟、最後回報都寫明「先建表」。建表是加法，先建好不影響舊版本 |
| 轉換把帳算錯 | 轉換前後結餘相等有測試；一個行程一個交易；`is_settled` 的資料沒有刪，欄位還在（勾會被取消，但付款紀錄記下了合計）。上線前先備份 |
| 上線那一刻的匯率被固定在舊的外幣花費上 | 舊花費本來每天用當天匯率，沒有「正確的」歷史匯率可用。上線當天的匯率就是使用者上線前最後看到的數字 |
| 抵銷的結果在標記之後重新排列（不是單純少一筆） | 貪婪演算法在結餘變動後可能換一種配對。總額不變、筆數不會變多；E2E-SETTLE-005 檢查常見的情況維持原樣 |
| 鎖住行程那一列 | 只有記付款時鎖，交易很短 |

## Migration Plan

1. 備份資料庫
2. 在 Supabase 執行 `payments.sql`（可以重複執行）
3. 部署。啟動時 `PaymentBackfill` 自動轉換，log 會有一行 `Payment backfill: N rates fixed, N trips converted into N payments, N trips left for later`
4. 確認：找一個之前標過「已付」的行程，結算頁「已經付清的」有對應的紀錄，「要付的」和上線前一樣

**退回**：舊版本不認得 `payments`，但 `validate` 不在意多出來的表，所以退版可以啟動。退版之後，轉換時被取消的勾不會回來，那些帳會顯示成未付——要退版就從備份還原 `expense_splits`。
