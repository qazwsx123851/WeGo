# Plan Pin 測試指南

> 本文件整合 TDD 方法論、測試案例規格與 API 端點清單，供撰寫測試時統一參考。

## Part 1: TDD 方法論

> 更新日期：2026-02-12

### 1. TDD 概述

#### 1.1 什麼是 TDD

Test-Driven Development (測試驅動開發) 是一種軟體開發方法，遵循「紅-綠-重構」循環：

```
    ┌─────────────┐
    │   1. RED    │  ← 撰寫失敗的測試
    │  寫測試     │
    └──────┬──────┘
           │
           ▼
    ┌─────────────┐
    │  2. GREEN   │  ← 撰寫最小程式碼使測試通過
    │  寫程式碼   │
    └──────┬──────┘
           │
           ▼
    ┌─────────────┐
    │ 3. REFACTOR │  ← 重構程式碼，保持測試通過
    │  重構       │
    └──────┬──────┘
           │
           └───────────→ 回到步驟 1
```

#### 1.2 TDD 的好處

| 優點 | 說明 |
|------|------|
| 更好的設計 | 先思考如何使用 API，產生更好的介面設計 |
| 即時回饋 | 每次修改都能立即驗證是否破壞既有功能 |
| 文件化 | 測試即文件，展示程式碼的預期行為 |
| 信心重構 | 有完整測試覆蓋，重構時更有信心 |
| 減少 Debug | 問題在早期就被發現 |

#### 1.3 Plan Pin 專案的測試策略

```
                    ┌─────────────────┐
                    │    E2E Tests    │  ← 少量，驗證關鍵流程
                    │  (Playwright)   │
                    └────────┬────────┘
                             │
              ┌──────────────┴──────────────┐
              │      Integration Tests      │  ← 中量，驗證模組整合
              │   (Spring Boot Test)        │
              └──────────────┬──────────────┘
                             │
    ┌────────────────────────┴────────────────────────┐
    │                   Unit Tests                    │  ← 大量，驗證單一類別
    │               (JUnit 5 + Mockito)               │
    └─────────────────────────────────────────────────┘
```

**測試比例建議**: Unit : Integration : E2E = 70% : 20% : 10%

---

### 2. 測試環境設定

#### 2.1 Maven 依賴

專案使用以下測試相關依賴，皆宣告於 `pom.xml` 中：

| 依賴 | 說明 |
|------|------|
| spring-boot-starter-{webmvc,data-jpa,security,security-oauth2-client,thymeleaf,validation,cache}-test | Spring Boot 4 起每個技術各自的測試 starter（都帶 JUnit 5、Mockito、AssertJ）；`@WebMvcTest`、`@DataJpaTest`、`@WithMockUser`／`oauth2Login()` 分別來自 webmvc、data-jpa、security 這三個 |
| junit-jupiter | JUnit 5 測試框架 |
| mockito-core / mockito-junit-jupiter | Mockito 模擬框架與 JUnit 5 整合 |
| assertj-core | 流暢斷言語法 |
| h2 | 測試用記憶體資料庫 |

Maven 插件配置：

| 插件 | 說明 |
|------|------|
| maven-surefire-plugin | 執行全部的 Java 測試（`*Test.java`，含 `@SpringBootTest` 的 `*IntegrationTest.java`）：`./mvnw test` |
| frontend-maven-plugin | 建置時跑 `npm ci`、`npm run build`；`-Dskip.frontend=true` 跳過（建置輸出有進版控） |
| jacoco-maven-plugin | 測試覆蓋率報告產生 |

#### 2.2 測試設定檔

測試設定檔位於 `src/test/resources/application-test.yml`，主要配置包括：

- 資料來源使用 H2 記憶體資料庫（`jdbc:h2:mem:testdb`）
- JPA 使用 `create-drop` 模式自動建立與銷毀結構
- OAuth2 使用測試用 client-id 和 client-secret
- 停用所有外部 API（Google Maps、Weather、Exchange Rate 設為 `enabled: false`）

#### 2.3 測試目錄結構

```
src/test/java/com/wego/
├── unit/                           # 單元測試
│   ├── service/
│   ├── domain/
│   └── mapper/
│
├── integration/                    # 整合測試
│   ├── repository/
│   ├── api/
│   └── security/
│
├── e2e/                            # 端對端測試
│
├── fixture/                        # 測試資料工廠
│
└── config/                         # 測試設定
```

---

### 3. 單元測試 (Unit Tests)

#### 3.1 命名規範

測試方法命名格式為 `methodName_scenario_expectedBehavior`，例如：

- `createTrip_withValidInput_shouldReturnCreatedTrip`
- `createTrip_withNullTitle_shouldThrowValidationException`
- `calculateSettlement_withThreeMembers_shouldReturnSimplifiedDebts`

#### 3.2 Service 層測試

Service 層測試使用 `@ExtendWith(MockitoExtension.class)` 搭配 `@Mock` 和 `@InjectMocks` 建立測試環境。關鍵要點：

- 以 `@Mock` 模擬 Repository 和外部依賴
- 以 `@InjectMocks` 自動注入被測試的 Service
- 使用 `@BeforeEach` 準備通用測試資料（透過 Fixture 工廠）
- 使用 `@Nested` 和 `@DisplayName` 依功能分組測試
- 使用 Given-When-Then 三段式結構撰寫每個測試
- 以 `verify()` 驗證 Repository 被正確呼叫
- 以 `assertThatThrownBy()` 驗證例外情況
- 使用 `argThat()` 驗證傳入 Repository 的參數內容

#### 3.3 Domain 層測試

Domain 層測試為純邏輯測試，不需要 Mock 框架。直接建立被測試物件，提供輸入資料，驗證輸出結果。

測試重點包括：

- 驗證核心演算法的正確性（如債務簡化計算）
- 測試正常情境（如三人均分、四人多筆支出）
- 測試已結清情境（淨額為零應回傳空清單）
- 使用有意義的測試資料（如具體金額、具體成員配置）

#### 3.4 路線優化測試

路線優化測試驗證最近鄰居演算法的排序結果：

- 三個以上景點應按最短路徑排序
- 兩個以下景點應直接返回原列表
- 空列表應返回空列表
- 使用具體座標驗證排序結果

---

### 4. 整合測試 (Integration Tests)

#### 4.1 Repository 整合測試

Repository 整合測試使用 `@DataJpaTest` 搭配 Testcontainers 啟動真實 PostgreSQL 容器。關鍵要點：

- 使用 `@Container` 宣告 PostgreSQL 容器
- 使用 `@DynamicPropertySource` 動態配置資料來源
- 使用 `TestEntityManager` 進行 flush 和 clear 確保測試隔離
- 測試自訂查詢方法的正確性（如依用戶 ID 查詢、依日期範圍查詢）

#### 4.2 API 整合測試

API 整合測試使用 `@SpringBootTest(webEnvironment = RANDOM_PORT)` 搭配 `MockMvc`。關鍵要點：

- 使用 `@ActiveProfiles("test")` 載入測試設定
- 在 `@BeforeEach` 中清理資料庫並建立測試用戶
- 使用 `@Nested` 依 API 端點分組（如 `POST /api/trips`、`GET /api/trips/{tripId}`）
- 驗證 HTTP 狀態碼、回應 JSON 結構、資料庫狀態
- 測試情境包括：有效請求（201）、驗證失敗（400）、未認證（401）、無權限（403）、不存在（404）

---

### 5. 測試資料工廠 (Test Fixtures)

測試資料工廠位於 `fixture/` 目錄，為每個核心實體提供工廠方法，用於快速建立測試資料。

#### 設計原則

| 原則 | 說明 |
|------|------|
| 計數器遞增 | 使用 `AtomicLong` 確保每次生成唯一資料（如 email、nickname） |
| 合理預設值 | 提供有意義的預設值（如日期設為未來 7-10 天） |
| 可覆寫 | 提供多載方法允許覆寫特定欄位（如指定 email、金額、幣別） |
| 關聯建立 | 提供建立關聯資料的輔助方法（如均分分攤明細） |

#### 可用的 Fixture 類別

| 類別 | 說明 |
|------|------|
| UserFixture | 建立測試用戶，可指定 email 和 nickname |
| TripFixture | 建立測試行程，可指定 ID、日期範圍 |
| ActivityFixture | 建立測試景點 |
| ExpenseFixture | 建立測試支出，可指定金額、幣別；提供均分分攤明細產生方法 |

---

### 6. 測試覆蓋率目標

#### 6.1 覆蓋率要求

| 層級 | 行覆蓋率目標 | 分支覆蓋率目標 |
|------|-------------|---------------|
| Service | >= 80% | >= 70% |
| Domain | >= 90% | >= 85% |
| Controller | >= 70% | >= 60% |
| Repository | >= 60% | - |
| **整體** | **>= 80%** | **>= 70%** |

#### 6.2 排除覆蓋率計算的項目

JaCoCo 排除以下類別的覆蓋率計算：

- `WegoApplication`（啟動類）
- `config/**`（設定類）
- `entity/**`（實體類）
- `dto/**`（資料傳輸物件）
- `exception/**`（例外類）

#### 6.3 執行測試與產生報告

| 指令 | 說明 |
|------|------|
| `./mvnw test` | 執行單元測試 |
| `./mvnw verify` | 執行整合測試 |
| `./mvnw jacoco:report` | 產生覆蓋率報告 |

報告位置：`target/site/jacoco/index.html`

---

### 7. TDD 工作流程

#### 7.1 開發一個新功能的步驟

以「新增景點」功能為例：

**Step 1: 寫測試 (RED)**

撰寫一個測試方法，呼叫尚不存在的 `activityService.createActivity()` 方法，斷言回傳結果不為 null 且包含預期的景點名稱。執行測試，確認測試失敗（因為方法尚未實作）。

**Step 2: 寫程式碼 (GREEN)**

實作最小程式碼使測試通過：建立 Activity 物件、設定 ID、儲存至 Repository、透過 Mapper 轉換為 Response 回傳。執行測試，確認測試通過。

**Step 3: 重構 (REFACTOR)**

加入完整的業務邏輯：權限檢查、找或建立地點、設定排序順序等。使用 Builder 模式改善程式碼可讀性。執行測試，確認測試仍然通過。

#### 7.2 TDD Checklist

開發新功能時，確認以下項目：

- [ ] 先寫測試，測試失敗
- [ ] 寫最小程式碼讓測試通過
- [ ] 重構程式碼
- [ ] 所有測試仍然通過
- [ ] 測試覆蓋正常情況與邊界情況
- [ ] 測試命名清楚描述預期行為

---

### 8. 持續整合 (CI) 設定

#### GitHub Actions 工作流程

CI 工作流程定義於 `.github/workflows/ci.yml`，在 push 和 pull request 到 `main`/`develop` 時觸發。只改文件的提交（只動到 `docs/`、`openspec/`、`*.md`）不觸發。同一個分支或 PR 有新的 push 時，還在跑的那一輪會被取消。

三個 job 同時跑，所以 CI 的長度就是最慢那個 job 的長度。

**執行步驟（`build` job）：**

