做法：每一項先有測試（缺陷是「先寫會失敗的測試」），改完跑相關測試，一項一個提交。每一節結束跑整套 Java 測試。行號是 2026-12-23 掃描時的位置，改動之後會移動。

本機跑測試：`export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home PATH="/opt/homebrew/opt/openjdk@17/bin:$PATH"`，再 `./mvnw -B test -Dskip.frontend=true -Dspring.profiles.active=test`。

## 0. 規則

- [x] 0.1 `CLAUDE.md`「方法契約」：只寫 `pre`／`post`（需要時 `throws`、`invariant`），不寫 `calls`、`calledBy`；`docs/ai-coding-guidelines.md` 與 `docs/setup-guide.md` 的同一段也改了
  - 結果：三份文件的同一段都改了；範例只剩 `pre`、`post`
- [x] 0.2 刪掉現有的 `calledBy:` 與 `calls:`（158 個檔、587 行，含續行；只剩這兩項的 `@contract` 標頭一併拿掉）。三處寫著原因的改成說明文字留下：`KnownPages`、`ShareViewerFilter`（不是 bean 的原因）、`DemoActivityController#demoWeather`
  - 結果：`src/main/java`、`src/test/java` 裡已經沒有 `calledBy:`、`calls:`；整套 Java 測試通過

## 1. 先修的缺陷

- [x] 1.1 `BaseWebController#loadTrip`（:86）接住所有 `Exception` 回 `null`：資料庫錯誤也顯示成「找不到行程」。只接「找不到」與「沒權限」
  - 結果：只接 `ResourceNotFoundException` 與 `ForbiddenException`；其他例外走錯誤頁（500）。測試 `TodoWebControllerTest#listTodos_tripCannotBeRead`
- [x] 1.2 `TripService:362、369` 從類別裡呼叫自己的 `@Async deleteStorageFilesAsync`（:381）：不經過代理，實際在刪除的交易裡同步執行。搬到另一個 bean（和 5.1 的封面圖一起）
  - 結果：新的 bean `StorageCleanup#removeAfterCommit`：交易提交後才交給 executor 刪檔，回滾就不刪。`TripService#deleteStorageFilesAsync` 拿掉。測試 `StorageCleanupTest`（5 個）、`TripServiceTest#deleteTrip_filesAreRemovedAfterTheCommit`
- [x] 1.3 Google Maps 的錯誤碼對不上：client 丟 `NO_ROUTE`、`NOT_FOUND`（`GoogleMapsClientImpl:303、319、533、601`），`DirectionApiController:192`、`PlaceApiController:317`、`GlobalExceptionHandler:218` 比對的是 `NO_ROUTE_FOUND`、`PLACE_NOT_FOUND`；`DirectionApiControllerTest:355` mock 了一個 client 從來不丟的代碼
  - 結果：client 改丟 `GoogleMapsException.noRoute(…)`／`placeNotFound(…)`（代碼 `NO_ROUTE_FOUND`、`PLACE_NOT_FOUND`，就是 API 文件寫的那兩個）；三個回答的地方改問 `isNotFound()`，不再比對字串。controller 的測試改用同一個 factory，不會再 mock 出 client 不丟的代碼
- [x] 1.4 分攤的尾數：只有均分處理（`ExpenseService:423–535`）；依比例與依份數各自四捨五入，總和可能不等於金額
  - 結果：新的 `domain/expense/SplitCalculator`：四種分法共用一個「依比重分、四捨五入到分、剩下的給第一個比重大於 0 的人」。100 分三份是 33.34／33.33／33.33。測試 `SplitCalculatorTest`（23 個）、`ExpenseServiceTest#createExpense_byShares_addsUp`
- [x] 1.5 自訂分攤驗證兩次、標準不同（`ExpenseService:392` 要完全相等、丟 `BusinessException`；`:580` 容許 0.01、丟 `ValidationException`）
  - 結果：兩個驗證都拿掉，規則只在 `SplitCalculator`：金額要完全相等（不再容許差 0.01）、百分比容許差 0.01（三個人各 33.33）、不能是負數、份數不能全是 0（原本會除以零變 500）。一律丟 `ValidationException`；分攤在存花費之前就算好，不合的話什麼都不會存。**行為改變**：不是均分卻沒給分攤（改分法時），原本會存成沒有人分攤，現在回 400（`SPLITS_REQUIRED`）
- [x] 1.6 `GoogleMapsClientImpl:741` 先比 `EXPENSIVE` 才比 `VERY_EXPENSIVE`，價位 4 不會出現
  - 結果：改成對照表（完整的名稱對數字），不再用 `contains` 依序比。測試 `GoogleMapsClientImplTest#priceLevels`（六種）
- [x] 1.7 `GhostMemberService:305` 合併後只清結算的快取、而且在提交之前；統計的快取沒清（`SettlementService#evictExpenseCaches` 才完整）
  - 結果：改用 `TripMoneyCaches#evict`：結算與三個統計一起清，現在清一次、提交後再清一次。測試 `GhostMemberServicePaymentsTest#merge_forgetsWhatWasKept`、`TripMoneyCachesTest`
- [x] 1.8 `TransportCalculationService#batchRecalculateWithRateLimit`（:403）的呼叫上限只在成功時計數（:540）
  - 結果：`LimitedCalls`：每問一次就算一次，不管有沒有回答。服務掛掉時問 `maxApiCalls` 次就改用估算。測試 `batchRecalculate_failedCallsCount`
- [x] 1.9 `TripService#deleteTrip` 沒有刪個人花費（先確認資料表有沒有 cascade、個人花費和行程的關係）
  - 結果：`personal_expenses.trip_id` 在程式裡只是欄位、沒有關聯，刪行程時原本不會動到。加 `PersonalExpenseRepository#deleteByTripId`，`deleteTrip` 呼叫它。正式資料庫有沒有外鍵 cascade 沒有查（不連正式資料庫）；有的話這一行是多做一次、沒有害處。測試 `PersonalExpenseRepositoryTest`、`TripServiceTest`
