## ADDED Requirements

### Requirement: 設計 token 只有一個來源

系統 SHALL 把顏色、字級、圓角、陰影、動效時長與曲線、層級定義在單一檔案 `src/main/frontend/src/tokens.css`；模板與元件 MUST 只引用 token，不直接寫色碼。

#### Scenario: 模板裡沒有色碼

- **WHEN** 在 `src/main/resources/templates` 與元件樣式中搜尋十六進位色碼
- **THEN** 除了 `tokens.css` 與 SVG 圖示檔之外沒有結果

#### Scenario: 亮暗主題

- **WHEN** 使用者把主題切換成深色，或系統設定為深色
- **THEN** 所有頁面的顏色跟著切換，不需要重新整理

### Requirement: 元件只有一套

系統 SHALL 讓每一種元件只有一個實作：按鈕、通知、抽屜、對話框、選單、分段選擇、導覽、排序清單、金額輸入、日期區間。

#### Scenario: 通知

- **WHEN** 任何頁面需要顯示通知
- **THEN** 都透過 `wego-toast-region` 顯示
- **AND** `static/js` 裡不存在第二個通知實作

#### Scenario: 按鈕

- **WHEN** 模板需要按鈕
- **THEN** 使用 5 種變體（行動、主要、一般、文字、危險）與 3 種尺寸的組合

### Requirement: 浮動層鎖住焦點

系統 SHALL 在抽屜、對話框、助手面板開啟時把鍵盤焦點限制在該層內，關閉後把焦點還給開啟它的元素。

#### Scenario: 鍵盤操作抽屜

- **WHEN** 使用者用鍵盤開啟抽屜後連續按 Tab
- **THEN** 焦點只在抽屜內循環，不會跑到背景的頁面

#### Scenario: Esc 關閉

- **WHEN** 抽屜開啟時使用者按 Esc
- **THEN** 抽屜關閉，焦點回到開啟它的按鈕

### Requirement: 可點範圍

系統 SHALL 讓每個可互動元素的可點範圍不小於 44×44px；視覺尺寸可以較小。

#### Scenario: 小尺寸按鈕

- **WHEN** 頁面使用視覺高度 36px 的小按鈕
- **THEN** 它的可點範圍仍為 44px 高

### Requirement: 對比

系統 SHALL 讓內文對比不低於 4.5:1、大字（24px 以上，或 18.66px 以上粗體）不低於 3:1、控制項的邊框或填色對背景不低於 3:1，亮暗主題都要符合。

#### Scenario: 自動檢查

- **WHEN** CI 對主要頁面執行 `@axe-core/playwright`
- **THEN** 沒有 `color-contrast` 違規

### Requirement: 動效可以打斷並尊重系統設定

系統 SHALL 讓使用者觸發的動畫可以中途打斷；每個頁面最多一個自動播放的動畫；系統開啟「減少動態效果」時 MUST 改為直接切換。

#### Scenario: 減少動態效果

- **WHEN** 系統設定為 `prefers-reduced-motion: reduce`
- **THEN** 抽屜、換頁、排序都直接切換到結果，功能不受影響

#### Scenario: 拖曳中放手

- **WHEN** 使用者把抽屜拖到一半放手
- **THEN** 抽屜從當下的位置與速度接續到開啟或關閉

### Requirement: 字級

系統 SHALL 讓介面文字只使用九階字級：12、13、14、16、18、20、24、28、34px；內文為 16px。

#### Scenario: 輸入框

- **WHEN** 使用者在 iOS Safari 點輸入框
- **THEN** 輸入框字級為 16px，畫面不會自動放大

### Requirement: 不依賴外部 CDN

系統 SHALL 把所有 JS 與 CSS 由本站提供；只有字體可以從 Google Fonts 載入。

#### Scenario: CSP

- **WHEN** 檢查 `SecurityConfig.java` 的 Content-Security-Policy
- **THEN** `script-src` 與 `connect-src` 不包含 `unpkg.com`、`cdn.jsdelivr.net`、`lottie.host`