1. 設定 JDK 17（Temurin 發行版）與 Node 20，啟用 Maven 與 npm 快取
2. 安裝前端相依套件（`npm ci`），執行 JS 單元測試（`npm test`）
3. 建置 CSS 與 JS（`npm run build`），並檢查提交的 `static/css/` 與 `static/js/dist/` 是不是最新的；過期、或有新的輸出檔沒加進版控就失敗
4. `./mvnw -B test jacoco:report -Dspring.profiles.active=test -Dskip.frontend=true`：Maven 只跑一次，測試與 JaCoCo 覆蓋率報告一起做（CSS／JS 用上一步建好的；打包由 `docker` job 驗證）
5. 上傳覆蓋率報告；低於 80% 只發出警告

**`e2e` job**：在 Chromium 上跑全部的 Playwright spec，包含無障礙檢查（`a11y.spec.ts` 有違規就失敗）。先編譯，再由 Playwright 自己啟動 e2e profile 的伺服器（`CI` 環境變數存在時不重建 CSS／JS，直接用提交的輸出；一次兩個 worker、失敗重試兩次）。其他引擎（WebKit、mobile Safari、Firefox）的跨引擎 spec 仍在本機跑：`npm run test:engines`。

全部的 spec 分給五台 runner 同時跑（job 的 `matrix`），每台有自己的伺服器，各自上傳報告 `e2e-report-<名稱>`（裡面的 `results.json` 有每個測試花多久）：

| 名稱 | 跑什麼 |
|------|--------|
| `a11y-1`、`a11y-2` | `tests/a11y.spec.ts`，分兩份（`--shard=n/2`） |
| `rest-1`～`rest-3` | 其餘的 spec，分三份（`--grep-invert "E2E-A11Y-" --shard=n/3`） |

無障礙檢查自己一組，是因為 Playwright 照「測試的個數」平分，而它的案例少、每個都長，混在一起會讓其中一份特別慢。它和其他案例靠標題分開：**`a11y.spec.ts` 每個案例的標題都要以 `E2E-A11Y-` 開頭，其他 spec 的標題不能有這個字串。**

改了分法之後，確認每個測試都剛好跑一次（在 `e2e/` 底下；後兩個數字相加要等於第一個）：

```bash
npx playwright test --project=chromium --list | tail -1
npx playwright test --project=chromium tests/a11y.spec.ts --list | tail -1
npx playwright test --project=chromium --grep-invert "E2E-A11Y-" --list | tail -1
```

要不要多分幾份、worker 要不要調高（`playwright.config.ts` 的 `workers`），先看各份報告裡的耗時。runner 是 4 核心，伺服器與瀏覽器共用。

**`docker` job**：`docker build .`，也就是 Railway 部署時會做的建置。映像檔用提交的 CSS／JS（`-Dskip.frontend=true`），不在裡面跑 Node。

在本機模擬 `e2e` job 的其中一份：先停掉 8080 上的伺服器，再 `cd e2e && CI=1 npx playwright test --project=chromium --grep-invert "E2E-A11Y-" --shard=1/3`（無障礙那一組是 `CI=1 npx playwright test --project=chromium tests/a11y.spec.ts`）。

---

### 9. 常見問題與最佳實踐

#### 9.1 測試應該獨立

每個測試方法必須獨立運作，不依賴其他測試的執行結果或執行順序。不要使用 `@Order` 建立測試間的依賴關係。每個測試應在自身的 `@BeforeEach` 或測試方法中建立所需的資料。

#### 9.2 避免過度 Mock

只 Mock 外部依賴（如 Repository、外部 API），不要 Mock 核心業務邏輯。例如，測試結算功能時，應 Mock `ExpenseRepository` 但使用真實的 `DebtSimplifier`，以確保測試真正驗證了業務邏輯的正確性。

#### 9.3 測試邊界條件

使用 `@Nested` 和 `@DisplayName` 組織邊界條件測試群組，至少涵蓋以下情境：

- 空列表
- 單一元素
- 最大值
- null 輸入

#### 9.4 使用有意義的測試資料

測試資料應反映真實使用場景，使測試具有文件化效果。例如，分帳測試使用「團體晚餐 3000 元」而非無意義的 `123.45`。測試方法名稱應包含業務語境，如 `calculateSettlement_withDinnerExpense_shouldSplitEvenly`。

---

## Part 2: 測試案例規格

> 此為最低需求行為規格，完整測試套件包含額外案例。

> 更新日期：2026-02-12

### 文件說明

本文件定義 Plan Pin 專案各模組的測試案例，供開發時參考實作。

---

### 1. 使用者模組 (User Module)

#### 1.1 OAuth 登入

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| U-001 | 首次 Google 登入 | Google OAuth 授權成功，email: new@test.com | 自動建立帳號，返回用戶資訊 | Integration |
| U-002 | 重複 Google 登入 | 已存在的帳號，Google 的名字與暱稱不同 | 直接登入；暱稱維持使用者自己改過的，頭像跟著 Google | Unit |
| U-002b | 首次登入、Google 的名字超過 50 字 | 名字 60 字 | 暱稱截到 50 字，不切斷表情符號 | Unit |
| U-003 | OAuth 授權失敗 | 用戶拒絕授權 | 導向登入頁，顯示錯誤訊息 | Integration |
| U-005 | OAuth Token 過期 | 過期的 token | 返回 401，要求重新登入 | Integration |

#### 1.2 Session 管理

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| U-010 | 取得當前用戶 | 有效 Session | 返回用戶資訊 | Unit |
| U-011 | Session 過期 | 過期 Session Cookie | 返回 401 | Integration |
| U-012 | 登出 | POST /api/auth/logout | 清除 Session，返回 200 | Integration |

---

### 2. 行程模組 (Trip Module)

#### 2.1 建立行程

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| T-001 | 正常建立行程 | title: "東京行", startDate: 2024-03-15, endDate: 2024-03-19 | 返回 201，行程已建立，建立者為 OWNER | Unit |
| T-002 | 缺少標題 | title: null | 返回 400，錯誤訊息「行程名稱不可為空」 | Unit |
| T-003 | 標題過長 | title: 101 字元 | 返回 400，錯誤訊息「行程名稱不可超過100字」 | Unit |
| T-004 | 結束日期早於開始 | startDate: 2024-03-20, endDate: 2024-03-15 | 返回 400，錯誤訊息「結束日期不可早於開始日期」 | Unit |
| T-005 | 開始日期為過去 | startDate: 2020-01-01 | 返回 400，錯誤訊息「開始日期不可為過去」 | Unit |
| T-006 | 未登入建立行程 | 無 Session | 返回 401 | Integration |

#### 2.2 查詢行程

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| T-010 | 查詢行程列表 | 用戶有 3 個行程 | 返回 3 個行程，依日期排序 | Unit |
| T-011 | 查詢行程列表（空） | 用戶無行程 | 返回空陣列 | Unit |
| T-012 | 查詢單一行程（成員） | tripId, 用戶是成員 | 返回行程詳情 | Unit |
| T-013 | 查詢單一行程（非成員） | tripId, 用戶非成員 | 返回 403 | Unit |
| T-014 | 查詢不存在行程 | 不存在的 tripId | 返回 404，錯誤碼 TRIP_NOT_FOUND | Unit |

#### 2.3 更新行程

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| T-020 | Owner 更新標題 | role: OWNER, newTitle | 更新成功 | Unit |
| T-021 | Editor 更新標題 | role: EDITOR | 返回 403（僅 OWNER 可修改基本資訊） | Unit |
| T-022 | Viewer 更新 | role: VIEWER | 返回 403 | Unit |
| T-023 | 更新為空標題 | title: "" | 返回 400 | Unit |

#### 2.4 刪除行程

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| T-030 | Owner 刪除行程 | role: OWNER | 刪除成功，關聯資料同時刪除 | Unit |
| T-031 | Editor 刪除行程 | role: EDITOR | 返回 403 | Unit |
| T-032 | Viewer 刪除行程 | role: VIEWER | 返回 403 | Unit |

#### 2.5 成員管理

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| T-040 | 產生邀請連結 (Owner) | role: OWNER, inviteRole: EDITOR, expiry: 7days | 返回邀請連結 | Unit |
| T-041 | 產生邀請連結 (Editor) | role: EDITOR | 返回邀請連結 | Unit |
| T-042 | 產生邀請連結 (Viewer) | role: VIEWER | 返回 403 | Unit |
| T-043 | 接受邀請（有效連結） | 有效 token | 加入行程，角色為連結指定角色 | Integration |
| T-044 | 接受邀請（過期連結） | 過期 token | 返回 400，錯誤碼 INVALID_INVITE_LINK | Integration |
| T-045 | 接受邀請（已是成員） | 已是成員 | 返回 400，錯誤訊息「已是行程成員」 | Unit |
| T-046 | 成員數達上限 | 已有 10 人 | 返回 400，錯誤碼 MEMBER_LIMIT_EXCEEDED | Unit |
| T-047 | Owner 移除成員 | role: OWNER, targetRole: EDITOR | 移除成功 | Unit |
| T-048 | Editor 移除成員 | role: EDITOR | 返回 403 | Unit |
| T-049 | Owner 變更成員角色 | EDITOR → VIEWER | 變更成功 | Unit |
| T-050 | 嘗試變更為 OWNER | targetRole: OWNER | 返回 400（需使用轉移功能） | Unit |

---

### 3. 活動/景點模組 (Activity Module)

#### 3.1 新增景點

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| A-001 | 新增景點（Editor） | placeName, day: 1, role: EDITOR | 新增成功，sortOrder 自動設為最後 | Unit |
| A-002 | 新增景點（Viewer） | role: VIEWER | 返回 403 | Unit |
| A-003 | 新增景點到不存在的天數 | day: 10（行程只有5天） | 返回 400，錯誤訊息「天數超出行程範圍」 | Unit |
| A-004 | 新增景點（使用 Google Place ID） | googlePlaceId | 自動取得地點詳情並建立 | Integration |

#### 3.2 更新景點

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| A-010 | 更新筆記 | note: "記得帶傘" | 更新成功 | Unit |
| A-011 | 更新時間 | startTime: "10:00", duration: 120 | 更新成功 | Unit |
| A-012 | 更新交通方式 | transportMode: "transit" | 更新成功 | Unit |

#### 3.3 刪除景點

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| A-020 | Editor 刪除景點 | role: EDITOR | 刪除成功，關聯文件解除關聯 | Unit |
| A-021 | Viewer 刪除景點 | role: VIEWER | 返回 403 | Unit |

#### 3.4 排序

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| A-030 | 同一天內拖拽排序 | activities: [A, B, C] → [A, C, B] | 更新 sortOrder | Unit |
| A-031 | 跨天移動景點 | activity A 從 day1 移到 day2 | 更新 day 和 sortOrder | Unit |
| A-032 | 空列表排序 | activities: [] | 不做任何事，返回成功 | Unit |

#### 3.5 路線優化

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| A-040 | 3 個景點優化 | A(0,0), B(10,0), C(5,0) | 返回優化建議 [A, C, B] | Unit |
| A-041 | 2 個景點 | A, B | 返回原順序（無需優化） | Unit |
| A-042 | 15 個以上景點 | 16 個景點 | 返回 400，建議分日 | Unit |
| A-043 | 優化後套用 | confirmed: true | 更新 sortOrder | Unit |

#### 3.6 交通時間

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| A-050 | 取得交通時間（開車） | origin, destination, mode: driving | 返回距離和時間 | Integration |
| A-051 | 取得交通時間（快取命中） | 相同參數第二次呼叫 | 從快取返回，不呼叫 API | Integration |
| A-052 | Google Maps API 失敗 | API 返回錯誤 | 返回 502，錯誤碼 EXTERNAL_API_ERROR | Integration |

