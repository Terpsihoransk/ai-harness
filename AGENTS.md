# AGENTS.md — описание проекта и правила работы в нём

Этот файл — точка входа для AI-агента (и для человека-разработчика): что это за
проект, как он устроен, что здесь можно и чего нельзя. Разделы 1–4 читать перед
первой правкой, 6–8 — перед сдачей работы.

## 1. Что это за проект

`ai-harness` — учебный кодинг-агент: терминальное приложение на Spring Boot,
которое получает задачу на русском, читает и правит локальный репозиторий через
инструменты, а «думает» локальной моделью `qwen3.5:4b` через Ollama. Веб-слоя
нет (`spring.main.web-application-type: none`), весь диалог — консоль и HUD
в стиле T-800.

Проект растёт от урока к уроку: каждый урок добавляет одну подсистему. Поэтому
часть кода **намеренно** недоделана — это следующие уроки, а не забытый код.
Текущее состояние — после урока 11 (ветка `les11`).

Работает сегодня:

- агентский цикл «модель → инструменты → модель» с лимитом итераций (20);
- 7 инструментов: `Read`, `Write`, `Edit`, `Glob`, `Grep`, `Bash`, `TodoWrite`,
  и рабочая папка как песочница для файловых инструментов;
- разрешения: режимы `DEFAULT` / `ACCEPT_EDITS` / `BYPASS_PERMISSIONS`, правила
  `allow`/`deny`/`ask` из `application.yaml`, `~/.harness/permissions.yaml`,
  `.harness/permissions.yaml` и `.harness/permissions.local.yaml`, вопрос
  человеку в консоли и запоминание ответа;
- план работы `TodoWrite` и напоминания о нём, когда ответы инструментов
  вытесняют план из окна модели;
- сжатие истории: микрокомпакт стирает старые ответы инструментов (кроме пяти
  последних), автокомпакт заменяет разговор пересказом, когда занято 40% окна;
- самоконтроль: одинаковый вызов инструмента подряд после третьей попытки
  блокируется, модель получает отказ и требование сменить подход;
- субагенты: инструмент `Task` запускает отдельного агента `Explore`, который
  только читает и возвращает отчёт, — со своей историей, своим промптом и
  своим счётом токенов;
- системный промпт: статические правила + динамический контекст (окружение, git,
  `HARNESS.md`), собранный один раз на сессию;
- события хода и HUD, подписанный на них;
- грубая оценка размера контекста в токенах и точный счёт от модели.

Ещё не реализовано (следующий урок): MCP. Строка для него в HUD уже заведена
и появляется, когда появляется бин, а не когда дописана константа.

## 2. Стек и версии

| Что | Значение | Где зафиксировано |
| --- | --- | --- |
| Язык | Java 25 | [`pom.xml`](pom.xml:19) |
| Фреймворк | Spring Boot 4.1.2 | [`pom.xml`](pom.xml:9) |
| LLM-фреймворк | Spring AI 2.0.0 | [`pom.xml`](pom.xml:20) |
| Модель | `qwen3.5:4b`, temperature 0.2, `think: false` | [`application.yaml`](src/main/resources/application.yaml:15) |
| Ollama | `http://localhost:11432`, внутри контейнера `11434` | [`application.yaml`](src/main/resources/application.yaml:11), [`docker-compose.yml`](docker-compose.yml:7) |
| Сборка | Maven (wrapper `mvnw`/`mvnw.cmd` лежит локально, но в git не едет) | [`.gitignore`](.gitignore:34) |
| Nullness | JSpecify, `@NullMarked` в каждом пакете | `package-info.java` пакетов |

Проект стоит на Spring AI **2.0**. API из 1.x (например,
`internalToolExecutionEnabled`) выпилен и здесь не используется — см. раздел 4.5.

## 3. Команды

| Задача | Команда |
| --- | --- |
| Поднять Ollama и скачать модель | `docker compose up -d` (нужен NVIDIA Container Toolkit) |
| Запустить демонстрацию | `mvn spring-boot:run` (на Windows: `mvnw.cmd spring-boot:run`) |
| Быстрые тесты (230 тестов, секунды, без сети) | `mvn test` |
| Полная проверка как в CI | `mvn -B verify` — то же, что [`build.yml`](.github/workflows/build.yml:24) |
| Только тесты на живой модели | `mvn test -Dgroups=ollama -Dexcluded.groups=` |
| Только приёмка демо-прогона | `mvn test -Dgroups=mission -Dexcluded.groups=` |

Запуск делает [`DemoRunner`](src/main/java/ru/harness/DemoRunner.java:13): при
старте задаёт модели вопрос из кода и печатает ответ. В профиле `test` он не
создаётся, поэтому тесты его не запускают.

Рабочую папку и предел итераций задаёт [`application.yaml`](src/main/resources/application.yaml:18):
`harness.agent.workspace-root` и `harness.agent.max-turns`. Окно модели —
`spring.ai.ollama.chat.num-ctx`; здесь оно **32768**, а не 16384 из курса:
демо урока 11 читает пять JSON справочника (~21 тыс. токенов), и в 16k задание
не доезжало до модели — Ollama выкидывала часть промпта. От окна же считаются
порог автокомпакта (40%) и напоминания о плане (20%). Третий параметр —
`harness.agent.personality-enabled` (по умолчанию `true`) — включает секцию
характера в промпте. Режим разрешений — `harness.permission.mode`
([`application.yaml`](src/main/resources/application.yaml:30)); вопросы человеку
читаются из stdin, поэтому `mvn spring-boot:run` и собранный jar работают, а
фоновый запуск без консоли фактически отвечает «нет».

