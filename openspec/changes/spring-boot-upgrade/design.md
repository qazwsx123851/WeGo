## Context

- 起點：Spring Boot 3.2.2、Java 17、Hibernate 6.4、Spring Security 6.2。相依套件除了 Spring Boot 管的以外只有三個自己指定版本：`bucket4j-core` 8.7.0、`spring-dotenv` 4.0.0、`thymeleaf-extras-springsecurity6`（Spring Boot 管版本）。
- 測試：Java 2018 個、JS 155 個、E2E 五個 project 1437 個。E2E 伺服器是 `./mvnw spring-boot:run` 加 `e2e` 設定檔（H2）。
- 正式環境是 PostgreSQL、`ddl-auto: validate`；本機與 CI 測不到 `validate`。

## Goals / Non-Goals

**Goals**
- 到一個還在開源支援期的版本
- 行為不變：頁面、API、資料表、安全設定（CSP、CSRF、entry point、ASYNC）都和升級前一樣
- 沒有棄用警告：下一次升級不必先還債

**Non-Goals**
- 升 Java（17 仍然是 4.1 的最低版本；要升到 21／25 是另一件事，牽涉 Dockerfile 的基底映像檔與 Railway）
- 用 4.x 的新功能（`RestClient`、`MockMvcTester`、`RestTestClient`、API 版本、虛擬執行緒）
- 換掉 `RestTemplate`（Spring Framework 7 還沒有移除）
- 引入 Flyway

## Decisions

### 1. 分兩步，各一個提交

3.2.2 → 3.5.16 → 4.1.3。第一步在還熟悉的 3.x 上把棄用的東西清乾淨，這樣第二步壞掉的每一處都是「4.x 改了什麼」，不是「我們欠了什麼」。第二步被相依套件擋住的話，分支停在第一步也是一個可以上線的狀態（只是沒有開源支援）。

### 2. 目標是 4.1.3，不是 4.2.0

| 版本 | 開源支援到 | 2026-11-28 的狀況 |
|------|-----------|-------------------|
| 3.5.16 | 2026-06-30（已過） | 3.x 最後一條 |
| 4.0.10 | 2026-12-31 | 剩一個月 |
| **4.1.3** | **2027-07-31** | 第三個修補版 |
| 4.2.0 | 2027-12-31 | 2026-11-19 發布，還沒有修補版 |

4.1 → 4.2 是小版本，等 4.2.1 或 4.2.2 出來再升。

### 3. 資料表不能變：前後各產生一份建表語法來比對

測試用 H2 自動建表，測不到「Hibernate 換了版本之後，對同一個 entity 期待的欄位型別變了」。做法：一支暫時的測試，用 Hibernate 的 PostgreSQL 方言（不連資料庫）從全部 entity 產生 `create table` 與索引，升級前、每一步之後各產生一份，`diff` 必須是空的。有差異時，以正式資料庫現在的定義為準，在 entity 上寫明欄位定義，不改資料庫。

這不是完整的保證（`validate` 比對的是「資料庫實際的型別」與「Hibernate 期待的 JDBC 型別」，不是字面上的 DDL），但會抓到最常見的那一類：預設長度、時間的精度、列舉的對應方式改變。上線後看啟動 log 有沒有 `Schema-validation` 是最後一道。

### 4. `@MockBean` → `@MockitoBean`

100 處、36 個檔案，全部是欄位上的標註，機械式替換。兩者的差別（`@MockitoBean` 不能放在 `@Configuration` 類別上、對多個同型別的 bean 要指名）在這個專案都沒有碰到。

### 5. 連線逾時搬到連線設定

`HttpComponentsClientHttpRequestFactory#setConnectTimeout` 被棄用（HttpClient 5 把連線逾時從「每個請求」移到「每條連線」）。兩個 `RestTemplate` 共用一個連線池、連線逾時原本就都是 5 秒，所以設在連線池的 `ConnectionConfig` 上一次。讀取逾時（一般 10 秒、助手 30 秒——串流時是兩段之間的間隔）仍然是每個 client 各自的 `RequestConfig`。

### 6. 測試資料庫的保留字

`activities.day`：`DAY` 是 H2 的保留字。`e2e` 設定檔早就在連線字串加了 `NON_KEYWORDS=DAY`；`test` 設定檔沒有，所以測試裡 `activities` 一直建不出來（錯誤被記在 log 裡，沒有人讀站點的測試照樣通過）。

- `@SpringBootTest` 用設定檔的連線字串 → 加 `NON_KEYWORDS=DAY`
- `@DataJpaTest` 會換成 Spring 自己建的記憶體資料庫，連線字串管不到 → `hibernate.auto_quote_keyword: true`（只在 `test` 設定檔），讓 Hibernate 產生的 SQL 把保留字加上引號。專案沒有 native query，所以引號不會造成不一致

不讓 `@DataJpaTest` 改用設定檔的資料庫：那會和 `@SpringBootTest`（不回滾）共用同一個記憶體資料庫，測試結果會跟執行順序有關。

### 7. Dockerfile

`-Djarmode=layertools` 在 3.3 棄用、4.1 移除。換成 `-Djarmode=tools … extract --layers`：解出來是 `lib/` 加一個只有應用程式類別的 `application.jar`，用 `java -jar application.jar` 啟動（Spring Boot 文件建議的版面）。這台機器沒有 Docker，所以在本機照同樣的指令解開、從解開的目錄啟動到連資料庫那一步；映像檔由 CI 的 `docker` 工作建置。

## Risks / Trade-offs

| 風險 | 對策 |
|------|------|
| Hibernate 大版本改變對欄位型別的期待，正式環境 `validate` 失敗、啟動不了 | 建表語法前後比對；上線步驟寫明看啟動 log；Railway 可以退回上一個部署 |
| Spring Security 7 改變預設行為（entry point、CSRF、標頭、ASYNC 派發） | 這幾項都有測試直接斷言回應（狀態碼、標頭、轉向的網址），不是只測「有沒有呼叫」；E2E 五個引擎重跑 |
| Jackson 3 改變 JSON 的預設（日期格式、空值、未知欄位） | API 回應的形狀有 `@WebMvcTest` 斷言；頁面用到的 JSON 端點 E2E 會走到。外部服務的回應解析有各自的單元測試 |
| 第三方套件還沒支援 4.x | 逐個確認；`spring-dotenv` 有給 Spring Boot 4 的版本，`bucket4j-core` 不依賴 Spring |
| 兩個大改動（重構＋升級）同一次上線，出問題時分不清是誰 | 升級是最後兩個獨立的提交，可以單獨 revert；回到第一步或升級前都是通過完整驗證的狀態 |