---

### 4. 分帳模組 (Expense Module)

#### 4.1 新增支出

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| E-001 | 新增支出（均分） | amount: 3000, payer: A, splitType: EQUAL, members: [A,B,C] | 建立支出，每人分攤 1000 | Unit |
| E-002 | 新增支出（自訂金額） | splitType: CUSTOM, splits: {A: 1000, B: 1500, C: 500} | 依指定金額分攤 | Unit |
| E-003 | 新增支出（排除成員） | splitType: EQUAL, excludeMembers: [C] | A, B 各分攤 1500 | Unit |
| E-004 | 分攤金額不等於總額 | amount: 3000, splits 合計: 2500 | 返回 400，錯誤訊息「分攤金額不等於總額」 | Unit |
| E-005 | 新增外幣支出 | currency: JPY, amount: 10000 | 自動取得當時匯率並記錄 | Integration |
| E-006 | Viewer 新增支出 | role: VIEWER | 返回 403 | Unit |

#### 4.2 更新支出

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| E-010 | 建立者更新支出 | 自己建立的支出 | 更新成功 | Unit |
| E-011 | 非建立者更新支出 | 他人建立的支出, role: EDITOR | 更新成功（Editor 可編輯） | Unit |
| E-012 | Viewer 更新支出 | role: VIEWER | 返回 403 | Unit |

#### 4.3 刪除支出

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| E-020 | 建立者刪除支出 | 自己建立的支出 | 刪除成功 | Unit |
| E-021 | Editor 刪除他人支出 | 他人建立的支出, role: EDITOR | 返回 403 | Unit |
| E-022 | Owner 刪除他人支出 | role: OWNER | 刪除成功 | Unit |

#### 4.4 結算計算

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| E-030 | 三人均分結算 | A付300三人分, B付600三人分 | C付B 300 | Unit |
| E-031 | 複雜多筆結算 | 多筆支出、多幣別 | 返回簡化後的債務清單 | Unit |
| E-032 | 無支出結算 | 無支出記錄 | 返回空清單 | Unit |
| E-033 | 已全部結清 | 所有淨額為 0 | 返回空清單 | Unit |
| E-034 | 多幣別結算 | TWD + JPY 支出 | 統一換算為基準幣別後結算 | Unit |

#### 4.5 付款紀錄（2026-11-28 起；原本的「標記結清」）

結算＝分攤 − 付款紀錄（ADR-010）。「標記已付」記一筆付款，不再把分攤打勾。

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| E-040 | 記下結算要求的那一筆 | from、to、畫面上的金額 | 一筆付款，金額相同；結算少一筆 | Unit（`SettlementServiceTest.RecordPayment`） |
| E-041 | 舊的打勾被清掉 | `isSettled = true` 的分攤 | `markAsUnsettled()` 後旗標與時間都清空（給啟動時的轉換用） | Unit（`ExpenseSplitTest`） |
| E-042 | 金額或對象不是目前結算要的 | 過期頁面的金額、反方向、不存在的配對 | 不記錄，回 `false` | Unit |
| E-043 | 同一筆送兩次 | 兩次相同的請求 | 只記一筆 | Unit |
| E-044 | 改回未付 | 付款的 id | 刪除那一筆；不存在的 id 回 `false` | Unit |
| E-045 | 外幣花費用固定的匯率 | `exchangeRate` 有值 | 不查匯率、沒有警告 | Unit |
| E-046 | 快取不能代替權限檢查 | 成員看過之後，非成員請求 | `ForbiddenException` | Unit |
| E-047 | 舊資料轉換前後淨額相同 | 打過勾的分攤 | 每兩個人一筆付款、勾全部取消、淨額不變、可重跑 | Integration（`PaymentBackfillTest`，真的資料庫） |
| E-048 | `payments` 的查詢 | — | 依行程、換人、刪自己付給自己的、刪除行程 | Integration（`PaymentRepositoryTest`） |


---

### 5. 債務簡化演算法 (DebtSimplifier)

#### 5.1 基本情境

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| D-001 | 兩人簡單債務 | A 應收 100, B 應付 100 | B → A: 100 | Unit |
| D-002 | 三人鏈式債務 | A→B 100, B→C 100 | 簡化為 A→C 100 | Unit |
| D-003 | 三人環狀債務 | A→B 100, B→C 100, C→A 100 | 空清單（互相抵銷） | Unit |
| D-004 | 多人複雜債務 | 4人多筆複雜債務 | 最小化交易次數 | Unit |
| D-005 | 有零頭的分帳 | 1000 / 3 = 333.33... | 正確處理小數（四捨五入） | Unit |

#### 5.2 邊界情況

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| D-010 | 空輸入 | 空的支出清單 | 返回空清單 | Unit |
| D-011 | 單人支出 | 只有一人付款 | 其他人付給付款者 | Unit |
| D-012 | 金額為零 | amount: 0 | 正確處理，不產生債務 | Unit |
| D-013 | 極大金額 | 數百萬元 | 正確計算，無溢位 | Unit |

---

### 6. 檔案模組 (Document Module)

#### 6.1 上傳檔案

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| F-001 | 上傳 PDF | file.pdf, size: 5MB | 上傳成功，返回 URL | Integration |
| F-002 | 上傳 JPG | file.jpg | 上傳成功 | Integration |
| F-003 | 上傳 HEIC | file.heic | 自動轉換為 JPG 後上傳 | Integration |
| F-004 | 超過大小限制 | file: 15MB | 返回 400，錯誤碼 FILE_TOO_LARGE | Unit |
| F-005 | 不支援的格式 | file.exe | 返回 400，錯誤碼 UNSUPPORTED_FILE_TYPE | Unit |
| F-006 | 行程總量超限 | 行程已有 95MB，上傳 10MB | 返回 400，錯誤訊息「行程檔案容量已滿」 | Unit |
| F-007 | Viewer 上傳 | role: VIEWER | 返回 403 | Unit |

#### 6.2 關聯檔案

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| F-010 | 關聯到景點 | documentId, activityId | 更新 relatedActivityId | Unit |
| F-011 | 關聯到日期 | documentId, day: 2 | 更新 relatedDay | Unit |
| F-012 | 解除關聯 | activityId: null | 清除關聯 | Unit |

#### 6.3 刪除檔案

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| F-020 | 上傳者刪除 | 自己上傳的檔案 | 刪除成功，同時刪除 Storage 檔案 | Integration |
| F-021 | Owner 刪除他人檔案 | role: OWNER | 刪除成功 | Integration |
| F-022 | Editor 刪除他人檔案 | role: EDITOR | 返回 403 | Unit |

---

### 7. 代辦事項模組 (Todo Module)

#### 7.1 新增代辦

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| TD-001 | 新增代辦 | title: "訂機票", assigneeId, dueDate | 建立成功，status: PENDING | Unit |
| TD-002 | 新增無指派人代辦 | assigneeId: null | 建立成功 | Unit |
| TD-003 | Viewer 新增 | role: VIEWER | 返回 403 | Unit |

#### 7.2 更新代辦

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| TD-010 | 標記完成 | status: COMPLETED | 更新成功，設定 completedAt | Unit |
| TD-011 | 重新開啟 | status: PENDING | 更新成功，清除 completedAt | Unit |
| TD-012 | 變更指派人 | newAssigneeId | 更新成功 | Unit |

---

### 8. 權限檢查 (PermissionChecker)

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| P-001 | Owner canEdit | role: OWNER | true | Unit |
| P-002 | Editor canEdit | role: EDITOR | true | Unit |
| P-003 | Viewer canEdit | role: VIEWER | false | Unit |
| P-004 | Owner canDelete | role: OWNER | true | Unit |
| P-005 | Editor canDelete | role: EDITOR | false | Unit |
| P-006 | Owner canManageMembers | role: OWNER | true | Unit |
| P-007 | Editor canManageMembers | role: EDITOR | false | Unit |
| P-008 | 非成員 canView | 非成員 | false | Unit |

---

### 9. 外部 API 整合

#### 9.1 Google Maps API

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| G-001 | 搜尋地點 | query: "淺草寺" | 返回地點列表 | Integration |
| G-002 | 取得距離矩陣 | origins, destinations, mode | 返回距離與時間 | Integration |
| G-003 | API 配額用盡 | - | 返回 502，錯誤訊息 | Integration |
| G-004 | 無效 API Key | - | 返回 502 | Integration |

#### 9.2 天氣 API

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| W-001 | 取得 5 天預報 | lat, lng | 返回天氣資料 | Integration |
| W-002 | 超出預報範圍 | 10 天後的日期 | 返回「天氣預報尚未開放」 | Unit |

#### 9.3 匯率 API

| 測試 ID | 測試案例 | 輸入 | 預期結果 | 類型 |
|---------|----------|------|----------|------|
| X-001 | 取得匯率 | from: JPY, to: TWD | 返回匯率 | Integration |
| X-002 | 使用快取匯率 | 24 小時內第二次 | 從快取返回 | Integration |
| X-003 | 不支援的幣別 | from: XXX | 返回 400 | Unit |

---

### 10. 測試執行優先級

#### 10.1 CI/CD 流程

```
1. Pre-commit (本地)
   └── 執行相關模組的 Unit Tests

2. Pull Request
   └── 執行所有 Unit Tests
   └── 執行所有 Integration Tests
   └── 檢查覆蓋率 >= 80%

3. Merge to Main
   └── 執行所有 Unit Tests
   └── 執行所有 Integration Tests
   └── 執行 E2E Tests
   └── 部署到 Staging

4. Release
   └── 執行完整測試套件
   └── 效能測試
   └── 部署到 Production
```

#### 10.2 測試標籤

測試使用 JUnit 5 的 `@Tag` 標記分類：

| 標籤 | 說明 | 執行時機 |
|------|------|----------|
| `fast` | 快速測試 | PR 必跑 |
| `slow` | 慢速測試（如整合測試） | 排程執行 |
| `critical` | 關鍵路徑測試 | 永遠執行 |

---

### 11. 測試資料管理

#### 11.1 測試資料庫

| 環境 | 資料庫 | 用途 |
|------|--------|------|
| Unit Test | H2 In-Memory | 快速、隔離 |
| Integration Test | Testcontainers PostgreSQL | 真實資料庫行為 |
| E2E Test | Staging PostgreSQL | 完整環境測試 |

#### 11.2 測試資料清理

每個測試方法執行前（`@BeforeEach`），依照外鍵約束順序清理資料庫。清理順序為：Document → ExpenseSplit → Expense → Activity → Todo → TripMember → Trip → User。

---

### 12. E2E 測試案例 (End-to-End)

> 使用 Playwright 執行，模擬真實使用者操作流程。

#### 12.0 選擇器、無障礙檢查與跨引擎

**選擇器的優先順序**

1. 角色與名稱：`getByRole('button', { name: '儲存' })`、`getByLabel('金額')`
2. 測試標記：`getByTestId('expense-row')`
3. 表單欄位的 `name` 或 `id`（例如 `input[name="title"]`）

不要用樣式 class（`.glass-card`、`.text-red-500`、`.flex.gap-2`）當選擇器。介面重構會換掉所有樣式 class，綁在上面的測試會全部失效。檢查指令：

```bash
grep -nE "locator\(['\"]\.|\[class" e2e/tests/*.ts   # 應該沒有結果
```