Кириллица в консоли Windows ломается без явного UTF-8: за `spring-boot:run`
отвечает `jvmArguments` в [`pom.xml`](pom.xml:68), за тесты — `argLine` surefire
в [`pom.xml`](pom.xml:107). Вывод HUD дополнительно оборачивается в
`PrintStream` с UTF-8 в [`MachineViewPrinter`](src/main/java/ru/harness/hud/MachineViewPrinter.java:61).

## 4. Как это устроено

### 4.1 Пакеты

| Пакет | Ответственность | Про экран не знает |
| --- | --- | --- |
| [`agent`](src/main/java/ru/harness/agent/Agent.java:25) | цикл хода, история разговора, сторож повторных вызовов, субагенты (`Task`, `SubagentFactory`), сборка бинов, свойства, события | да |
| [`tool`](src/main/java/ru/harness/tool/Tool.java:14) | контракт инструментов, реестр, песочница, кэш прочитанного, план `TodoStore`, адаптер под Spring AI | да |
| [`tool.impl`](src/main/java/ru/harness/tool/impl/FileReadTool.java:20) | семь конкретных инструментов и список игнорируемых папок | да |
| [`permission`](src/main/java/ru/harness/permission/PermissionGate.java:10) | правила, режимы, проверка путей и команд, вопрос человеку | да |
| [`context`](src/main/java/ru/harness/context/ContextManager.java:24) | сборка системного промпта: статика, окружение, git, `HARNESS.md`, оценка токенов; сжатие истории (`Compactor`) | да |
| [`hud`](src/main/java/ru/harness/hud/Hud.java:21) | представление: что показать (`Hud`) и как выглядит (`MachineViewPrinter`) | это и есть экран |
| [`demo`](src/main/java/ru/harness/demo/TargetPractice.java:7) | мишень для занятий — её правит агент на демонстрации | — |

### 4.2 Зависимости

```mermaid
flowchart TD
    DemoRunner --> Agent
    Agent --> Conversation
    Agent --> ToolRegistry
    Agent --> SpringAiToolAdapter
    Agent --> ContextManager
    Agent --> TodoStore
    Agent --> Compactor
    Agent --> AgentEvent
    Agent --> ChatModel
    Agent --> RepeatedCallGuard
    RepeatedCallGuard --> ToolRegistry
    RepeatedCallGuard --> AgentEvent
    AgentConfiguration --> Agent
    AgentTool --> SubagentFactory
    SubagentFactory --> Agent
    SubagentFactory --> ToolRegistry
    SubagentFactory --> ToolContext
    Compactor --> Conversation
    Compactor --> ChatModel
    Compactor --> AgentEvent
    Conversation --> TokenEstimator
    ContextManager --> GitStatusProvider
    ContextManager --> ProjectMemoryLoader
    ContextManager --> SystemPromptBuilder
    SystemPromptBuilder --> ToolRegistry
    ToolRegistry --> Tool
    ToolRegistry --> ToolContext
    ToolRegistry --> PermissionGate
    ToolRegistry --> FileStateCache
    ToolRegistry --> AgentEvent
    ToolContext --> FileStateCache
    ToolContext --> OrdersKeeper
    ToolContext --> TodoStore
    PermissionGate --> PermissionEvaluator
    PermissionGate --> PermissionPrompt
    PermissionGate --> AgentEvent
    PermissionEvaluator --> OrdersKeeper
    OrdersKeeper --> OrdersCollector
    OrdersKeeper --> WorkspaceGuard
    OrdersCollector --> PermissionProperties
    OrdersCollector --> WorkspaceGuard
    ConsolePermissionPrompt -.-> PermissionPrompt
    PathInspector --> WorkspaceGuard
    CommandInspector --> ToolPermissionContext
    BashTool --> CommandInspector
    BashTool --> PathInspector
    FileReadTool --> WorkspaceGuard
    FileEditTool --> WorkspaceGuard
    FileWriteTool --> WorkspaceGuard
    GlobTool --> WorkspaceGuard
    GrepTool --> WorkspaceGuard
    TodoWriteTool --> TodoStore
    TodoWriteTool --> AgentEvent
    Hud --> Agent
    Hud --> MachineViewPrinter
    Hud --> AgentEvent
    Hud --> TokenEstimator
    Hud --> Tool
    Hud --> PermissionEvaluator
```

Три правила, которые стоит держать в голове:

- **`hud` — лист.** Пакет может импортировать ядро, ядро `hud` — никогда.
  Убрать `hud` целиком — агент продолжит работать; это и есть проверка границы.
- **`agent` ↔ `context` — цикл, он осознанный.** Причина одна:
  [`AgentProperties`](src/main/java/ru/harness/agent/AgentProperties.java:7) —
  общий конфиг, который читают и цикл, и сборка промпта. Цикл не расширять.
- **`tool` ↔ `permission` — второй цикл, он структурный.** Контракт
  [`Tool`](src/main/java/ru/harness/tool/Tool.java:54) объявляет
  `checkPermissions`, а инспекторы разрешений читают аргументы инструментов и
  [`WorkspaceGuard`](src/main/java/ru/harness/tool/WorkspaceGuard.java:13).
  Разрывать его ради «красивой» схемы не нужно: это одна предметная область —
  «что инструменту позволено».