- [x] 1.10 `ExchangeRateApiController:145` 負數金額丟 `IllegalArgumentException`，沒有 handler，變成 500（應該是 400）
  - 結果：改丟 `ValidationException("INVALID_AMOUNT")`，由 advice 回 400。測試 `ExchangeRateApiControllerTest#convert_negativeAmount_shouldReturn400`（修之前是 500）
- [x] 1.11 （先複核）`batchCalculateTransport`（:299，重新排序與最短順序會用到）蓋掉手動輸入的飛機與鐵路時間，只有 :403 會保留
  - 結果：複核屬實，而且單筆的 `calculateTransportFromPrevious` 也會（前一站改了，下一站手動輸入的時間被清掉）。三種算法共用 `workOutLeg`，飛機與高鐵手動輸入的時間一律保留。測試 `TransportCalculationServiceTest.ManualDurations`
- [x] 1.12 （先複核）`Thread.sleep(100)` 在 `@Transactional` 的請求裡（`ActivityService:661` 呼叫批次方法），期間佔著資料庫連線
  - 結果：複核屬實（`ActivityService#recalculateAllTransport` 是 `@Transactional`，裡面最多等 5 秒外加每次對 Google 的請求）。改成：讀站點、算（不開交易）、開交易只寫回四個交通欄位（`Activity#takeTransportFrom`，寫到現在存著的那一筆上，期間別人改的其他欄位不會被蓋掉）。等待改成可替換的 `pause`，測試不用真的等
- [x] 1.13 （先複核）Google client 把「沒有路線」「找不到地點」算成失敗（:345、:546），連續五次有效的否定回答會打開斷路器
  - 結果：複核屬實（四個 `catch (GoogleMapsException) { recordFailure(); }`）。改成 `recordAnswer(e)`：「沒有路線」「沒有這個地點」算服務正常。測試 `GoogleMapsClientImplTest#notFoundDoesNotOpenTheBreaker`
- [x] 1.14 行程天數的上限只有 web 檢查（`ActivityWebController:631`），API 的請求只有 `@Min(1)`，`createActivity` 不檢查
  - 結果：`ActivityService#requireDayOfTrip`：建立與移動時檢查 1 ≤ day ≤ 行程天數，不合丟 `ValidationException("INVALID_DAY")`（API 回 400）。web 表單自己的檢查保留（它給的是欄位旁的訊息）
- [x] 1.15 `PersonalExpenseWebController:175、246` 把任何 `ValidationException` 都當成日期錯誤
  - 結果：只有代碼是 `PersonalExpenseService.DATE_OUTSIDE_TRIP` 的才顯示在日期欄；其他的照常往外丟（400 的「沒有做成」頁）。目前 service 在這兩個方法只會丟日期這一種，所以使用者看到的不變；改的是之後加檢查時不會被顯示成日期錯誤
- [x] 1.16 `TripService` 的成員摘要有兩份（:205、:569），清單那一份沒有算暫時成員（先複核兩份是否該相同）
  - 結果：查過：不是缺陷。清單的卡片只列有帳號的人，行程裡才列只有名字的成員（`getTrip` 的 `memberCount` 也只算有帳號的）。兩處的對應收成 `summaryOf(member, user)`，差別寫在註解裡
- [x] 1.17 （做 1.4 時發現）不是均分的花費只改金額、沒給分攤時，原本的分攤不動，加起來不等於新金額
  - 結果：`SplitCalculator#rescale`：每個人照原本的比例分新的金額。測試 `ExpenseServiceTest#update_custom_newAmountOnly`、`SplitCalculatorTest.Rescaled`
- [x] 1.18 （做 1.14 時發現）刪掉一站、把一站移到另一天之後，原本排在它後面那一站的交通沒有重算；移到另一天時沿用舊的順序號，會和那一天的站點撞號；「下一站」是用順序號 +1 找的，刪過站點之後號碼不連續就找不到
  - 結果：`refreshStopAfter`（找順序號比它大的第一站）取代 `updateNextActivityTransport`；刪除與移動都會呼叫。移到另一天時排到那一天的最後。建立時原本也會找「下一站」，但新站一定排最後，那次查詢拿掉。測試 `ActivityServiceTest`：`updateActivity_movedToAnotherDay`、`_sameDay`、`_placeChanged_stopAfter`、`deleteActivity_stopAfter`
- [x] 1.19 （做 2.3 時發現）`FileValidationUtils` 的 JPEG 只認 `FF D8 FF E0／E1／E8` 三種開頭，其他合法的 JPEG（相機直出的 `DB`、Adobe 的 `EE`、帶 ICC 的 `E2`）上傳封面或文件時會被當成「內容與格式不符」拒收
  - 結果：簽名改成 `FF D8 FF`。測試 `FileValidationUtilsTest#jpegOfAnyKind`（修之前 7 種裡 4 種失敗）

## 2. 測試支援

- [x] 2.1 共用的測試資料：`User`、`UserPrincipal`、`TripResponse`（`User.builder()` 72 處、`new UserPrincipal(` 58 處、`"test@example.com"` 73 處）
  - 結果：`testsupport/TestUsers`（`user(id, name)`、`principal(user)`）。只換了寫法完全一樣、而且那個檔不檢查 email／providerId 的 17 處；其餘的各有不同的欄位（頭像、email、沒有 id），測試本身在驗這些欄位，留著。`TripResponse` 每個測試組的成員都不同，沒有抽