**`data-testid` 命名規則**：`{區域}-{元件}[-{動作或狀態}]`，全小寫、用連字號。

| 種類 | 寫法 | 例子 |
|------|------|------|
| 頁面的 `<main>` | `{區域}-page`、`{區域}-{檢視}-page` | `todo-page`、`expense-list-page`、`trip-form-page` |
| 清單與列 | `{區域}-list`、`{區域}-row`（卡片用 `-card`） | `todo-list`、`expense-row`、`trip-card` |
| 動作 | `{區域}-{動作}` | `expense-add`、`trip-edit`、`document-delete` |
| 空狀態 | `{區域}-empty`，裡面的按鈕 `{區域}-empty-add` | `todo-empty`、`todo-empty-add` |
| 表單 | `{區域}-form`、`-form-submit`、`-form-cancel` | `trip-form-submit` |
| 欄位 | `{區域}-{欄位}-input`（下拉為 `-select`） | `expense-amount-input`、`expense-payer-select` |
| 對話框 | `{區域}-{用途}-dialog`、`-cancel`、`-confirm` | `activity-delete-dialog`、`activity-delete-confirm` |
| 導覽 | `nav-global`、`nav-trip`（`<nav>`）；`nav-global-{trips｜expenses｜documents｜profile}`、`nav-trip-{overview｜activities｜expenses｜documents｜todos}`（項目）；`nav-back`（頁首的返回鍵） | `nav-trip-expenses` |
| 抽屜、對話框、選單 | id 就是 testid：`{id}`、`{id}-close`（抽屜的 ✕）；`{id}-cancel`、`{id}-confirm`（對話框）；`{id}-button`、`{id}-list`（選單）。`WeGo.ui.confirm` 產生的是 `confirm-dialog`、`confirm-dialog-cancel`、`confirm-dialog-confirm` | `delete-expense-confirm` |
| 通知 | `toast-region`、`toast-{success\|error\|warning\|info}`；裡面的 `toast-title`、`toast-message`、`toast-close` | `toast-error` |
| 欄位錯誤 | `field-error` | — |

- 區域名稱：`trip`、`activity`、`expense`、`personal-expense`、`settlement`、`statistics`、`todo`、`document`、`member`、`invite`、`profile`、`chat`、`auth`、`nav`、`toast`、`error`。
- 同一個清單的每一列用同一個標記，用 `.filter({ hasText })` 或 `.first()` 選出要的那一列。
- 同一個畫面會同時出現的兩個元素不能用同一個標記（清單列除外）。
- 由 JS 產生的元素也要加（通知、助手的訊息：`js/pages/assistant.js`）。
- 新增或改動互動元素時，同一個 PR 補上標記。

**無障礙檢查**（`e2e/tests/a11y.spec.ts`，使用 `@axe-core/playwright`）

- 每一頁在使用者會遇到的每一種狀態各掃一次（有內容、空的、抽屜打開、欄位有錯、demo 行程裡的同一頁），亮、暗主題各一次，規則為 WCAG 2.2 AA。
- 案例照產品的區塊分，單數是亮色、雙數是暗色：E2E-A11Y-003～010 是 `/dev/ui`；011～034 依序是待辦、總覽、路線、花費、統計與結算、個人花費、文件、成員與邀請、行程清單與行程設定、助手、全站花費／文件與「我的」、首頁／登入／錯誤頁。一個區塊一個案例，它們才能同時跑；每個案例用自己的帳號、自己建資料。
- **有任何違規就失敗**。一個案例會掃完它全部的狀態再失敗，失敗訊息列出每一筆：哪個狀態、哪條規則、哪個元素（對比不足時連同量到的顏色）。
- 頁面多了一種狀態：加進那個區塊的案例。案例的標題要以 `E2E-A11Y-` 開頭（CI 靠它把無障礙檢查分到自己的 runner，見第 8 節的 `e2e` job）。
- axe 的 `violations` 是確定的違規；`incomplete` 需要人工判斷。違規數為 0 不代表頁面就是無障礙的。

```bash
cd e2e
npm run test:a11y          # 有違規就失敗
```

**跨引擎**

`playwright.config.ts` 有五個 project：`chromium`、`mobile-chrome` 跑全部 spec；`webkit`、`mobile-safari`、`firefox` 只跑 `user-journey.spec.ts`、`a11y.spec.ts`、`frontend-build.spec.ts`、`server-messages.spec.ts`、`todo-htmx.spec.ts`、`sheet-route.spec.ts`、`components.spec.ts`、`components-controls.spec.ts`、`navigation.spec.ts`、`page-transitions.spec.ts`、`document.spec.ts`、`member.spec.ts`、`trip.spec.ts`、`dark-mode.spec.ts`、`profile.spec.ts`、`chat.spec.ts`、`public-pages.spec.ts`、`demo.spec.ts`、`dock.spec.ts`、`map.spec.ts`、`live.spec.ts` 與 `share.spec.ts`。`offline.spec.ts`（離線可讀）只在 `chromium`、`mobile-chrome` 上跑，也是唯一開著 service worker 的 spec（模組載入、htmx、通知、元件、導覽、換頁轉場、有進度的上傳與 PDF 預覽、剪貼簿、帶檔案的 htmx 表單與日曆元件、第一次繪製前就要定下來的主題這些和瀏覽器引擎有關的行為；清單在 `playwright.config.ts` 的 `CROSS_ENGINE_SPECS`）。第一次執行前要安裝瀏覽器：

```bash
cd e2e
npx playwright install webkit firefox
npm run test:engines
```

Playwright 的 WebKit 不等於真的 Safari，也測不到螢幕閱讀器、service worker 在 Safari 上的實際行為、手指的拖曳。這些要實機看：步驟在 `openspec/changes/ui-refactor/tasks.md` 的 5.4（iOS Safari、桌機 Safari 與 Firefox、VoiceOver）。實機發現的問題修掉之後，補一個對應的 E2E 或 a11y 案例。

**在本機執行**

E2E 用 `e2e` 設定檔啟動應用程式（H2 記憶體資料庫、測試登入端點、外部 API 走假資料）。Playwright 會自己啟動伺服器；也可以先手動啟動，Playwright 會沿用：

```bash
./mvnw spring-boot:run -DskipTests -Dspring-boot.run.profiles=e2e -Dspring-boot.run.useTestClasspath=true
```

- `useTestClasspath=true` 不能省：H2 是 test scope 的相依套件。
- 資料庫在記憶體裡，重啟伺服器就清空。同一個伺服器跑很多輪之後，共用測試帳號的行程會超過儀表板顯示的 10 筆。
- `e2e` 設定檔把 API 限流調高（`wego.rate-limit.requests-per-minute`）。平行執行的瀏覽器共用同一個 IP，用預設的每分鐘 100 次會被擋。

**截圖比對**

`e2e/tests/visual-baseline.spec.ts` 對 12 個主要頁面在 390px、1280px、1440px、亮暗主題各截一張（實際 66 張：11 個有資料的頁面 × 3 個寬度 × 2 個主題；截圖檔不進版控，只和這台機器上一次錄的比）。1280px 起細節與成員的面板是停靠的，用來確認建置或樣式的變更沒有改到畫面。平常不執行，要設 `VISUAL_BASELINE=1`：

```bash
# 錄基準（先重啟伺服器，資料庫要是空的）
VISUAL_BASELINE=1 npx playwright test tests/visual-baseline.spec.ts --project=chromium --update-snapshots

# 改完之後比對（同樣先重啟伺服器）
VISUAL_BASELINE=1 npx playwright test tests/visual-baseline.spec.ts --project=chromium
```

截圖存在 `e2e/tests/visual-baseline.spec.ts-snapshots/`，不進版控。問候語、倒數、天氣、邀請連結會被遮住；其餘畫面仍有跟日期有關的內容，錄製與比對要在同一天做。

讀結果時要知道的兩件事：

- 只在 `chromium` 這個 project 執行，其他 project 會略過。spec 自己設定兩種寬度，換 project 不會多測到東西
- 文件清單（1280px、亮色）偶爾會差 1px：排序選單那一列的高度是 24.5px，進位結果每次不一定相同。同一個建置跑四次，兩次 48 張全過、兩次只有這一張不同。只有這一張、差異是整塊上下移 1px 時，再跑一次確認

**`@WebMvcTest` 的頁面斷言**

`src/test/java/com/wego/controller/web/LayoutAssertions.java` 提供這些共用的斷言，新的頁面測試照著用：

| 斷言 | 驗證什麼 |
|------|----------|
| `usesPageLayout(NAV_TRIP, "expenses")`、`usesPageLayout(NAV_GLOBAL, "trips")` | 頁面經過 `fragments/layout :: page`、有通知區；頁面上只有一條導覽、種類正確、項目齊全，而且只有指定的那一項帶 `aria-current="page"` |
| `usesPageLayout(NAV_NONE)` | 同上，用在沒有導覽的頁面（首頁、登入、邀請）：頁面上不能出現導覽 |
| （上面兩個都包含）`obeysContentSecurityPolicy()` | 頁面上沒有 CSP 會擋下的東西：沒有 `src` 不是本站檔案的 `<script>`、沒有 `onclick=` 這類屬性、沒有 `<style>`、沒有 CDN 網址。CSP 本身由 `ContentSecurityPolicyTest` 逐項斷言，多一個來源就失敗 |
| `showsServerMessages()` | 給 `success`、`error` 屬性時，版面各顯示一次 |
| `leavesServerMessagesToThePage()` | 傳 `serverMessages=false` 的頁面，版面不重複顯示 |

比對輸出的 HTML 時先把空白正規化（`replaceAll("\\s+", " ")`）：模板把屬性寫成多行，直接比對 `name="status" value="…"` 會因為換行而不成立。

**JS 的測試**

分兩種，依「需不需要瀏覽器」決定寫在哪裡：

| 測什麼 | 寫在哪裡 | 怎麼跑 |
|--------|----------|--------|
| 不需要瀏覽器的邏輯：彈簧的數值、金額格式化、資料轉換 | `src/main/frontend/test/*.test.js`，用 Node 內建的 `node:test` 與 `node:assert` | `cd src/main/frontend && npm test` |
| 元件在頁面上的行為：焦點、鍵盤、版面、動畫、無障礙 | `e2e/tests/components.spec.ts`（通知、圖示、選單、抽屜、對話框）與 `components-controls.spec.ts`（按鈕、表單、分段選擇、金額、日期、排序、翻牌、清單、狀態），在元件頁 `/dev/ui` 上操作 | `cd e2e && npx playwright test components` |