### 4.3 Точки входа

| Что | Где | Зачем |
| --- | --- | --- |
| Старт приложения | [`AiHarnessApplication`](src/main/java/ru/harness/AiHarnessApplication.java:7) | `@SpringBootApplication` + `@ConfigurationPropertiesScan` |
| Демонстрация | [`DemoRunner.run`](src/main/java/ru/harness/DemoRunner.java:29) | задаёт вопрос из кода; профиль `!test` |
| Один ход | [`Agent.run`](src/main/java/ru/harness/agent/Agent.java:88) | добавляет сообщение, крутит цикл, возвращает текст |
| Сборка агентов | [`AgentConfiguration`](src/main/java/ru/harness/agent/AgentConfiguration.java:17) | прототип `Agent.Builder` + главный агент из него |
| Единственный вызов инструмента | [`ToolRegistry.execute`](src/main/java/ru/harness/tool/ToolRegistry.java:51) | разбор JSON, проверка входа, разрешения, события, preview для HUD |
| Единственное место вопроса человеку | [`PermissionGate.authorize`](src/main/java/ru/harness/permission/PermissionGate.java:22) | `ASK` превращается в консольный диалог |
| Единственный законный путь из строки | [`WorkspaceGuard.resolve`](src/main/java/ru/harness/tool/WorkspaceGuard.java:25) | нормализация и проверка симлинков |
| Сборка промпта | [`ContextManager.systemPrompt`](src/main/java/ru/harness/context/ContextManager.java:40) | один раз на сессию, дальше кэш |

### 4.4 Один ход по шагам

1. [`Agent.run`](src/main/java/ru/harness/agent/Agent.java:63) сначала даёт
   [`Compactor.autocompact`](src/main/java/ru/harness/context/Compactor.java:38)
   сжать разговор, если занято 40% окна, затем кладёт `UserMessage`
   в [`Conversation`](src/main/java/ru/harness/agent/Conversation.java:15) и
   публикует `TurnStarted`. Если плана ещё нет, [`TodoStore`](src/main/java/ru/harness/tool/TodoStore.java:11)
   добавляет мягкое напоминание о `TodoWrite` служебной врезкой.
2. Каждая итерация начинается с [`Compactor.microcompact`](src/main/java/ru/harness/context/Compactor.java:82):
   старые ответы инструментов стираются. Затем `askModel()` собирает `Prompt` из
   [`Conversation.toPromptMessages()`](src/main/java/ru/harness/agent/Conversation.java:41)
   (системное сообщение всегда первым) и `toolOptions()` — описания **доступных**
   инструментов как `ToolCallback`.
3. Ответ модели кладётся в историю, счёт токенов от модели запоминается
   (`countedByModel`), публикуется `AgentSpoke`.
4. Нет `toolCalls` → `TurnFinished`, текст возвращается вызывающему.
5. Есть `toolCalls` → на каждый вызов `RepeatedCallGuard.execute`, внутри него
   `ToolRegistry.execute`; одинаковый вызов подряд после третьей попытки не
   исполняется и возвращает отказ. Ответы собираются в `ToolResponseMessage`
   **с тем же `id`** → в историю → следующая итерация. При блокировке вместо
   напоминания о плане в историю идёт жёсткое требование сменить подход;
   иначе `TodoStore` считает, сколько текста прошло мимо плана, и при
   необходимости вставляет напоминание.
6. На каждое изменение разговора публикуется `ContextChanged`: по нему HUD
   пересчитывает свободное место в окне.
7. Итерации кончились → `TurnLimitReached`, `TurnFinished` и текст
   «Достигнут предел в N итераций — задача не завершена».

### 4.5 Внутри одного вызова инструмента

[`ToolRegistry.execute`](src/main/java/ru/harness/tool/ToolRegistry.java:51)
делает по порядку:

1. находит инструмент по имени; неизвестное имя — `ToolResult.error` со списком
   доступных;
2. публикует `ToolCallStarted` с человекочитаемым описанием вызова;
3. разбирает JSON в `inputType()`; не разобрал — ошибка, а не исключение;
4. `tool.validateInput` — отказ до вопроса человеку (например, `Bash` просит
   писать текст через `Write`, а не через `echo > file`);
5. `permissionGate.authorize` — правило, режим, инспектор путей/команд,
   при `ASK` — вопрос в консоли;
6. `tool.call` внутри `try`: исключение превращается в `ToolResult.error`;
7. публикует `ToolCallFinished` с `error`, коротким preview и длительностью.

### 4.6 Граница со Spring AI — что делает библиотека, а что мы

Это главный стык проекта; при правках полезно понимать, где чей код.

**Даёт Spring AI** (не переписывать и не дублировать):

- HTTP-клиент к Ollama и автоконфигурацию стартера
  (`spring-ai-starter-model-ollama`, свойства `spring.ai.ollama.*`);
- типы сообщений — `SystemMessage`, `UserMessage`, `AssistantMessage`,
  `ToolResponseMessage` — и `Prompt`/`ChatOptions`;
- описание инструмента для модели: `ToolDefinition` (имя, описание, JSON-схема)
  и `ToolCallback`;
- генерацию JSON-схемы из `record` (`JsonSchemaGenerator` в
  [`Tool.inputSchema`](src/main/java/ru/harness/tool/Tool.java:36)) и разбор
  аргументов (`JsonHelper` в [`ToolRegistry.invoke`](src/main/java/ru/harness/tool/ToolRegistry.java:64)).

