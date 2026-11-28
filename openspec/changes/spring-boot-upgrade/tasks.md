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

- [ ] 3.1 `pom.xml`：parent 4.1.3；starter 改名（`web` → `webmvc`、`oauth2-client` → `security-oauth2-client`）；測試用的 starter；`spring-dotenv` 換成支援 Spring Boot 4 的版本；`thymeleaf-extras-springsecurity6` 移除（模板沒有用到）
- [ ] 3.2 搬家的套件（測試標註等）
- [ ] 3.3 Jackson 3：五個外部服務 client 的 `ObjectMapper`
- [ ] 3.4 Spring Security 7、Spring Framework 7 移除的 API
- [ ] 3.5 Hibernate 7：entity、查詢、建表語法
- [ ] 3.6 沒有棄用警告
- [ ] 3.7 完整驗證；entry point、ASYNC、串流、CSRF、CSP、靜態檔案的版本網址逐項確認
- [ ] 3.8 建表語法和升級前相同

## 4. 文件

- [ ] 4.1 `docs/CONTRIB.md` 的技術棧與測試寫法、`README.md`、`CLAUDE.md`、`docs/testing-guide.md`
- [ ] 4.2 `docs/RUNBOOK.md`：升級後上線要看什麼
- [ ] 4.3 `CHANGELOG.md`、`ui-refactor/baseline.md`、`ui-refactor/tasks.md` 3.12.7

## 5. 上線（要使用者做）

- [ ] 5.1 CI 的 `docker` 工作通過（本機沒有 Docker）
- [ ] 5.2 部署後看啟動 log：沒有 `Schema-validation` 的錯誤；啟動時間與記憶體和之前差不多