- 不用 jsdom。它沒有 `inert`、版面與 Web Animations，測得過不代表瀏覽器裡是對的；元件的行為直接在五個引擎上測。
- 要讓邏輯能在 Node 測，就不要在模組載入時碰 `document`、`window`；時間來源用參數傳入（範例：`lib/motion.js` 的 `run({ clock })` 與 `test/motion.test.js`）。
- `/dev/ui` 只在 `dev` 與 `e2e` profile 存在（`DevUiController`），用真的片段與打包檔渲染每個元件。新增元件時在這一頁加一節，並在這兩支 spec 之一補鍵盤與焦點的測試。
- `a11y.spec.ts` 的 E2E-A11Y-003～010 掃 `/dev/ui`（亮、暗），**有任何違規就失敗**。003／004 是剛載入的樣子；操作後才有的狀態另外掃：通知（005／006）、選單與抽屜與對話框（007／008）、控制項的其他狀態（009／010：送出中的按鈕、缺日期的錯誤、移動中的一站、勾掉的待辦、已付的結算、超支的預算條）。元件多了一種看得到的狀態，就加進 009／010。
- 在元件頁上寫測試時要知道的事：
  - 開頭關掉平滑捲動（兩支 spec 的 `openComponentPage` 都有），否則 WebKit 滿載時會在捲動動畫還沒結束時點擊。
  - `getByLabel('金額')` 也會比對到 `aria-label`、`aria-labelledby` 含這兩個字的區塊與按鈕；用 `{ exact: true }` 或 `getByRole('textbox', { name: … })`。
  - Safari 用滑鼠按按鈕不會讓按鈕取得焦點；要驗證焦點的測試用鍵盤操作（`focus()` 後按 Enter）。
  - 月曆（Cally）在每次按方向鍵之後過一下才移動焦點；連按之前先等上一次的焦點到位。
  - 值會變化的樣式（顏色、底線）有轉場，用 `expect.poll` 等它到位，不要讀一次就比。
  - 由事件累積出來的數字（`page.on('request')` 收集的請求）同樣用 `expect.poll`：畫面上的東西出現，不代表它引發的請求已經送出並通知到測試。地圖的站點在框有尺寸之前就畫好，圖磚要等它有尺寸才會要；讀一次就比的寫法在 Firefox 滿載時失敗過一次（E2E-MAP-002，單獨重跑重現不了）。「還沒有發出任何請求」的斷言則先等 `networkidle` 再讀。
- **測試要自己的帳號時用 `uniqueEmail('前綴')`**（`e2e/fixtures/auth-helper.ts`），不要用 `Date.now()` 自己組。worker 是平行的，常常在同一毫秒開始；兩個測試組出同一個電子郵件就會共用一個帳號，各自看到對方建立的行程，失敗的樣子是「點了第一張行程卡，卻等不到自己那個行程的網址」。
- 換頁轉場（`page-transitions.spec.ts`）：瀏覽器有沒有跨文件轉場，由測試在執行時問瀏覽器（`'CSSViewTransitionRule' in window`），兩種情況都算對。`pagereveal` 跟著第一幀來，機器忙的時候可能比 `load` 還晚，要讀轉場的資訊先等它。
- 舊的 `static/js` 腳本與測試可以從 `WeGo.ui` 取用共用工具（`announce`、`openLayer`、`motion`）。

**htmx 片段端點的測試**

每個回片段的端點至少測：帶 `HX-Request` 回片段（沒有外層頁面）、不帶時轉向、沒有權限 403、找不到 404、沒有 CSRF token 403。範例是 `TodoWebControllerTest` 的 `changeStatus_*`。E2E 的範例是 `todo-htmx.spec.ts`。

有抽屜的頁面（新增、編輯的網址）另外測：htmx 請求回表單片段、直接開啟回清單頁且抽屜是開的（`open="open"`、`data-close-href`）、驗證沒過回 200 與帶錯誤的表單、成功時的 `HX-Retarget`／`HX-Reswap`／`HX-Trigger`（訊息用 `sheetDoneMessage` 那樣從標頭讀回來比對）、一般送出時的轉向與 flash。範例是 `TodoWebControllerTest` 的 `newTodo_*`、`createTodo_*`、`editTodo_*`、`updateTodo_*`、`deleteTodo_*`；E2E 是 `sheet-route.spec.ts`（E2E-SHEET-001～011，五個引擎）。

demo 的 controller 測試要實際渲染模板，並確認頁面上沒有 `/trips/` 開頭的連結（`DemoTodoControllerTest`）；`@Import` 要帶 `DemoWriteFilter`，寫入才會被攔下。

上傳檔案的 E2E（`document.spec.ts`）：`e2e` profile 的檔案存在記憶體裡（`MockStorageClient`），不需要 Supabase。伺服器會檢查檔案內容和它的格式是不是相符，所以測試用的檔案要是真的 PNG 或 PDF（規格開頭的 `PNG`、`PDF` 兩個常數）。要看到上傳中的畫面，用 `page.route` 把那個 POST 拖住一下；要測伺服器的 413、500，用 `route.fulfill`。和瀏覽器有關的內容（PDF 能不能在頁面裡顯示）在測試裡照 `navigator.pdfViewerEnabled` 分兩邊斷言，不要假設是哪一種。

量元素的高度時先四捨五入（`Math.round(box.height)`）：Firefox 量 44px 的按鈕會得到 43.99994。小按鈕（`.ui-btn--sm`）看起來是 36px、點擊範圍是 44px（`::before`），量外框會得到 36，不要用這個方法檢查它（`components.spec.ts` 有它自己的測試）。

需要第二個人的 E2E（Viewer 或 Editor 看到什麼、被移出之後怎樣）：`fixtures/test-setup.ts` 的 `joinTrip(browser, ownerPage, tripId, { name, role })`。它照實際的流程做——建立者產生邀請連結，另一個帳號在自己的瀏覽器 context 裡接受——回傳那個人的 `context`、`page`、`userId`；測試結束時關掉 `context`（放在 `finally`）。它留下一個還有效的邀請連結，成員抽屜會顯示那個連結，不是「產生連結」的按鈕。

確認對話框每次都是新的元素，關閉有動畫：回答之後先 `await expect(page.getByTestId('confirm-dialog')).toBeHidden()` 再做下一件事，不然第二次問的時候頁面上有兩個。

`<details>` 開著沒有、伺服器渲染的屬性有沒有，用 `toHaveAttribute('open', /.*/)`：Thymeleaf 把布林屬性寫成 `open="open"`，而 `toHaveJSProperty` 在沒有 JavaScript 的 context 裡不能用。

沒有 JavaScript 的 E2E：用點擊換頁之後，先等換頁轉場結束再點下一個東西（`fixtures/test-setup.ts` 的 `transitionOver(page)`；不要自己量一次 `document.getAnimations()`——新文件剛出現時轉場還沒開始，會量到 0）。轉場進行中 Playwright 的點擊會一直被擋到逾時，真人的點擊不會。整個測試都在沒有 JavaScript 的 context 裡走流程時，開 context 就加 `reducedMotion: 'reduce'`（沒有轉場，不用每一步都等；`trip.spec.ts` 的 E2E-TRIP-010）。

沒有 JavaScript 時通知關不掉，所以它不擋點擊、過一會兒自己消失（`components/toast.css` 的 `@media (scripting: none)`）。E2E-TRIP-010 在通知還在的時候點它底下的「行程設定」，就是在驗這件事。

重構過的頁面在 `a11y.spec.ts` 的「rebuilt pages」那一組加上它的每一種狀態（有資料、空、抽屜開著、欄位有錯誤、demo），那一組有違規就失敗。

**寫 spec 時的慣例**

| 要做的事 | 用法 | 原因 |
|----------|------|------|
| 匯入 `test`、`expect` | `import { test, expect } from '../fixtures/test'` | 這個 `test` 會在本機回應第三方圖片（天氣圖示），並把行程清單上方的說明卡標成已關閉（cookie `wego_intro`）。直接用 `@playwright/test` 的話，行程總覽等不到網路閒置，行程清單的截圖與位置會多一張卡。要測說明卡本身時用 `prepareContext(context, { intro: true })`；context 的登入狀態如果是從別的 context 複製來的（`storageState`），cookie 也一起複製了，要再 `context.clearCookies({ name: 'wego_intro' })` |
| 自己開的 context | `await prepareContext(context)` | `browser.newContext()` 開的 context 不會自動套用上面的處理 |
| CSP 違規 | 不用做什麼：頁面上任何東西被 CSP 擋下，這個測試就失敗 | fixture 監聽每一頁的 `securitypolicyviolation`。CSP 沒有例外，被擋下就是模板或腳本的錯，改頁面 |
| 測試要替頁面加樣式 | `await addStyles(page, 'html { scroll-behavior: auto !important; }')` | 不要用 `page.addStyleTag`：它塞的是行內 `<style>`，會被 CSP 擋下（然後測試因為上一列而失敗）。`addStyles` 用腳本建立樣式表，不經過 CSP |
| 測試用的工具本身被擋 | `toolMayBeRefused(/^connect-src: https:\/\/fonts\.googleapis\.com\//)` | 只給「不是頁面造成的」用，例如 axe 自己去抓其他網域的樣式表。頁面造成的不能用它蓋掉 |
| 外部的字型與套件 | 不用做什麼（`prepareContext` 處理） | 每一頁都從 Google Fonts 載入字型，`load` 事件會等它；請求卡住時 `page.goto` 會在一個已經完整的頁面上等到 30 秒逾時。fixture 替 `fonts.googleapis.com`、`fonts.gstatic.com`、`cdn.jsdelivr.net` 的請求加上 8 秒期限並在 worker 裡快取。看到 `page.goto … waiting until "load"` 逾時，先看失敗時的頁面快照：內容完整的話就是外部請求，不是頁面 |
| 填行程日期 | `setTripDates(page, '2027-03-15', '2027-03-19')` | 行程表單的日期是 `<wego-date-range>`（一個日曆點兩下），兩個欄位由元素寫入。這個方法透過元素設定，等同在日曆上選。要測伺服器怎麼擋「回程日比出發日早」時加 `{ direct: true }`（元素與日曆都選不出這種範圍）。在日曆上實際點選的測試是 E2E-UI-073 與 E2E-TRIP-003 |
| 需要一個行程 | `createTripThroughApi(page, { title, startOffset, endOffset })`；要走表單時 `createTestTrip(page)` | API 比較快，也能建立進行中或已結束的行程（表單建立後停在新行程的總覽，上面有「已建立行程」的通知） |
| 選景點日期 | `setActivityDate(locator, '2027-03-15')` | 這個欄位是下拉選單 |
| 呼叫需要 CSRF 的 API | `apiPost`、`apiPut`、`apiDelete` | token 從 `<meta name="_csrf">` 讀。`XSRF-TOKEN` cookie 的原始值放進標頭會被拒絕（403） |
| 斷言開關狀態 | `toHaveAttribute('data-state', 'open')`、`aria-expanded` | 不要斷言樣式 class（`scale-100`、`text-red-500`） |
| 刪除確認 | 點頁面裡的確認按鈕（`*-delete-confirm`） | 專案不用瀏覽器的 `confirm()` |

#### 12.1 現有的 spec（2026-11-28）

`e2e/tests/` 有 32 支 spec；五個 project 合計 1547 個測試。每個案例的名字以編號開頭，要找某個行為的測試就搜編號的字首。