**Делаем сами** (и это не дублирование библиотеки, а то, чего в ней нет):

- **цикл.** В 2.0 встроенного цикла нет: `ChatModel.call()` только возвращает
  намерение вызвать инструмент. На этом факте стоит весь проект; проверяется
  живым [`ToolExecutionProbeTest`](src/test/java/ru/harness/probe/ToolExecutionProbeTest.java:39);
- **исполнение.** [`ToolRegistry`](src/main/java/ru/harness/tool/ToolRegistry.java:18) —
  единственное место вызова `Tool.call`; только здесь появляются события,
  кэш прочитанного, проверка входа и разрешения;
- **разрешения.** [`permission`](src/main/java/ru/harness/permission/PermissionGate.java:10) —
  своя модель правил, которой в Spring AI нет;
- **адаптер.** [`SpringAiToolAdapter`](src/main/java/ru/harness/tool/SpringAiToolAdapter.java:19)
  отдаёт модели только описание, а `ToolCallback.call` намеренно бросает
  `IllegalStateException` ([строка 38](src/main/java/ru/harness/tool/SpringAiToolAdapter.java:38)):
  библиотека физически не может исполнить инструмент в обход реестра;
- **история** (`Conversation`), **промпт** (`SystemPromptBuilder` +
  `ContextManager`), **допуск** (`WorkspaceGuard`, `FileStateCache`),
  **план** (`TodoStore`), **сжатие** (`Compactor`, `TokenEstimator`),
  **субагенты** (`AgentTool`, `SubagentFactory`, `Agent.Builder`).

**Следствия для правок:** инструмент регистрируется только как бин
`Tool<?>` и попадает в `List<Tool<?>>`; `@Tool`-аннотированные бины,
`ToolCallbacks.from(...)` и любые флаги «пусть Spring AI сам вызовет» в проект
не возвращаем.

### 4.7 Из чего складывается системный промпт

[`ContextManager`](src/main/java/ru/harness/context/ContextManager.java:40)
собирает и кэширует промпт на сессию. Кэш здесь не про скорость: промпт уезжает
в модель **каждый** запрос, и если он меняется от хода к ходу — плывёт поведение.

Статика ([`SystemPromptBuilder.build`](src/main/java/ru/harness/context/SystemPromptBuilder.java:22)),
по порядку: `identity` → `System` → `Doing tasks` →
`Executing actions with care` → `Using your tools` (число доступных
инструментов + инвентарь по строке на инструмент; если есть `Task` — ещё два
пункта про делегирование) → `Tone and style` →
`Function result clearing` (что стирается и как это читать) →
`Manner of speech` (если включён характер).

Динамика ([`dynamicContext`](src/main/java/ru/harness/context/ContextManager.java:47)):

| Секция | Откуда | Если источника нет |
| --- | --- | --- |
| `# Environment` | рабочая папка, ОС, дата | есть всегда |
| `# Repository` | [`GitStatusProvider`](src/main/java/ru/harness/context/GitStatusProvider.java:34): ветка, `status --short`, 5 коммитов | секции нет, ошибки нет |
| `# Project notes (HARNESS.md)` | [`ProjectMemoryLoader`](src/main/java/ru/harness/context/ProjectMemoryLoader.java:26), до 8000 символов | секции нет, ошибки нет |

**Важно различать два файла.** Память самого агента — это `HARNESS.md` (имя
зашито в [`ProjectMemoryLoader`](src/main/java/ru/harness/context/ProjectMemoryLoader.java:15)),
а не `AGENTS.md`. `AGENTS.md` читает внешний агент, который правит этот
репозиторий. Меняя команды или правила, держать оба файла согласованными.

Смысл секции `# Environment` двойной: она не только сообщает факты, но и
запрещает их перепроверять («Do not search the project to rediscover where you
are»). Обратная сторона — регрессия урока 6:
[`ContextUsageOllamaTest`](src/test/java/ru/harness/agent/ContextUsageOllamaTest.java:34)
падает, если агент на вопрос «на какой мы ветке» полез в инструменты. Тот же
мотив у отказа `Bash` на `git branch`: ответ уже есть в промпте.

### 4.8 Инструменты

| Имя для модели | Класс | Только чтение | Вход | Пределы |
| --- | --- | --- | --- | --- |
| `Read` | [`FileReadTool`](src/main/java/ru/harness/tool/impl/FileReadTool.java:20) | да | `filePath`, `offset`, `limit` | 2000 строк, строка — 2000 символов, формат `cat -n` |
| `Glob` | [`GlobTool`](src/main/java/ru/harness/tool/impl/GlobTool.java:22) | да | `pattern`, `path` | 100 результатов, свежие первыми |
| `Grep` | [`GrepTool`](src/main/java/ru/harness/tool/impl/GrepTool.java:23) | да | `pattern`, `path`, `glob`, `outputMode`, `ignoreCase` | 100 совпадений, режимы `FILES_WITH_MATCHES`/`CONTENT`/`COUNT` |
| `Write` | [`FileWriteTool`](src/main/java/ru/harness/tool/impl/FileWriteTool.java:15) | нет | `filePath`, `content` | создаёт папки; поверх существующего — только после `Read` |
| `Edit` | [`FileEditTool`](src/main/java/ru/harness/tool/impl/FileEditTool.java:16) | нет | `filePath`, `oldString`, `newString`, `replaceAll` | точное совпадение, уникальность, нормализация LF/CRLF |
| `Bash` | [`BashTool`](src/main/java/ru/harness/tool/impl/BashTool.java:37) | нет | `command`, `description`, `timeoutSeconds` | 120 с по умолчанию, максимум 600; последние 8000 символов вывода |
| `TodoWrite` | [`TodoWriteTool`](src/main/java/ru/harness/tool/impl/TodoWriteTool.java:21) | да (меняет только память) | `todos` (полный список) | список заменяется целиком; ровно один `IN_PROGRESS` — требование к модели, не проверка |

