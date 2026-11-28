## ADDED Requirements

### Requirement: 回覆串流端點

系統 SHALL 提供 `POST /api/trips/{tripId}/chat/stream` 與 `POST /api/demo/chat/stream`，請求內容與一次回覆的端點相同，回應是 `text/event-stream`：模型寫出多少就送多少。事件有三種：`delta`（`{"text":"…"}`，下一段文字）、`done`（`{"reply":"…","sources":[…]}`，完整的回覆，串流結束）、`error`（`{"status":504}` 或 `503`，模型沒有寫完，串流結束）。一次回覆的端點 MUST 保留。

所有會拒絕問題的檢查（功能關閉、輸入驗證、是不是成員、頻率限制、同時串流的數量）MUST 在串流開始之前完成，結果是和一次回覆的端點相同的 JSON 錯誤與狀態碼。串流開始之後狀態碼是 200，失敗只用 `error` 事件表示；`error` 事件 MUST NOT 帶底層的錯誤訊息。

#### Scenario: 串流一段回覆

- **WHEN** 成員對串流端點送出問題，模型分三段寫出回覆
- **THEN** 回應是 `text/event-stream`，依序是三個 `delta` 事件與一個 `done` 事件
- **AND** `done` 的 `reply` 等於三段文字接起來，`sources` 是這次搜尋的來源（沒有搜尋時是 `null`）

#### Scenario: 模型寫到一半失敗

- **WHEN** 模型送出一段之後逾時
- **THEN** 已經送出的 `delta` 之後是一個 `error` 事件，`status` 是 504，串流結束

#### Scenario: 串流開始前被拒絕

- **WHEN** 不是行程成員的使用者、或超過頻率限制的使用者對串流端點送出問題
- **THEN** 回應是 403 或 429 的 JSON 錯誤，不是串流

#### Scenario: 功能關閉

- **WHEN** `wego.features.assistant-streaming` 是 `false`
- **THEN** 兩個串流端點都回 404，一次回覆的端點照常運作

### Requirement: 同時串流的數量有上限

系統 SHALL 限制同時進行的串流數量（8 個），範例行程 MUST 另有較小的上限（3 個），讓訪客不能佔滿會員的名額。超過上限的問題 MUST 立刻被拒絕（503，和助手無法回答時相同），不排隊。

#### Scenario: 名額用完

- **WHEN** 已經有 8 個回覆正在串流，又來一個問題
- **THEN** 回應是 503 的 JSON 錯誤
- **AND** 這個問題若是範例行程的，不計入那個訪客的問題數量

### Requirement: 聽的人離開不算模型失敗

串流期間瀏覽器關閉連線時，系統 SHALL 停止讀取模型的回覆並釋放連線。這種情況 MUST NOT 計入 Gemini 的斷路器（連續失敗達門檻會暫停所有人的助手）。範例行程的問題：已經送出過內容的算用掉；一個字都還沒送出的歸還。

#### Scenario: 多人中途關掉面板

- **WHEN** 連續五個使用者在回覆寫到一半時關掉頁面
- **THEN** 斷路器維持關閉，下一個問題照常得到回覆

#### Scenario: 訪客看到一半離開

- **WHEN** 範例行程的訪客在回覆顯示一部分之後離開
- **THEN** 這一題計入他的問題數量

## MODIFIED Requirements

### Requirement: Gemini API 整合

系統 SHALL 透過 `GeminiClient` 介面呼叫 Gemini API，支援 Impl 和 Mock 兩種實作切換。失敗時 MUST 回報錯誤狀態（503，逾時 504），不把錯誤包裝成回覆，也不洩漏技術細節。介面 SHALL 提供「一次取得完整回覆」與「邊寫邊取得」兩種方式；後者在介面上有預設實作（取得完整回覆後一次交出），沒有串流能力的實作不必另外寫。`GeminiClientImpl` 呼叫 `:streamGenerateContent?alt=sse`，讀取逾時（30 秒）以兩段之間的間隔計算；`MockGeminiClient` 把模擬的回覆分成幾段、段與段之間稍停。回覆的長度上限（5000 字）與搜尋來源的擷取，兩種方式 MUST 相同。

#### Scenario: 使用真實 Gemini API

- **WHEN** 設定 `wego.external-api.gemini.enabled=true` 且提供有效 API Key
- **THEN** 系統使用 `GeminiClientImpl` 透過 RestTemplate 呼叫 Gemini API

#### Scenario: 使用 Mock（預設）

- **WHEN** 設定 `wego.external-api.gemini.enabled=false`（預設值）
- **THEN** 系統使用 `MockGeminiClient` 回傳模擬的旅遊建議回覆；串流時分段送出

#### Scenario: Gemini API 呼叫失敗

- **WHEN** Gemini API 回傳錯誤或逾時
- **THEN** 一次回覆的端點回 503（逾時 504）；串流端點在串流開始前回同樣的狀態，開始後送 `error` 事件
- **AND** 回應不帶底層的錯誤訊息

#### Scenario: 斷路器

- **WHEN** 連續失敗達到門檻
- **THEN** 冷卻時間內兩種方式的呼叫都直接失敗，不呼叫 Gemini