- [x] 2.2 web 測試的輔助方法：`oidcLogin()`（10 個檔）、`body(...)`（15）、`htmx(...)`（6）、`sheetDoneMessage(...)`（5）、`base()`（4）、`asViewer()`（3）；舊腳本名稱的檢查收進 `LayoutAssertions`
  - 結果：`WebTestSupport.body(...)`、`sheetDoneMessage(...)`：14 個檔的私有版本刪掉，另 9 處行內的寫法改用它。`oidcLogin()`、`htmx()`、`base()`、`asViewer()` 沒有抽：各檔的版本不一樣（有的帶 CSRF、有的不帶；網址與成員各自不同），而且都綁著那個測試自己的資料，抽出去要多傳參數、不會比較短。不再用的函式庫（anime.js、flatpickr、Lottie、Chart.js、canvas）改由 `LayoutAssertions#usesNoRetiredLibrary` 檢查，每一頁的版面檢查都會帶到
- [x] 2.3 補沒有測試的分支：`TripService` 的封面圖三個方法與 `getUserTrips`、`FileValidationUtils`（副檔名與內容不符、WebP、太短的檔）、`ParticipantResolver`（暫時成員、不認識的人）
  - 結果：`FileValidationUtilsTest`（13，找到 1.19）、`ParticipantResolverTest`（4）、`TripServiceTest.UserTrips`（2）、`UpdateCover`（2）。封面圖的三個方法直接搬進新的 `CoverImageService` 並在那裡測（`CoverImageServiceTest` 18 個），見 5.1
- [x] 2.4 `ShareLinkIntegrationTest:46`、`OfflineReadingIntegrationTest:80` 說「H2 建不出 activities」而略過三個頁面：這個限制在 Spring Boot 升級時修掉了，補上那三頁
  - 結果：限制確實已經不在（`NON_KEYWORDS=DAY`）。`OfflineReadingIntegrationTest#pages` 補上總覽、路線、花費、文件；`ShareLinkIntegrationTest#reader_readsThePagesWithStops` 補上總覽、路線、文件（看得到、有提示、沒有新增的入口）
- [x] 2.5 `TestSecurityConfig` 重寫了一份授權規則（而且對 `/api/weather/**` 忽略 CSRF，正式的沒有）：改成用正式的 `SecurityConfig`
  - 結果：`TestSecurityConfig` 改成 `@Import(SecurityConfig.class)`。換上去之後 22 個「沒登入回 403」的測試失敗：正式的規則是轉到 `/login`（302），那 22 個測試原本驗的是測試自己那份規則。已改成斷言轉到 `/login`。前端的 `fetch` 都有處理 `response.redirected`，正式的行為沒有改

## 3. 一條規則只寫一次

- [x] 3.1 換算成行程貨幣：`SettlementService:430–475`、`StatisticsCacheDelegate:185–205`、`PersonalExpenseService:561` 三份，失敗時都悄悄用原金額。收成一個物件，失敗是明確的結果；`StatisticsCacheDelegate:138–180` 為了帶換算後的金額而造出游離的 entity，改成值物件
  - 結果：`service/TripCurrency`（一個答案用一個）：同幣別照原金額、有固定匯率用固定的、否則用今天的；拿不到匯率時照原金額算，並記下是哪一對幣別。結算、統計、個人花費都用它。統計原本為了帶換算後的金額而複製 entity，改成 `ExpenseAggregator` 透過 `domain/statistics/Amounts` 問金額（原本的方法簽章保留）。個人花費「存匯率」改用既有的 `ExchangeRateService#rateToFix`。**行為改變**：拿不到匯率時算出來的結算與統計不再放進快取（原本會把錯的數字留到快取過期）。`StatisticsCacheDelegate` 改名 `StatisticsCalculator`，快取由 `StatisticsService` 經 `TripMoneyCaches` 做（6.5 的一半）。個人花費用今天匯率換算時，原本是「匯率四捨五入到 6 位再乘」，現在和結算一樣（`CurrencyConverter.convert`），可能差到小數第二位
- [x] 3.2 `SplitCalculator`：四種分法各一個實作，尾數與驗證各一處（含 1.4、1.5）；`ExpenseForm` 的份數算術（:208、:325）也用它
  - 結果：`domain/expense/SplitCalculator`（1.4、1.5、1.17 時建立）。表單與 service 問同一條規則：`SplitCalculator.addUpTo`、`makeUpTheWhole`；`ExpenseForm` 自己的容許誤差常數刪掉。四種分法沒有拆成四個類別：它們共用 `inProportion`，各自只差「權重怎麼來」一行，拆開反而要多四個檔
- [x] 3.3 交通：三個方法（:86、:299、:403）共用一個「算一段」的函式與一個計數物件；「清掉並標成不適用」的四行收成一個方法；速度放進 `TransportMode`（`TransportCalculationService:50` 與 `MockGoogleMapsClient:40` 的大眾運輸是 25 對 30）
  - 結果：`workOutLeg`（一條規則）＋`forEachLeg`＋`LimitedCalls`；8 個計數器換成 `EnumMap<Leg, Integer>`；`batchRecalculateWithRateLimit` 166 行 → 40 行、整個檔 700 → 480 行。速度在 `TransportMode#usualSpeedKmh`（mock 的大眾運輸 30 → 25，和估算一致）；`toGoogleMapsMode` 搬回 `GoogleMapsClientImpl`。過了上限改用估算時，警告也照距離與方式判斷（原本一律是「估算」）。**行為改變**：單筆重算遇到沒有地點的站點，原本原封不動、現在和整批一樣清掉
