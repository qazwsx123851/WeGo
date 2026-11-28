## Context

- 起點：Spring Boot 3.2.2、Java 17、Hibernate 6.4、Spring Security 6.2。相依套件除了 Spring Boot 管的以外只有三個自己指定版本：`bucket4j-core` 8.7.0、`spring-dotenv` 4.0.0、`thymeleaf-extras-springsecurity6`（Spring Boot 管版本）。
- 測試：Java 2018 個、JS 155 個、E2E 五個 project 1437 個。E2E 伺服器是 `./mvnw spring-boot:run` 加 `e2e` 設定檔（H2）。
- 正式環境是 PostgreSQL、`ddl-auto: validate`；測試（H2、自動建表）測不到 `validate`。第二步時發現這台機器有 PostgreSQL，實際跑了一次（決策 12）。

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

### 8. Jackson 3：外部服務的 client 明寫預設值；API 維持 Jackson 2 的預設

Spring Boot 4 只帶 Jackson 3（套件 `tools.jackson.*`；標註仍然是 `com.fasterxml.jackson.annotation`）。專案自己用到 Jackson 的地方只有五個外部服務的 client（讀樹狀的 `JsonNode`）與測試。

Jackson 3 的 `JsonNode` 讀取方法在「型別不對」時改成丟例外。用同一段 JSON 在 2.15 與 3.1 上各跑一次比對（暫時的探測程式），差異是：

| 呼叫 | Jackson 2 | Jackson 3 |
|------|-----------|-----------|
| `asInt()`／`asLong()`／`asDouble()`／`asBoolean()` 讀到字串、物件、陣列 | 回 0／false | 丟 `JsonNodeException` |
| `asText()` | 物件、陣列回 `""`，`null` 回 `"null"` | 改名 `asString()`；物件、陣列丟例外 |
| 帶預設值的版本（`asInt(0)`、`asString("")`…） | 回預設值 | 回預設值（不丟） |
| 欄位不存在（`path()` 的 missing node） | 回 0／`""` | 相同 |
| JSON 讀不懂 | 受檢的 `JsonProcessingException` | 不受檢的 `JacksonException` |

外部服務回什麼不是我們能保證的，所以 client 一律改用**帶預設值的版本**（`asString("")`、`asInt(0)`、`asLong(0)`、`asDouble(0)`、`asBoolean(false)`）：欄位缺少或型別不對時的結果和升級前一樣，不會多出一種例外。唯一的差別是 JSON 的 `null` 讀成 `""` 而不是字串 `"null"`（比原本合理）。`GeminiClientImpl` 讀串流的那一段原本接 `IOException`，改接 `JacksonException`。

API 的進出（`@RequestBody`、`@ResponseBody`、SSE 的資料）用 Spring Boot 自動設定的 mapper。Jackson 3 換了一批預設值，其中一個馬上就壞：請求裡**沒帶**的 `boolean` 欄位會被拒絕（`ChatRequest.searchGrounding`、`UpdateActivityRequest.clearStartTime`／`clearDuration`——前端本來就不一定送）。設 `spring.jackson.use-jackson2-defaults: true`，讓 API 讀寫的規則和升級前相同；這是「行為不變」的升級，要改 JSON 的規則是另一件事。

測試裡 `objectMapper.registerModule(new JavaTimeModule())` 拿掉：Jackson 3 內建 `java.time`。

### 9. 搬家的類別

Spring Boot 4 把自動設定拆成一個技術一個模組，套件名跟著改。這個專案碰到的：

| 原本 | 現在 |
|------|------|
| `org.springframework.boot.test.autoconfigure.web.servlet.{WebMvcTest, AutoConfigureMockMvc, MockMvcPrint}` | `org.springframework.boot.webmvc.test.autoconfigure.…` |
| `org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest` | `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest` |
| `org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager` | `org.springframework.boot.jpa.test.autoconfigure.TestEntityManager` |
| `org.springframework.boot.web.servlet.error.ErrorController` | `org.springframework.boot.webmvc.error.ErrorController` |
| `org.springframework.lang.Nullable`（棄用） | `org.jspecify.annotations.Nullable` |
| `spring-boot-starter-web`、`-oauth2-client` | `spring-boot-starter-webmvc`、`-security-oauth2-client` |
| `spring-boot-starter-test`＋`spring-security-test` | 每個技術各自的測試 starter：`-webmvc-test`、`-data-jpa-test`、`-security-test`、`-security-oauth2-client-test`、`-thymeleaf-test`、`-validation-test`、`-cache-test` |

