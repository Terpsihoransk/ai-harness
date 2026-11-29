package ru.harness.agent.event;

import ru.harness.tool.TodoItem;

import java.time.Duration;
import java.util.List;

/**
 * События хода агента. {@code sealed} держит список закрытым: HUD и тесты подписываются на
 * известные записи, и новое событие нельзя добавить в обход этого файла.
 */
public sealed interface AgentEvent {

    record TurnStarted(String userMessage) implements AgentEvent {
    }

    record AgentSpoke(String assistantMessage) implements AgentEvent {
    }

    record TurnFinished(Duration duration, int iteration) implements AgentEvent {
    }

    record ToolCallStarted(String toolName, String description) implements AgentEvent { }
    record ToolCallFinished(String toolName, boolean error, String preview, Duration duration) implements AgentEvent { }
    record TurnLimitReached(int maxTurns) implements AgentEvent { }


    record PermissionRequested(String toolName, String target, String reason) implements AgentEvent { }

    record PermissionResolved(String toolName, boolean granted) implements AgentEvent { }

    /** Агент переписал план. Событие публикует сам инструмент: только он знает, что список изменился. */
    record TodosUpdated(List<TodoItem> todos) implements AgentEvent { }

    /** В разговоре что-то изменилось — пора пересчитать свободное место в окне. */
    record ContextChanged(String cause) implements AgentEvent { }

    /** Сторож не дал выполнить одинаковый вызов: модель уходит в цикл. */
    record RepeatedCallBlocked(String toolName, int callCount) implements AgentEvent {
    }

    record SubagentStarted(String description) implements AgentEvent { }

    record SubagentFinished(String description, int reportChars, Duration elapsed) implements AgentEvent { }
}
