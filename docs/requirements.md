# Перевірка вимог

Матриця «вимога → перевірка» для функціональних (ФВ-01…16) і нефункціональних (НФВ-01…08) вимог
з розділу 1 пояснювальної записки (таблиці 1.2, 1.3).

Стан на 03.12.2026, коміт кроку 20 плану (після тегу `v0.3`).

- **Автоматичні тести** — JUnit 5, `mvnw verify`: 547 тестів (common 116, server 360, client 71), усі проходять.
  Посилання мають вигляд `Клас.метод`; модуль видно з назви класу (див. `*/src/test/java`).
- **Жива перевірка** — справжній `ClientApp` проти справжнього сервера в окремому процесі: скрипт натискає
  клавіші й кнопки у вікнах JavaFX, перевіряє стан і робить знімки вікон. Кроки 14–20 плану,
  Windows 11, Java 21.0.4, Intel Core i5-10300H, 16 ГБ.

## Функціональні вимоги

| Вимога | Як виконано | Автоматичні тести | Жива перевірка | Результат |
|---|---|---|---|---|
| ФВ-01 Автентифікація | Вікно входу (адреса, логін, пароль); сервер приймає команди лише після входу; 5 невдалих спроб закривають з'єднання | `ShellServerTest.loginWithCorrectPassword`, `.wrongPasswordOrUnknownUserIsRejected`, `.requestsBeforeLoginAreRefused`, `.tooManyFailedLoginsCloseConnection`; `ConnectionTest.connectThenLoginGoesThroughAllStates`, `.commandsBeforeLoginAreNotSent`; `UserAccountsTest.addedUserCanLogIn` | Крок 14: вхід, хибний пароль, недоступний сервер | Виконано |
| ФВ-02 Перегляд каталогу | Дві панелі: ім'я, розширення, розмір, дата; приховані — за налаштуванням (Ctrl+H) | `FileSystemServiceTest.listsDirectoriesFirstThenFilesAlphabetically`, `FsObjectCreatorTest.hiddenAttributeIsReadOnWindows`, `PanelModelTest.hiddenObjectsDependOnSetting`, `ProtocolEdgesTest.directoryPartsArriveUntilLastOne` | Крок 15 | Виконано |
| ФВ-03 Навігація | Enter / подвійне клацання, «..» / Backspace, шлях у рядку панелі, Ctrl+R; `cd` у командному рядку | `CommandProcessorTest.cdListsDirectoryWithFoldersFirst`, `.relativePathsUseCurrentDirectory`, `.driveLetterAloneMeansRoot`, `PanelModelTest.refreshKeepsMarksButOtherDirectoryClearsThem` | Крок 15 (клавіші), крок 17 (`cd`, `cd ..`) | Виконано |
| ФВ-04 Диски | Перелік дисків із типом, вільним і загальним обсягом; Alt+F1 / Alt+F2 | `FileSystemServiceTest.drivesIncludeDriveOfTempDirectory`, `.missingDriveIsUnavailable`, `CommandProcessorTest.drivesIncludeTempDrive`, `FsObjectCreatorTest.driveCreatorDescribesDriveOfTempDirectory` | Крок 15 | Виконано |
| ФВ-05 Активна панель | Tab, клацання, клавіша в панелі; джерело — активна, призначення — протилежна | — (поведінка інтерфейсу) | Кроки 15–17: Tab, запрошення командного рядка за активною панеллю, F5 у протилежну панель | Виконано |
| ФВ-06 Виділення | Insert, Пробіл, Shift + стрілки, Ctrl + клацання, Ctrl+A, сірі «+»/«−» з маскою | `PanelModelTest.markingByKeysMaskAndAll`, `NameMaskTest.severalMasksSeparatedBySemicolon` | Крок 15 | Виконано |
| ФВ-07 Копіювання | F5, каталог призначення в діалозі, вікно ходу виконання, конфлікт: замінити / пропустити / перейменувати / для всіх | `CopyOperationTest` (12), `TransferSafetyTest` (15), `BackgroundOperationsTest.userDecidesEachConflict`, `.decisionForAllIsAskedOnce`, `OperationTrackerTest.conflictAnsweredOnceWithRename` | Крок 16: F5, конфлікт, хід виконання 2 ГБ | Виконано |
| ФВ-08 Переміщення, перейменування | F6 (просте ім'я для одного об'єкта — перейменування), Shift+F6; ті самі конфлікти | `MoveDeleteRenameTest.movesFilesAndTreesWithinDrive`, `.moveConflictsAndMerging`, `.takenNameIsConflictResolvedByUser`, `.renameToDeviceNameIsRefused`, `TransferSafetyTest.movesBetweenFileStores`, `OperationTrackerTest.renameRaisesConflictForTakenName` | Крок 16 | Виконано |
| ФВ-09 Видалення | F8 / Delete після підтвердження; каталоги з умістом; введений `del` теж питає | `MoveDeleteRenameTest.deletesFilesAndTrees`, `.fileInUseIsSkippedAndListed`, `TransferSafetyTest.deletingJunctionKeepsItsTarget` | Крок 16 (F8, Delete); крок 20 (`del` у рядку: «Скасувати» / «Видалити») | Виконано |
| ФВ-10 Створення каталогу | F7 у каталозі активної панелі; недопустиме ім'я відхиляється з поясненням | `MoveDeleteRenameTest.mkdirCreatesNestedDirectoriesOnce`, `RequirementsTest.invalidDirectoryNamesAreRefused` (`?`, `*`, `<`, `>`, `\|`, крапка й пробіл у кінці, CON, NUL, COM1.txt), `DeviceNamesTest` | Крок 16; крок 20 (F7 «CON») | Виконано (виправлено на кроці 20) |
| ФВ-11 Пошук | Alt+F7: маска з `*` і `?`, розмір, дата, підкаталоги; результати частинами, «Зупинити», «Перейти»; повторення з копії умов (Prototype) | `SearchOperationTest` (23), `SearchLogBookmarksTest.findUnderstandsAllOptions`, `SearchFormTest` (5), `OperationTrackerTest.searchFromCriteriaHonoursSizeDateAndDepth`, `SearchCriteriaTest.copyIsEqualButIndependent` | Крок 18: пошук, помилки умов, зупинка в `C:\Windows`, «Перейти» | Виконано |
| ФВ-12 Сортування | Ім'я, розширення, дата, розмір (Ctrl+F3…F6 і заголовки), каталоги завжди першими | `PanelModelTest.parentRowFirstThenDirectoriesThenFilesInUkrainianOrder`, `.sortingKeepsDirectoriesFirst` | Крок 15 | Виконано |
| ФВ-13 Командний рядок | Рядок під панелями, мова оболонки (Interpreter на сервері), вивід результату й помилок, історія; дії інтерфейсу формують ті самі команди | `LexerTest` (7), `ParserTest` (5), `TermsTest` (6), `CommandProcessorTest.errorsAreExplained`, `.helpListsCommands`, `ConsoleTest` (5), `CommandTextTest` (6) | Крок 17: 21 перевірка | Виконано |
| ФВ-14 Журнал | Кожна операція записується (час, тип, шляхи, результат); вікно Ctrl+J з фільтрами за датою й типом | `JdbcOperationLogDaoTest.filtersByPeriodTypeAndLimit`, `CommandProcessorTest.fileOperationsRunAndAreLogged`, `SearchLogBookmarksTest.logFiltersCombine`, `.logPeriodIncludesBothDays`, `.logShowsOnlyOwnOperations`, `BackgroundOperationsTest.stoppingServerWaitsUntilCancelledOperationsAreLogged` | Крок 19: фільтри, помилки умов, оновлення після операції | Виконано |
| ФВ-15 Закладки | Ctrl+D додати, меню «Закладки» для переходу, Ctrl+B — керування, видалення з підтвердженням | `CommandProcessorTest.bookmarksLifecycle`, `SearchLogBookmarksTest.bookmarksBelongToUser`, `.bookmarksSurviveReconnect`, `JdbcBookmarkDaoTest` (3), `OperationTrackerTest.logAndBookmarkCommandsRoundTrip` | Крок 19 | Виконано |
| ФВ-16 Скасування | «Скасувати» у вікні ходу, у діалогах конфлікту й помилки, «Зупинити» в пошуку; оброблене лишається | `CopyOperationTest.cancelledBeforeStartCopiesNothing`, `TransferSafetyTest.cancellingNewCopyLeavesNoPartialFile`, `BackgroundOperationsTest.cancelKeepsProcessedObjects`, `SearchOperationTest.cancelKeepsWhatWasFound`, `OperationLifecycleTest.cancelAndCompletionRaceHasOneWinner`, `OperationTrackerTest.cancelWhileQuestionIsOpenClosesIt` | Крок 16 (скасування копіювання 2 ГБ, без `.part`); крок 18 (зупинка пошуку) | Виконано |