新位置是從 4.1.3 的 jar 裡找出來的（`unzip -l`），不是照文件猜的。`LocalServerPort`、`@SpringBootTest`、`@MockitoBean` 沒有搬。

### 10. Spring Framework 7、Spring Security 7、Hibernate Validator 9 改到的地方

- **測試的 multipart 請求**：`MockMultipartHttpServletRequestBuilder` 不再是 `MockHttpServletRequestBuilder` 的子類別（兩者共同的父類別是 `AbstractMockHttpServletRequestBuilder<B>`）。兩個測試類別裡共用的 `htmx(...)`／`plain(...)` 改成泛型。
- **帶去登入的轉向**：Spring Security 7 送出相對的網址（`/login`，原本是絕對網址）。瀏覽器的結果相同；經過代理時由 Tomcat 依 `X-Forwarded-*` 補成對外的網址（本機用 `prod` 設定檔實測：`Location: https://<對外的主機>/login`）。`UnknownPageEntryPointTest` 的斷言從 `**/login` 改成 `/login`。
- **`@Valid` 放在集合上**被棄用（啟動時的警告 HV000271）：`List<@Valid SplitRequest>`。原本沒有測試證明巢狀的驗證有在跑，補了一個（分攤裡少了人的那一份 → 400）。
- 其他都不用改：entry point（404 或登入頁）、`DispatcherType.ASYNC` 的 `permitAll`、CSRF、CSP 與其他安全標頭、session 的 cookie、靜態檔案的版本網址，既有的測試直接斷言回應，全數通過。

### 11. Hibernate 7：一個欄位的定義變了，在 entity 上固定

建表語法的比對抓到兩種差異：

| 差異 | 處理 |
|------|------|
| `activities.start_time`：`time(6)` → `time(0)`（Hibernate 7 對 `LocalTime` 的預設秒數精度改成 0） | `@Column(secondPrecision = 6)`，回到資料庫現在的定義 |
| 列舉欄位的 check 條件多一層括號：`check (x in (…))` → `check ((x in (…)))` | 不處理：語意相同，而且 `validate` 不讀 check 條件；專案也不會用這份語法去改資料庫 |

固定之後，除了那層括號，13 張表的語法和升級前逐字相同。

Hibernate 7 的驗證訊息也改了字：`Schema-validation: missing table […]` 變成 `Schema validation: missing table […]`（少了連字號）。RUNBOOK 裡要找的字串跟著改。

### 12. 正式環境的 `validate`：在本機真的跑一次

原本的假設是「本機測不到 `validate`」。這台機器有 Homebrew 的 PostgreSQL 17，所以在暫存目錄另開一個資料庫叢集（自己的 port、只聽 127.0.0.1，不碰使用者原本那一個），做了三件事，做完整個刪掉：

1. 用**升級前**（3.2.2）產生的建表語法建好 13 張表，讓升級後的程式用 `ddl-auto: validate` 啟動 → 通過。
2. 反向確認：同一份 schema 拿掉 `payments.recorded_by` → 啟動失敗，訊息是 `Schema validation: missing column [recorded_by] in table [payments]`。所以第 1 點的「通過」是真的有驗。
3. 把 `*RepositoryTest` 與 `PaymentBackfillTest`（58 個，平常跑在 H2）指到這個 PostgreSQL 上跑 → 全過。Hibernate 7 產生的查詢在 PostgreSQL 上是可以執行的。

再用 Dockerfile 的方式（`-Djarmode=tools … extract --layers`）解開 4.1.3 的 jar，從解開的目錄以 `prod` 設定檔對這個資料庫啟動：2.5 秒起來，`/api/health` 200；頁面、樣式、腳本都有壓縮；`X-Forwarded-Proto: https` 時 session cookie 帶 `Secure`、有 HSTS、轉向的網址是對外的網址；助手的串流一段一段送出。

