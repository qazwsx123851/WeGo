## Why

專案在 Spring Boot 3.2.2（2024 年 1 月）。3.2 的開源支援在 2024 年底就結束了；到 2026 年 11 月，**整個 3.x 都已經沒有開源的安全修補**（最後一條 3.5 的支援在 2026 年 6 月結束）。這次介面重構加了串流、SSE、service worker、收緊的 CSP、登入逾時與 entry point——都建立在 Spring MVC 與 Spring Security 上，上線之後要靠框架的修補版維持安全。

使用者 2026-11-23 的決定：升級排在最後，和重構同一次上線（`ui-refactor` 的 3.12.7）。

## What Changes

- **Spring Boot 3.2.2 → 4.1.3**，分兩步、各一個提交：
  1. 3.2.2 → 3.5.16（3.x 的最後一版）：清掉全部棄用的寫法，行為不變
  2. 3.5.16 → 4.1.3：Spring Framework 7、Spring Security 7.1、Hibernate 7.4、Jackson 3、Tomcat 11、Jakarta EE 11
- 為什麼是 4.1.3：2026-11-28 查到的版本是 3.5.16（已無開源支援）、4.0.10（支援到 2026-12-31）、4.1.3（到 2027-07-31）、4.2.0（2026-11-19 才發布，還沒有修補版）。選還在支援期、而且已經有三個修補版的那一條。4.2 等它有修補版再升，那只是小版本。
- 跟著改的：
  - 測試的 `@MockBean`（100 處）換成 `@MockitoBean`
  - 連線逾時、安全標頭、bucket4j、Jackson 幾個棄用的呼叫
  - 移除沒有作用的 `spring.mvc.throw-exception-if-no-handler-found`
  - `Dockerfile` 的 `-Djarmode=layertools`（4.1 移除）換成 `-Djarmode=tools`
  - 第二步：starter 改名、測試用的 starter、搬家的套件、Jackson 3
- **順帶**：測試用的 H2 建不出 `activities` 表（欄位 `day` 是 H2 的保留字），這次修掉——`@SpringBootTest` 之前打不到會讀站點的頁面。
- 正式環境的資料表**不變**：升級前後各用 Hibernate 的 PostgreSQL 方言產生一份建表語法來比對，有差異就不能上線（正式環境是 `ddl-auto: validate`）。

## Impact

- 程式：`pom.xml`、`Dockerfile`、`application.yml`、`application-test.yml`、`HttpClientConfig`、`SecurityConfig`、`RateLimitConfig`、`ExchangeRateApiClient`、用 Jackson 的五個外部服務 client、36 個測試檔；第二步另有搬家的 import
- 不改：任何頁面、任何資料表、CSP、功能開關。API 只有一處不同：讀不懂的請求內容（不是 JSON、欄位型別不對）原本回 500，現在回 400
- 第二步另外改到：`Activity.startTime` 寫明秒數精度（Hibernate 7 的預設變了，資料表不動）；`application*.yml` 的 `server.error.*` 改名 `spring.web.error.*`、加 `spring.jackson.use-jackson2-defaults`；`application-prod.yml` 的壓縮清單加 `text/javascript`（3.5.16 起腳本檔沒有被壓縮）
- 風險最高的是三處這次重構才加、又直接踩在框架上的東西：未登入的 entry point（404 或去登入）、`DispatcherType.ASYNC` 的放行（SSE 與串流的收尾）、`SseEmitter` 的逾時與斷線處理。這三處都有 Java 測試與 E2E，升級後全部重跑
- 這台機器驗證不了：正式資料庫上的 `validate`（本機用 PostgreSQL 17 對升級前的 schema 跑過，見 design.md 決策 12；正式資料庫的實際定義仍要上線時看）、Docker 映像檔的建置（CI 的 `docker` 工作）、Railway 上的啟動時間與記憶體
