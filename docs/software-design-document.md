# Plan Pin 軟體設計文件 (Software Design Document)

## 文件資訊

| 項目 | 內容 |
|------|------|
| 專案名稱 | Plan Pin - 旅遊規劃協作平台（2026-12-02 前叫 WeGo；程式裡的識別字仍是 `wego`） |
| 版本 | 1.0.0 |
| 最後更新 | 2026-12-08 |
| 狀態 | Draft |

---

## 1. 系統概述

### 1.1 目的
本文件描述 Plan Pin 系統的軟體架構設計，作為開發團隊實作的依據，確保系統具備可維護性、可測試性與可擴展性。

### 1.2 範圍
涵蓋系統架構、模組設計、資料流、介面規格與設計決策。

### 1.3 設計原則

本專案遵循以下設計原則：

#### SOLID 原則
| 原則 | 說明 | 在 Plan Pin 的應用 |
|------|------|----------------|
| **S**ingle Responsibility | 單一職責 | 每個 Service 只負責一個領域邏輯 |
| **O**pen/Closed | 開放封閉 | 使用介面擴展功能，不修改既有程式碼 |
| **L**iskov Substitution | 里氏替換 | 子類別可完全替換父類別 |
| **I**nterface Segregation | 介面隔離 | 細粒度介面，避免胖介面 |
| **D**ependency Inversion | 依賴反轉 | 高層模組不依賴低層，皆依賴抽象 |