## Нефункціональні вимоги

| Вимога | Перевірка | Результат |
|---|---|---|
| НФВ-01 Продуктивність: 10 000 об'єктів ≤ 2 с, тривалі операції у фоні | `RequirementsTest.tenThousandObjectsReachPanelWithinTwoSeconds`: від запиту `dir` до впорядкованих рядків панелі — 502 мс. Жива перевірка, крок 20: від введення шляху до заповненої таблиці — 311 мс (найкращий із 3; на кроці 15 перше відкриття — близько 1,5 с). Операції виконуються у фонових потоках сервера (`BackgroundOperationsTest.connectionServesOtherRequestsWhileOperationWaits`), вікно ходу виконання не модальне (крок 16) | Виконано (клієнт і сервер на одному комп'ютері, а не в мережі) |
| НФВ-02 Надійність | Зайнятий файл і відмова в доступі: пауза «Продовжити / для всіх / Скасувати» і перелік необроблених (`FailurePauseTest` (9), `CopyOperationTest.unreadableFileIsReportedAndOthersCopied`, `.inaccessibleSourceIsNotReportedAsMissing`, `OperationTrackerTest.failureProceedKeepsGoingAndListsObject`); брак місця — зрозуміле пояснення (`FsExceptionTest.lackOfSpaceIsExplained`); розрив з'єднання (`ConnectionTest.stoppedServerIsReportedAndPendingRequestsAreReleased`, `ServerIntegrationTest.userCanReconnectAfterBreak`). Жива перевірка, крок 20: сервер примусово зупинено — «З'єднання із сервером втрачено» з кнопкою «Підключитися знову»; системний SAM — «Немає доступу до …» | Виконано (виправлено на кроці 20) |
| НФВ-03 Безпека | Команди до входу відхиляються (`ShellServerTest.requestsBeforeLoginAreRefused`, `ConnectionTest.commandsBeforeLoginAreNotSent`); PBKDF2 із сіллю, пароль не зберігається й не потрапляє в журнал (`PasswordHasherTest` (5), `UserAccountsTest.passwordIsNotStoredInPlainText`, `JsonCodecTest.passwordIsNotPrinted`, `ClientSettingsTest.settingsAreSavedWithoutPassword`); журнал і закладки окремі для кожного користувача (`RequirementsTest.logAndBookmarksBelongToUser`). Сервер діє з правами свого облікового запису ОС: системні файли без доступу лишаються недоступними (крок 20) | Виконано |
| НФВ-04 Зручність | Tab, F5–F8, Shift+F6, Alt+F7, Alt+F1/F2, Ctrl+R (кроки 15–19). Підтвердження: видалення (F8, Delete, введений `del`), заміна файлу — лише явною кнопкою «Замінити» (Enter у діалозі конфлікту — «Пропустити»). Увесь інтерфейс українською, стандартні кнопки JavaFX замінено українськими | Виконано (підтвердження введеного `del` додано на кроці 20) |
| НФВ-05 Переносимість | `maven.compiler.release` = 21; перевірено на Windows 11, Java 21.0.4 | Частково: Windows 10 не перевірялася |
| НФВ-06 Масштабованість | Кожне з'єднання — окремий потік (`ShellServerTest.servesManyClientsAtOnce`, `ServerIntegrationTest.manyClientsRunDifferentOperations`, `.waitingClientDoesNotDelayOthers`, `.sameTreeCopiedByEveryoneAtOnceIsMerged`, `.disconnectOfOneClientDoesNotTouchOperationsOfOthers`); через клієнт: поки операція одного користувача чекає на рішення, інші двоє переглядають каталоги й створюють свій (`RequirementsTest.clientsAreServedIndependently`) | Виконано |
| НФВ-07 Супроводжуваність | Модулі `shell-common`, `shell-server`, `shell-client`; шаблони State, Prototype, Factory Method, Template Method, Interpreter; 547 тестів JUnit 5 | Виконано |
| НФВ-08 Апаратні вимоги | Перевірено на 64-розрядному Intel Core i5-10300H із 16 ГБ; на комп'ютері з 4 ГБ не перевірялося | Частково |