| spec | 編號 | 測什麼 |
|------|------|--------|
| `health.spec.ts` | — | 健康檢查、公開頁面有回應 |
| `auth.spec.ts` | E2E-AUTH | 登入、登出、沒登入時被帶去登入、登入後回到原本要去的地方 |
| `public-pages.spec.ts` | E2E-PUB | 首頁（含短片：自己換場、選章節、暫停、減少動態效果、沒有 JavaScript）、登入頁、錯誤頁；沒登入開不存在的網址是 404 |
| `navigation.spec.ts` | E2E-NAV | 兩條導覽、目前項目、說明卡 |
| `page-transitions.spec.ts` | E2E-VT | 換頁轉場的方向、共用元素、減少動態效果 |
| `sheet-route.spec.ts` | E2E-SHEET | 有網址的抽屜：返回、往前、直接開啟、重新整理、沒有 JavaScript |
| `dock.spec.ts` | E2E-DOCK | 桌機 ≥ 1280px 停靠的面板 |
| `trip.spec.ts` | E2E-TRIP | 行程清單、建立、設定、刪除、封面 |
| `trip-overview.spec.ts` | E2E-OV | 行程總覽的三個階段 |
| `activity.spec.ts` | E2E-ROUTE | 路線頁：新增、編輯、排序、最短順序、天氣 |
| `map.spec.ts` | E2E-MAP | 路線頁的地圖（假圖磚，不連外） |
| `expense.spec.ts` | E2E-EXPENSE | 團隊花費與統計 |
| `personal-expense.spec.ts` | E2E-PE | 個人花費與預算 |
| `settlement.spec.ts` | E2E-SETTLE | 結算與付款紀錄 |
| `document.spec.ts` | E2E-DOC | 文件：上傳、分組、細節、刪除 |
| `todo.spec.ts`、`todo-htmx.spec.ts` | E2E-TODO、E2E-HTMX | 待辦；htmx 的局部置換、樂觀更新 |
| `member.spec.ts` | E2E-MEM | 成員、邀請、角色、合併（兩個瀏覽器 context） |
| `across-trips.spec.ts` | E2E-ALL | 全站花費、全站文件 |
| `profile.spec.ts` | E2E-PROFILE | 我的 |
| `chat.spec.ts` | E2E-CHAT | 助手：串流、退回一次送出、錯誤、額度、手機上是一整頁（背景不顯示、不能拖）、螢幕鍵盤出現時輸入列與對話的位置（鍵盤是模擬的） |
| `live.spec.ts` | E2E-LIVE | 別人修改時即時更新（兩個瀏覽器） |
| `share.spec.ts` | E2E-SHARE | 分享連結：開啟與複製、沒登入的人每一頁都能看、寫入被擋下、停止後失效（兩個瀏覽器 context，其中一個沒有登入） |
| `offline.spec.ts` | E2E-OFFLINE | 離線可讀（只跑 Chromium；唯一打開 service worker 的 spec） |
| `demo.spec.ts` | E2E-DEMO | 範例行程：每一頁都看得到、寫入被擋下 |
| `server-messages.spec.ts` | E2E-MSG | 伺服器訊息只顯示一次 |
| `dark-mode.spec.ts` | E2E-DARK | 主題切換、第一次繪製前就套用 |
| `frontend-build.spec.ts` | E2E-BUILD | 打包檔載入、需要時才下載的進入點 |
| `components.spec.ts`、`components-controls.spec.ts` | E2E-UI | 元件頁 `/dev/ui` 上每個元件的鍵盤、焦點、狀態 |
| `a11y.spec.ts` | E2E-A11Y | axe（WCAG 2.2 AA）：主要頁面、`/dev/ui`、每一頁的每種狀態 |
| `user-journey.spec.ts` | — | 一條完整的路：建立行程 → 排路線 → 記一筆 → 上傳文件 → 勾待辦 |
| `visual-baseline.spec.ts` | — | 截圖比對（`VISUAL_BASELINE=1` 才跑；先重啟伺服器，資料才是乾淨的） |

所有 spec 共用的設定在 `e2e/fixtures/test.ts` 的 `prepareContext`：第三方圖片與地圖圖磚在本機回應、擋掉 service worker、不連事件串流、**頁面上有 CSP 違規就失敗**。

下面 12.2 起的表格是專案初期規劃的案例（E2E-001…），保留作為「要涵蓋哪些流程」的清單；實際的斷言以上表的 spec 為準。

#### 12.2 使用者登入流程

| 測試 ID | 測試案例 | 步驟 | 預期結果 |
|---------|----------|------|----------|
| E2E-001 | Google OAuth 登入 | 1. 進入首頁<br>2. 點擊「以 Google 登入」<br>3. 完成 Google 授權 | 導向 Dashboard，顯示用戶名稱 |
| E2E-002 | 未登入存取行程頁 | 1. 直接訪問 /trips/xxx | 導向登入頁 |
| E2E-003 | 登出流程 | 1. 已登入狀態<br>2. 點擊登出 | 導向首頁，Session 已清除 |

#### 12.3 行程建立與編輯流程

| 測試 ID | 測試案例 | 步驟 | 預期結果 |
|---------|----------|------|----------|
| E2E-010 | 建立新行程完整流程 | 1. 登入<br>2. 點擊「建立行程」<br>3. 填寫名稱「東京五日遊」<br>4. 選擇日期 3/15-3/19<br>5. 點擊確認 | 行程建立成功，導向行程主頁 |
| E2E-011 | 新增景點完整流程 | 1. 進入行程主頁<br>2. 點擊「新增景點」<br>3. 搜尋「淺草寺」<br>4. 選擇搜尋結果<br>5. 設定時間 10:00 | 景點出現在清單中，顯示時間 |
| E2E-012 | 拖拽排序景點 | 1. 行程有 3 個景點 A, B, C<br>2. 長按景點 C<br>3. 拖拽到 A 之後 | 順序變為 A, C, B，交通時間重新計算 |
| E2E-013 | 跨日移動景點 | 1. Day1 有景點 A<br>2. 點擊景點 A 選單<br>3. 選擇「移至 Day2」 | 景點移至 Day2，Day1 清單更新 |
| E2E-014 | 刪除景點 | 1. 點擊景點卡片<br>2. 在抽屜中點擊刪除<br>3. 確認刪除 | 景點從清單移除 |

#### 12.4 協作邀請流程

| 測試 ID | 測試案例 | 步驟 | 預期結果 |
|---------|----------|------|----------|
| E2E-020 | 產生邀請連結 | 1. Owner 進入行程<br>2. 點擊「邀請成員」<br>3. 選擇 Editor 角色<br>4. 選擇 7 天有效期<br>5. 產生連結 | 顯示可複製的邀請連結 |
| E2E-021 | 透過連結加入行程 | 1. 新用戶點擊邀請連結<br>2. 以 Google 登入<br>3. 確認加入 | 成功加入行程，角色為 Editor |
| E2E-022 | 過期連結無法加入 | 1. 使用過期的邀請連結 | 顯示「連結已過期」錯誤訊息 |
| E2E-023 | 成員清單顯示 | 1. 行程有 3 位成員<br>2. 進入成員管理頁 | 顯示所有成員與角色 |

#### 12.5 分帳完整流程

| 測試 ID | 測試案例 | 步驟 | 預期結果 |
|---------|----------|------|----------|
| E2E-030 | 新增支出（均分） | 1. 進入分帳頁<br>2. 點擊「新增支出」<br>3. 輸入「午餐」¥3000<br>4. 選擇付款者 A<br>5. 選擇均分（A, B, C）<br>6. 確認 | 支出出現在清單，每人分攤 ¥1000 |
| E2E-031 | 新增支出（自訂金額） | 1. 新增支出 $1000<br>2. 選擇自訂分攤<br>3. A: $500, B: $300, C: $200 | 依指定金額分攤 |
| E2E-032 | 多幣別支出 | 1. 新增 ¥10000 支出<br>2. 新增 $500 TWD 支出<br>3. 查看結算 | 統一換算為基準幣別顯示 |
| E2E-033 | 查看結算結果 | 1. 行程有多筆支出<br>2. 點擊「查看結算」 | 顯示簡化後的債務清單 |
| E2E-034 | 標記債務結清 | 1. 在結算頁面<br>2. 點擊某筆債務的「標記已結清」 | 該筆標記為已結清，UI 更新 |
| E2E-035 | 全部結清慶祝動畫 | 1. 所有債務都標記結清 | 顯示撒花動畫 |

#### 12.6 檔案管理流程

| 測試 ID | 測試案例 | 步驟 | 預期結果 |
|---------|----------|------|----------|
| E2E-040 | 上傳機票 PDF | 1. 進入檔案頁<br>2. 點擊上傳<br>3. 選擇 PDF 檔案（5MB） | 上傳成功，顯示在清單中 |
| E2E-041 | 上傳 HEIC 圖片 | 1. 上傳 HEIC 格式圖片 | 自動轉換為 JPG，上傳成功 |
| E2E-042 | 關聯檔案至景點 | 1. 點擊檔案選單<br>2. 選擇「關聯至景點」<br>3. 選擇「淺草寺」 | 檔案關聯成功，景點顯示附件圖示 |
| E2E-043 | 從景點檢視關聯檔案 | 1. 點擊景點卡片<br>2. 在抽屜中點擊附件 | 開啟檔案預覽 |
| E2E-044 | 檔案大小超限 | 1. 嘗試上傳 15MB 檔案 | 顯示「檔案過大」錯誤 |

#### 12.7 代辦事項流程

| 測試 ID | 測試案例 | 步驟 | 預期結果 |
|---------|----------|------|----------|
| E2E-050 | 新增代辦事項 | 1. 進入代辦頁<br>2. 輸入「訂機票」<br>3. 指派給成員 B<br>4. 設定截止日期 | 代辦出現在清單，狀態為待辦 |
| E2E-051 | 標記代辦完成 | 1. 點擊代辦的勾選框 | 狀態變為完成，顯示完成動畫 |
| E2E-052 | 篩選代辦狀態 | 1. 切換「僅顯示待辦」 | 只顯示未完成項目 |

#### 12.8 路線優化流程

| 測試 ID | 測試案例 | 步驟 | 預期結果 |
|---------|----------|------|----------|
| E2E-060 | 一鍵優化路線 | 1. 當日有 5 個景點<br>2. 點擊「優化路線」<br>3. 等待計算完成 | 顯示優化建議與距離比較 |
| E2E-061 | 套用優化建議 | 1. 查看優化建議<br>2. 點擊「套用」 | 景點順序更新，交通時間重算 |
| E2E-062 | 取消優化建議 | 1. 查看優化建議<br>2. 點擊「取消」 | 維持原順序 |

#### 12.9 響應式設計測試

| 測試 ID | 測試案例 | 視窗大小 | 預期結果 |
|---------|----------|----------|----------|
| E2E-070 | 手機版行程主頁 | 375x667 | 顯示底部導覽列，地圖為切換模式 |
| E2E-071 | 平板版行程主頁 | 768x1024 | 左側清單 + 右側地圖並排 |
| E2E-072 | 桌機版行程主頁 | 1440x900 | 完整雙欄佈局 |
| E2E-073 | 手機版底部抽屜 | 375x667 | 點擊景點後底部抽屜滑出 |

#### 12.10 錯誤處理測試

| 測試 ID | 測試案例 | 步驟 | 預期結果 |
|---------|----------|------|----------|
| E2E-080 | 網路斷線提示 | 1. 模擬網路斷線<br>2. 嘗試操作 | 顯示「網路連線異常」提示 |
| E2E-081 | API 錯誤提示 | 1. 模擬伺服器 500 錯誤 | 顯示「系統忙碌中，請稍後再試」 |
| E2E-082 | 權限不足提示 | 1. Viewer 嘗試編輯景點 | 顯示「您沒有編輯權限」 |
| E2E-083 | 行程不存在 | 1. 訪問不存在的行程 ID | 顯示 404 頁面 |

#### 12.11 效能基準測試

| 測試 ID | 測試案例 | 指標 | 目標值 |
|---------|----------|------|--------|
| E2E-090 | Dashboard 載入時間 | LCP | < 2.5s |
| E2E-091 | 行程主頁載入時間 | LCP | < 3.0s |
| E2E-092 | 新增景點回應時間 | API Response | < 500ms |
| E2E-093 | 拖拽排序回應時間 | API Response | < 300ms |