#### 其他原則
- **DRY** (Don't Repeat Yourself) - 避免重複程式碼
- **KISS** (Keep It Simple, Stupid) - 保持簡單
- **YAGNI** (You Aren't Gonna Need It) - 不實作目前不需要的功能

---

## 2. 系統架構

### 2.1 高層架構圖

```
┌─────────────────────────────────────────────────────────────────┐
│                        Presentation Layer                        │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────────┐  │
│  │  Thymeleaf  │  │  REST API   │  │  Static Resources       │  │
│  │  Templates  │  │  Controllers│  │  (CSS, JS, Images)      │  │
│  └─────────────┘  └─────────────┘  └─────────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                        Application Layer                         │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────────┐  │
│  │  Services   │  │    DTOs     │  │  Mappers                │  │
│  │             │  │             │  │  (Entity ↔ DTO)         │  │
│  └─────────────┘  └─────────────┘  └─────────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                         Domain Layer                             │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────────┐  │
│  │  Entities   │  │  Value      │  │  Domain Services        │  │
│  │             │  │  Objects    │  │  (Business Logic)       │  │
│  └─────────────┘  └─────────────┘  └─────────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                      Infrastructure Layer                        │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────────┐  │
│  │ Repositories│  │  External   │  │  Security               │  │
│  │ (JPA)       │  │  API Clients│  │  (OAuth, Session)       │  │
│  └─────────────┘  └─────────────┘  └─────────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                        External Systems                          │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌────────┐ │
│  │  Supabase   │  │Google Maps  │  │OpenWeather  │  │Exchange│ │
│  │  PostgreSQL │  │    API      │  │    API      │  │Rate API│ │
│  └─────────────┘  └─────────────┘  └─────────────┘  └────────┘ │
└─────────────────────────────────────────────────────────────────┘
```

### 2.2 分層職責

| 層級 | 職責 | 主要元件 |
|------|------|----------|
| Presentation | 處理 HTTP 請求/回應、頁面渲染 | Controllers, Templates, DTOs |
| Application | 協調業務流程、轉換資料 | Services, Mappers |
| Domain | 核心業務邏輯、領域規則 | Entities, Value Objects, Domain Services |
| Infrastructure | 技術實作、外部整合 | Repositories, API Clients, Security |

### 2.3 套件結構

```
com.wego
├── WegoApplication.java              # Spring Boot 入口
│
├── config/                           # 設定類別
│   ├── SecurityConfig.java           # Spring Security 設定
│   ├── WebConfig.java                # Web MVC 設定
│   ├── CacheConfig.java              # 快取設定
│   └── SupabaseProperties.java       # Supabase 設定
│
├── controller/                       # 控制器層
│   ├── web/                          # 頁面控制器 (37 個 Web 端點)
│   │   ├── BaseWebController.java    # Web Controller 基礎類別
│   │   ├── HomeController.java
│   │   ├── TripController.java
│   │   ├── AuthController.java
│   │   ├── GlobalExpenseController.java
│   │   ├── GlobalDocumentController.java
│   │   ├── ProfileController.java
│   │   ├── DocumentWebController.java # 文件列表與上傳
│   │   ├── MemberWebController.java   # 成員管理頁面
│   │   ├── ExpenseWebController.java
│   │   ├── TodoWebController.java
│   │   ├── SettlementWebController.java
│   │   └── InviteController.java
│   └── api/                          # REST API 控制器 (55 個 REST 端點)
│       ├── TripApiController.java
│       ├── ActivityApiController.java
│       ├── ExpenseApiController.java
│       ├── DocumentApiController.java
│       ├── TodoApiController.java
│       ├── ExchangeRateApiController.java
│       ├── PlaceApiController.java
│       ├── DirectionApiController.java
│       ├── WeatherApiController.java
│       ├── StatisticsApiController.java
│       ├── HealthController.java
│       └── AuthApiController.java
│
├── service/                          # 服務層 (20 個 Service)
│   ├── UserService.java
│   ├── TripService.java
│   ├── InviteLinkService.java
│   ├── ActivityService.java
│   ├── ExpenseService.java
│   ├── SettlementService.java
│   ├── DocumentService.java
│   ├── TodoService.java
│   ├── TransportCalculationService.java
│   ├── GlobalExpenseService.java
│   ├── GlobalDocumentService.java
│   ├── StatisticsService.java
│   ├── ExchangeRateService.java
│   ├── PlaceService.java
│   ├── RouteViewHelper.java          # 路線頁的顯示邏輯（一天的站、站點細節、最短順序、天氣）
│   ├── RouteText.java                # 站點與交通的文字（總覽與路線頁共用）
│   ├── ExpenseViewHelper.java        # 花費頁的顯示邏輯（摘要、分組、細節、表單裡的人）
│   └── external/                     # 外部服務整合 (4 個，各有 Mock 實作)
│       ├── GoogleMapsService.java
│       ├── WeatherService.java
│       ├── ExchangeRateClient.java
│       └── StorageClient.java
│
├── repository/                       # 資料存取層 (10 個 Repository)
│   ├── UserRepository.java
│   ├── TripRepository.java
│   ├── TripMemberRepository.java
│   ├── ActivityRepository.java
│   ├── PlaceRepository.java
│   ├── ExpenseRepository.java
│   ├── ExpenseSplitRepository.java
│   ├── DocumentRepository.java
│   ├── TodoRepository.java
│   └── InviteLinkRepository.java
│
├── entity/                           # JPA 實體 (10 個 Entity)
│   ├── User.java
│   ├── Trip.java
│   ├── TripMember.java
│   ├── Activity.java
│   ├── Place.java
│   ├── Expense.java
│   ├── ExpenseSplit.java
│   ├── Document.java
│   ├── Todo.java
│   └── InviteLink.java
│
├── dto/                              # 資料傳輸物件
│   ├── request/                      # 請求 DTO
│   ├── response/                     # 回應 DTO
│   └── mapper/                       # 映射器
│
├── domain/                           # 領域邏輯 (5 個 Domain 元件)
│   ├── TripConstants.java            # 共用常數 (MAX_MEMBERS_PER_TRIP)
│   ├── settlement/
│   │   ├── DebtSimplifier.java       # 債務簡化演算法
│   │   └── Settlement.java           # 結算結果
│   ├── route/
│   │   └── RouteOptimizer.java       # 路線優化演算法
│   ├── permission/
│   │   ├── Permission.java
│   │   └── PermissionChecker.java    # 含請求級 Caffeine 快取
│   └── expense/
│       └── ExpenseAggregator.java    # 支出聚合
│
├── exception/                        # 例外處理
│   ├── GlobalExceptionHandler.java
│   ├── WebExceptionHandler.java
│   ├── BusinessException.java
│   ├── ResourceNotFoundException.java
│   ├── UnauthorizedException.java
│   └── ForbiddenException.java
│
├── security/                         # 安全相關
│   ├── CustomOAuth2UserService.java
│   ├── UserPrincipal.java
│   └── CurrentUser.java              # 自訂註解
│
└── enum/                             # 列舉類別 (6 個 Enum)
    ├── Role.java
    ├── TransportMode.java
    ├── TransportSource.java
    ├── TransportWarning.java
    ├── ExpenseCategory.java
    └── TodoStatus.java
```

---

### 2.4 前端架構

頁面由伺服器渲染（Thymeleaf），瀏覽器端只做三件事：讓伺服器送來的 HTML 可以操作（自訂元素）、把寫入之後受影響的區塊換掉（htmx）、以及三個可以關掉的加值功能（即時更新、離線可讀、助手串流）。沒有前端框架，沒有前端的資料層。決策在 ADR-004～009。

```
 src/main/frontend/src/                          src/main/resources/static/        瀏覽器
┌──────────────────────────────┐   npm run build  ┌───────────────────────┐
│ tokens.css   設計 token       │ ───────────────▶ │ css/styles.css        │ ◀── 每一頁
│ components/  每種元件的樣式   │   Tailwind 4      └───────────────────────┘
│ input.css    進入點           │
├──────────────────────────────┤   esbuild         ┌───────────────────────┐
│ js/app.entry.js              │ ───────────────▶ │ js/dist/app.js        │ ◀── 每一頁（ES module）
│   htmx-setup.js  htmx 4       │                  │ js/dist/first-paint.js│ ◀── 每一頁，同步：主題、換頁方向
│   elements/      10 個自訂元素│                  ├───────────────────────┤
│   lib/           共用工具     │                  │ js/dist/sortable.js   │ ◀── 頁面上有 <wego-sortable> 才下載
│   pages/         頁面的行為   │                  │ js/dist/date-range.js │ ◀── 有 <wego-date-range> 才下載
│ js/sortable.entry.js   ┐      │                  │ js/dist/map.js        │ ◀── 路線頁的地圖出現在畫面上才下載
│ js/date-range.entry.js │ 各自 │                  │ js/dist/dev-ui.js     │ ◀── 只有 /dev/ui
│ js/map.entry.js        │ 一檔 │                  ├───────────────────────┤
│ js/dev-ui.entry.js     ┘      │                  │ js/dist/sw.js         │ ◀── /sw.js（ServiceWorkerController）
│ js/sw.entry.js、sw-off.entry.js│                 │ js/dist/sw-off.js     │ ◀── 離線功能關掉時的版本
└──────────────────────────────┘                  └───────────────────────┘
        建置輸出進版控；Maven 建置可以不裝 Node（-Dskip.frontend=true），CI 檢查輸出是不是最新
```

| 部分 | 內容 | 規則 |
|------|------|------|
| 樣式 | `tokens.css` 是顏色、字級、圓角、陰影、動效的唯一來源；`components/` 一種元件一個檔案；Tailwind 4 的 `@theme` 引用 token | 模板不寫色碼、不寫 `dark:`；亮暗主題只重新定義 token |
| 自訂元素（`elements/`） | `wego-sheet`、`wego-dialog`、`wego-menu`、`wego-toast-region`、`wego-nav`、`wego-segmented`、`wego-amount`、`wego-date-range`、`wego-sortable`、`wego-flap`。不使用 Shadow DOM，直接接在伺服器輸出的 HTML 上 | 一種浮動層只有一個實作；htmx 換進來的片段自動啟用 |
| 共用工具（`lib/`） | 焦點與鍵盤（`focus`）、播報（`announce`）、動效（`motion`、`slide`）、抽屜的網址（`sheet-route`）、停靠的面板（`dock`）、片段的取得（`fragment`）、CSRF、上傳、功能開關（`features`）、即時更新（`live`、`sse`）、離線（`offline*`） | 沒有狀態的模組才可以被「需要時才下載」的進入點匯入，其餘透過 `WeGo.ui` |
| 頁面的行為（`pages/`） | 路線（排序、地圖）、花費、結算、待辦、文件（有進度的上傳）、助手（串流） | 以頁面的 `pageId` 啟用；頁面沒有 JavaScript 時仍然完整 |
| 局部更新 | htmx 4：表單與連結上的 `hx-*` 屬性，伺服器回片段（`*-update`） | 不用 `hx-on:*`、`js:`（CSP）；不用 `location.reload()` |
| 第三方套件 | htmx、Cally（日曆）、SortableJS、Leaflet，全部 npm 安裝、由 esbuild 打包 | 沒有 CDN；CSP 的腳本與連線都只允許本站 |
| 測試 | JS 單元測試（Node 內建的測試執行器，`npm test`）、E2E（Playwright，五個引擎）、無障礙（`@axe-core/playwright`）、截圖比對 | 見 `docs/testing-guide.md` |

瀏覽器下限：Safari 16.4、Chrome 111、Firefox 128。

---

## 3. 模組設計

### 3.1 使用者模組 (User Module)

#### 類別圖
```
┌─────────────────────┐
│   <<interface>>     │
│   UserRepository    │
├─────────────────────┤
│ + findByEmail()     │
│ + findByProvider()  │
└─────────────────────┘
           △
           │
┌─────────────────────┐       ┌─────────────────────┐
│      User           │       │   UserService       │
│     <<entity>>      │◄──────│                     │
├─────────────────────┤       ├─────────────────────┤
│ - id: UUID          │       │ - userRepository    │
│ - email: String     │       ├─────────────────────┤
│ - nickname: String  │       │ + getCurrentUser()  │
│ - avatarUrl: String │       │ + updateProfile()   │
│ - provider: String  │       │ + findOrCreate()    │
│ - providerId: String│       └─────────────────────┘
│ - createdAt: Time   │
└─────────────────────┘
```

#### 職責
- 管理使用者資料
- 處理 OAuth 登入後的使用者建立/更新
- 提供當前登入使用者資訊

### 3.2 行程模組 (Trip Module)

#### 類別圖
```
┌─────────────────────┐
│   TripService       │
├─────────────────────┤
│ - tripRepository    │
│ - memberRepository  │
│ - permissionChecker │
├─────────────────────┤
│ + createTrip()      │
│ + getTrip()         │
│ + updateTrip()      │
│ + deleteTrip()      │
│ + addMember()       │
│ + removeMember()    │
│ + generateInvite()  │
└─────────────────────┘
           │
           ▼
┌─────────────────────┐       ┌─────────────────────┐
│       Trip          │       │    TripMember       │
│     <<entity>>      │◄──────│     <<entity>>      │
├─────────────────────┤       ├─────────────────────┤
│ - id: UUID          │       │ - id: UUID          │
│ - title: String     │       │ - tripId: UUID      │
│ - startDate: Date   │       │ - userId: UUID      │
│ - endDate: Date     │       │ - role: Role        │
│ - baseCurrency: Str │       │ - joinedAt: Time    │
│ - ownerId: UUID     │       └─────────────────────┘
└─────────────────────┘
           │
           ▼
┌─────────────────────┐
│  PermissionChecker  │
├─────────────────────┤
│ + canEdit()         │
│ + canDelete()       │
│ + canInvite()       │
│ + canManageMembers()│
└─────────────────────┘
```

#### 權限檢查邏輯

PermissionChecker 透過查詢 TripMember 的角色來判斷權限。`canEdit` 方法允許 OWNER 和 EDITOR 角色編輯行程；`canDelete` 方法僅允許 OWNER 角色刪除行程。所有權限檢查皆先驗證使用者是否為行程成員，再根據角色判斷操作權限。

**請求級快取**：PermissionChecker 使用 Caffeine 快取（`permission-check`，5 秒 TTL，最大 500 筆）避免同一請求內多次查詢 DB。快取 key 格式為 `"tripId:userId"`。測試環境使用 `NoOpCacheManager` 繞過快取。

### 3.3 活動模組 (Activity Module)

#### 類別圖
```
┌─────────────────────┐
│  ActivityService    │
├─────────────────────┤
│ - activityRepo      │
│ - placeRepo         │
│ - googleMapsService │
│ - routeOptimizer    │
├─────────────────────┤
│ + createActivity()  │
│ + updateActivity()  │
│ + deleteActivity()  │
│ + reorderActivities()│
│ + getOptimizedRoute()│
│ + getTransitTime()  │
└─────────────────────┘
           │
           ├─────────────────────┐
           ▼                     ▼
┌─────────────────────┐  ┌─────────────────────┐
│     Activity        │  │   RouteOptimizer    │
│    <<entity>>       │  │  <<domain service>> │
├─────────────────────┤  ├─────────────────────┤
│ - id: UUID          │  │ + optimize()        │
│ - tripId: UUID      │  │ - nearestNeighbor() │
│ - placeId: UUID     │  │ - calculateDistance()│
│ - day: int          │  └─────────────────────┘
│ - sortOrder: int    │
│ - startTime: Time   │
│ - durationMinutes   │
│ - note: String      │
│ - transportMode     │
└─────────────────────┘
```

#### 路線優化演算法

RouteOptimizer 使用貪婪最近鄰居演算法（Greedy Nearest Neighbor）優化路線，時間複雜度為 O(n^2)。演算法流程如下：若景點數量小於等於 2 則直接返回原順序；否則從第一個景點出發，每次選擇距離最近的未拜訪景點作為下一個目標，重複此過程直到所有景點都被拜訪。距離計算使用景點的地理座標，透過 Haversine 公式或 Google Maps API 取得實際距離。

### 3.4 分帳模組 (Expense Module)

#### 類別圖
```
┌─────────────────────┐
│   ExpenseService    │
├─────────────────────┤
│ - expenseRepo       │
│ - splitRepo         │
│ - exchangeService   │
├─────────────────────┤
│ + createExpense()   │
│ + updateExpense()   │
│ + deleteExpense()   │
│ + splitEqually()    │
│ + splitCustom()     │
└─────────────────────┘
           │
           ▼
┌─────────────────────┐
│ SettlementService   │
├─────────────────────┤
│ - expenseRepo       │
│ - paymentRepo       │
│ - debtSimplifier    │
├─────────────────────┤
│ + calculateSettlement()│
│ + recordPayment()   │
│ + removePayment()   │
│ + getPayments()     │
└─────────────────────┘
           │
           ▼
┌─────────────────────┐
│   DebtSimplifier    │
│ <<domain service>>  │
├─────────────────────┤
│ + simplify()        │
│ - buildGraph()      │
│ - findOptimalFlow() │
└─────────────────────┘
```

#### 債務簡化演算法

DebtSimplifier 使用貪婪演算法簡化債務關係，以最小化交易次數為目標。演算法流程：

1. **計算淨額**（`domain/settlement/Balances`）：每位成員的淨額＝別人在他付的花費裡該出的 − 他在別人付的花費裡該出的 + 他付出去的付款紀錄 − 他收到的付款紀錄（正數表示應收款，負數表示應付款）。外幣花費用記帳當下固定在那筆花費上的匯率換算（ADR-010）。
2. **分離債權人與債務人**：使用優先佇列（PriorityQueue）分別存放債權人（按應收金額降序）和債務人（按應付金額降序）。
3. **貪婪配對**：每次從兩個佇列中各取出最大金額的債權人與債務人進行配對，取兩者金額中的較小值作為本次結算金額，並將剩餘金額放回對應的佇列。重複此過程直到所有債務結清。

此演算法可有效將 N 人之間的複雜債務關係簡化為最少 N-1 筆交易。

---

## 4. 介面設計

### 4.1 REST API 設計原則

- 使用 RESTful 風格命名
- 回傳統一的 Response 格式
- 使用適當的 HTTP 狀態碼
- 支援分頁與排序

#### API 端點統計

| 項目 | 數量 | 說明 |
|------|------|------|
| 後端 REST endpoint 總數 | 55 | 含 Web Controller + API Controller |
| Web 端點 | 37 | Thymeleaf 頁面控制器 |
| 前端實際使用的 endpoint | ~24 | JavaScript 模組 + Thymeleaf inline 呼叫 |

> 詳細前後端 API 對照表請參考 [testing-guide.md](./testing-guide.md) Part 3

#### API 路徑命名模式

##### 一般規則

- 資源路徑使用複數 (`/trips/`, `/activities/`, `/expenses/`)
- 巢狀資源使用 `/api/trips/{tripId}/[resource]` 格式
- CSRF Token 必須附帶在所有 POST/PUT/DELETE 請求

##### 已知不一致

| 操作 | 路徑模式 | 說明 |
|------|----------|------|
| Activity 建立/列表 | `/api/trips/{tripId}/activities` | 帶 tripId |
| Activity 更新/刪除 | `/api/activities/{activityId}` | **不帶** tripId |
| Expense 建立/列表 | `/api/trips/{tripId}/expenses` | 帶 tripId |
| Expense 更新/刪除 | `/api/expenses/{expenseId}` | **不帶** tripId |

> 這是設計決策：update/delete 操作透過 activityId/expenseId 即可唯一識別資源，不需要 tripId。但與 create/list 的路徑風格不一致，開發時需注意。

#### CSRF Token 使用方式

| 項目 | 值 |
|------|---|
| Cookie 名稱 | `XSRF-TOKEN` |
| Header 名稱 | `X-XSRF-TOKEN` |
| Repository | `CookieCsrfTokenRepository` (Spring default for cookie-based) |

##### 前端取得方式

前端透過 Thymeleaf 模板中的 `<meta>` 標籤取得 CSRF Token（`_csrf` 和 `_csrf_header`），在發送 POST/PUT/DELETE 請求時，從 meta 標籤讀取 token 值並設定於請求的 HTTP header 中。

##### 規則

- 所有 `POST`/`PUT`/`DELETE` 請求**必須**附帶 CSRF token
- `GET` 請求**不需要** CSRF token
- CSRF 豁免端點：`/api/health`, `/api/weather/**`, `/api/test/auth/**`

#### 雙介面並行架構

系統提供兩套平行介面：

| 介面 | Controller 類型 | 參數綁定 | 回傳格式 | 用途 |
|------|----------------|----------|----------|------|
| Web Form | `controller/web/*` | `@RequestParam` | HTML (Thymeleaf) | 目前前端使用 |
| REST API | `controller/api/*` | `@RequestBody` | JSON (ApiResponse) | 供未來 mobile/SPA 使用 |

#### 統一回應格式

ApiResponse 物件包含以下欄位：`success`（布林值）、`data`（泛型資料）、`message`（訊息字串）、`errorCode`（錯誤碼）、`timestamp`（時間戳記）。成功時 `success` 為 `true` 並攜帶 `data`；失敗時 `success` 為 `false` 並攜帶 `message` 與 `errorCode`。

### 4.2 錯誤碼定義

| 錯誤碼 | HTTP Status | 說明 |
|--------|-------------|------|
| `VALIDATION_ERROR` | 400 | 請求參數驗證失敗 |
| `INVALID_INVITE_LINK` | 400 | 邀請連結無效或已過期 |
| `MEMBER_LIMIT_EXCEEDED` | 400 | 成員數已達上限（10 人）|
| `DUPLICATE_MEMBER` | 400 | 已是行程成員 |
| `FILE_TOO_LARGE` | 400 | 檔案過大（上限 10MB）|
| `UNSUPPORTED_FILE_TYPE` | 400 | 不支援的檔案格式 |
| `STORAGE_LIMIT_EXCEEDED` | 400 | 行程儲存空間已滿（100MB）|
| `AUTH_REQUIRED` | 401 | 需要登入 |
| `ACCESS_DENIED` | 403 | 無權限存取 |
| `EXPENSE_NOT_OWNED` | 403 | 無法刪除他人的支出 |
| `TRIP_NOT_FOUND` | 404 | 行程不存在 |
| `ACTIVITY_NOT_FOUND` | 404 | 景點不存在 |
| `EXPENSE_NOT_FOUND` | 404 | 支出不存在 |
| `DOCUMENT_NOT_FOUND` | 404 | 檔案不存在 |
| `TODO_NOT_FOUND` | 404 | 代辦事項不存在 |
| `USER_NOT_FOUND` | 404 | 用戶不存在 |
| `RATE_LIMIT_EXCEEDED` | 429 | 請求過於頻繁 |
| `EXTERNAL_API_ERROR` | 502 | 外部 API 呼叫失敗 |
| `SERVICE_UNAVAILABLE` | 503 | 服務暫時無法使用 |

#### 驗證錯誤回應格式

驗證失敗時回傳 `VALIDATION_ERROR` 錯誤碼，並在 `errors` 陣列中列出每個欄位的驗證錯誤，包含 `field`（欄位名稱）、`message`（錯誤訊息）、`rejectedValue`（被拒絕的值）三個屬性。

### 4.3 分頁與查詢參數

#### 分頁回應格式

分頁回應使用 PagedResponse 物件，包含 `data`（資料列表）和 `pagination`（分頁資訊）。分頁資訊包括：`page`（當前頁碼，0-based）、`size`（每頁筆數）、`totalPages`（總頁數）、`totalElements`（總筆數）、`hasNext`（是否有下一頁）、`hasPrevious`（是否有上一頁）。

#### 查詢參數規範

| 端點 | 支援參數 |
|------|----------|
| `GET /api/trips` | `?page=0&size=10&sort=startDate,desc` |
| `GET /api/trips/{id}/activities` | `?day=1&sort=sortOrder,asc` |
| `GET /api/trips/{id}/expenses` | `?category=餐飲&payerId={uuid}&page=0&size=20&sort=createdAt,desc` |
| `GET /api/trips/{id}/documents` | `?relatedDay=1&relatedActivityId={uuid}` |
| `GET /api/trips/{id}/todos` | `?status=pending&assigneeId={uuid}&sort=dueDate,asc` |

### 4.4 Rate Limiting

> 針對小規模使用（≤10 人），採用簡化的限流策略。

| 端點類型 | 限制 | 說明 |
|----------|------|------|
| 認證端點 `/oauth2/**` | 10 次/分鐘/IP | 防止暴力嘗試 |
| 邀請連結 `/api/invites/**` | 20 次/分鐘/IP | 防止連結猜測 |
| 檔案上傳 `/api/*/documents` | 10 次/小時/用戶 | 防止儲存濫用 |
| 外部 API 代理 `/api/places/**` | 30 次/分鐘/用戶 | 控制 API 成本 |
| 一般 API | 100 次/分鐘/用戶 | 一般使用足夠 |

#### 回應標頭

Rate Limiting 回應包含三個標頭：`X-RateLimit-Limit`（限制次數）、`X-RateLimit-Remaining`（剩餘次數）、`X-RateLimit-Reset`（重置時間戳記）。

#### 超過限制回應

超過限制時回傳 HTTP 429，錯誤碼為 `RATE_LIMIT_EXCEEDED`，並包含 `retryAfter`（重試等待秒數）欄位。

### 4.5 Health Check 端點

| 端點 | 用途 | 認證 |
|------|------|------|
| `GET /actuator/health` | 基本健康檢查（for Load Balancer）| 無 |
| `GET /actuator/health/liveness` | Kubernetes 存活探針 | 無 |
| `GET /actuator/health/readiness` | Kubernetes 就緒探針 | 無 |

Health Check 回傳 JSON 格式，基本端點回傳 `status: "UP"`；readiness 端點額外包含 `components` 物件，顯示各依賴服務（如 db、diskSpace）的狀態。

### 4.6 DTO 設計

Request DTO 使用 Jakarta Validation 註解進行輸入驗證，包括 `@NotBlank`、`@Size`、`@NotNull`、`@FutureOrPresent`、`@Pattern` 等。Response DTO 僅包含前端所需的欄位，避免洩漏內部實作細節。

主要 DTO 設計規範：
- Request DTO 命名格式：`Create{Entity}Request`、`Update{Entity}Request`
- Response DTO 命名格式：`{Entity}Response`、`{Entity}DetailResponse`
- 使用 Builder 模式建構 Response DTO
- 巢狀物件使用內部靜態類別（如 `TripResponse.MemberSummary`）

---

## 5. 資料流設計

### 5.1 建立行程流程

```
┌────────┐    ┌────────────┐    ┌─────────────┐    ┌────────────┐
│ Client │───>│ Controller │───>│ TripService │───>│ Repository │
└────────┘    └────────────┘    └─────────────┘    └────────────┘
     │              │                  │                  │
     │  POST /api/  │                  │                  │
     │  trips       │                  │                  │
     │─────────────>│                  │                  │
     │              │  createTrip()    │                  │
     │              │─────────────────>│                  │
     │              │                  │  validate        │
     │              │                  │─────┐            │
     │              │                  │<────┘            │
     │              │                  │                  │
     │              │                  │  save(trip)      │
     │              │                  │─────────────────>│
     │              │                  │                  │
     │              │                  │  save(member)    │
     │              │                  │  [OWNER role]    │
     │              │                  │─────────────────>│
     │              │                  │                  │
     │              │  TripResponse    │                  │
     │              │<─────────────────│                  │
     │  201 Created │                  │                  │
     │<─────────────│                  │                  │
```

### 5.2 分帳結算流程

```
┌────────┐    ┌────────────┐    ┌─────────────────┐    ┌───────────────┐
│ Client │───>│ Controller │───>│SettlementService│───>│ DebtSimplifier│
└────────┘    └────────────┘    └─────────────────┘    └───────────────┘
     │              │                    │                      │
     │  GET /api/   │                    │                      │
     │  settlements │                    │                      │
     │─────────────>│                    │                      │
     │              │  calculate()       │                      │
     │              │───────────────────>│                      │
     │              │                    │  getExpenses()       │
     │              │                    │─────────┐            │
     │              │                    │<────────┘            │
     │              │                    │                      │
     │              │                    │  convertCurrency()   │
     │              │                    │─────────┐            │
     │              │                    │<────────┘            │
     │              │                    │                      │
     │              │                    │  simplify()          │
     │              │                    │─────────────────────>│
     │              │                    │                      │
     │              │                    │  List<Settlement>    │
     │              │                    │<─────────────────────│
     │              │  SettlementResponse│                      │
     │              │<───────────────────│                      │
     │  200 OK      │                    │                      │
     │<─────────────│                    │                      │
```

---

## 6. 外部系統整合

### 6.1 外部服務 API 端點

> 這些端點作為外部 API 的代理，提供統一的錯誤處理與快取機制。

| Method | Endpoint | 說明 | 外部服務 |
|--------|----------|------|----------|
| GET | `/api/places/search?query={q}&lat={lat}&lng={lng}` | 搜尋地點 | Google Places |
| GET | `/api/places/{placeId}` | 取得地點詳情 | Google Places |
| GET | `/api/directions?origin={}&dest={}&mode={}` | 取得交通路線 | Google Distance Matrix |
| GET | `/api/weather?lat={lat}&lng={lng}&date={date}` | 取得天氣預報 | OpenWeatherMap |
| GET | `/api/exchange-rates?from={}&to={}` | 取得匯率 | ExchangeRate-API |

### 6.2 外部服務整合架構

系統整合 4 個外部服務，每個服務皆透過介面抽象化，並提供 Mock 實作供開發與測試使用：

| 服務 | 介面 | 正式實作 | Mock 實作 | 用途 |
|------|------|----------|-----------|------|
| Google Maps | GoogleMapsClient | GoogleMapsClientImpl | MockGoogleMapsClient (Haversine) | 地點搜尋、交通路線計算 |
| OpenWeatherMap | WeatherClient | OpenWeatherMapClient | MockWeatherClient | 5 天天氣預報 |
| ExchangeRate-API | ExchangeRateClient | ExchangeRateApiClient | MockExchangeRateClient (固定匯率) | 匯率查詢與轉換 |
| Supabase Storage | StorageClient | SupabaseStorageClient | MockStorageClient | 檔案上傳/下載 |

Google Maps API 已從 Distance Matrix API 遷移至 Routes API（computeRouteMatrix），使用 Header `X-Goog-Api-Key` 進行認證，並支援 TRANSIT 至 DRIVING 的自動降級。

### 6.3 快取策略

| 資料類型 | 快取時間 | 最大數量 | 說明 |
|----------|----------|----------|------|
| 交通路線 | 10 分鐘 | 200 | CacheManager: directions |
| 天氣預報 | 6 小時 | 200 | CacheManager: weather |
| 匯率 (全部) | 1 小時 | 50 | CacheManager: exchange-rate-all |
| 匯率 (備援) | 24 小時 | 50 | CacheManager: exchange-rate-all-fallback |
| 地點搜尋 | 5 分鐘 | 500 | CacheManager: places |
| 統計資料 | 5 分鐘 | 100 | CacheManager: statistics |
| 結算計算 | 1 分鐘 | 200 | CacheManager: settlement（費用變動時 evict） |
| 權限檢查 | 5 秒 | 500 | CacheManager: permission-check |

### 6.4 資料庫索引設計

#### 核心索引

| 表格 | 索引名稱 | 欄位 | 類型 | 說明 |
|------|----------|------|------|------|
| `user` | `idx_user_provider` | (provider, provider_id) | UNIQUE | OAuth 登入查詢 |
| `user` | `idx_user_email` | (email) | UNIQUE | Email 查詢 |
| `trip` | `idx_trip_owner` | (owner_id) | INDEX | 查詢用戶建立的行程 |
| `trip_member` | `idx_trip_member_unique` | (trip_id, user_id) | UNIQUE | 確保成員唯一 |
| `trip_member` | `idx_trip_member_user` | (user_id) | INDEX | 查詢用戶加入的行程 |
| `activity` | `idx_activity_trip_day` | (trip_id, day, sort_order) | INDEX | 行程內景點排序查詢 |
| `expense` | `idx_expense_trip` | (trip_id, created_at DESC) | INDEX | 行程支出時間排序 |
| `expense_split` | `idx_split_expense` | (expense_id) | INDEX | 支出明細查詢 |
| `expense_split` | `idx_split_expense_user` | (expense_id, user_id) | INDEX | 支出分帳複合查詢 |
| `expense_split` | `idx_split_user` | (user_id, is_settled) | INDEX | 2026-11 起不再使用：`is_settled` 已經不讀（ADR-010），欄位與索引留到之後的 schema 變更再移除 |
| `payments` | `idx_payment_trip_id` | (trip_id) | INDEX | 行程的付款紀錄（結算） |
| `document` | `idx_document_trip` | (trip_id) | INDEX | 行程檔案查詢 |
| `document` | `idx_document_activity` | (related_activity_id) | INDEX | 景點關聯檔案 |
| `todo` | `idx_todo_trip_status` | (trip_id, status, due_date) | INDEX | 代辦清單排序（部分索引，僅索引未完成項目） |
| `invite_link` | `idx_invite_token` | (token) | UNIQUE | 邀請連結查詢 |
| `invite_link` | `idx_invite_expires` | (expires_at) | INDEX | 過期連結清理 |

#### 索引維護注意事項

- **定期分析**：每週執行 `ANALYZE` 更新統計資訊
- **索引膨脹**：監控索引大小，必要時 `REINDEX`
- **未使用索引**：透過 `pg_stat_user_indexes` 監控，移除未使用索引

---

## 7. 安全設計

### 7.1 認證流程

```
┌────────┐    ┌────────────┐    ┌─────────────┐    ┌────────────┐
│ Client │───>│  Plan Pin  │───>│   OAuth     │───>│  Plan Pin  │
│        │    │  Frontend  │    │  Provider   │    │  Backend   │
└────────┘    └────────────┘    └─────────────┘    └────────────┘
     │              │                  │                  │
     │  Click       │                  │                  │
     │  "Login"     │                  │                  │
     │─────────────>│                  │                  │
     │              │                  │                  │
     │              │  Redirect to     │                  │
     │              │  /oauth2/auth    │                  │
     │<─────────────│                  │                  │
     │              │                  │                  │
     │  Authorize   │                  │                  │
     │─────────────────────────────────>│                  │
     │              │                  │                  │
     │              │  Callback with   │                  │
     │              │  auth code       │                  │
     │<─────────────────────────────────│                  │
     │              │                  │                  │
     │              │                  │  Exchange code   │
     │              │                  │  for token       │
     │              │                  │<─────────────────│
     │              │                  │                  │
     │              │                  │  User info       │
     │              │                  │─────────────────>│
     │              │                  │                  │
     │              │  Set Session     │                  │
     │              │  Cookie          │                  │
     │<─────────────────────────────────────────────────────│
```

### 7.2 授權檢查

所有 Web Controller 使用 `@CurrentUser UserPrincipal` 註解取得已認證使用者，透過 `principal.getUser()` 直接取得 User 實體（零 DB 查詢）。API Controller 則透過 `sub` attribute 解析 UUID。

系統使用 AOP 切面（PermissionAspect）搭配自訂 `@RequiresPermission` 註解進行授權檢查。切面在方法執行前從請求中提取 tripId 和 userId，透過 PermissionChecker 驗證使用者是否具備所需權限（如 EDIT、DELETE），若無權限則拋出 ForbiddenException。

授權檢查涵蓋三個層級：
- **OWNER**：完整權限（刪除行程、管理成員、變更角色）
- **EDITOR**：編輯權限（新增/修改景點、支出、文件、代辦事項）
- **VIEWER**：唯讀權限（僅能檢視行程內容）

成員之外還有一種看的人：拿著行程的分享連結、沒有登入的人（ADR-011）。他不是成員、沒有角色；`PermissionChecker#canView` 對他回 `true`，其餘（`isMember`、`canEdit`、`canInvite`、`canDelete`…）都是 `false`，而且他送出的寫入在到達 controller 之前就被 `ShareViewerFilter` 拒絕。

---

## 8. 設計決策記錄 (ADR)

### ADR-001: 選擇 Thymeleaf 作為模板引擎

**狀態**: 已採納

**背景**: 需要選擇前端技術方案

**決策**: 使用 Thymeleaf Server-Side Rendering

**理由**:
- 與 Spring Boot 整合良好
- 學習曲線低，團隊熟悉度高
- SEO 友好
- 無需另起前端專案

**後果**:
- 即時協作功能需額外整合（如 WebSocket）
- 複雜互動需搭配 JavaScript

---

### ADR-002: 使用貪婪演算法進行路線優化

**狀態**: 已採納

**背景**: 需要提供路線優化建議功能

**決策**: 使用貪婪最近鄰居演算法 (Greedy Nearest Neighbor)

**理由**:
- 實作簡單，時間複雜度 O(n^2) 可接受
- 景點數量有限（每日 < 15 個）
- 結果品質在可接受範圍內

**替代方案**:
- Traveling Salesman Problem (TSP) 精確解 - 計算量過大
- 遺傳演算法 - 過於複雜

---

### ADR-003: 分帳結算使用貪婪配對

**狀態**: 已採納

**背景**: 需要簡化複雜的多人債務關係

**決策**: 使用貪婪演算法配對最大債權人與債務人

**理由**:
- 可有效減少交易次數
- 實作簡單易維護
- 結果直觀易理解

---

> ADR-004 至 ADR-009 來自介面重構（`openspec/changes/ui-refactor/`），方向於 2026-11-18 定案，2026-11-28 全部實作完成。完整的背景與取捨見該目錄的 `design.md`，每一批實際做了什麼、和原本的設想差在哪裡見 `baseline.md`。各 ADR 的「實際結果」寫的是和當初決策不同、或當初沒有想到的地方。

### ADR-004: 保留伺服器渲染，以 htmx 做局部更新

**狀態**: 已採納，已實作（2026-11-28）。htmx 版本於 2026-11-18 在待辦頁驗證後決定（見下方「htmx 版本」）。`location.reload()` 從 22 處到 0

**背景**: 前端 JS 有 22 處 `location.reload()`（模板內嵌的腳本另有 2 處）、5 套通知實作、26 則 flash 訊息沒有任何頁面會顯示。需要決定是改寫成前端框架，還是在伺服器渲染的基礎上解決。

**決策**: 維持 ADR-001 的 Thymeleaf 伺服器渲染。導入 htmx：同一個 controller 方法依請求決定回整頁或回模板片段，寫入後只置換受影響的區塊。

**理由**:
- 產品以內容和表單為主；改成 SPA 要重寫 12,371 行模板與整套登入流程
- 現有的整頁重載都是「送出後重畫一塊」，是 htmx 直接處理的情況
- 整頁與片段共用同一份模板，沒有第二套渲染邏輯

**替代方案**:
- React／Vue SPA - 重寫成本高，登入、權限、SEO 都要重做
- Alpine - 不改變「伺服器是資料來源」的問題
- 維持 `fetch` + 手動改 DOM - 就是現況

**後果**:
- 每個寫入端點要多一種片段回應，並補對應的權限測試

**htmx 版本：採用 htmx 4，鎖定 4.0.1**

第 1 階段把待辦頁的「切換狀態」從整頁重載改成局部置換，逐項驗證（`e2e/tests/todo-htmx.spec.ts`，Chromium、WebKit、Firefox）：

| 驗證項目 | 結果 |
|----------|------|
| 片段置換後焦點與捲動位置不變 | 通過。被置換的元素要有 `id`，htmx 才會把焦點放回去 |
| 一次回應更新多個位置 | 通過，用 `hx-swap-oob` |
| 4xx／5xx 有錯誤回饋 | 通過。htmx 4 預設連錯誤回應也會置換，要把 `4xx`、`5xx` 加進 `noSwap` |
| 登入過期不會把登入頁塞進頁面 | 通過。伺服器回 302，`fetch` 自動跟隨；檢查 `response.redirected` 後改成整頁導向 |
| 沒有 CSP 違規 | 通過，前提見下方規則 |
| 返回鍵 | 通過，局部置換不新增歷史紀錄 |
| 沒有 JavaScript | 通過。觸發元素是真的表單，controller 對一般請求回轉向 |

選 4 而不是 2.0.x 的理由：
- 驗證項目全部通過，沒有遇到要繞路的問題
- 用 `fetch`，轉向、逾時、取消都是標準 API，登入過期的處理只要幾行
- 屬性預設不繼承，「這個元素送什麼、換哪裡」都寫在元素本身，讀模板不用往上找

已知的風險與對應：
- **還很新**：4.0.0 在 2026-08-28 發佈，npm 的 `latest` 標籤到 2026-11-18 仍指向 2.0.11，4.x 在 `next`。所以用確切版本安裝（`--save-exact`），升級是有意識的動作，並且不採用發佈未滿兩週的版本
- **退路**：和 htmx 版本有關的程式全部在 `src/main/frontend/src/js/htmx-setup.js` 一個檔案（事件名稱、標頭、`noSwap`、轉向判斷）。模板只用 2.x 與 4 都有的屬性，所以退回 2.0.x 只需要改寫那一個檔案。第 3 階段開始前重新評估一次

第 3 階段開始前的重新評估（2026-11-21）：**維持 4.0.1**。4.0.2 在 2026-11-18 發佈，還沒滿兩週；待辦頁改寫成抽屜與整份清單置換之後，上面七項與下面新增的用法在五個引擎都通過（`todo-htmx.spec.ts`、`sheet-route.spec.ts`），沒有遇到需要新版才能解決的問題。npm 的 `latest` 仍是 2.0.11。

使用規則（寫模板時遵守）：
- 只用 `hx-get`／`hx-post`／`hx-put`／`hx-delete`、`hx-target`、`hx-swap`、`hx-swap-oob`、`hx-trigger`（不帶條件運算式）、`hx-confirm`（純文字）、`hx-encoding="multipart/form-data"`（表單裡有檔案、又不需要上傳進度時：行程的封面）。要用其他屬性先更新這份清單
- `hx-confirm` 的問題由頁面自己的對話框顯示，不是瀏覽器的 `confirm()`（`htmx-setup.js` 接 `htmx:confirm`）。補充說明與按鈕文字寫在同一個元素的 `data-confirm-text`、`data-confirm-label`；不可復原的動作加 `data-confirm-danger`
- 不用 `hx-on:*`、`js:` 值、觸發條件運算式：htmx 用 `new Function` 執行它們，CSP 不允許 `unsafe-eval`
- 回應裡的 `<title>` 會被 htmx 拿去換掉分頁標題（htmx 的預設行為）。整個主要內容被換掉、標題也該跟著變的時候才放（行程設定存檔後的 `trip/fragments :: saved`）；其他片段不要帶 `<title>`
- 不用 `<hx-partial>`（htmx 4 才有），多處更新一律用 `hx-swap-oob`
- 屬性寫在元素本身，不靠繼承
- 觸發元素用真的 `<form>` 或 `<a>`，controller 依 `HX-Request` 標頭回片段或轉向，沒有 JS 時功能照常
- 被置換的互動元素給固定的 `id`，鍵盤使用者的焦點才不會掉
- CSRF 標頭、錯誤通知、轉向處理由 `htmx-setup.js` 統一處理，模板與 controller 不用各自處理
- **驗證沒過回 200**，內容是帶錯誤訊息的表單片段（輸入的內容留著）。4xx／5xx 不置換，只會顯示通用的錯誤通知，所以「使用者可以修正的錯誤」不用 4xx 回
- controller 可以用四個回應標頭：`HX-Retarget` 與 `HX-Reswap`（表單送進抽屜，成功時改成更新頁面上的清單）、`HX-Trigger`（告訴頁面發生了什麼事；值是 JSON，非 ASCII 字元要跳脫。事件有兩個：`wego:sheet-done` 關閉抽屜並顯示訊息，用 `BaseWebController#closeSheet`；`wego:notice` 只顯示訊息、抽屜留著，用 `BaseWebController#notice`）、`HX-Redirect`（做完要到另一頁，2026-11-22 加入）。`HX-Redirect` 不直接寫：controller 照常呼叫 `redirectWithSuccess`／`redirectWithError`，htmx 請求時這兩個方法回 200、`HX-Redirect` 與存好的 flash 訊息。原因是 htmx 用 `fetch`，302 會在背景被跟著走，下一頁在那個看不到的請求裡就把 flash 訊息用掉了。其他 `HX-*` 回應標頭要用先更新這份清單
- **htmx 的歷史功能是關掉的**（`fragments/head.html` 的 `<meta name="htmx-config">`；htmx 在載入時就讀設定，寫在腳本裡來不及）。不用 `hx-push-url`、`hx-replace-url`：按返回鍵時 htmx 會重新抓整頁。需要網址的地方只有抽屜，由 `lib/sheet-route.js` 自己管 `pushState`／`popstate`
- 腳本裡呼叫 htmx 的地方只有 `htmx-setup.js`、`lib/sheet-route.js` 與 `lib/fragment.js`（`htmx.ajax`）；頁面的腳本聽事件，不直接呼叫 htmx。頁面需要「不是點連結也要載入片段」時（路線頁用方向鍵切換日期）呼叫 `lib/fragment.js` 的 `replaceWithFragment(address, target)`。頁面必須自己送請求時（文件的上傳要顯示進度，用 `XMLHttpRequest`）把回應交給同一個檔案的 `placeAnswer({ text, header, target })`：它用 `htmx.swap` 與 `htmx.trigger` 照 htmx 的方式處理 `HX-Retarget`、`HX-Reswap`、`hx-swap-oob`、`HX-Trigger`，伺服器端因此只有一種回應
- `hx-trigger="load"` 用在「頁面出來之後再補上」的區塊（路線頁的天氣）：元素本身帶 `hx-get` 與骨架，回應用 `outerHTML` 換掉整個元素，所以只會載入一次
- **沒有 settle 步驟**（`htmx-setup.js` 設 `htmx.config.defaultSettleDelay = 0`，2026-11-22）。有延遲時，htmx 會在新內容放進頁面後把「`id` 與標籤都跟舊元素一樣」的新元素的屬性先改回舊的、再改回新的，讓 CSS 轉場有起點；這會蓋掉自訂元素在 `connectedCallback` 裡對子元素做的修改（`<wego-amount>` 把 `name` 搬到隱藏欄位，結果驗證沒過之後再送出時金額被送兩次）。專案不靠這個做轉場，所以關掉；需要「置換時的轉場」時用 CSS 的 `@starting-style` 或頁面自己的動畫

---

### ADR-005: 設計 token 為唯一來源，Tailwind 升級到 4

**狀態**: 已採納，已實作（2026-11-28）

**背景**: 顏色散落在 Tailwind 色名、`dark:` 變體、組件類別與行內樣式；按鈕有 136 種 class 寫法；`theme-engine.js` 負責切換主題。

**決策**: 所有顏色、字級、圓角、陰影、動效、層級定義為 CSS 變數（`src/main/frontend/src/tokens.css`）。Tailwind 升級到 4，以 `@theme` 引用這些變數。亮暗主題只重新定義變數。

**理由**:
- 模板不需要寫 `dark:` 變體，主題切換不需要 JS 引擎
- 設計提案頁與產品共用同一組數值
- Tailwind 4 的 token 本來就是 CSS 變數，可以逐頁搬遷

**後果**:
- 瀏覽器下限提高到 Safari 16.4、Chrome 111、Firefox 128
- 過渡期間新舊色名並存，第 5 階段移除舊色名

**實際結果**:
- 舊色名、舊的 `@theme` 與組件類別、`theme-engine.js`、`legacy-palette.css`、頁面上的 `data-ui` 標記都已移除；token 定義在 `:root` 與 `.dark`
- 主題在第一次繪製前就要決定，所以還是有一小段腳本：`first-paint.js`（同步載入的外部檔案，不是行內腳本）
- 第三方套件的樣式（Leaflet）包進 `@layer components.vendor`：不在層裡的樣式會贏過專案所有樣式

---

### ADR-006: 以自訂元素取代全域 JS 物件

**狀態**: 已採納，已實作（2026-11-28）

**背景**: `static/js/` 有 20 支檔案、9,906 行，靠全域 `WeGo` 物件互相呼叫；通知、對話框、取資料的邏輯在多支檔案裡重複；約 12 個對話框只有 2 個鎖住焦點。

**決策**: 約 10 個自訂元素（不使用 Shadow DOM）加上三支共用工具（動效、焦點、播報），以 ES module 撰寫、esbuild 打包。移除 anime.js、Lottie、Chart.js、flatpickr；SortableJS 與 Cally 包在自訂元素內。圖表改由伺服器輸出 SVG。

**理由**:
- 自訂元素直接接在伺服器輸出的 HTML 上，htmx 換進來的片段會自動啟用
- 鎖焦點、Esc、焦點返回等行為只實作一次
- 所有 JS 由本站提供，CSP 可以移除三個 CDN 網域

**替代方案**:
- 導入元件框架 - 與 ADR-004 的方向衝突
- 維持全域物件並逐支整理 - 重複的根源（沒有元件邊界）還在

**後果**:
- 前端多一個打包步驟（esbuild），整合進 Maven 建置
- 需要決定 JS 單元測試的做法

**實際結果**:
- 10 個自訂元素；`static/js/` 只剩建置輸出（`dist/`），舊的 20 支檔案全部移除
- JS 單元測試用 Node 內建的測試執行器（`npm test`），不引入測試框架；規則寫成純函式來測，元素的行為由 E2E 在元件頁 `/dev/ui` 上測
- 不開 esbuild 的 `splitting`（會切出共用的小檔、首次載入變成兩層請求）。帶重套件的元素（SortableJS、Cally、Leaflet）各自一個進入點，頁面上出現那個元素才下載；載入失敗時元素維持原生的樣子
- CSP 最後是 `script-src 'self'`、`connect-src 'self'`：沒有任何 CDN，也沒有行內腳本
- 架構見 2.4 節

---

### ADR-007: 兩條導覽、抽屜保留網址、demo 共用模板

**狀態**: 已採納，已實作（2026-11-28）

**背景**: 全站導覽與行程導覽混掛，行程內 11 個頁面只有 3 個掛行程導覽；9 個新增／編輯頁沒有導覽；demo 是 10 個複製出來的模板。

**決策**:
- 全站導覽固定四項（行程、花費、文件、我的），行程內導覽固定五項（總覽、路線、花費、文件、待辦），由單一版面片段掛載
- 新增與編輯在抽屜完成，原網址保留，直接開啟網址會顯示清單並打開抽屜
- 顯示文字改名（景點→路線、分帳→花費、代辦→待辦），URL 與程式命名不變
- demo 路徑回傳正式模板，寫入由攔截器統一攔下

**理由**:
- 五項以內才放得進拇指範圍；成員、設定、結算屬於偶爾使用，放頁首或併入所屬頁面
- 保留網址，書籤、分享連結、E2E、瀏覽器返回鍵都照常運作
- demo 不再需要和正式模板手動同步

**後果**:
- `/dashboard` 轉向 `/trips`
- 進行中的 `demo-full-session`（鏡像複本）需先收尾並封存

**實際結果**:
- `demo-full-session` 已封存（`openspec/changes/archive/2026-11-18-demo-full-session`）；`templates/demo/` 已刪除，demo 的寫入由 `DemoWriteFilter` 攔下
- 抽屜的網址由 `lib/sheet-route.js` 管理：開抽屜新增一筆歷史紀錄，返回鍵關抽屜；直接開啟網址時伺服器回整頁並把抽屜的內容放在頁面裡
- 桌機 ≥ 1280px 時，有網址的抽屜與助手是停靠在右側的面板（不鎖頁面、面板開著時點另一筆是取代而不是新增歷史）；1024～1279px 仍然是蓋住頁面的右側面板。這是實作時加的（當初寫的門檻是 1024px，但導覽加面板之後內容只剩約 448px）
- 成員、行程設定、結算不在導覽上：成員與設定是行程總覽上的抽屜，結算從花費頁的按鈕進去（自己一頁）

### ADR-008: 別人修改時用 SSE 通知，頁面自己重新取

**狀態**: 已採納，已實作（2026-11-28，介面重構 4.2）；Railway 上的行為待上線後確認

**背景**: 一個行程是幾個人一起排的。別人新增了一站、記了一筆花費，開著的頁面要等重新整理才看得到；兩個人同時排同一天時，後存的人看到的是舊的清單。

**決策**:
- 伺服器到瀏覽器用 **SSE**（瀏覽器的 `EventSource`、Spring 的 `SseEmitter`），一個行程一個串流：`GET /trips/{id}/events`
- 事件**只說「哪一區被誰改了」**（`{"area":"route","by":"阿哲","at":"k3f9-13"}`），不帶內容。收到的頁面用自己的登入身分，把顯示那一區的片段重新取一次（頁面自己的網址加 `X-WeGo-Refresh` 標頭，回的是存檔後用的同一個片段）
- 事件**從 service 發出**（`ApplicationEventPublisher` 發 `TripChanged`），web 層在**交易提交之後**轉交給記憶體裡的 `TripEventHub`
- 每個分頁有一個隨機代號（`X-WeGo-Tab`），發出修改的那個分頁不會收到自己的事件
- 每次連上先送「行程現在的位置」（這次啟動的隨機代號加修改次數）；和頁面知道的不同就重新取一次。**不重播事件**

**理由**:
- 只需要單向通知。SSE 就是一個一直開著的 HTTP 回應：沿用現有的登入與權限檢查，瀏覽器自己會重連，不需要另一套協定與函式庫
- 事件不帶內容，所以沒有第二條會洩漏資料的路：每個人看到什麼，仍然只由頁面的 controller 與 `PermissionChecker` 決定；檢視者與編輯者拿到的片段本來就不同，不必在事件裡分版本
- 重新取片段用的是既有的 `*-update` 片段，沒有第二套渲染；頁面的狀態（篩選、開著的那一天、捲動位置）留在原地
- 從 service 發，所有寫入的路都涵蓋：頁面的表單、沒有 JavaScript 的表單、REST API。提交之後才送，別人重新取時一定讀得到新資料；回滾的修改不會送出
- 「位置」讓補抓不需要保存事件：頁面產生到連上之間、背景分頁、斷線、伺服器重啟，都是同一個判斷

**替代方案**:
- WebSocket／STOMP - 雙向，這裡用不到；要另外處理登入、CSRF、重連與代理
- 定時輪詢 - 每一頁每隔幾秒一個請求，多數是白問；延遲與負擔只能二選一
- 事件帶資料或 HTML - 少一次請求，但要依每個收件人的權限各產生一份，是第二套渲染與第二個權限檢查點
- 從 controller 發事件 - 各 controller 的 `saved()` 是各自的私有方法，會漏掉待辦勾選、路線排序、REST 端點與沒有 JavaScript 的寫入

**後果與限制**:
- **只支援單一執行個體**：hub 在記憶體裡。Railway 目前是一個執行個體。要開第二個之前，得把 `TripChangeRelay` 交給 hub 的那一步換成跨執行個體的通知（PostgreSQL 的 `LISTEN/NOTIFY` 或 Redis）；其餘不用動，因為事件本來就不帶內容
- 每個開著的行程頁佔一條連線：每人最多 4 條，分頁到背景 60 秒後斷線，一條連線 10 分鐘後正常結束、瀏覽器重連（重連的間隔 3～7 秒隨機，部署後不會同時湧回來）。瀏覽器對同一個網站的連線數有上限（HTTP/1.1 是 6 條），所以才要有這些限制，上限也才訂得比 6 小——全部佔滿的話，這個網站在那個瀏覽器裡什麼都載不了；HTTP/2 之下沒有這個問題
- 送事件與心跳（25 秒一次，讓代理不把閒置的連線切掉）用自己的執行緒，不佔寫入請求；佇列滿了就丟掉那一次通知，頁面下次連上時靠「位置」補回來
- 每 10 分鐘的重連是一個請求，會延長登入的有效期：行程頁開著就不會登入逾時
- `PermissionChecker` 原本把結果記 5 秒；即時更新讓被移除的成員在一秒內重新取頁面，所以成員變動後要立刻忘掉（`PermissionChecker#forget`）
- 只換「清單那一區」。頁面上其他跟著權限變的東西（角色被改之後頁首的按鈕）要等下次載入
- 可以關掉：`wego.features.live-updates=false`（頁面不連線、端點回 404）
- 上線後要在 Railway 上確認：事件有沒有被代理緩衝（已送 `X-Accel-Buffering: no`）、閒置多久會被切斷（心跳 25 秒）

### ADR-009: 離線可讀用 service worker，存什麼由伺服器標示

**狀態**: 已採納，已實作（2026-11-28，介面重構 4.3）；Safari 的行為待實機確認

**背景**: 行程是出門在外看的：飛機上、國外沒有網路、收訊只有一格。這時候打開行程，看到的是瀏覽器的「沒有連線」。

**決策**:
- 用 **service worker**（`/sw.js`）把開過的行程頁存在裝置上（Cache Storage），連不上伺服器時拿出來顯示。範圍是使用者 2026-11-23 定的：**開過的行程頁都能看，含花費；文件只有清單，不存檔案**
- **存什麼由伺服器決定**：回應帶 `X-WeGo-Offline` 的才存（`OfflineReading`）。行程的頁面、行程清單、以及頁面自己取的片段（另一天、一站的細節）會帶；表單、帶一次性訊息的頁面、不是 200 的回應不帶
- **策略**：頁面與片段「先連線」，連不上才用存的；手上有存的那一份時，連線只等 4 秒。帶版本雜湊的靜態檔案「先用存的」。寫入、`/api/**`、登入登出、事件串流、其他網域一律不經過它
- **誰的**：標頭的值是使用者 id 的摘要。存的頁面一次只屬於一個人——收到另一個人的回應、或看到登出（`POST /logout`），就把前一個人的全部丟掉。被帶到登入頁**不丟**
- **期限**：頁面 14 天；靜態檔案在 21 天沒有任何頁面用到之後丟掉（比頁面久，所以舊版本的檔案活得比用它的頁面長）
- 從裝置拿出來的頁面在 `<html>` 上標記時間（`data-offline`），頁面據此顯示「離線中，這是 11/22 10:00 的內容」、擋下所有寫入；連線恢復後不自動重新開放，給一個「載入最新內容」的連結

**理由**:
- 伺服器知道一個回應是什麼（表單、帶訊息、是誰的）；在瀏覽器裡只能從網址猜。用標頭，新增一個頁面不用改 worker
- 先連線：有網路時永遠是最新的，worker 出錯的最壞結果是「離線時看不到」，不會讓人看到舊資料還以為是新的
- 等 4 秒：收訊很差時請求不會失敗，只會一直不回來——這正是最需要存檔的時候
- 被帶到登入頁不清：登入每 7 天過期一次是常態，在那時候清掉，隔天出門就什麼都沒有。換人與登出才是「這台裝置不再是這個人的」的訊號
- 存的頁面裡的 CSRF token 會過期，內容也可能是舊的，所以恢復連線後仍然唯讀，由使用者按一下換成新的頁面

**替代方案**:
- 預先下載整個行程 - 要一個「下載這個行程」的動作與同步的機制；使用者要的是「開過的就能看」
- 存 JSON、在瀏覽器裡組頁面 - 專案是伺服器渲染，沒有第二套樣板；存 HTML 就是存結果
- `Clear-Site-Data` 清除 - 會連主題設定與 worker 本身一起清掉，Safari 17 才支援
- 在 worker 裡用網址規則決定存不存 - 表單與帶訊息的頁面和一般頁面的網址可以一樣（存檔後的那一次載入）

**後果與限制**:
- **登入過期後，存的頁面在這台裝置上仍然讀得到**（最多 14 天，或到登出、換人登入為止）。這是這個功能的本意，也是它的代價：在共用的裝置上要登出，不能只是關掉分頁
- 被移出行程之後，已經存在裝置上的那個行程的頁面，離線時還看得到，直到到期；連線時打開它（回 403／404）會立刻清掉那個行程的全部
- 只存「開過的」：沒開過的那一天、那一筆細節，離線時會說明「還沒在這台裝置上開過」
- 字型來自 Google Fonts，不在存的範圍；離線時用系統字型
- 地圖的底圖來自開放街圖，離線時站點與連線畫在空白底上（批 6 已經這樣處理）
- 可以關掉：`wego.features.offline=false`。`/sw.js` 改送一支「丟掉所有存的東西、註銷自己」的 worker，瀏覽器下次開頁面時就會換上；所以 `/sw.js` 是公開路徑——登入過期的裝置也要拿得到
- worker 的新版本立刻接手（`skipWaiting`、`clients.claim`）：它不在記憶體裡放任何頁面依賴的狀態
- E2E 全域擋掉 service worker（它會搶在 `page.route` 前面回應，存的東西也會在測試之間留下來），只有 `offline.spec.ts` 打開，而且只在 Chromium 上跑；Safari 與 Firefox 靠實機驗收

---

### ADR-010: 付款是獨立的紀錄，結算＝分攤 − 付款；外幣花費的匯率在記帳時固定

**狀態**：已採納（2026-11-28，change `openspec/changes/payment-records/`）

**背景**

結算頁上的一筆轉帳是所有人的帳互相抵銷之後的結果（ADR-003），但「標記已付」原本是把兩個人之間每一筆分攤打勾（`expense_splits.is_settled`）。兩者不是同一件事：金額可能不同（轉帳裡含有替第三個人轉付的部分）、兩個人之間沒有直接花費時根本沒有東西可以打勾、編輯花費重建分攤時勾會消失。

**決定**

- 新增 `payments` 表。每個人的淨額＝全部分攤算出的欠款 − 付款紀錄，由純函式 `Balances` 計算，結算頁、花費摘要、總覽、統計共用。`is_settled` 不再讀取。
- 「標記已付」只能記目前結算結果裡的那一筆：`SettlementService#recordPayment` 在交易裡鎖住行程那一列、重算、確認 from → to、金額都相同才寫入，否則回 `false`（頁面顯示最新結果與原因）。「改回未付」刪除那一筆。
- 外幣花費在建立（或改幣別）時把匯率存進 `expenses.exchange_rate`，之後換算都用它（`Expense#atFixedRate`）。沒有固定匯率的才用當天的。
- 結算結果的快取：權限檢查在讀快取之前（原本 `@Cacheable` 命中時會跳過整個方法，包含權限檢查）；清除在交易提交後再做一次。
- 舊資料由 `PaymentBackfill` 在啟動時轉換：打過勾的分攤依兩個人合計成付款後取消打勾，轉換前後每個人的淨額相同（有測試）。

**考慮過的做法**

| 做法 | 為什麼沒選 |
|------|------------|
| 把轉帳拆回各筆分攤去打勾 | 要記「這一份的這一部分付了」，而且編輯花費會重建分攤 |
| 讓使用者輸入付款金額 | 這次要修的是「記下的和畫面不同」；自訂金額是另一個功能 |
| 匯率照舊每次用當天的 | 付款是固定金額，欠款每天變動的話，結清的行程隔天會冒出零頭 |
| 用 SQL 腳本轉換舊資料 | 要換算匯率、要抵銷，而且專案沒有執行 migration 的機制；寫成程式可以測試、可以重跑 |

**後果**

- 新增資料表：正式環境是 `ddl-auto: validate`，部署前要手動執行 `payments.sql`（`docs/RUNBOOK.md`「資料庫維運」）。
- 付款之後又刪除或改小花費，多付的錢會以反方向的轉帳出現。
- 行程的幣別在記過外幣花費之後被改掉（目前只有 API 能改），固定的匯率是對舊幣別的——已知的限制，記在 `ui-refactor/tasks.md` 的附錄。
- 四個標記分攤的 API 端點移除；回應裡分攤的 `isSettled`、`settledAt` 移除。

### ADR-011: 分享連結：不登入就能看一個行程，只能看

**狀態**：已採納（2026-12-08）

**背景**

要讓沒有帳號的人看行程，原本只有邀請連結：對方得先用 Google 登入，然後成為成員（編輯者或檢視者），出現在成員名單與分攤的對象裡。想給家人、沒有同行的朋友「看一下行程」時，這兩件事都不是想要的。

**決定**

- 新增 `share_links` 表，一個行程最多一列。有這一列＝行程正在分享；「停止分享」是刪除這一列，再分享會產生新的 token，所以收回的連結不會復活。沒有期限。開與關都要 `canInvite`（建立者與編輯者），和邀請連結相同（`ShareLinkService`）。
- 連結不是邀請：開了不會登入、不會成為成員。`GET /share/{token}` 驗過 token 之後，在 session 記下「這個瀏覽器可以看這個行程」（`ShareAccess`：行程 id → 連結 id，最多 20 個行程），轉向 `/trips/{id}`。之後的網址裡都沒有 token。
- 身分只在請求裡成立，不存進 session：`ShareViewerFilter` 對 `/trips/{id}/**` 與 `/api/trips/{id}/**`，在 session 有那個行程的紀錄時，把這一個請求的身分換成 `ShareViewerPrincipal`（`UserPrincipal` 的子類別；id 是連結的 id、名字是「訪客」、權限 `ROLE_SHARE_VIEWER`）。其他網址（`/trips`、`/profile`、別的行程）照舊要登入。已經登入而且是成員的人不換，照自己的身分。
- 能看什麼只有一個地方決定：`PermissionChecker#canView` 在查不到成員時，問「這個 id 是不是這個行程現在的分享連結」。所以連結一刪除，下一個請求就看不到（快取 5 秒，`forget` 會清）。`isMember`、`canEdit`、`canInvite` 等不變，只認成員。現有的 controller 與 service 都不用改就能服務這個人，和服務一個檢視者一樣。
- 不能寫有三層：頁面上沒有寫入的入口（`canEdit` 是 false）；瀏覽器裡 `js/lib/share.js` 在送出前攔下不是 GET 的表單並說明；伺服器的 `ShareViewerFilter` 拒絕這個身分所有不是 GET／HEAD／OPTIONS 的請求（htmx 請求回 200、`HX-Trigger: wego:share-prompt`、`HX-Reswap: none`；其他回 403）。第三層不靠各個 service 的權限檢查——檢視者成員還能寫的（自己的個人花費、離開行程）這個人也不能。
- 透過連結看的頁面：最上面一句「這是分享給你的行程，只能看，不能修改。」（版面，`shareView`）；沒有助手、沒有「個人」花費、不連即時更新、不存離線；返回與品牌連結通到首頁。成員抽屜只列出成員，沒有任何連結。
- 行程的成員看得到「連結分享中」（總覽的看板）；連結本身只給可以分享的人。
- 連結停止時，正在看的人下一個請求被帶到 `/share`（「這個分享連結已經停止」），session 裡那個行程的紀錄同時清掉。

**考慮過的做法**

| 做法 | 為什麼沒選 |
|------|------------|
| 訪客帳號：開連結時建立一個沒有登入方式的使用者，當成檢視者成員 | 每開一次多一個使用者與一個成員；成員名單、分攤對象、待辦的負責人都會出現「訪客」；收回連結要逐一移除 |
| 把邀請連結加一種角色「不用登入的檢視者」 | 邀請的意思是「加入」，有期限、用了會成為成員；兩種意思放在同一個連結上，畫面與程式都要到處分辨 |
| 另外做一套公開頁面（`/share/{token}/…`） | 每一頁都要有第二份 controller 與網址；demo 已經證明同一份模板可以服務不同的看的人。token 也會留在每一個網址、瀏覽紀錄與 Referer 裡 |
| 把 token 放進 cookie 或每個請求的參數，不用 session | 參數會外洩（同上）；cookie 可行，但登入已經用 session，多一種憑證就多一套過期與清除的規則 |
| 登入成一個共用的「訪客」身分並存進 session | 一個瀏覽器只能有一種身分：已經登入的人開連結會被登出，或看別的頁面時身分錯亂 |
| 在每個寫入的 service 方法裡判斷「是不是分享的人」 | 漏一個就是洞；集中在一個 filter，新的寫入端點不用記得這件事 |

**後果**

- 新增資料表：部署前要手動執行 `docs/sql/share_links.sql`（`docs/RUNBOOK.md`「資料庫維運」）。
- 同一個連結的所有人是同一個 id。凡是「一個使用者最多幾個」的限制都會被他們共用，所以這個身分不連即時更新（`TripEventHub` 一個使用者 4 條連線）、不用助手（每人每分鐘的次數）。之後要開放這些，得先給每個瀏覽器自己的 id。
- 記錄存在 session：session 過期（7 天沒有活動）或重新部署之後，要再開一次連結。連結沒有失效，只是這個瀏覽器忘了。
- 拿到連結的人可以再轉給別人，無從分辨；收回的方法只有停止分享（所有人一起失效）。畫面上的說明寫明「包含花費與文件」，讓分享的人知道交出去的是什麼。
- 讀取的路徑不能假設「看的人在 `users` 表裡」或「看的人是成員」：`findCurrentMember` 之類的查詢對這個人回空值，頁面要照常顯示。新的讀取頁面要在 `ShareLinkIntegrationTest` 或 `share.spec.ts` 裡加一行。
- 只給成員的讀取（例如個人花費）要用 `isMember`，不要用 `canView`。

---

## 9. 附錄

### 9.1 名詞解釋

| 術語 | 定義 |
|------|------|
| Trip | 一次完整的旅行行程 |
| Activity | 行程中的單一活動或景點安排 |
| Place | 實際地理位置（可被多個 Activity 參照） |
| Expense | 一筆支出記錄 |
| ExpenseSplit | 單筆支出的分攤明細 |
| Settlement | 結算後的債務關係（誰付給誰多少） |
| Payment | 一筆記下的付款（誰付給誰多少、什麼幣別、誰記的）。結算＝分攤 − 付款 |

### 9.2 專案統計

2026-11-28 的數字（`grep`／`find` 算出來的；會隨開發改變，這裡只是量級）。

| 項目 | 數量 |
|------|------|
| Java 測試 | 2033 個，143 個測試檔案 |
| JS 單元測試 | 155 個 |
| E2E 測試 | 32 個 spec 檔案；五個 project（Chromium、桌機與手機的 WebKit、Firefox、手機 Chromium）合計 1547 個 |
| REST API 端點（`controller/api`） | 67 個 |
| Web 端點（`controller/web`，含片段） | 87 個 |
| Service 類別 | 44 個（其中 12 個 ViewHelper） |
| Entity 類別 | 13 個 |
| Repository | 13 個 |
| HTML 模板 | 44 個 |
| JS 模組（`src/main/frontend/src/js`） | 61 個，約 7,700 行；建置輸出 8 個檔案 |
| 自訂元素 | 10 個 |
| 外部服務整合 | 5 個（Google Maps、OpenWeatherMap、ExchangeRate-API、Gemini、Supabase Storage） |

### 9.3 參考文件

- [Spring Boot Reference](https://docs.spring.io/spring-boot/reference/)
- [Spring Security OAuth2](https://docs.spring.io/spring-security/reference/servlet/oauth2/index.html)
- [Google Maps Platform](https://developers.google.com/maps/documentation)