- [x] 3.4 `CircuitBreaker` 一個類別（`GoogleMapsClientImpl:814`、`GeminiClientImpl:287`、`ExchangeRateApiClient:234` 各一份）；client 重複的三段 catch 收成一個包裝
  - 結果：`service/external/CircuitBreaker`（`allows`／`succeeded`／`failed`，時鐘可以換，5 個測試）取代三份 `AtomicInteger`＋`AtomicLong`；每個 client 的「三個 catch」收成一個 `asked(what, call)`（Google ×4、匯率 ×2、Gemini ×2）。**行為改變**：冷卻過後的試探請求如果又失敗，斷路器會重新開一整段冷卻——原本 `compareAndSet(0, now)` 不會更新開啟時間，冷卻過後每個請求都放行，等於斷路器只擋第一段。log 訊息的字樣跟著統一（`HTTP error (get directions)`、`Failed to …`），丟出去的例外種類與訊息不變
- [x] 3.5 清快取一個類別（`SettlementService`、`GhostMemberService`、`PaymentBackfill` 各寫一次，快取名稱是字串）
  - 結果：`service/TripMoneyCaches`（清、讀、存結算）取代三份；`SettlementService` 不再依賴 `StatisticsService` 與 `CacheManager`，`ExpenseService` 不再依賴 `SettlementService`；`StatisticsService#evictCaches` 沒人用了、刪掉。快取名稱收進 `config/CacheNames`（`PermissionChecker` 在 domain，留著自己的常數）
- [x] 3.6 權限：`PermissionChecker` 加 `requireView`／`requireEdit`／`requireOwner`，取代 service 裡 63 個 `if (!permissionChecker…)`；訊息統一；`BaseWebController#canEdit` 改用 `Role#canEdit` 與 `TripResponse.currentUserRole`
  - 結果：`PermissionChecker#requireView／requireEdit／requireMember／requireInvite／requireOwner(tripId, userId, 做什麼)` 取代 service 裡 62 處 `if (!permissionChecker…) throw`；`TripEventsController` 那一處回 404、不是拒絕，照舊。訊息從 30 多種（中英夾雜、「您／你」「建立者／擁有者」混用）收成五句，用「你」「建立者」（成員頁上這個角色就叫建立者）；另外五句不是這個模式的拒絕訊息也改成同一個口吻。**行為改變**：API 的 403 回應裡的 `message` 字樣變了（`errorCode` 仍是 `ACCESS_DENIED`）；網頁的 403 頁不顯示這個訊息，不受影響。測試：mock 的 `PermissionChecker` 用 `TestPermissions.enforce(…)` 讓 `require…` 照樣問 `canView` 等（14 個測試類別各一行）。`BaseWebController#canEdit` 改問 `Role#canEdit`
- [x] 3.7 外部服務的例外：共同的父類別加原因的 enum，controller 不再比對字串（1.3 的結構性修法）；controller 不直接接 `GoogleMapsException`、`StorageException`
  - 結果：`service/external/ExternalServiceException`（`reason()`：NOT_FOUND／REFUSED／BUSY／UNAVAILABLE／FAILED，＋各家自己的 `errorCode`），Google Maps、匯率、天氣、儲存、Gemini 五個例外都繼承它；哪個 code 是哪種原因寫在各自的類別裡一次。`GlobalExceptionHandler` 的兩個 handler（Google、匯率）換成一個 `handleExternalService`：404／400／429／503／502。**行為改變**：(1) 失敗類（502／503／429）不再把例外訊息原樣回給呼叫端——原本 Google 的訊息含上游的錯誤字串；(2) Google 被上游限流從 502 變 429；(3) 天氣、儲存的例外原本落到 500，現在照原因回（座標不被接受 → 400 `INVALID_LOCATION`）；(4) 訊息改成中文。`DocumentWebController` 的兩個 `catch (StorageException)` 留著：它們各有自己的處理（欄位旁顯示錯誤、改走預覽網址），不是重複
- [x] 3.8 429：`PlaceApi`×2、`DirectionApi`×1、`ExchangeRateApi`×4、`WeatherApi`×2 手寫的回應改丟 `RateLimitedException`；代碼統一（現在有 `RATE_LIMIT_EXCEEDED` 與 `RATE_LIMITED` 兩個）
  - 結果：`RateLimitService#require(key, 每分鐘幾次)` 丟 `RateLimitedException`，9 處手寫的 429（Place ×2、Direction ×1、匯率 ×4、天氣 ×2）與 `ChatService` 的一處都改用它；`RateLimitConfig` 的 filter 用同一個 code。**行為改變**：`errorCode` 統一為 `RATE_LIMITED`（原本這 9 處與 filter 是 `RATE_LIMIT_EXCEEDED`；前端沒有讀這個值），訊息改中文。**順手修的缺陷**：匯率的 `/latest`、`/convert`、`/currencies` 原本共用一個全站的桶（key 是 `exchange-rates`，沒有帶使用者），一個人打滿 30 次所有人都被擋；改成每人一個。**沒改、要使用者知道的**：`WeatherApiController` 用 `X-Forwarded-For` 的第一段當 key，那一段是呼叫端自己可以填的，換個值就繞過限流
- [x] 3.9 日期文字：日期格式在約七個 ViewHelper 各定義一次、星期四個，收成一個類別
  - 結果：`util/DateText`（`day`「04/10」、`fullDay`「2026/04/10」、`time`「09:05」、`weekday`「週五」、`weekdayCharacter`、`dayAndWeekday`），放在 `MoneyFormat` 旁邊。8 個 ViewHelper 與 `TrendResponse` 的 14 個 `DateTimeFormatter` 常數、4 份 `weekday()`、3 個 `WEEKDAYS` 都刪掉。星期原本有兩種算法（自己查表、`getDisplayName(SHORT, Locale.TAIWAN)`），現在只有查表那一種，不靠 JDK 的語系資料
