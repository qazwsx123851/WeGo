## 1. 開始之前

- [x] 1.1 確認目標版本：Maven Central 上的版本與各自的支援期（2026-11-28）→ 3.5.16、4.1.3
- [x] 1.2 升級前用 Hibernate 的 PostgreSQL 方言產生一份建表語法當基準（13 張表，含 `payments`）
- [x] 1.3 讀 4.0 的遷移指南、4.0 與 4.1 的發行說明

## 2. 第一步：3.2.2 → 3.5.16

- [x] 2.1 `pom.xml` 的 parent 改成 3.5.16；不改任何程式就編得過、2018 個測試通過
- [x] 2.2 `@MockBean` → `@MockitoBean`（100 處、36 個檔案）
- [x] 2.3 `HttpClientConfig`：連線逾時從 `setConnectTimeout` 搬到連線池的 `ConnectionConfig`
- [x] 2.4 `SecurityConfig`：`permissionsPolicy` → `permissionsPolicyHeader`（送出的標頭相同。原本沒有測試斷言 CSP 以外的安全標頭，補在 `ContentSecurityPolicyTest#theOtherSecurityHeaders`：`X-Frame-Options`、`X-Content-Type-Options`、`Referrer-Policy`、`Permissions-Policy`、HSTS 的值）
- [x] 2.5 `RateLimitConfig`：`Bandwidth.classic` + `Refill.greedy` → `Bandwidth.builder()`
- [x] 2.6 `ExchangeRateApiClient`：`JsonNode#fields()` → `properties()`
- [x] 2.7 移除 `spring.mvc.throw-exception-if-no-handler-found`（3.2 棄用、4.0 移除；靜態資源的 handler 接住所有路徑，這個設定本來就沒有作用）與和預設值相同的 `spring.web.resources.add-mappings`
- [x] 2.8 `Dockerfile`：`-Djarmode=layertools` → `-Djarmode=tools … extract --layers`，啟動改成 `java -jar application.jar`；本機照同樣的指令解開並啟動到連資料庫那一步
- [x] 2.9 測試資料庫建得出 `activities`：`NON_KEYWORDS=DAY`（`@SpringBootTest`）與 `hibernate.auto_quote_keyword`（`@DataJpaTest`）；測試 log 裡的建表錯誤 48 → 0
- [x] 2.10 加 `-Dmaven.compiler.showDeprecation=true` 重新編譯：沒有棄用警告
- [x] 2.11 完整驗證：Java 2018、JS 155、E2E 五個 project 1437（1432 通過、5 略過）
- [x] 2.12 建表語法和升級前逐字相同

## 3. 第二步：3.5.16 → 4.1.3