У файловых инструментов путь разворачивается через `WorkspaceGuard`, ошибка
возвращается как `ToolResult.error`, а не исключением; `Glob`/`Grep` не заходят
в папки из [`Ignored`](src/main/java/ru/harness/tool/impl/Ignored.java:11)
(`.git`, `target`, `build`, `node_modules`, `.idea`, `.mvn`, `ollama`) — не из
секретности, а чтобы свежие артефакты сборки не вытесняли из выдачи исходники.

**`Bash` — особый случай.** Команда пишется во временный `.cmd`/`.sh` (иначе
кавычки доедут испорченными), запускается в корне рабочей папки, stdout и stderr
слиты, вывод читается в отдельном потоке, дерево процессов убивается по
таймауту. `Bash` намеренно не пишет текст в файлы и не создаёт каталоги — это
работа `Write`; отказ приходит модели с подсказкой, что вызвать. `Bash` также не
отвечает на вопрос «на какой мы ветке»: ответ уже в промпте. Всё это —
поведенческие ограничения, а не песочница: пути в аргументах произвольной
команды не инспектируются (см. 4.9), поэтому последняя линия защиты — человек.

**Новый инструмент** — это бин, реализующий [`Tool`](src/main/java/ru/harness/tool/Tool.java:14):
`name()` (имя протокола, совпадает с `BodyPart` и тестами), `description()`
(первая строка едет в промпт, остальное — модели в схеме), `inputType()` —
`record` с `@ToolParam`, `call()`. Реестр подберёт бин сам, `BodyPart` без записи
покажет его как `НЕОПОЗНАННЫЙ МОДУЛЬ`.

### 4.9 Разрешения

Подсистема отвечает на один вопрос: можно ли выполнить **этот** вызов **этого**
инструмента **сейчас**. Слои идут по порядку:

1. [`OrdersCollector`](src/main/java/ru/harness/permission/OrdersCollector.java:20)
   читает `allow`/`deny`/`ask`/`mode`/`additional-directories` из
   `application.yaml`, `~/.harness/permissions.yaml`, `.harness/permissions.yaml`
   и `.harness/permissions.local.yaml`; правила накапливаются, `DENY` любого
   источника сильнее `ALLOW` любого другого;
2. [`PermissionEvaluator`](src/main/java/ru/harness/permission/PermissionEvaluator.java:39)
   проверяет правило на весь инструмент и режим;
3. сам инструмент возвращает своё решение из `checkPermissions`; файловые
   инструменты зовут [`PathInspector`](src/main/java/ru/harness/permission/PathInspector.java:23),
   `Bash` — [`CommandInspector`](src/main/java/ru/harness/permission/CommandInspector.java:15);
4. [`PermissionGate`](src/main/java/ru/harness/permission/PermissionGate.java:22)
   на `ASK` публикует событие и спрашивает человека: `y` — один раз, `a` —
   запомнить, `n`/пустой ввод — отказ;
5. [`OrdersKeeper`](src/main/java/ru/harness/permission/OrdersKeeper.java:9)
   применяет согласие в память сессии или дописывает правило в
   `.harness/permissions.local.yaml` (файл в `.gitignore`).

Правило — это `Tool` или `Tool(шаблон)`: `Bash(git status)`, `Edit(src/**)`,
`Read(.env)`, `Bash(mvn test)`. Шаблон пути абсолютный (`//C:/.../**`) или
относительный; шаблон команды — точная строка либо префикс с `*`.

Режимы: `DEFAULT` — спрашивать всё, что не разрешено; `ACCEPT_EDITS` — правки
`Edit`/`Write` внутри рабочей области без вопроса; `BYPASS_PERMISSIONS` —
пропускать обычные вопросы, но `DENY` и `askAlways` остаются.

**Границы, которые надо знать:**

- `PathInspector` проверяет пути `Read`/`Write`/`Edit`/`Glob`/`Grep` и пути
  аргументов `Bash` только для простого просмотра каталога;
- произвольная команда `Bash` **не** разбирается на пути: `cat ..\..\secret`
  не проходит через `WorkspaceGuard`, его останавливает только вопрос человеку
  или правило;
- `CommandInspector` — учебный разбор простых команд, а не парсер shell: всё,
  что он не понимает (`;`, `|`, `>`, подстановки), уходит в `ASK`;
- `Bash` в режиме `BYPASS_PERMISSIONS` способен изменить что угодно за пределами
  рабочей папки. Это осознанный компромисс урока, а не гарантия песочницы.

### 4.10 События и HUD

События — [`AgentEvent`](src/main/java/ru/harness/agent/event/AgentEvent.java:11),
`sealed interface` с тринадцатью записями:

| Событие | Когда | Поля |
| --- | --- | --- |
| `TurnStarted` | начало хода | текст пользователя |
| `AgentSpoke` | каждый ответ модели | текст |
| `ToolCallStarted` | до вызова инструмента | имя, человекочитаемое описание |
| `ToolCallFinished` | после вызова | имя, `error`, preview, длительность |
| `TurnLimitReached` | итерации кончились | лимит |
| `TurnFinished` | любой конец хода | длительность, число итераций |
| `PermissionRequested` | перед вопросом человеку | имя, цель, причина |
| `PermissionResolved` | после ответа | имя, разрешено или нет |
| `TodosUpdated` | `TodoWrite` заменил план | список задач |
| `ContextChanged` | разговор изменился: реплика, ответ модели, ответы инструментов, сжатие | причина |
| `RepeatedCallBlocked` | сторож не дал выполнить одинаковый вызов | имя инструмента, номер повтора |
| `SubagentStarted` | `Task` выслал субагента | описание задачи |
| `SubagentFinished` | субагент вернул отчёт | описание, длина отчёта, время |

HUD ([`Hud`](src/main/java/ru/harness/hud/Hud.java:21)) — `@Component`,
подписанный на события и на `ApplicationStartedEvent`: boot-лог подсистем,
панель контекста перед каждым ходом (системный промпт + история + оценка
токенов), «ЦЕЛЬ ОБНАРУЖЕНА / АНАЛИЗ ЗАВЕРШЁН / ПРОМАХ», вопрос разрешения,
список целей из плана, полоска свободного места в окне (`БЛОК ПАМЯТИ`),
блокировка повторного вызова (`ПОВТОР ЗАБЛОКИРОВАН`), вылет и возвращение
разведки (`РАЗВЕДКА ВЫСЛАНА / ВЕРНУЛАСЬ`) и итог хода. Инструменты, которые
не только читают, показываются в boot-логе как `LOCKED`, пока режим не снял
вопрос.

Разделение: **что показать** решает `Hud`, **как выглядит** —
[`MachineViewPrinter`](src/main/java/ru/harness/hud/MachineViewPrinter.java:37)
(единственное место, где живут `Ansi` и `PrintStream`).

Связь «имя инструмента → часть тела Терминатора» — только в
[`BodyPart`](src/main/java/ru/harness/hud/BodyPart.java:40): `Read`/`Grep` —
оптические сенсоры, `Glob` — шасси, `Edit`/`Write` — манипуляторы, `Bash` —
вооружение, `TodoWrite` — тактический процессор, `Task` — звено подкрепления.
Части без инструментов объявлены заранее: строка в boot-логе появляется,
когда появляется бин, а не когда дописана константа. Один инструмент,
заявленный двумя частями, роняет старт приложения.

### 4.11 Субагенты

`Task` — обычный инструмент, который вместо работы с миром запускает второго
агента и возвращает его отчёт.

- [`AgentTool`](src/main/java/ru/harness/agent/AgentTool.java:15) — фасад:
  публикует `SubagentStarted`/`SubagentFinished`, добавляет к отчёту
  `AFTER_REPORT` («это отчёт разведки, не повторяй его работу»).
- [`SubagentFactory`](src/main/java/ru/harness/agent/SubagentFactory.java:15) —
  собирает субагента из прототипа `Agent.Builder`: свой `TodoStore`, свой
  `FileStateCache`, свой системный промпт `SUBAGENT_PROMPT` и только читающие
  инструменты (`isReadOnly`, без `Task` и `TodoWrite`).
- [`ToolRegistry.subset`](src/main/java/ru/harness/tool/ToolRegistry.java:49) —
  тот же реестр с теми же разрешениями и шиной, но с урезанным набором
  инструментов и своей памятью чтения.

Главного от дочернего отличает `agentId`: у дочернего он есть, у главного —
`null`. Дочерний не публикует `TurnStarted`/`TurnFinished`/`ContextChanged`,
не получает напоминаний о плане и не перечисляет типы агентов — иначе HUD и
история главного разговора заполнялись бы чужими событиями.

Прототип заготовки — бин
[`Agent.Builder`](src/main/java/ru/harness/agent/AgentConfiguration.java:22)
со scope `prototype`: каждый субагент получает свою копию, дособирает её и
выбрасывает. Главный агент собирается тем же билдером в
[`AgentConfiguration.agent`](src/main/java/ru/harness/agent/AgentConfiguration.java:30).

Первое сообщение главного разговора получает врезку `LISTING_REMINDER` со
списком доступных типов агентов — модель узнаёт про `Explore` из разговора,
а не только из описания инструмента.

## 5. Тесты

Быстрый контур — 230 тестов, без сети и живой модели:

| Что проверяется | Где |
| --- | --- |
| цикл: вызов инструмента, несколько вызовов за ход, лимит, ошибки, сторож повторов | [`AgentLoopTest`](src/test/java/ru/harness/agent/AgentLoopTest.java:26) |
| субагент: только чтение, без `Task`, своя история | [`AgentToolTest`](src/test/java/ru/harness/agent/AgentToolTest.java:1) |
| возврат текста, память между ходами, порядок сообщений | `AgentTest`, `ConversationTest` |
| сборка промпта, кэш, секции контекста | [`ContextManagerTest`](src/test/java/ru/harness/context/ContextManagerTest.java:20), `ContextSourcesTest`, `SystemPromptBuilderTest` |
| инструменты: успех, отказы, пределы, песочница | `FileReadToolTest`, `FileWriteToolTest`, `FileEditToolTest`, `GlobToolTest`, `GrepToolTest`, `BashToolTest` |
| `Bash` не пишет текст в файлы | [`BashFileWriteTest`](src/test/java/ru/harness/tool/impl/BashFileWriteTest.java:1) |
| план: замена списка, одно `IN_PROGRESS`, напоминания | [`TodoWriteToolTest`](src/test/java/ru/harness/tool/impl/TodoWriteToolTest.java:1), [`PlanReminderTest`](src/test/java/ru/harness/tool/PlanReminderTest.java:1) |
| сжатие: микрокомпакт, автокомпакт, порог окна | [`CompactorTest`](src/test/java/ru/harness/context/CompactorTest.java:1) |
| правила, режимы, пути, команды, диалог | `PermissionGateTest`, `PermissionEvaluatorTest`, `PathInspectorTest`, `OrdersKeeperTest`, `ConsolePermissionPromptTest` |
| «править только прочитанное» | [`FileStateCacheTest`](src/test/java/ru/harness/tool/FileStateCacheTest.java:12) |
| разметка HUD | [`HudTest`](src/test/java/ru/harness/hud/HudTest.java:19) |

Приёмы, на которых держится контур:

- [`ScriptedChatModel`](src/test/java/ru/harness/agent/ScriptedChatModel.java:23) —
  модель со сценарием: «первым ответом — вызов инструмента, вторым — текст».
  Цикл становится обычным кодом и проверяется за миллисекунды;
- [`TestAgents`](src/test/java/ru/harness/agent/TestAgents.java:18) собирает
  агента руками, без Spring-контекста, с настоящим `ContextManager`;
- файловые тесты работают на `@TempDir`, а не на моках файловой системы;
- [`TestPermissionConfig`](src/test/java/ru/harness/TestPermissionConfig.java:1)
  подменяет консольный диалог, чтобы разрешения не ждали stdin.

Тесты с тегами (исключены в [`pom.xml`](pom.xml:21), `excluded.groups`):
`ollama` — живая модель (`AgentOllamaTest`, `ContextUsageOllamaTest`,
`BashMissionOllamaTest`, `ToolExecutionProbeTest`), `mission` — приёмка
демо-прогона ([`TargetPracticeMissionTest`](src/test/java/ru/harness/demo/TargetPracticeMissionTest.java:29)),
`mcp` — зарезервирован. Имена тестов — по-русски, как предложения о поведении.

## 6. Правила и границы

Это договорённости проекта. Их держат тесты и ревью, их же уважает AI-агент:

- **Ошибка инструмента — это результат, а не исключение.** Инструмент возвращает
  [`ToolResult.error(...)`](src/main/java/ru/harness/tool/ToolResult.java:11)
  с текстом, по которому модели видно, что делать дальше. Исключение внутри
  `call` реестр поймает, но модель получит бесполезное сообщение.
- **Путь от модели проходит через [`WorkspaceGuard`](src/main/java/ru/harness/tool/WorkspaceGuard.java:13).**
  Наружу рабочей папки не ходим ни по абсолютному пути, ни через `..`, ни через
  симлинк. Из строки в `Path` — только `resolve()`. Исключение — произвольная
  команда `Bash`: её пути разрешениями не инспектируются, это известная граница.
- **Править файл можно только после его чтения** — за этим следит
  [`FileStateCache.whyCannotWrite`](src/main/java/ru/harness/tool/FileStateCache.java:36).
  Файл изменился после чтения — тоже отказ: сначала `Read`.
- **Разрешение — не украшение.** Новый инструмент, меняющий состояние, должен
  либо вернуть `ASK` из `checkPermissions`, либо явно разрешить себя только
  для чтения. Инструмент, который можно вызвать в обход `ToolRegistry`, —
  ошибка дизайна.
- **`DENY` сильнее `ALLOW` и режима.** `askAlways` нельзя снять ни
  `BYPASS_PERMISSIONS`, ни разрешением на весь инструмент. Меняя порядок в
  [`PermissionEvaluator`](src/main/java/ru/harness/permission/PermissionEvaluator.java:39),
  сначала прочитать тесты.
- **Никакого deprecated API Spring AI 1.x.** Компилятор настроен на
  `-Xlint:deprecation` ([`pom.xml`](pom.xml:80)), предупреждения не игнорируем.
- **`hud` — только представление.** Ядро про него не знает и импортировать не
  должно. «Что показать» — [`Hud`](src/main/java/ru/harness/hud/Hud.java:21),
  «как выглядит» — [`MachineViewPrinter`](src/main/java/ru/harness/hud/MachineViewPrinter.java:37).
- **Ядро называет себя техническими именами.** Связь «имя инструмента → часть
  тела» живёт в одном месте — [`BodyPart`](src/main/java/ru/harness/hud/BodyPart.java:40).
- **Инструменты исполняет [`ToolRegistry`](src/main/java/ru/harness/tool/ToolRegistry.java:18),
  а не Spring AI.** [`SpringAiToolAdapter`](src/main/java/ru/harness/tool/SpringAiToolAdapter.java:19)
  отдаёт модели только описание, на вызов бросает исключение.
- **Промпт не меняется по ходу разговора.** Динамический контекст собирается до
  первого вопроса и кэшируется; «уточнить знание» — это новый инструмент или
  новый ход, а не пересборка промпта. Служебные врезки (`<system-reminder>`)
  живут в истории, а не в системном сообщении.