- [x] 3.10 小的重複：`blankToNull` 6 份、demo controller 重新宣告的 `isHtmx` 2 份、`InviteController:158` 與 `ShareController:100` 的 token 檢查、`PersonalExpenseService` 的回應組裝 3 份、`ExpenseService` 的回應組裝 2 份（:618、:663）、`ExpenseViewHelper` 與 `PersonalExpenseViewHelper` 的依日分組
  - 結果：`util/Text.blankToNull`（6 份 → 1）；demo controller 改用 `BaseWebController.isHtmx`（刪 2 份）；`controller/web/LinkToken.looksValid`（邀請與分享連結的 token 檢查，刪 2 份 pattern＋長度）；`PersonalExpenseService#itemOf`（手動紀錄的回應組裝 3 份 → 1）；`ExpenseService#responseOf`（單筆與整批共用，2 份 → 1）；`service/DayGroups`（花費與個人花費的「依日分組、沒有日期放最後」，連同日期標題 `heading`）。新類別各有測試

## 4. HTTP 層

- [x] 4.1 三份一樣的 `requireEdit`（`Activity:595`、`Expense:378`、`Todo:320`）與 `tripBase` 搬進基底類別
  - 結果：三份 `requireEdit` 與三份 `tripBase` 刪掉：`BaseWebController#openTripToEdit`、`BaseWebController.tripBase`、`OpenTrip#base()`
- [x] 4.2 `openTrip(tripId, principal)`：回傳帶著使用者、行程、角色的物件，開不了就丟專用的例外，`WebExceptionHandler` 用現有的轉向與訊息回答（htmx 的 `HX-Redirect` 要保留）。57 個 handler 改用它；分享連結的訪客與 demo controller 要照顧到
  - 結果：`BaseWebController#openTrip(tripId, principal)` 回 `OpenTrip(user, trip)`（`base()`、`me()`、`canEdit()`、`isOwner()`）；`signedIn(principal)` 給只要使用者的 handler。沒登入丟 `SignInNeededException`、開不了行程丟 `TripUnavailableException`，`WebExceptionHandler` 回答（轉登入頁；回行程列表並顯示 `TRIP_NOT_FOUND`，htmx 請求用 `HX-Redirect`）。53 個 handler 的 8～9 行開頭換成 3 行，另外 14 個換成 1 行；`loadTrip` 不再回 null，`tripNotFound()` 刪掉；轉向的寫法搬到 `Redirects.withFlash`，controller 與 handler 共用。分享連結的訪客走同一條路（`ShareViewerPrincipal` 是 `UserPrincipal`）；demo controller 有自己的基底類別，沒有動。原本 24 個用 `getTrip → null` 的測試不用改，對外的回答一樣。`InviteController` 那一處沒登入要顯示「沒有帳號」，留著
- [x] 4.3 「不能編輯」統一成一種回答（現在是 403 頁、帶訊息轉向、不帶訊息轉向三種）
  - 結果：統一成「轉回那一區的頁面並說明原因」（`SentBackException(page, reason)`，`WebExceptionHandler` 回答）——E2E 驗的就是這種（行程設定、文件上傳）。**行為改變**：路線、花費、待辦的新增／編輯表單，檢視者原本看到 403 頁，現在回到清單並顯示「你在這個行程只能檢視，不能修改。」；成員頁看別人的細節原本不帶訊息轉回，現在帶「只有行程的建立者可以調整成員。」。service 自己拒絕的（檢視者直接送出寫入請求——畫面上沒有這個入口）仍是 403 頁。用詞：成員頁上這個角色叫「建立者」，訊息一律用它（3.6 時一度寫成「擁有者」，已改回）
- [x] 4.4 基底類別加「存好了」與「抽屜或整頁」；五個 controller 的 `saved`／`changed`／`form`（6–8 個參數）改用它們
  - 結果：基底類別兩個方法：`openSheet(…).over(頁面, request, 填頁面)`（htmx 回片段、其餘回抽屜開著的整頁；16 處的 4 行變 1 行）、`closeSheet(response, 訊息, 目標, 片段)`（三個標頭只寫在這裡；7 處）。`sheetDone` 併進 `closeSheet`。各 controller 的 `saved`／`form` 留著但變短；參數仍是 5～8 個——`request`、`response`、`model` 是 Spring 交給 handler 的，再包一層型別並沒有少知道什麼，所以沒包
- [x] 4.5 欄位錯誤轉成 `xxxError` 的迴圈（`Activity:641`、`Expense:436`、`Personal:387`、`Todo#addFieldErrors`）收成一個
  - 結果：`controller/web/FieldErrors`：`put(binding, model, 這個錯誤要說什麼)` 與 `say(error, 讀不懂時的固定句)`；四個 controller 只剩「哪一欄說哪一句」。待辦的負責人訊息的 model 名稱從 `assigneeError` 改成跟其他欄位一樣的 `assigneeIdError`（模板一處）；待辦的預設句子「請重新輸入」統一成「請重新填」
- [x] 4.6 流程搬進 service：封面圖的上傳、更新、刪舊檔（`TripController:200–217、322–342`）；找或建地點再建站點（`Activity:192、300`）；`PlaceApi`／`DirectionApi` 裡的快取與直接呼叫 client；`DocumentApi:186–188` 自己組儲存路徑
  - 結果：三段流程搬進 service：(1) `StopService#add`／`change`——找或建地點、再存站點，在同一個交易裡、先檢查能不能編輯（原本 controller 先建地點，被拒絕時留下沒人用的地點）；「表單說的還是不是原來那個地點」也在這裡。(2) `MapLookupService`——地點搜尋、地點細節、路線的快取與對 Google 的呼叫；兩個 API controller 不再碰 `CacheManager` 與 `GoogleMapsClient`。(3) `DocumentService#getPreview`——儲存路徑只在 service 組（`storagePathOf`），API controller 不再拿 `StorageClient`；預覽原本沒有任何測試，補了 service 4 個、API 2 個。封面圖先前已在 `CoverImageService`