---

### 13. 隨機探索測試（Bombadil）

> Playwright 的每個案例是一條寫好的路；Bombadil 不照腳本走，自己隨機點、打字、換寬度、上一頁、重新整理，同時一直檢查一組「不管怎麼走都要成立」的規則。兩者互補：**「每個流程至少走一次」由 Playwright 保證，Bombadil 找的是沒人想到要寫成案例的順序、寬度與輸入。**

工具是 [Bombadil](https://github.com/antithesishq/bombadil)（`@antithesishq/bombadil`，版本釘死在 `e2e/bombadil/package.json`；1.0 之前每個小版本都可能改規格的寫法與 trace 的格式，升級時整輪重跑）。檔案都在 `e2e/bombadil/`。它有自己的 `package.json`：套件帶著三個平台的執行檔，約 50 MB，不該讓決定能不能部署的那條 CI 每次都下載。

#### 13.1 怎麼跑

```bash
cd e2e
npm ci --prefix bombadil         # 第一次：安裝 Bombadil（E2E 的套件也要裝好）
npm run fuzz                     # 全部的區，共約 10 分鐘
npm run fuzz -- --minutes 30     # 跑久一點
npm run fuzz -- --zone owner     # 只跑一區（多區用逗號）
npm run fuzz:check               # 每區 30 秒：改了規格之後確認它還載得起來
```

`run.mjs` 依序做這些事：

1. 用 `e2e` profile（記憶體資料庫）在 **8089 埠**另開一台伺服器，不佔開發伺服器與 Playwright 用的 8080（換埠：`BOMBADIL_PORT`）。它和它們共用 `target/`，所以不要在它啟動的同時編譯或啟動另一台。CSS／JS 用提交的建置輸出，不重建：改了前端要先 `npm run build`。
2. 備資料（`seed.setup.ts`，沿用 Playwright 的 fixtures）：每一區有自己的人與行程，行程裡已經有站點、花費、待辦、文件與不只一個人。
3. 對規格做型別檢查（`spec/tsconfig.json`）。
4. 一區一區跑（共用一個資料庫，所以不同時跑）。
5. 出報告、關伺服器。結束碼：0 沒有違規、2 有違規、1 沒跑起來。

**只能對這台自己開的伺服器跑。** Bombadil 會送出表單、刪掉它找得到的東西，絕對不要把它指向正式站或任何有真資料的環境。

輸出在 `e2e/bombadil/out/<時間>/`（不進版控）：`report.md`、每一區的 log、伺服器的 log 與請求紀錄、有違規那幾輪的 trace（沒違規的 trace 很大，跑完就刪；要留用 `--keep-traces`）。

#### 13.2 區

一區是「某一種人看到的某一塊產品」。分區是因為隨機探索的時間會被最容易點到的頁面吃掉：不分區時，大半時間都耗在行程列表與建立行程的表單。

| 區 | 誰 | 從哪裡開始 | 會做什麼 |
|----|----|-----------|----------|
| `owner` | 行程的建立者 | 自己的行程（東京五天） | 行程裡的所有讀寫；不刪這個行程 |
| `global` | 另一個登入的人 | `/trips` | 行程列表（含第一次看到的介紹卡）、全站的花費與文件、個人資料；建立與刪除行程在這一區 |
| `viewer` | 只能看的成員 | 別人的行程（京都三天） | 讀每一頁；自己的個人花費 |
| `share` | 沒登入、拿著分享連結的人 | 分享連結 | 讀每一頁 |
| `demo` | 沒登入的人 | `/demo/trip` | 範例行程；寫入都會被攔下 |
| `public` | 沒登入的人 | `/` | 首頁 |

每一區的點擊只留在自己的頁面（`zoneActions` 的 `stay`），並且不點會毀掉這一區起點的東西（`never`：登出、Google 登入、刪掉這一區的行程、Viewer 離開行程）。**這兩個設定只能用來讓探索留在該在的地方，不能用來躲掉一個違規。**

#### 13.3 規則

規則在 `spec/lib/properties.ts`，一個 `export` 一條，違規時報的就是 export 的名字。

| 規則 | 依據 |
|------|------|
| `noUncaughtExceptions`、`noUnhandledPromiseRejections`、`noConsoleErrors` | Bombadil 內建：沒接住的例外、沒處理的 Promise、`console.error` |
| `noPageFailsOnTheServer` | 整頁的回應不會是 5xx，不管是怎麼走到的 |
| `whatAPageOffersLeadsToAPageThatIsThere` | 頁面上給的連結與按鈕不會通到不存在的頁面（4xx）。唯一的例外是上一頁、下一頁、重新整理：刪掉一筆花費之後按上一頁，回到它原本的網址，404 是對的。所以不用內建的 `noHttpErrorCodes`（它把每個 4xx 都算違規） |
| `pageDoesNotScrollSideways` | `ui-design-guide.md` 第 4 節「頁面本身不能水平捲動」，在它換到的每一種寬度、它打進去的每一種字上檢查 |
| `noRequestFailsOnTheServer` | htmx 與腳本自己送的請求沒有回 5xx（內建的那條只看整頁） |
| `aFormAddressShowsItsSheet` | `CONTRIB.md`「抽屜有網址」：網址是表單的網址時，抽屜是開的，不管是點進來、重新整理還是按上一頁、下一頁來的 |
| `todoProgressCountsTheList` | 待辦頁上方的「完成數/總數」跟清單一致 |
| `expenseListCountsItsRows`、`personalListCountsItsRows` | 清單自己說有幾筆，就有幾列 |
| `documentCountIsTheList` | 「N 份文件」等於清單的列數 |
| `routeDayCountsItsStops` | 路線頁當天的「N 站」等於站點數 |
| `personalTotalIsTheSumOfItsDays` | 個人花費的總額等於各天小計的和（每天容許 1 元的四捨五入） |
| `settlementHeadingCountsWhatIsLeft`、`aPaymentIsBetweenTwoPeople` | 結算頁「還有 N 筆要付」等於卡片數；每一筆是從一個人付給另一個人、金額大於零 |
| `aViewerIsShownNothingToWriteWith`、`aShareLinkShowsNothingToWriteWith`（只在那兩區） | 權限表：只能看的人在行程的頁面上看不到寫入的表單，也看不到通往表單的連結 |

另外有一項不靠頁面的檢查：campaign 前後各用行程建立者的身分讀一次 `viewer`、`share` 兩區看的那個行程（站點、花費、待辦、文件、成員、結算）。那個行程沒有別人會動，所以前後不一樣就代表只能看的人改到了東西。

**加一條規則時：**

- 寫「不管怎麼走到這裡都成立」的事，不寫「做了甲之後出現乙」的腳本（那是 Playwright 的事）。
- 每一條都要說依據：文件、畫面上的字、現有的測試，或一個平常的期待（「說有四筆就顯示四筆」）。沒有依據的不寫。
- 盡量驗數值，不只驗「存在」「沒出錯」：總額等於明細的和、計數等於列數。
- 頁面上分兩次換掉的兩塊（標頭的數字和底下的清單）用 `settles`（容許短暫不一致，三秒內要對回來），其餘用 `always`。
- 規則管的東西不在這一頁時，規則成立。
- 違規之後不可以為了讓它消失而把規則放寬、拿掉 export 或刪掉。先分清楚是程式的錯、規則寫錯，還是環境。

動作在 `spec/lib/actions.ts`。內建的動作不會選 `<select>`、不會填日期與時間、不會放檔案，金額欄打進去的也幾乎都不是數字，所以有這些欄位的表單永遠送不過去；那裡補了這幾種欄位的值（從欄位自己的選項、`min`、`max` 讀）、清空欄位、上傳檔案、拖曳站點，以及打開收在 `<summary>` 底下的區塊（內建的動作不點 `<summary>`，所以「加一個還沒有帳號的人」這種摺起來的表單原本永遠不會出現）。

另外有三種「引導」，都只是把某些動作的機率調高，其他動作在每個狀態仍然可能發生：

- **還沒點過的先點**：這一輪還沒點過的控制項（以 `data-testid` 計）比點過的容易被選到。不這樣做，時間會耗在每一頁都有的導覽列上。
- **把開著的表單填完、送出**：抽屜或對話框裡有表單時，優先點還不合格的欄位（必填而空著的、值被欄位拒絕的）並往裡面打字；必填的檔案欄直接給它一個檔案（它藏在標籤後面，沒有可以點的地方）；都合格了就優先點送出。一個抽屜有好幾個表單時（成員），選正在填的那一個，其次是還不合格的那一個。不這樣做，表單多半在送出之前就被別的點擊關掉，「存成功之後」的畫面幾乎看不到。
- **回答正在問的問題**：確認對話框開著時，優先點它的兩個答案（取消或確定，機會一樣）。不這樣做，對話框多半被旁邊的點擊關掉，刪除永遠不會真的發生。

#### 13.4 報告怎麼讀

`report.md` 回答三個問題，都是從實際記錄到的東西算的：

1. **有沒有違規**：哪條規則、哪一區、第幾個狀態、當時的網址、前一個動作、規則當時看到的數值，以及打開它的指令。
2. **走到哪些路由**：`controller/web` 裡每一個 `@GetMapping`／`@PostMapping`，對照伺服器在各區實際回應的請求。分成「有回應」「從沒被要求過」「只被拒絕過」「本來就不期待」四類。最後一類（`coverage.mjs` 的 `NOT_EXPECTED`）每一項都要寫原因與它改由哪個 spec 測。
3. **用到哪些控制項**：以 `data-testid` 計。「出現在畫面上但從沒被操作」和「從沒出現過」分開列，前者調權重或加動作，後者是沒有任何一區走得到的頁面。

**走到不等於測到**：一頁被走過，只代表它在那些操作下守住了 13.3 的規則。某個功能的結果對不對，要有一條驗它的規則，或一個 Playwright 案例。

伺服器紀錄裡的 5xx 也會列出來。串流（助手、即時更新）在瀏覽器先離開時，伺服器會記成 500，但瀏覽器收到的是 200；瀏覽器實際收到什麼由 `noRequestFailsOnTheServer` 判斷。

#### 13.5 查一個違規

```bash
npm run fuzz:inspect -- bombadil/out/<時間>/<區>-<n>.bin   # 一步一步看：動作、前後的截圖、規則看到的值
bombadil/node_modules/.bin/bombadil trace bombadil/out/<時間>/<區>-<n>.bin --state 200..215   # 在終端機裡看其中幾步
```

重播（`--reproduce`）與縮短（`shrink`）要用跟原本一樣的選項、對著狀態相同的伺服器，而這裡每次都是新的資料庫，所以實務上的做法是：從 trace 看出是哪幾步造成的，寫成一個固定的 Playwright 案例重現它。確定是程式的錯就修，那個案例留下來當回歸測試。

#### 13.6 它走不到的

| 什麼 | 為什麼 | 誰在測 |
|------|--------|--------|
| 兩個人同時操作、即時更新 | 一次只有一個瀏覽器、一個身分 | `live.spec.ts`、`member.spec.ts` |
| 接受邀請、離開行程 | 需要第二個人，或做了這一區就沒有起點 | `member.spec.ts` |
| 離線可讀 | Bombadil 會繞過 service worker | `offline.spec.ts` |
| 真的 Google 登入、登出 | 會離開本站／結束它拿到的登入狀態 | `auth.spec.ts` |
| WebKit、Firefox | 預設只開 Chromium（Firefox 的 BiDi 驅動還在實驗中） | `npm run test:engines` |
| 第三方主機 | 它不能攔請求：地圖圖磚、天氣圖示、字型會打到真的主機 | — |

還沒找到原因的一次違規（2026-12-27，十輪裡一次）：`noUnhandledPromiseRejections`，訊息是 `InvalidStateError: Transition was aborted because of invalid state. Page already revealed`，在連點確認對話框之後按上一頁回到花費頁時出現。本站讀過的換頁轉場 Promise 都有接（`js/page-transition.entry.js`），htmx 的轉場是關的；用 Playwright 快速點導覽列再按上一頁重現不出來。再出現時加 `--keep-traces` 留著 trace 查，不要把規則關掉。

#### 13.7 在 GitHub 上跑

`.github/workflows/fuzz.yml`，在 Actions 頁手動啟動（可以填總分鐘數與要跑的區）。報告會貼在那一次執行的摘要裡，`out/` 整個資料夾是 artifact。

它不在 push 到 `main` 的那條 CI 裡，也不該放進去：那條全過才會部署，每次走法都不一樣的測試當關卡，會讓「能不能上線」變成看運氣。要每晚自動跑，照 workflow 檔開頭的說明加上 `schedule`。

---

### 附錄：測試命名對照表

| 測試 ID 前綴 | 模組 |
|-------------|------|
| U- | User (使用者) |
| T- | Trip (行程) |
| A- | Activity (景點) |
| E- | Expense (支出) |
| D- | DebtSimplifier (債務簡化) |
| F- | File/Document (檔案) |
| TD- | Todo (代辦) |
| P- | Permission (權限) |
| G- | Google Maps |
| W- | Weather |
| X- | Exchange Rate |
| E2E- | End-to-End 測試 |

---

## Part 3: API 端點清單

### 文件資訊

| 項目 | 內容 |
|------|------|
| 建立日期 | 2026-02-11 |
| 最後更新 | 2026-02-12 |
| 後端 REST endpoint 總數 | 58 |
| 前端實際使用的 endpoint | ~24 |
| Orphan endpoints (API-only) | ~31 |

---

### A. 前端使用的 REST API (24 endpoints)

#### JavaScript 模組 API 呼叫

| 模組 | Endpoint | Method | CSRF | 說明 |
|------|----------|--------|------|------|
| `js/pages/assistant.js` | `/api/trips/{tripId}/chat/stream`（回覆邊寫邊送，`text/event-stream`）；用不了時 `/api/trips/{tripId}/chat`。範例行程是 `/api/demo/chat/stream`、`/api/demo/chat` | POST | Yes（demo 的端點不檢查） | 助手。E2E 裡攔這個端點要兩個網址都攔：`/\/api\/(trips\/[^/]+\|demo)\/chat(\/stream)?$/` |
| `app.js` (WeatherUI) | `/api/weather/forecast?lat=&lng=` | GET | No | 天氣預報 |
| （頁面不再呼叫；個人花費改用 `/trips/{tripId}/personal-expenses/**` 的表單與片段，匯率由伺服器查） | `/api/exchange-rates?from=&to=` | GET | No | 匯率查詢 |
| （頁面不再呼叫；待辦頁改用 `/trips/{tripId}/todos/**` 的表單與片段） | `/api/trips/{tripId}/todos` | GET | No | Todo 列表 |
| 同上 | `/api/trips/{tripId}/todos` | POST | Yes | 建立 Todo |
| 同上 | `/api/trips/{tripId}/todos/{todoId}` | GET | No | 取得單一 Todo |
| 同上 | `/api/trips/{tripId}/todos/{todoId}` | PUT | Yes | 更新 Todo |
| 同上 | `/api/trips/{tripId}/todos/{todoId}` | DELETE | Yes | 刪除 Todo |
| `drag-reorder.js` | `/api/trips/{tripId}/activities/reorder` | PUT | Yes | 景點排序 |
| （頁面不再呼叫；路線頁改用 `/trips/{tripId}/activities/optimize` 的片段與表單） | `/api/trips/{tripId}/activities/optimize?day=` | GET | No | 路線優化建議 |
| 同上 | `/api/trips/{tripId}/activities/apply-optimization` | POST | Yes | 套用路線優化 |
| （頁面不再呼叫；統計由伺服器畫成 SVG，在 `/trips/{tripId}/expenses/statistics` 的抽屜裡） | `/api/trips/{tripId}/statistics/category` | GET | No | 分類統計 |
| 同上 | `/api/trips/{tripId}/statistics/trend` | GET | No | 趨勢統計 |
| 同上 | `/api/trips/{tripId}/statistics/members` | GET | No | 成員統計 |

#### Thymeleaf 模板 inline API 呼叫

| 模板 | Endpoint | Method | CSRF | 說明 |
|------|----------|--------|------|------|
| `members.html` | `/api/trips/{tripId}/members/{userId}/role` | PUT | Yes | 變更角色 |
| `members.html` | `/api/trips/{tripId}/members/{userId}` | DELETE | Yes | 移除成員 |
| `members.html` | `/api/trips/{tripId}/invites` | POST | Yes | 產生邀請連結 |
| `members.html` | `/api/trips/{tripId}/members/{currentUserId}` | DELETE | Yes | 離開行程 |
| （頁面不再呼叫；花費頁改用 `/trips/{tripId}/expenses/**` 的表單與片段） | `/api/trips/{tripId}/expenses` | GET | No | 支出列表 |
| 同上 | `/api/expenses/{expenseId}` | DELETE | Yes | 刪除支出 |
| `expense/settlement.html`（表單與片段，不是 API） | `/trips/{tripId}/settlement/settle`（`from`、`to`、`amount`）、`/unsettle`（`payment`） | POST | Yes | 記一筆付款／刪掉一筆付款。原本的 `PUT /api/trips/{tripId}/settlement/settle` 已在 2026-11-28 移除 |
| （頁面不再呼叫；文件頁改用 `/trips/{tripId}/documents` 的表單與片段） | `/api/trips/{tripId}/documents` | POST | Yes | 上傳文件 |
| `document/global-overview.html` | `/api/trips/{tripId}/documents/{docId}/download` | GET | No | 下載文件 |
| （頁面不再呼叫；文件頁改用 `/trips/{tripId}/documents/{docId}/delete`） | `/api/trips/{tripId}/documents/{docId}` | DELETE | Yes | 刪除文件 |
| `document/fragments.html`（細節抽屜，儲存空間沒有給簽名網址時）、`document/global-overview.html` | `/api/trips/{tripId}/documents/{docId}/preview` | GET | No | 預覽文件 |
| `js/pages/route.js`（新增／編輯一站的表單） | `/api/places/search?query=&lat=&lng=&radius=` | GET | No | 搜尋地點 |

#### Web Controller 表單提交 (HTML POST)

| 模板 | Action | 說明 |
|------|--------|------|
| `trip/create.html` | `POST /trips/create` 或 `/trips/{id}/edit` | 建立/編輯行程 |
| `activity/fragments.html`（`stop-form`） | `POST /trips/{id}/activities[/{activityId}]` | 建立/更新一站（htmx 回這一天的片段，一般送出轉向 `…/activities?day=N`） |
| `activity/fragments.html`（`detail`） | `POST /trips/{id}/activities/{activityId}/delete` | 刪除一站 |
| `activity/fragments.html`（`day`） | `POST /trips/{id}/activities/reorder`（`day`、`ids`） | 一天的站點順序 |
| `activity/fragments.html`（`shorter`） | `POST /trips/{id}/activities/optimize`（`day`、`ids`） | 套用比較短的順序 |
| `activity/fragments.html`（`day`） | `POST /trips/{id}/recalculate-transport`（`day`） | 重新計算整個行程的交通時間 |
| `expense/fragments.html`（`expense-form`） | `POST /trips/{id}/expenses[/{expenseId}]` | 記一筆／更新一筆花費（htmx 回清單與摘要的片段，驗證沒過回 200 與表單；一般送出轉向 `…/expenses`） |
| `expense/fragments.html`（`detail`） | `POST /trips/{id}/expenses/{expenseId}/delete` | 刪除一筆花費 |
| `profile/edit.html` | `POST /profile/edit` | 更新暱稱 |
| `invite.html` | `POST /invite/{token}/accept` | 接受邀請 |
| `profile/index.html` | `POST /logout` | 登出 |

---

### B. Orphan Endpoints (後端有但前端未使用, ~31 個)

以下 endpoint 後端已實作但前端目前未使用，標記為 **API-only**，供未來 mobile app / SPA 使用：

| 類別 | Endpoints | 說明 |
|------|----------|------|
| Auth | `GET /api/auth/me`, `POST /api/auth/logout` | API 認證，前端用 web session |
| Trip CRUD | `POST /api/trips`, `GET /api/trips`, `GET /api/trips/{tripId}`, `PUT /api/trips/{tripId}`, `DELETE /api/trips/{tripId}` | Trip 操作，前端用 web form |
| Trip Members | `GET /api/trips/{tripId}/members`, `DELETE /api/trips/{tripId}/members/me`, `GET /api/trips/{tripId}/invites`, `POST /api/invites/{token}/accept` | 部分前端用 inline JS |
| Activity CRUD | `POST /api/trips/{tripId}/activities`, `PUT /api/activities/{activityId}`, `DELETE /api/activities/{activityId}` | 前端用 web form |
| Activity Documents | `GET /api/trips/{tripId}/activities/{activityId}/documents` | 取得景點關聯文件列表 |
| Expense CRUD | `POST /api/trips/{tripId}/expenses`, `PUT /api/expenses/{expenseId}` | 前端用 web form |
| Settlement | `GET /api/trips/{tripId}/settlement` | 寫入只有網頁的表單（`/trips/{tripId}/settlement/settle`、`/unsettle`）；四個標記分攤的 PUT 端點已在 2026-11-28 移除（change `payment-records`） |
| Document | `GET /api/trips/{tripId}/documents/{id}` (single), `GET /api/trips/{tripId}/documents/storage`, `GET /api/activities/{id}/documents` | 細粒度查詢 |
| Place/Direction | `GET /api/places/{placeId}`, `GET /api/directions` | 前端用 web form 建景點 |
| Exchange Rate | `GET /api/exchange-rates/latest`, `GET /api/exchange-rates/convert`, `GET /api/exchange-rates/currencies` | 前端只用基本匯率查詢 |
| Statistics | `GET /api/trips/{tripId}/statistics/category`, `GET /api/trips/{tripId}/statistics/trend`, `GET /api/trips/{tripId}/statistics/members` | 支出統計分析端點 |
| Todo | `GET /api/trips/{tripId}/todos/stats` | Todo 統計 |
| Weather | `GET /api/weather` (單一日期) | 前端用 forecast |
| Health | `GET /api/health` | 健康檢查 |

---

### C. 權限模型

| 角色 | 可做的 API 操作 |
|------|----------------|
| **OWNER** | 所有操作 + 刪除行程 + 移除成員 + 變更角色 |
| **EDITOR** | CRUD 景點/支出/Todo/文件 + 建立邀請連結 |
| **VIEWER** | 所有 GET 操作 (只讀) |
