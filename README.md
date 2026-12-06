# Shell

Двопанельний файловий менеджер у стилі Total Commander з клієнт-серверною
архітектурою. Клієнт із графічним інтерфейсом JavaFX керує файловою системою
комп'ютера, на якому запущено сервер, — локального (`localhost`) або віддаленого.

Навчальний проєкт з дисципліни «Технології розроблення програмного забезпечення».

![Головне вікно: дві панелі, командний рядок і вивід команд](docs/screenshots/main.png)

## Можливості

- дві файлові панелі: перегляд каталогів, перемикання дисків, навігація,
  сортування, виділення об'єктів;
- копіювання, переміщення й перейменування, видалення, створення каталогів —
  з обробкою конфліктів імен, відображенням ходу виконання та скасуванням;
- пошук файлів і каталогів за маскою імені, розміром і датою зміни;
- командний рядок із власною мовою команд, наприклад
  `copy "C:\Docs\report.txt" "D:\Backup"` або `find "*.java" in "D:\Projects"`;
- вхід за логіном і паролем, журнал операцій, закладки на каталоги;
- сервер одночасно обслуговує кілька клієнтів.

## Знімки екрана

| | |
|---|---|
| ![Вхід](docs/screenshots/login.png) | ![Конфлікт імен під час копіювання](docs/screenshots/conflict.png) |
| Вхід: адреса сервера, логін і пароль | Конфлікт імен: замінити, пропустити, перейменувати |
| ![Пошук](docs/screenshots/search.png) | ![Журнал операцій](docs/screenshots/log.png) |
| Пошук за маскою, розміром і датою (Alt+F7) | Журнал операцій із фільтрами (Ctrl+J) |

## Встановлення та запуск

Є два способи: інсталятор `.msi` (Java не потрібна) або ZIP-пакет із jar-файлами (потрібна Java 21).

### Інсталятор Windows

`Shell-<версія>.msi` встановлює програму для поточного користувача, без прав адміністратора,
разом із власним середовищем Java — окремо нічого встановлювати не треба. Після встановлення в меню
«Пуск» з'являється група **Shell** з двома ярликами, а за бажанням — ярлик клієнта на робочому столі:

- **Shell Server** — сервер у вікні консолі; під час першого запуску пропонує створити користувача
  (логін і двічі пароль). Зупинка — Ctrl+C або закриття вікна.