- [x] 4.7 `getActivity`／`getExpense` 的簽章加 `tripId`（controller 的 `stopOf`／`expenseOf` 就不用了）；UUID 參數的順序統一成（行程、對象、使用者）
  - 結果：`ActivityService#getActivity`、`ExpenseService#getExpense` 改成 `(tripId, id, userId)`：不是這個行程的一律 `ResourceNotFoundException`（先於權限檢查），controller 的 `stopOf`／`expenseOf` 刪掉。參數順序統一成（行程、物件、使用者）：`DocumentService#getDocumentsByActivity`、`PersonalExpenseService` 的七個方法。呼叫點 118 處用解析參數的腳本改寫（清單留在腳本的 log），沒有靠手改。`updateActivity`／`deleteActivity`／`updateExpense`／`deleteExpense` 沒有加 `tripId`：API 的路徑是 `/api/activities/{id}`、`/api/expenses/{id}`，本來就沒有行程
- [x] 4.8 刪掉和 advice 重複的 catch：`PlaceApi:131、195`、`DirectionApi:127` 與兩個 `handleGoogleMapsException`
  - 結果：和 3.7 一起做了：三個 `catch (GoogleMapsException)` 與兩個 controller 自己的 `handleGoogleMapsException` 都刪掉，由 `GlobalExceptionHandler#handleExternalService` 回覆
- [x] 4.9 「這一區可以沒有」的 catch 三種做法收成一個輔助方法（要留 stack trace）：`Expense:366`、`Settlement:158`、`Personal:411`、`TripOverviewModel:105`、`Activity:550`、`DemoActivity:127`、`Member:485、491`
  - 結果：`controller/web/PagePart.orNull(這一塊叫什麼, 怎麼取)`：失敗時記下例外（含 stack trace）回 null，頁面照常顯示；`ForbiddenException` 與 `ResourceNotFoundException` 不吞（那是整頁的答案）。8 處改用它。**行為改變**：行程總覽與成員抽屜的某一塊被拒絕或行程不見時，原本吞掉、現在整頁回 403／404；天氣與總覽的失敗原本只記訊息、現在帶 stack trace；結算與個人花費載入失敗的 log 從 ERROR 變 WARN
- [x] 4.10 `PersonalExpenseApi` 的更新與刪除（:145、:175）忽略路徑上的 `tripId`
  - 結果：`PersonalExpenseService#updatePersonalExpense`／`deletePersonalExpense` 收 `tripId`：路徑裡的行程不是這筆花費的行程時回 404、什麼都不改（原本照做）。**行為改變**：`PUT`／`DELETE /api/trips/{tripId}/personal-expenses/{id}` 的 `tripId` 寫錯時從成功變成 404

## 5. 拆類別、刪掉沒人用的程式

- [x] 5.1 `TripService`：`TripDeletion`（八個只給刪除用的 repository）、`CoverImageService`（:628–767，含 1.2）
  - 結果：`TripDeletion#erase(trip)`：十二個 repository 與檔案清理搬過去，`TripService` 少了 11 個只給刪除用的欄位（556 → 約 500 行）；順序與「檔案在 commit 之後才刪」由 `TripDeletionTest` 驗。`CoverImageService` 先前已拆
- [x] 5.2 `ExpenseService`：拿掉沒用到的 `userRepository` 與沒人呼叫的 `validateSplitUserIds(List, UUID)`（:544）；`updateExpense` 三次「刪分攤、造一個假的建立請求、重建」收成一個方法
  - 結果：`userRepository` 拿掉（測試裡 14 個餵它的 stub 一起刪）。另外兩項在第 2 節做結算與分攤時已經收掉：`validateSplitUserIds(List, UUID)` 不存在了，`updateExpense` 的重建是 `sharesToReplaceWith`／`replaceSplits`／`rescaleSplits`
- [x] 5.3 `ChatService`：組行程資料的那一半（:312–608）搬到 `TripContextBuilder`
  - 結果：`TripContextBuilder`（寫給助手看的行程資料：進度、每一站、今天的空檔）從 `ChatService` 拆出，`ChatService` 594 → 約 290 行，只剩問答、頻率限制與 demo 的次數。`sanitizeField` 在 `GhostMemberService` 有一份一模一樣的（註解寫著「跟 ChatService 的一樣」），兩份收成 `Text.oneLine`。測試跟著搬：`TripContextBuilderTest`、`TextTest`
- [x] 5.4 `DocumentService`：回應的組裝與簽名網址（:80–97、:516）各自一個類別；`buildDocumentResponses(docs, includeSignedUrls)` 的旗標拿掉
  - 結果：查了才發現「文件清單附簽名網址」在正式程式裡沒有人走：`getDocumentsByTrip(…, includeSignedUrls)` 的每個呼叫者都傳 `false`，Caffeine 快取只有被清、沒有被填。所以不是拆成兩個類別，而是刪掉：旗標、三個參數的多載、`signedUrlCache` 與 `@PostConstruct`、四個只測這條路的測試。回應的組裝拆成 `DocumentResponses`（`DocumentService` 少三個 repository，589 → 約 470 行）。儲存路徑的規則放到 `Document#storagePath()`，`DocumentService` 與 `TripDeletion` 共用。**留著沒動**：`DocumentResponse.signedUrl` 欄位（現在永遠是 null，但它在 API 的輸出裡）
- [x] 5.5 `GoogleMapsClientImpl`（840 行）依 API 家族分開
  - 結果：`GoogleMapsClientImpl`（814 行）分成四個：`GoogleRoutes`（兩點之間，Routes API 與舊的 Distance Matrix）、`GooglePlaces`（搜尋與細節）、`GoogleMapsCalls`（金鑰、連線、兩邊共用的一個斷路器、錯誤的轉換），`GoogleMapsClientImpl` 剩 76 行，只把介面的四個方法交給前兩者。三處重複的標頭收成 `calls.headers(fieldMask)`。行為沒有改，原有的 `GoogleMapsClientImplTest` 沒有動、全過