## Знайдено й виправлено на кроці 20

1. **Імена пристроїв Windows** (CON, PRN, AUX, NUL, COM1…, LPT1…, а у Windows 10 — і з розширенням, як `nul.txt`).
   `mkdir "CON"` повідомляв «Створено каталог», хоча нічого не створювалося, а перейменування чи копіювання
   в таке ім'я відправило б дані в пристрій. Тепер сервер відхиляє такі імена в будь-якому шляху
   (`PathNames`, `FileSystemService.path`) і як нове ім'я в `ren`, з поясненням.
   Тести: `DeviceNamesTest`, `MoveDeleteRenameTest.renameToDeviceNameIsRefused`, `RequirementsTest.invalidDirectoryNamesAreRefused`.
2. **«Не знайдено» замість «немає доступу»**: для об'єкта, чиїх властивостей не прочитати (системний файл),
   копіювання, переміщення, перейменування й видалення казали «не знайдено». Тепер причину пояснює система
   (`FileOperation.requireExists`). Тест: `CopyOperationTest.inaccessibleSourceIsNotReportedAsMissing`.
3. **Підтвердження введеного `del`** (НФВ-04): F8 питав, а та сама команда в командному рядку виконувалася одразу.

## Не перевірено

- Робота клієнта й сервера на різних комп'ютерах у локальній мережі та справжній обрив кабелю
  (налаштовано перевірку з'єднання приблизно за 90 с; перевірено зупинку сервера й закриття з'єднання).
- Мережеві диски, справжня нестача місця на диску (перевірено лише текст пояснення).
- Windows 10 і комп'ютер із 4 ГБ пам'яті.
