## ADDED Requirements

### Requirement: 寫入後只更新局部

系統 SHALL 在新增、編輯、刪除、勾選、排序之後只更新受影響的區塊，不重新載入整頁。

#### Scenario: 新增一筆花費

- **WHEN** Editor 在抽屜送出一筆新的花費
- **THEN** 抽屜關閉，新的一列出現在清單裡，總額更新
- **AND** 頁面的捲動位置不變

#### Scenario: 程式碼檢查

- **WHEN** 在 `src/main/resources/static/js` 搜尋 `location.reload`
- **THEN** 沒有結果

### Requirement: 樂觀更新與還原

系統 SHALL 對勾選待辦、標記已付、調整排序先更新畫面再送出請求；請求失敗時 MUST 還原畫面並顯示錯誤通知。

#### Scenario: 勾選待辦成功

- **WHEN** Editor 勾選一項待辦
- **THEN** 該項立刻顯示為完成，鍵盤焦點留在原處

#### Scenario: 勾選待辦失敗

- **WHEN** Editor 勾選一項待辦，而伺服器回應錯誤或連線中斷
- **THEN** 該項還原為未完成
- **AND** 顯示錯誤通知，說明哪一項沒有更新成功

### Requirement: 伺服器訊息都有出口

系統 SHALL 把伺服器送出的每一則成功與錯誤訊息顯示成通知，不論使用者被導向哪一頁。

#### Scenario: 轉向後的訊息

- **WHEN** controller 以 `addFlashAttribute("error", ...)` 或 `addFlashAttribute("success", ...)` 轉向任一頁面
- **THEN** 該頁面顯示對應的通知

#### Scenario: 局部更新的訊息

- **WHEN** 局部更新的回應帶有訊息
- **THEN** 訊息顯示在同一個通知區域

### Requirement: 錯誤通知不自動消失

系統 SHALL 讓成功與提示通知在數秒後自動消失；錯誤通知 MUST 留到使用者關閉為止，並以 `role="alert"` 播報。

#### Scenario: 錯誤通知

- **WHEN** 一則錯誤通知出現
- **THEN** 它持續顯示，直到使用者按關閉

### Requirement: 每個清單都定義四種狀態

系統 SHALL 為每個清單與摘要定義載入中、空、錯誤、有資料四種狀態。

#### Scenario: 空狀態

- **WHEN** 行程還沒有任何路線
- **THEN** 頁面顯示空狀態，說明這裡會有什麼，並提供新增的按鈕

#### Scenario: 載入失敗

- **WHEN** 局部內容載入失敗
- **THEN** 該區塊顯示錯誤說明與「再試一次」，頁面其他部分照常可用

### Requirement: 排序有拖曳以外的做法

系統 SHALL 讓路線排序除了拖曳之外，還能用按鈕與鍵盤完成，並播報結果。

#### Scenario: 上移與下移

- **WHEN** Editor 點一站的排序把手，再按「下移」
- **THEN** 該站往下一格，到下一站的交通資訊重新計算

#### Scenario: 鍵盤

- **WHEN** 焦點在排序把手上，Editor 按方向鍵下
- **THEN** 該站往下一格
- **AND** 螢幕閱讀器播報「（站名），移到第 N 站，共 M 站」

#### Scenario: Viewer

- **WHEN** Viewer 瀏覽路線
- **THEN** 不顯示排序把手

### Requirement: 行程總覽依時間顯示

系統 SHALL 依行程日期與今天的關係，在行程總覽顯示三種內容之一：出發前、旅途中、回程後。

#### Scenario: 出發前

- **WHEN** 今天早於行程開始日
- **THEN** 總覽顯示距離出發的天數、還沒完成的待辦、還沒排路線的日子、還沒加入的受邀者

#### Scenario: 旅途中

- **WHEN** 今天介於行程開始日與結束日之間
- **THEN** 總覽顯示現在這一站與下一站、到下一站的交通、今天要用的文件、記一筆的按鈕

#### Scenario: 回程後

- **WHEN** 今天晚於行程結束日
- **THEN** 總覽顯示還沒結清的帳、總花費、每人平均、分類佔比