- [x] 5.6 沒人呼叫的：`TransportCalculationService#recalculateForActivityAndNext`（:581）、`ActivityService#recalculateAllTransportAsync`（:682）、`Place#distanceTo`、`Expense`／`PersonalExpense#getAmountInBaseCurrency`；`e2e` fixtures 13 個沒人用的 export
  - 結果：刪掉：`Place#distanceTo`、`Expense`／`PersonalExpense#getAmountInBaseCurrency`（只有測試在叫；換算一律走 `atFixedRate`）、`ForbiddenException()` 與 `ForbiddenException(resourceType, action)`（只有測試在用，而且會把英文訊息送到使用者面前；測試改用一個參數的），連同只測它們的 11 個測試。`recalculateForActivityAndNext`、`recalculateAllTransportAsync` 在第 2 節就已經不在了。E2E fixtures 刪了 17 個沒人匯入的 export（`test-data.ts` 250 → 31 行，`auth-helper.ts` 少 92 行，`setupAuthenticatedTrip`）；`tsc --noEmit` 過
- [x] 5.7 （先確認沒有外部使用者）前端沒有用到的 API：directions、exchange-rates、weather、statistics、auth——只列出來，不刪
  - 結果：只列出、沒有刪（可能有頁面以外的呼叫者，要你決定）。模板、前端 JS、E2E 都沒有呼叫的：整個家族——`GET /api/directions`、`/api/exchange-rates`（4 個）、`/api/weather`（2 個）、`/api/trips/{id}/statistics/*`（3 個）、`/api/auth/me` 與 `/api/auth/logout`；單一端點——`PUT`／`DELETE /api/activities/{id}`、`POST …/activities/apply-optimization`、`PUT`／`DELETE /api/expenses/{id}`、`GET …/documents/{id}/download`、`GET …/todos/stats`、`DELETE …/members/me`、`GET …/personal-expenses/summary`。只有 E2E 拿來準備資料的：`PersonalExpenseApiController` 其餘 5 個、`GhostMemberApiController` 的 3 個、`…/invites` 的 2 個

## 6. 套件

- [x] 6.1 `service/` 的 `*ViewHelper`、`CategoryLook`、`RouteText` → `view/`
  - 結果：12 個 `*ViewHelper`、`CategoryLook`、`RouteText`，加上只有它們在用的 `DayGroups` → `com.wego.view`（測試跟著搬）。搬完之後 `view` 不 import `service`、`repository`
- [x] 6.2 `TripEventHub`、`TripListener`、`TripChanged`、`TripArea` → `events/`
  - 結果：四個類別 → `com.wego.events`（`TripEventHubTest` 跟著搬；`Announced` 是 service 測試的幫手，留在原處）
- [x] 6.3 `DemoDataProvider` → `demo/`；`PaymentBackfill` → `migration/`
  - 結果：`com.wego.demo.DemoDataProvider`、`com.wego.migration.PaymentBackfill`（測試跟著搬）
- [x] 6.4 `config/` 的 `RateLimitConfig` 裡的 filter 與 `DemoWriteFilter`、`exception/WebExceptionHandler` 與 `controller/web/ErrorPage` 放到 web 層同一處
  - 結果：跟計劃寫的不完全一樣：兩個例外處理器搬到各自的 controller 旁邊（`controller/web/WebExceptionHandler` 與 `ErrorPage` 同一處、`controller/api/ApiExceptionHandler`），`exception/` 只剩例外、不再 import `controller` 與 `dto`。Filter 放到 `security/`，跟已經在那裡的 `ShareViewerFilter` 同一處：`DemoWriteFilter` 搬過去，`RateLimitConfig` 裡的匿名 filter 拆成有名字的 `ApiRateLimitFilter`（`RateLimitConfig` 207 → 62 行，只剩註冊）。`config/` 只剩設定
- [x] 6.5 改名：`GlobalExceptionHandler` → `ApiExceptionHandler`；`StatisticsCacheDelegate` → `StatisticsCalculator`
  - 結果：`GlobalExceptionHandler` → `ApiExceptionHandler`（連同測試與註解裡的名字）；`StatisticsCalculator` 先前已改。文件：`CONTRIB.md`、`RUNBOOK.md`、`software-design-document.md`、`quality-review-report.md` 改了；`docs/archive/` 與其他 `openspec/changes/*` 是當時的紀錄，沒有改
- [x] 6.6 `ParticipantInfo` 搬到 `domain`（`ExpenseAggregator` 現在 import `service`）
  - 結果：`ParticipantResolver.ParticipantInfo` → 獨立的 `com.wego.domain.trip.ParticipantInfo`；`domain` 不再 import `service`
- [x] 6.7 一個檢查套件依賴方向的測試
  - 結果：`ArchitectureTest`（ArchUnit 1.5.1，test scope；用 core 而不是 JUnit 引擎的整合，免得綁 JUnit 版本）：十二條規則全過，含「頂層套件沒有循環」。故意加一條不成立的規則確認過它會失敗（628 行違規訊息），再改回來
- [x] 6.8 文件：`docs/software-design-document.md` 2.3 節（列著不存在的 `dto/mapper/`、`enum/`、`AuthController`）、`CLAUDE.md` 與 `docs/CONTRIB.md` 裡提到的類別位置
  - 結果：SDD 2.3 重寫成「套件＋職責＋誰能依賴誰」，不再列每個檔案（原本列著不存在的 `dto/mapper/`、`enum/`、`AuthController`）；`CONTRIB.md` 的專案結構與核心服務表、`CLAUDE.md` 的分層表（加 View 一列與 `ArchitectureTest`）