- **Shell** — клієнт; у вікні входу вказати адресу сервера (`localhost`, якщо він на цьому самому комп'ютері).

Налаштування, база даних і журнал сервера зберігаються в `%APPDATA%\Shell` (`server.properties`,
`client.properties`, `shell.db`, `shell-server.log`), тож переживають оновлення й видалення програми.
Інші дії з користувачами — тими самими ключами, що й для jar-файлу:
`"%LOCALAPPDATA%\Shell\Shell Server.exe" --list-users`. Видалення — «Параметри → Програми».

### ZIP-пакет

Потрібні Windows 10/11 і Java 21 або новіша (наприклад, Eclipse Temurin 21). JavaFX, SQLite та інші
бібліотеки входять до jar-файлів, окремо їх встановлювати не треба.

Пакет `shell-<версія>.zip` (збирається командою `mvnw package`, див. нижче) містить дві папки:

| Папка | Вміст | Де розміщується |
|---|---|---|
| `server` | `shell-server.jar`, `server.properties`, `add-user.bat`, `start-server.bat` | на комп'ютері, файлами якого керують |
| `client` | `shell-client.jar`, `client.properties`, `start-client.bat` | на комп'ютері користувача (може бути той самий) |

1. `server\add-user.bat` — створити користувача: логін, потім двічі пароль (щонайменше 6 символів).
   Під час першого запуску поруч з'являється база даних `shell.db`.
2. `server\start-server.bat` — запустити сервер (порт 7007 задано в `server.properties`); зупинка — Ctrl+C.
   Події сервера пишуться в консоль і у файл `shell-server.log`.
3. `client\start-client.bat` — запустити клієнт і у вікні входу вказати адресу сервера, логін і пароль.
   Якщо сервер на іншому комп'ютері, у брандмауері Windows треба дозволити вхідні з'єднання на порт 7007.

Скрипти перевіряють, чи встановлено Java 21+, і запускають jar-файли з власної папки,
тож пакет можна розпакувати будь-куди.

### Клавіші клієнта

| Клавіші | Дія |
|---|---|
| Tab | інша панель (її каталог — місце призначення операцій) |
| Enter, Backspace, Ctrl+R | відкрити каталог, на рівень вище, оновити |
| Alt+F1 / Alt+F2 | диск лівої / правої панелі |
| Insert, Пробіл, Shift + стрілки, Ctrl + клацання, Ctrl+A, сірі «+» і «−» | виділення об'єктів, групи за маскою |
| F5, F6, Shift+F6, F7, F8 / Delete | копіювати, перемістити, перейменувати, створити каталог, видалити |
| Alt+F7 | пошук |
| Ctrl+F3…Ctrl+F6, Ctrl+H | сортування за іменем, розширенням, датою, розміром; приховані файли |
| Ctrl+O, Ctrl+U | той самий каталог навпроти; поміняти панелі місцями |
| Ctrl+D, Ctrl+B, Ctrl+J | додати закладку, закладки, журнал операцій |
| Enter у командному рядку, ↑ / ↓, Alt+F8 | виконати команду, історія команд |

Символи, набрані в панелі, потрапляють у командний рядок під панелями; Ctrl+Enter дописує в нього
ім'я об'єкта під курсором. Дії F5–F8, пошук, журнал і закладки показуються у виводі як команди
тієї самої мови оболонки разом із результатом.

## Технології

Java 21 · JavaFX 21 · Maven · SQLite (sqlite-jdbc) · Gson · JUnit 5 · TCP-сокети

## Архітектура

| Модуль | Призначення |
|---|---|
| `shell-common` | спільна частина: протокол обміну, об'єкти передавання даних, JSON |
| `shell-server` | сервер: приймає підключення, перевіряє облікові дані, інтерпретує команди, виконує файлові операції (Java NIO), зберігає користувачів, закладки й журнал у SQLite |
| `shell-client` | клієнт: дві файлові панелі, діалоги операцій, командний рядок |

Кожна дія користувача перетворюється на команду мовою оболонки, яку клієнт
надсилає серверу через TCP-з'єднання; сервер повертає результат у форматі JSON.

### Протокол обміну

Повідомлення передаються рядками JSON у кодуванні UTF-8 — одне повідомлення в рядку,
тип визначає поле `type`. Клієнт нумерує запити (`id`), а сервер указує цей номер
(`requestId`) у кожній відповіді, тож під час тривалої операції можна отримувати
хід виконання, відповідати на конфлікт імен і помилку об'єкта або скасувати її.

```
→ {"type":"login","id":1,"login":"admin","password":"…"}
← {"type":"login-ok","requestId":1,"login":"admin"}
→ {"type":"command","id":2,"command":"copy \"C:\\Docs\\report.txt\" \"D:\\Backup\""}
← {"type":"progress","requestId":2,"currentPath":"C:\\Docs\\report.txt","processedItems":0,"totalItems":1,"processedBytes":0,"totalBytes":52480}
← {"type":"operation","requestId":2,"operation":"COPY","state":"COMPLETED","processed":1,"failures":[]}
```

| Від клієнта | Від сервера |
|---|---|
| `login`, `command`, `cancel`, `conflict-decision`, `continue` | `login-ok`, `directory`, `drives`, `progress`, `conflict`, `failure`, `failures`, `search-results`, `operation`, `log`, `bookmarks`, `text`, `error` |

Великий каталог надходить кількома повідомленнями `directory` з тим самим `requestId`: в усіх,
крім останнього, `more` дорівнює `true`. Так само довгий перелік необроблених об'єктів надходить
частинами `failures` перед `operation`, а повний перелік — це всі частини разом із `operation.failures`.

Класи повідомлень і кодек — у пакеті `io.github.spellmaster.shell.common.protocol`.

```mermaid
classDiagram
    direction LR
    class Message {
        <<interface>>
    }
    class ClientMessage {
        <<interface>>
        +id() long
    }
    class ServerMessage {
        <<interface>>
        +requestId() long
    }
    Message <|-- ClientMessage
    Message <|-- ServerMessage
    ClientMessage <|.. LoginRequest
    ClientMessage <|.. CommandRequest
    ClientMessage <|.. CancelRequest
    ClientMessage <|.. ConflictDecision
    ClientMessage <|.. ContinueRequest
    ServerMessage <|.. LoginResponse
    ServerMessage <|.. DirectoryResponse
    ServerMessage <|.. DrivesResponse
    ServerMessage <|.. ProgressResponse
    ServerMessage <|.. ConflictResponse
    ServerMessage <|.. FailureResponse
    ServerMessage <|.. FailuresResponse
    ServerMessage <|.. SearchResponse
    ServerMessage <|.. OperationResponse
    ServerMessage <|.. LogResponse
    ServerMessage <|.. BookmarksResponse
    ServerMessage <|.. TextResponse
    ServerMessage <|.. ErrorResponse
    <<record>> LoginRequest
    <<record>> CommandRequest
    <<record>> CancelRequest
    <<record>> ConflictDecision
    <<record>> ContinueRequest
    <<record>> LoginResponse
    <<record>> DirectoryResponse
    <<record>> DrivesResponse
    <<record>> ProgressResponse
    <<record>> ConflictResponse
    <<record>> FailureResponse
    <<record>> FailuresResponse
    <<record>> SearchResponse
    <<record>> OperationResponse
    <<record>> LogResponse
    <<record>> BookmarksResponse
    <<record>> TextResponse
    <<record>> ErrorResponse
```

### Мова команд оболонки

Команди розбирає й виконує інтерпретатор сервера (шаблон Interpreter, пакет
`io.github.spellmaster.shell.server.interpreter`). Назви команд не залежать від регістру,
шляхи з пробілами беруться в лапки, відносні шляхи розв'язуються від поточного каталогу
активної панелі (поле `directory` запиту `command`).

| Команда | Дія |
|---|---|
| `cd <каталог>`, `dir [<каталог>]` | вміст каталогу (`cd ..` — на рівень вище, `cd D:` — корінь диска) |
| `drives` | диски сервера з типом і обсягом |
| `copy <джерело>... <призначення>`, `move ...` | копіювання й переміщення |
| `ren <об'єкт> <нове ім'я>`, `del <об'єкт>...`, `mkdir <каталог>` | перейменування, видалення, створення каталогу |
| `find <маска> [in <каталог>] [-size 1k..10m] [-date 01.09.2026..] [-norec]` | пошук |
| `bookmark [list \| add <назва> [<каталог>] \| go <назва> \| del <назва>]` | закладки |
| `log [-from <дата>] [-to <дата>] [-type copy,del] [-limit <n>]` | журнал операцій |
| `help [<команда>]` | довідка |

### Фонові операції: хід, скасування, конфлікти імен

`copy`, `move`, `ren`, `del` і `mkdir` виконуються у фоні, тож з'єднання тим часом приймає
інші запити. Стан операції описано шаблоном State (пакет
`io.github.spellmaster.shell.server.operation.state`).

```mermaid
stateDiagram-v2
    state "Створена (CREATED)" as CREATED
    state "Виконується (RUNNING)" as RUNNING
    state "Завершена (COMPLETED)" as COMPLETED
    state "Завершена з помилкою (FAILED)" as FAILED
    state "Скасована (CANCELLED)" as CANCELLED
    [*] --> CREATED
    CREATED --> RUNNING: start()
    CREATED --> CANCELLED: cancel()
    CREATED --> FAILED: fail()
    RUNNING --> COMPLETED: complete(), без помилок
    RUNNING --> FAILED: fail() або complete() з помилками
    RUNNING --> CANCELLED: cancel()
    COMPLETED --> [*]
    FAILED --> [*]
    CANCELLED --> [*]
    note right of RUNNING
        обробка об'єктів, progress;
        конфлікт імен: conflict і очікування рішення;
        помилка копіювання чи переміщення: failure
        і очікування continue або cancel
    end note
```

- `progress` надходить не частіше ніж раз на 200 мс, а також на початку, після підрахунку
  обсягу й наприкінці (поки обсяг невідомий, «усього» = -1);
- якщо ім'я зайняте, операція надсилає `conflict` і чекає на `conflict-decision`:
  `REPLACE`, `SKIP` або `RENAME`; з `applyToAll` — для всіх наступних конфліктів операції;
- якщо під час `copy` чи `move` об'єкт не вдалося обробити (бракує прав або місця, файл зайнятий),
  операція надсилає `failure` і чекає: `continue` — перейти до наступного об'єкта
  (з `applyToAll` — більше не зупинятися на помилках), `cancel` — скасувати;
  `del` не зупиняється, а наводить перелік необробленого наприкінці;
- `cancel` зупиняє операцію будь-коли, зокрема під час очікування; оброблене лишається,
  недокопійований файл прибирається, файл, який мали замінити, лишається цілим;
- `cancel`, `conflict-decision` і `continue` не мають окремого підтвердження: відповіддю є подальші
  повідомлення операції, а `error` надходить, лише якщо запит виконати не можна;
- керувати операцією може лише з'єднання, що її запустило; розрив з'єднання й зупинка
  сервера скасовують операції, результат записується в журнал;
- посилання на каталоги (junction) видаляються й переміщуються в межах диска самі,
  без вмісту цілі; копіювання в них не заходить.

```
→ {"type":"conflict-decision","id":3,"targetId":2,"action":"RENAME","applyToAll":true}
← {"type":"failure","requestId":2,"failure":{"path":"C:\\Docs\\a.txt","reason":"…"}}
→ {"type":"continue","id":4,"targetId":2,"applyToAll":false}
→ {"type":"cancel","id":5,"targetId":2}
← {"type":"operation","requestId":2,"operation":"COPY","state":"CANCELLED","processed":5,"failures":[]}
```

## Шаблони проєктування

| Шаблон | Застосування |
|---|---|
| Interpreter | розбір і виконання команд мови оболонки |
| Template Method | спільний алгоритм файлової операції: перевірка, підготовка, виконання, запис у журнал |
| Factory Method | створення файлових операцій за типом команди (`OperationCreator`) |
| Prototype | повторення пошуку з копії останніх критеріїв (`SearchCriteria`) |
| State | стани файлової операції та з'єднання клієнта із сервером |
| Client-Server | поділ системи на клієнт і багатопотоковий сервер |

## Збирання з вихідного коду

Потрібен JDK 21. Окремо встановлювати Maven не треба — у репозиторії є Maven Wrapper
(`mvnw` / `mvnw.cmd`).

```
mvnw verify                        # збирання, тести всіх модулів і пакет розгортання
mvnw package -DskipTests           # лише пакет: shell-dist/target/shell-<версія>.zip
mvnw install -DskipTests           # встановити модулі в локальний репозиторій Maven
mvnw -pl shell-server exec:java    # запуск сервера з вихідного коду
mvnw -pl shell-client javafx:run   # запуск клієнта з вихідного коду
```

Інсталятор збирає `jpackage` (входить до JDK 21) разом із WiX Toolset 3.14 — його папку задає `wix.dir`
(за замовчуванням `../tools/wix314` поруч із репозиторієм):

```
mvnw package -Pinstaller -DskipTests                     # shell-dist/target/installer/Shell-<версія>.msi
mvnw package -Pinstaller -DskipTests -Dwix.dir=C:\WiX314   # WiX в іншій папці
```

`shell-server.jar` і `shell-client.jar` збирає `maven-shade-plugin` разом з усіма залежностями
(клієнт — разом із JavaFX для Windows); модуль `shell-dist` складає з них, налаштувань за замовчуванням
і скриптів запуску архів `shell-dist/target/shell-<версія>.zip`.
Тести — 548 (JUnit 5); перевірку вимог ФВ-01…16 і НФВ-01…08 описано в [docs/requirements.md](docs/requirements.md).

В IntelliJ IDEA проєкт відкривається файлом `pom.xml`; точки входу —
`ServerMain` (сервер) і `ClientLauncher` (клієнт).

### Сервер: налаштування й облікові записи

Сервер читає `server.properties` із робочого каталогу (`port`, за замовчуванням 7007;
`database`, за замовчуванням `shell.db`). Під час першого запуску файл бази даних SQLite
створюється автоматично разом із таблицями.

Користувачів створює адміністратор сервера — реєстрації з клієнта немає, тож доступ
до файлів отримують лише відомі серверу користувачі. Пароль вводиться в консолі двічі
й зберігається лише як хеш PBKDF2 із сіллю. У пакеті розгортання ті самі ключі приймає
`start-server.bat` (наприклад, `start-server.bat --list-users`), а `add-user.bat` створює користувача.

```
java -jar shell-server.jar --add-user admin       # створити користувача
java -jar shell-server.jar --passwd admin         # змінити пароль
java -jar shell-server.jar --delete-user admin    # видалити разом із закладками й журналом
java -jar shell-server.jar --list-users           # перелік користувачів
java -jar shell-server.jar --help                 # довідка; --config <файл> — інший файл налаштувань
```

До збирання jar-архівів ті самі ключі передаються так:
`mvnw -pl shell-server exec:java -Dexec.args="--add-user admin"`.

Без ключів дії сервер запускається й очікує підключень клієнтів на заданому порту;
кожного клієнта обслуговує окремий потік. До входу виконується лише запит `login`,
після п'яти невдалих спроб входу поспіль з'єднання закривається. Події сервера
(підключення, входи, невдалі спроби, помилки) виводяться в консоль і дописуються
у файл `shell-server.log` поруч із базою даних. Зупинка — Ctrl+C.

## Хід роботи

- [x] Каркас Maven-проєкту: модулі common, server, client; Maven Wrapper
- [x] Протокол обміну та модель даних
- [x] База даних SQLite і шар доступу до даних
- [x] Сервер: мережа, сеанси, автентифікація
- [x] Файлова система сервера
- [x] Мова команд оболонки, Interpreter
- [x] Файлові операції: Template Method, Factory Method
- [x] Стани операції (State): фонове виконання, хід, скасування, конфлікти імен, пауза після помилки
- [x] Пошук, журнал операцій, закладки
- [x] Клієнт: з'єднання, головне вікно, файлові панелі
- [x] Файлові операції, командний рядок і пошук в інтерфейсі
- [x] Журнал операцій і закладки в інтерфейсі
- [x] Перевірка вимог ([docs/requirements.md](docs/requirements.md))
- [x] Збирання `shell-server.jar` і `shell-client.jar`, пакет розгортання
- [x] Інсталятор Windows `.msi` із вбудованим середовищем Java

| Тег | Етап |
|---|---|
| `v0.1` | каркас проєкту |
| `v0.2` | сервер: мова команд, файлові операції зі станами, пошук, журнал, закладки, кілька клієнтів |
| `v0.3` | клієнт: вхід, дві панелі, F5–F8, командний рядок, пошук, журнал операцій, закладки |
