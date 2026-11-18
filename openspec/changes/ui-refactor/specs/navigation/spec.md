## ADDED Requirements

### Requirement: 全站導覽

系統 SHALL 在行程以外的頁面提供同一條全站導覽，項目固定為「行程、花費、文件、我的」四項，並標示當前頁。

#### Scenario: 已登入使用者在全站頁面之間切換

- **WHEN** 已登入使用者瀏覽 `/trips`、`/expenses`、`/documents`、`/profile` 任一頁
- **THEN** 頁面顯示全站導覽，四個項目的順序與文字一致
- **AND** 對應目前頁面的項目帶有 `aria-current="page"`

#### Scenario: 舊的首頁網址

- **WHEN** 已登入使用者瀏覽 `/dashboard`
- **THEN** 系統轉向 `/trips`

### Requirement: 行程內導覽

系統 SHALL 在行程內的每一個頁面提供同一條行程導覽，項目固定為「總覽、路線、花費、文件、待辦」五項，並標示當前頁。

#### Scenario: 行程內每一頁都有導覽

- **WHEN** 行程成員瀏覽 `/trips/{id}`、`/trips/{id}/activities`、`/trips/{id}/expenses`、`/trips/{id}/documents`、`/trips/{id}/todos` 任一頁
- **THEN** 頁面顯示行程導覽，五個項目的順序與文字一致
- **AND** 對應目前頁面的項目帶有 `aria-current="page"`
- **AND** 頁面不顯示全站導覽

#### Scenario: 子頁面標示所屬的導覽項目

- **WHEN** 行程成員瀏覽結算頁 `/trips/{id}/settlement` 或個人花費頁
- **THEN** 行程導覽的「花費」帶有 `aria-current="page"`

#### Scenario: 離開行程

- **WHEN** 使用者在行程內按頁首的返回鍵
- **THEN** 系統回到 `/trips`，並顯示全站導覽

### Requirement: 導覽在不同寬度的呈現

系統 SHALL 在寬度小於 1024px 時把導覽顯示為底部浮動列，在 1024px 以上顯示為左側直欄；兩種呈現的項目、順序與當前頁標示 MUST 相同。

#### Scenario: 手機寬度

- **WHEN** 視窗寬度為 390px
- **THEN** 導覽固定在畫面底部，每個項目同時顯示圖示與文字標籤
- **AND** 每個項目的可點範圍不小於 44×44px

#### Scenario: 桌機寬度

- **WHEN** 視窗寬度為 1280px
- **THEN** 導覽顯示在左側直欄，內容區不被遮住

### Requirement: 新增與編輯在抽屜完成並保留網址

系統 SHALL 讓新增與編輯在抽屜內完成，不離開原本的清單頁；每個抽屜 MUST 有可直接開啟的網址。

#### Scenario: 從清單開啟新增抽屜

- **WHEN** Editor 在花費清單按「記一筆」
- **THEN** 新增表單出現在抽屜內，清單仍在背景
- **AND** 瀏覽器網址變成 `/trips/{id}/expenses/create`

#### Scenario: 直接開啟抽屜的網址

- **WHEN** Editor 直接瀏覽 `/trips/{id}/expenses/create`
- **THEN** 系統顯示花費清單，並自動打開新增抽屜

#### Scenario: 瀏覽器返回鍵

- **WHEN** 抽屜開啟時使用者按瀏覽器的返回鍵
- **THEN** 抽屜關閉，停留在清單頁

#### Scenario: Viewer 開啟新增網址

- **WHEN** Viewer 直接瀏覽 `/trips/{id}/expenses/create`
- **THEN** 系統回應 403，與改版前相同

### Requirement: 每個功能都有入口

系統 SHALL 讓每個功能都能從導覽或所屬頁面到達，不依賴使用者記得網址。

#### Scenario: 成員與邀請

- **WHEN** 行程成員按行程頁首的成員頭像
- **THEN** 成員與邀請抽屜開啟

#### Scenario: 結算

- **WHEN** 行程成員在「花費」頁
- **THEN** 摘要卡上有進入結算的按鈕，並顯示還沒結清的筆數

#### Scenario: 刪除行程

- **WHEN** Owner 開啟行程設定
- **THEN** 設定內有「刪除行程」，執行前要求確認
- **AND** Editor 與 Viewer 看不到這個項目

### Requirement: 用詞一致

系統 SHALL 在所有畫面使用同一組名稱：「路線」（原「景點」）、「花費」（原「分帳」）、「待辦」（原「代辦」）。

#### Scenario: 介面文字

- **WHEN** 使用者瀏覽任一頁面
- **THEN** 導覽、標題、按鈕、空狀態與通知都不出現「分帳」「代辦」
- **AND** 「景點」只用來指單一地點，不用來指整個分頁
