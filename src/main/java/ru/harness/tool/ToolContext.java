package ru.harness.tool;

import org.springframework.stereotype.Component;
import ru.harness.permission.OrdersKeeper;
import ru.harness.permission.ToolPermissionContext;

/**
 * Всё, что инструменту нужно знать о состоянии разговора, кроме собственных аргументов:
 * что уже прочитано, какие разрешения действуют и какой план у агента.
 *
 * <p>Один бин на приложение, поэтому кэш чтения и план общие для всех инструментов.
 * Субагент собирает свой контекст через {@code SubagentFactory}: отдельная история
 * чтения и отдельный план, но те же разрешения.
 */
@Component
public record ToolContext(FileStateCache readFileState, OrdersKeeper ordersKeeper, TodoStore todos) {
    public ToolPermissionContext permissions() {
        return ordersKeeper.snapshot();
    }
}
