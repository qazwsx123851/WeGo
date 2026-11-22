## ADDED Requirements

### Requirement: 助手面板是共用的抽屜

助手的面板 SHALL 使用共用的抽屜元件（`<wego-sheet>`）：1024px 以下從底部滑出，1024px 以上是右側面板。面板打開時焦點 MUST 鎖在面板內，按 Esc 或關閉鈕關閉後焦點回到打開它的按鈕。系統 MUST NOT 另外實作一套浮動層行為。

#### Scenario: 打開面板

- **WHEN** 使用者按頁首的助手按鈕
- **THEN** 面板打開，標題是「旅遊助手」，焦點在輸入框
- **AND** 按鈕的 `aria-expanded` 是 `true`

#### Scenario: 用鍵盤關閉

- **WHEN** 面板開著時使用者按 Esc
- **THEN** 面板關閉，焦點回到頁首的助手按鈕，`aria-expanded` 是 `false`

#### Scenario: 關掉再打開

- **WHEN** 使用者關閉面板後在同一頁再打開
- **THEN** 之前的對話與還沒送出的文字都還在

### Requirement: 建議問題

對話還沒開始時，面板 SHALL 顯示幾個可以直接問的問題；按下其中一個等於送出那個問題。第一個問題送出後建議問題 MUST 不再顯示。

#### Scenario: 按建議問題

- **WHEN** 使用者按「附近有什麼好吃的？」
- **THEN** 這個問題出現在對話裡並送出，建議問題消失

### Requirement: 回覆失敗時說明並可以再問

問題沒有得到回覆時，系統 SHALL 在對話裡用自己的文字說明發生了什麼事；伺服器回傳的訊息 MUST NOT 直接顯示。再問一次可能有用的情況（逾時、連不上、太頻繁、伺服器錯誤）MUST 提供「再問一次」，它重送同一個問題、不重複顯示問題。

#### Scenario: 伺服器錯誤

- **WHEN** 助手的端點回 500
- **THEN** 對話裡顯示「助手現在沒辦法回答，等一下再試。」與「再問一次」
- **AND** 輸入框可以繼續使用

#### Scenario: 再問一次

- **WHEN** 使用者按「再問一次」
- **THEN** 同一個問題重新送出，錯誤訊息消失，對話裡的問題仍然只有一則

#### Scenario: 不是成員

- **WHEN** 端點回 403
- **THEN** 對話裡說明使用者不在這個行程裡，不提供「再問一次」

### Requirement: 範例行程的問題數量

範例行程的助手 SHALL 寫出可以問幾個問題、還剩幾個；問完之後輸入框停用，並顯示登入的入口。數量以伺服器為準：端點回 429 時，面板 MUST 直接進入問完的狀態。

#### Scenario: 還有問題可以問

- **WHEN** 訪客在範例行程打開助手，已經問過 1 個問題
- **THEN** 面板顯示「範例行程可以問 3 個問題，還剩 2 個。」

#### Scenario: 問完了

- **WHEN** 訪客得到第 3 個回覆
- **THEN** 面板顯示問完了的說明與「登入」，輸入框停用，對話仍然可以讀

### Requirement: 回覆一律當成文字

助手的回覆與使用者的問題 SHALL 以文字節點放進頁面，MUST NOT 當成 HTML 解析。回覆裡的標題、清單、粗體（Markdown 的一小部分）可以顯示成結構；來源連結只接受 `http` 與 `https`。

#### Scenario: 回覆裡有標籤

- **WHEN** 回覆的內容是 `<img src=x onerror=…>`
- **THEN** 對話裡顯示這串文字，頁面上沒有多出圖片或腳本

## MODIFIED Requirements

### Requirement: 助手入口

系統 SHALL 在行程的每一頁（`/trips/{tripId}/**` 與 `/demo/trip/**`）的頁首右側提供助手的入口，位置在每一頁都相同。系統 MUST NOT 使用浮在內容上的按鈕。沒有 JavaScript 時入口不顯示。

#### Scenario: 行程的頁面有入口

- **WHEN** 使用者進入行程的任何一頁（總覽、路線、花費、結算、文件、待辦）
- **THEN** 頁首右側有一個名稱是「旅遊助手」的按鈕

#### Scenario: 其他頁面沒有入口

- **WHEN** 使用者在行程清單、全站花費、全站文件、我的
- **THEN** 頁面上沒有助手的入口，也沒有助手的面板

### Requirement: 聊天視窗互動

系統 SHALL 在助手面板裡讓使用者輸入問題並顯示回覆。

#### Scenario: 發送問題

- **WHEN** 使用者輸入文字並按 Enter 或送出按鈕
- **THEN** 問題顯示在對話裡，輸入框清空，系統開始處理

#### Scenario: 換行與輸入法

- **WHEN** 使用者按 Shift+Enter，或按 Enter 結束輸入法的選字
- **THEN** 問題不送出

#### Scenario: 等待時又送一次

- **WHEN** 前一個問題還沒得到回覆，使用者再按 Enter
- **THEN** 第二個問題不送出，輸入框裡的文字保留

### Requirement: 等待與回覆

等待回覆時，對話區域 SHALL 設 `aria-busy="true"` 並顯示等待中的訊息；收到回覆後 `aria-busy` 回到 `false`，回覆一次完整顯示。系統 MUST NOT 逐字顯示回覆。

#### Scenario: 等待回覆

- **WHEN** 使用者送出問題、回覆還沒到
- **THEN** 對話裡有一則等待中的訊息，對話區域是 `aria-busy="true"`
- **AND** 輸入框仍然可以打字

#### Scenario: 收到回覆

- **WHEN** 系統收到回覆
- **THEN** 等待中的訊息換成完整的回覆，`aria-busy` 是 `false`

#### Scenario: 減少動態效果

- **WHEN** 使用者的系統設定為減少動態效果
- **THEN** 等待中的訊息沒有動畫

### Requirement: 輸入限制前端提示

系統 SHALL 在輸入時提供即時的限制回饋。

#### Scenario: 字數計數器

- **WHEN** 使用者在輸入框中輸入文字
- **THEN** 顯示目前字數與上限（如 `42/500`），到上限的 70% 與 90% 時各改變一次樣式

#### Scenario: 空白的問題

- **WHEN** 輸入框是空的或只有空白
- **THEN** 送出按鈕是 `aria-disabled="true"`，按下去或按 Enter 都不送出請求

## RENAMED Requirements

- FROM: `### Requirement: 浮動聊天按鈕`
- TO: `### Requirement: 助手入口`
- FROM: `### Requirement: 等待與打字動畫`
- TO: `### Requirement: 等待與回覆`