- [x] 3.1 `pom.xml`：parent 4.1.3；starter 改名（`web` → `webmvc`、`oauth2-client` → `security-oauth2-client`）；七個技術各自的測試 starter；`spring-dotenv` 4.0.0 → `springboot4-dotenv` 5.1.0（用暫時的 `.env` 確認仍然會讀）；`thymeleaf-extras-springsecurity6` 移除（模板沒有用到）。`bucket4j-core`、`jacoco`、`frontend-maven-plugin` 不用動
- [x] 3.2 搬家的類別：`WebMvcTest`、`AutoConfigureMockMvc`、`MockMvcPrint`、`DataJpaTest`、`TestEntityManager`（56 個測試檔）、錯誤頁的 `ErrorController` 介面、`Nullable`（design.md 決策 9；新位置從 4.1.3 的 jar 裡查出來）
- [x] 3.3 Jackson 3：五個外部服務 client 換到 `tools.jackson.*`，取值一律帶預設值（先用探測程式比對 2.15 與 3.1 的行為，決策 8）；API 用 `spring.jackson.use-jackson2-defaults`（請求沒帶的 `boolean` 欄位在 Jackson 3 會被拒絕）；測試不再註冊 `JavaTimeModule`
- [x] 3.4 Spring Security 7、Spring Framework 7：帶去登入的轉向變成相對網址（測試的斷言跟著改；經過代理時 Tomcat 補成對外的網址，本機實測）；測試的 multipart builder 不再是一般 builder 的子類別（兩個測試類別的輔助方法改成泛型）。entry point、ASYNC、CSRF、CSP 與其他標頭、session cookie 都不用改
- [x] 3.5 Hibernate 7：`Activity.startTime` 寫明 `secondPrecision = 6`（預設從 `time(6)` 變成 `time(0)`）；查詢不用改（`*RepositoryTest` 與 `PaymentBackfillTest` 另外在 PostgreSQL 上跑過，58 個全過）
- [x] 3.6 沒有棄用警告：編譯（`-Dmaven.compiler.showDeprecation=true`）0 個；執行時的 `@Valid` 放在集合上（HV000271）改成 `List<@Valid …>`，並補了巢狀驗證的測試
- [x] 3.7 完整驗證：Java 2033、JS 155、E2E 五個 project 1437（1432 通過、5 略過）、截圖比對 66 張相符。E2E 第一輪有 1 個失敗（Firefox 的 E2E-MAP-002，測試的時序漏洞，補好後整套重跑；`baseline.md`「批 10 之二」）。entry point（404 或登入）、ASYNC、串流、CSRF、CSP 與其他安全標頭、靜態檔案的版本網址：既有的測試全過，另外在跑起來的伺服器上逐項看過回應
- [x] 3.8 建表語法和升級前相同，除了列舉欄位的 check 條件多一層括號（語意相同，`validate` 不讀它）
- [x] 3.9（新增）正式環境的 `validate` 實際跑一次：這台機器有 PostgreSQL 17，另開一個暫時的資料庫，用升級前的建表語法建表，升級後的程式 `validate` 通過；拿掉一個欄位會被擋下（決策 12）
- [x] 3.10（新增）用 `prod` 設定檔、Dockerfile 的解開方式，對那個 PostgreSQL 啟動：起得來、`/api/health` 200、代理標頭、壓縮、串流逐項看過
- [x] 3.11（新增）設定檔的每個 key 對照 4.1.3 的設定清單：`server.error.*` 已移除，改成 `spring.web.error.*`（決策 13）
- [x] 3.12（新增）正式環境的壓縮清單補上 `text/javascript`（第一步之後腳本檔就沒有被壓縮）；新增 `ProductionSettingsTest`（決策 14）
- [x] 3.13（新增）API 讀不懂請求內容時回 400，不是 500（升級前就有；決策 15）

## 4. 文件

- [x] 4.1 `docs/CONTRIB.md`（技術棧、「Spring Boot 4 的寫法」）、`README.md`、`CLAUDE.md`、`docs/testing-guide.md`（測試用的 starter）
- [x] 4.2 `docs/RUNBOOK.md`：第 24 項「Spring Boot 4 升級後第一次上線」；`Schema-validation` 改成 Hibernate 7 的寫法 `Schema validation`；「JVM 參數」更正成 Dockerfile 的 `ENTRYPOINT`（原本寫的 Start Command 在現在的映像檔裡跑不起來）
- [x] 4.3 `CHANGELOG.md`、`ui-refactor/baseline.md`「批 10 之二」、`ui-refactor/tasks.md` 3.12.7

## 5. 上線（要使用者做）

- [ ] 5.1 CI 的 `docker` 工作通過（本機沒有 Docker）
- [ ] 5.2 Railway 的服務設定如果填了 Start Command，清掉（`docs/RUNBOOK.md`「JVM 參數」）
- [ ] 5.3 部署後看啟動 log：版本是 4.1.3、沒有 `Schema validation` 的錯誤；啟動時間與記憶體和之前差不多（`docs/RUNBOOK.md` 第 24 項）
- [ ] 5.4 之後：4.2 有修補版時升上去（小版本）
