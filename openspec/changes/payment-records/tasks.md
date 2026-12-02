## 1. 資料與算法

- [x] 1.1 `Payment` entity、`PaymentRepository`（依行程查詢、合併成員時換人、刪除行程時一起刪）
- [x] 1.2 `domain/settlement/Balances`：結餘＝分攤 − 付款，純函式；`BalancesTest`
- [x] 1.3 `SettlementService` 改用 `Balances`，不再讀 `is_settled`；`recordPayment`（鎖住行程、確認這一筆還在）、`removePayment`、`getPayments`
- [x] 1.4 `calculateSettlement` 的權限檢查移到快取之前；清快取在交易提交後再清一次
- [x] 1.5 移除 `markAsSettled`、`markAsUnsettled`、`settleAllBetweenUsers`、`unsettleAllBetweenUsers`、`getPaidBetweenMembers`、`getUserBalance`，以及 `ExpenseSplitRepository` 裡只給它們用的查詢
- [x] 1.6 `PaymentRepositoryTest`（真的資料庫）、`SettlementServiceTest` 重寫（用真的 `DebtSimplifier`）

## 2. 匯率

- [x] 2.1 `ExchangeRateService#rateToFix`：查不到回 null、不丟例外
- [x] 2.2 `ExpenseService`：建立時固定匯率；改幣別時重取；只改金額不動
- [x] 2.3 `Expense#atFixedRate`；`SettlementService`、`StatisticsCacheDelegate` 換算時先用固定的匯率
- [x] 2.4 測試：`ExpenseServiceTest`（建立、改幣別、改金額、查不到）、`ExchangeRateServiceTest`、`ExpenseTest`、`SettlementServiceTest`（固定匯率時不查詢）

## 3. 畫面

- [x] 3.1 `SettlementWebController`：`/settle` 多收 `amount`，`/unsettle` 收付款的 id；`NOTHING_MARKED`、`WORKED_OUT_AGAIN` 與前後比對拿掉，換成「這一筆已經不在要付的清單裡」
- [x] 3.2 `SettlementViewHelper`：要付的帶原始金額、已付的帶付款 id；已付的用記下時的幣別顯示
- [x] 3.3 `expense/fragments.html`：兩個表單的隱藏欄位；花費細節每一份的「已付清」標記拿掉
- [x] 3.4 `SettlementWebControllerTest`、`SettlementViewHelperTest`、`ExpenseWebControllerTest`、`ExpenseViewHelperTest` 改寫

## 4. 跟著改的

- [x] 4.1 `GhostMemberService`：合併時付款紀錄換人、自己付給自己的刪掉；有付款紀錄的不能移除（`GhostMemberServicePaymentsTest`）
- [x] 4.2 `TripService#deleteTrip` 刪付款紀錄
- [x] 4.3 `ExpenseAggregator#aggregateByMember` 的未結清金額改用 `Balances`；`StatisticsCacheDelegate` 傳入付款
- [x] 4.4 移除四個結算 API 與 `SettleUsersRequest`；`ExpenseSplitResponse` 拿掉 `isSettled`、`settledAt`
- [x] 4.5 `ExpenseSplit#markAsSettled` 移除；欄位留著（`markAsUnsettled` 給轉換用）

## 5. 舊資料

- [x] 5.1 `PaymentBackfill`（`ApplicationRunner`）：補匯率 → 打勾的分攤轉成付款 → 取消打勾；一個行程一個交易；可以重跑；失敗不擋啟動；`wego.payments.backfill=false` 可關
- [x] 5.2 `PaymentBackfillTest`（真的資料庫）：前後結餘相等、互相抵銷、付款人自己的那一份、外幣、查不到匯率時等下一次、重跑、啟動時失敗
- [x] 5.3 `payments.sql`：用 Hibernate 的 PostgreSQL 方言產生，確認和 `validate` 檢查的一致。做法：一支暫時的測試，用 `MetadataSources` 掃 `com.wego.entity`、設定 `hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect`、`hibernate.boot.allow_jdbc_metadata_access=false`、`jakarta.persistence.schema-generation.scripts.action=create` 與輸出檔，呼叫 `SchemaManagementToolCoordinator.process(...)`；產生的 `create table payments` 與索引原樣放進 `payments.sql`（只加了 `if not exists`），測試用完刪掉

## 6. E2E 與文件

- [x] 6.1 `settlement.spec.ts`：004（抵銷出來的也能標、重新整理後還在、改回未付）、005（記下的金額等於畫面上的金額）改寫；新增 010（頁面過期時不記錄）
- [x] 6.2 `docs/RUNBOOK.md`：上線前建表的步驟；更正「用 `ddl-auto: update` 自動執行」的說明；轉換的 log 與確認方式
- [x] 6.3 `docs/software-design-document.md`（資料模型、結算的算法）、`docs/CONTRIB.md`、`CHANGELOG.md`、`CLAUDE.md`
- [x] 6.4 `ui-refactor/tasks.md` 3.12.6 打勾、附錄補上「行程改幣別之後固定的匯率」與「移除 `is_settled` 欄位」

## 7. 上線（要使用者做）

- [ ] 7.1 備份資料庫
- [x] 7.2 在 Supabase 執行 `payments.sql` — 2026-12-02 執行（migration `create_payments_table`），欄位、索引和 `Payment` 對過；這張表開了 RLS、沒有 policy（應用程式用擁有者連線，不受影響）。當時 `payments` 0 筆、打勾的分攤 18 筆，第一次啟動會轉換它們，所以 7.1 的備份要在部署之前做
- [ ] 7.3 部署後看 log 的 `Payment backfill:` 那一行；找一個標過已付的行程確認結算頁