- **Умолчания вместо падений.** Нет `.git`, нет `HARNESS.md`, нет git в PATH —
  секции просто отсутствуют; агент работает как раньше.

## 7. Чего не делать

- Не добавлять зависимости без необходимости: каждая едет в сборку ученика.
- Не писать абстракцию раньше её первого потребителя.
- Не трогать [`TargetPractice`](src/main/java/ru/harness/demo/TargetPractice.java:7)
  и [`PhoneBook`](src/main/java/ru/harness/demo/PhoneBook.java:27) в обычной
  работе: это мишени, они намеренно недоделаны. Править их можно только в
  рамках демонстрации урока — и правку надо откатить.
- Не расширять `hud` логикой агента и не тянуть его цвета и метафоры в ядро.
- Не переносить исполнение инструментов в Spring AI и не «оптимизировать»
  адаптер в рабочий `ToolCallback`.
- Не менять `workspace-root` на `/` или домашнюю папку «чтобы удобнее было».
- Не наращивать регулярки `BashTool` под каждую новую форму команды: непонятная
  команда должна уходить в `ASK`, а не в новый паттерн и новый тест.

## 8. Конвенции кода

- Все пакеты помечены `@NullMarked` (JSpecify): по умолчанию значения не-null,
  исключения — `@Nullable` точечно.
- Комментарии и сообщения пользователю — на русском; имена типов и методов —
  на английском. Тексты для модели (описания инструментов, секции промпта) —
  на английском: так модель стабильнее.
- Общественный контракт пакета описывается в его `package-info.java`.
- Javadoc — там, где объясняет **почему**, а не «что»: у `read`/`write` он не
  нужен, у отказов и пределов — нужен.
- Текст ответа инструмента читает модель, поэтому он должен называть следующий
  шаг: «файл не был прочитан. Прочитай его инструментом Read и повтори правку»,
  а не «forbidden».

## 9. Известные расхождения и долги

Код — источник истины; эти места уже разъехались и ждут правки:

| Что | Где | Расхождение |
| --- | --- | --- |
| закомментированный `Hud.onAgentSpokeEvent` | [`Hud`](src/main/java/ru/harness/hud/Hud.java:121) | мёртвый код, при включении бросает `RuntimeException` |
| «за вторым следит тест» про `Ansi` в `Hud` | [`MachineViewPrinter`](src/main/java/ru/harness/hud/MachineViewPrinter.java:30) | теста нет — либо он, либо формулировка |
| `TodoWrite` не проверяет `activeForm` и число `IN_PROGRESS` | [`TodoWriteTool`](src/main/java/ru/harness/tool/impl/TodoWriteTool.java:98) | пустой `activeForm` пройдёт валидацию и покажется в HUD пустой строкой; несколько `IN_PROGRESS` не отвергаются |
| `FileEditTool` нормализует все окончания строк файла | [`FileEditTool`](src/main/java/ru/harness/tool/impl/FileEditTool.java:93) | файл со смешанными LF/CRLF после правки станет однородным |
| `harness.agent` записан в YAML плоско | [`application.yaml`](src/main/resources/application.yaml:18) | рядом с вложенным `harness.permission` это ловушка для следующей правки |
| длина окна для напоминаний берётся из свойства Ollama | [`TodoStore`](src/main/java/ru/harness/tool/TodoStore.java:18) | `spring.ai.ollama.chat.num-ctx` — параметр провайдера, а не агента |
| `TodoWrite` требует `status`, а маленькая модель его не присылает | [`TodoWriteTool`](src/main/java/ru/harness/tool/impl/TodoWriteTool.java:98) | в демо на qwen3.5:4b модель четыре раза подряд отправила пункты только с `content`/`activeForm`; план не завёлся, ответ был ошибкой `у задачи ... не указан status` |
| окно модели 32768 вместо 16384 из курса | [`application.yaml`](src/main/resources/application.yaml:16) | с 16k демо урока 11 (пять JSON по ~11 КБ) переполняло окно: Ollama выкидывала часть промпта, модель отвечала перечнем ключей вместо кода. С 32k — 12 итераций и зелёная приёмка |
| модель отмечает `mvnw test` выполненным, не вызывая `Bash` | — | в прогоне урока 11 финальный план закрыт пунктом «Проверить через mvnw test», хотя `Bash` не вызывался: модель вывела «4/4» из прочитанного теста. Приёмку пришлось запускать руками |

## 10. Чек-лист перед сдачей

- [ ] `mvn -B verify` зелёный (после `mvn clean`, если в `target/` чужие артефакты).
- [ ] Новых зависимостей и «абстракций на будущее» нет.
- [ ] Инструмент на любую неудачу отвечает `ToolResult.error` с подсказкой.
- [ ] Все пути — через `WorkspaceGuard`; правка — после `Read`.
- [ ] Инструмент, меняющий состояние, возвращает `ASK` из `checkPermissions`
  или явно объясняет, почему нет.
- [ ] `agent`/`tool`/`context` не импортируют `hud`; цвета и метафоры — только в `hud`.
- [ ] Имя нового инструмента совпадает с тем, что ждут `BodyPart` и тесты, а сам
  инструмент виден в boot-логе (не `НЕОПОЗНАННЫЙ МОДУЛЬ`).
- [ ] Сборка без предупреждений `-Xlint:deprecation`.
- [ ] `TargetPractice` не тронут (если это не демонстрация).
- [ ] Если менялись команды или правила — обновлены и `AGENTS.md`, и `HARNESS.md`.