限制：這是「Hibernate 6.4 會建出來的表」，不是正式資料庫的實際定義（它是更早的版本陸續建的，可能有出入）；PostgreSQL 是 17 不是 Supabase 的版本。所以上線後看啟動 log 仍然是最後一道。

### 13. 設定檔裡搬家的設定

Spring Boot 對不認得的設定不會報錯，測試也不會失敗。把 `application*.yml` 的每一個 key（145 個）拿去對 4.1.3 各個 jar 裡的設定清單（`spring-configuration-metadata.json`），找到一組已經移除的：`server.error.include-message`／`include-binding-errors`／`include-stacktrace` → `spring.web.error.*`。這三個的值本來就和預設相同（`never`），所以沒有洩漏；改成新名字，讓它們繼續是明寫的。

### 14. 正式環境的壓縮清單（第一步就壞了，這一步才發現）

`application-prod.yml` 的 `server.compression.mime-types` 列的是 `application/javascript`。Spring Framework 6.2 起 `.js` 的 Content-Type 是 `text/javascript`，所以**從 3.5.16 開始，腳本檔在正式環境不會被壓縮**（`app.js` 122 KB 對 gzip 後 40 KB）。沒有任何測試會啟動 `prod` 設定檔，所以沒有測試發現；是在本機用 `prod` 跑起來看標頭時看到的。

修正：清單加上 `text/javascript`。新增 `ProductionSettingsTest`：讀 `application-prod.yml`，確認每一種靜態文字檔「Spring 實際給的 Content-Type」都在壓縮清單裡（下次 Spring 再改名，測試會失敗），順便釘住 `ddl-auto: validate` 與錯誤回應的三個設定。

### 15. 順帶修的：讀不懂的請求內容回 400

用 `prod` 設定檔測錯誤回應時發現：API 收到不是 JSON 的內容、空的內容、或欄位型別不對時回 500 `INTERNAL_ERROR` 並記一整段 stack trace（升級前就是這樣：`GlobalExceptionHandler` 沒有接 `HttpMessageNotReadableException`）。Jackson 3 比較嚴格，這條路只會更常走到。現在回 400 `VALIDATION_ERROR`，訊息固定（不帶解析器的訊息），log 只記一行警告。

### 16. 沒有動的相依套件

`bucket4j-core` 8.7.0（不依賴 Spring）、`jacoco-maven-plugin` 0.8.11、`frontend-maven-plugin` 1.15.0 在 4.1.3 與 Java 17 上照常運作，這次不升。`spring-dotenv` 4.0.0 換成 `springboot4-dotenv` 5.1.0（5.x 起依 Spring Boot 的大版本拆成不同的 artifact；用一個暫時的 `.env` 確認過仍然會讀進 Spring 的設定）。`thymeleaf-extras-springsecurity6` 移除（模板沒有用 `sec:`）。

## Risks / Trade-offs

| 風險 | 對策 |
|------|------|
| Hibernate 大版本改變對欄位型別的期待，正式環境 `validate` 失敗、啟動不了 | 建表語法前後比對；本機用 PostgreSQL 對升級前的 schema 實際跑過 `validate`（決策 12）；上線步驟寫明看啟動 log；Railway 可以退回上一個部署 |
| Spring Security 7 改變預設行為（entry point、CSRF、標頭、ASYNC 派發） | 這幾項都有測試直接斷言回應（狀態碼、標頭、轉向的網址），不是只測「有沒有呼叫」；E2E 五個引擎重跑 |
| Jackson 3 改變 JSON 的預設（日期格式、空值、未知欄位） | API 回應的形狀有 `@WebMvcTest` 斷言；頁面用到的 JSON 端點 E2E 會走到。外部服務的回應解析有各自的單元測試 |
| 第三方套件還沒支援 4.x | 逐個確認；`spring-dotenv` 有給 Spring Boot 4 的版本，`bucket4j-core` 不依賴 Spring |
| 兩個大改動（重構＋升級）同一次上線，出問題時分不清是誰 | 升級是最後兩個獨立的提交，可以單獨 revert；回到第一步或升級前都是通過完整驗證的狀態 |