## 7. 前端、模板、E2E

- [x] 7.1 頁面自己送寫入的共用函式（`route.js:127–153`、`documents.js:94–136`：CSRF、`tabHeaders()`、`HX-Request`、`ownWrite()`、轉去登入、狀態訊息）
  - 結果：`lib/page-write.js`：`writeHeaders()`（`HX-Request`、CSRF、分頁名稱）與 `postForm(url, body)`（算成自己的寫入、沒回應與非 2xx 的通知、被轉去登入）。路線頁的 `sendOrder` 從 27 行變 4 行；上傳要進度所以仍用 XHR，只共用 `writeHeaders()` 與狀態訊息
- [x] 7.2 `messageForStatus` 從 `htmx-setup.js` 搬到 `lib/`；網路錯誤的文字一份（`route.js:37`、`htmx-setup.js:35`）
  - 結果：`lib/request-messages.js`：`messageForStatus` 與 `NETWORK_ERROR` 各一份（`htmx-setup.js`、路線頁、文件頁共用），加 `test/request-messages.test.js`。頁面腳本不再 import `htmx-setup.js`
- [x] 7.3 `pages/assistant.js`（`setupAssistant` 253 行）分成回覆解析、訊息的 DOM、傳輸、控制
  - 結果：`pages/assistant.js` 563 → 209 行（只剩控制）；`lib/assistant-reply.js`（回覆解析，純函式，原有 14 個單元測試改指這裡）、`lib/assistant-messages.js`（訊息的 DOM）、`lib/assistant-transport.js`（`assistantAt(endpoint)`：串流、退回一次回覆、逾時）
- [x] 7.4 小的重複：送出鈕的尋找（3 份）、有按修飾鍵的點擊（3 份）、`FOCUSABLE`（`live.js:62` 與 `focus.js:23` 已經不同）、沒用到的 `/* global WeGo */`
  - 結果：`lib/click.js` 的 `isPlainClick`（導覽、抽屜連結、路線頁的日期分頁）；`submitButtonOf(form, submitter)` 在 `lib/button-state.js`（htmx、一般表單、上傳共用；`dev-ui.entry.js` 是另一個打包檔，依「進入點只匯入沒有狀態的模組」留著自己那一行）；`FOCUSABLE` 只留 `lib/focus.js` 那一份（不含隱藏欄位），`live.js` 改用它；兩個沒用到的 `/* global WeGo */` 刪掉
- [x] 7.5 模板：抽屜表單的「取消＋儲存」（8 個表單）收進 `fragments/ui/sheet`；幣別選單（`expense/fragments.html:299`、`personal-fragments.html:147`）；暫時成員的頭像（5 處手寫）加進 `card :: avatar`
  - 結果：`sheet :: actions`（八個表單的「取消＋送出」改成一行；路線「最短順序」那一列結構不同，沒有動）；`amount :: currency(id, codes, chosen)` 取代兩份幣別選單，樣式從 `expense.css` 的 `.exp-currency` 搬到 `amount.css` 的 `.ui-amount__currency`；`card :: beside-name(name, tone, size, ghost)` 取代五處手寫的頭像（沒有加進 `avatar`：它有固定的三個參數與 `title`，八個呼叫處都要改）。手寫的那幾份遇到空的名字會丟例外，片段會顯示「?」。輸出的 HTML 只差 class 的順序與幣別選單的 class 名稱；487 個頁面測試過
- [x] 7.6 E2E：`expectOpen`、`expectClosed`、`markDocument`、`isSameDocument`（各 6 個 spec）、`path()`（9 個、兩種意思）、等 `data-app-js` 的那一行（80 次）收進 fixtures；`apiPost`／`apiPut` 合一
  - 結果：新的 `e2e/fixtures/page.ts`：`appReady`、`routeSheet`、`expectOpen`、`expectClosed`、`markDocument`、`isSameDocument`、`path`（不含查詢字串）、`pathAndQuery`（含）。29 個 spec 改用它：等 `data-app-js` 的 109 處都是 `appReady(page)`；原本叫 `path` 但其實帶查詢字串的三個 spec（花費、文件、個人花費）改叫 `pathAndQuery`。`member`、`profile`、`trip` 的 `expectOpen`／`sheet` 看的是對話框本身，意思不同，留在各自的 spec。`apiPost`／`apiPut` 共用一個 `apiSend`。`tsc` 無錯誤

## 8. 收尾

- [x] 8.1 整套 Java 測試、JS 單元測試（`npm test`）、`npm run build` 後輸出一起提交
  - 結果：Java 整套 2264 個測試通過（含 `ArchitectureTest` 12 條）；`npm test` 169 個通過；`npm run build` 之後輸出與已提交的相同
- [x] 8.2 E2E（Chromium）
  - 結果：Chromium：398 通過、0 失敗、5 跳過（`dark-mode.spec.ts` 四個是「外觀選擇目前不提供」本來就跳過；`visual-baseline` 要 `VISUAL_BASELINE=1`）。伺服器是另外用 `-Dskip.frontend=true` 啟動的：Playwright 自己啟動時 Maven 的前端外掛在 `src/main/frontend/node/` 找不到 npm（本機環境的問題，與這次改動無關，沒有處理）。mobile-chrome、WebKit、Firefox 沒有跑
- [x] 8.3 這份清單每一項寫上結果；沒做的寫明原因
  - 結果：每一項都有結果。沒做的：5.7 只列出沒有呼叫者的 API 端點，沒有刪（要不要留是產品的決定）；6.4 做法與原本寫的不同（例外處理放在各自的 controller 旁邊、filter 放 `security/`）；E2E 只跑 Chromium；沒有連正式資料庫確認任何事
