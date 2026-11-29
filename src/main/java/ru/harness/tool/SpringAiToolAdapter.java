package ru.harness.tool;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;

/**
 * Переводит наши инструменты в {@link ToolCallback} для Spring AI — но только как описание.
 *
 * <p>{@code call} намеренно бросает исключение: библиотека не должна исполнять инструмент
 * в обход {@link ToolRegistry}, где живут разрешения, события и кэш прочитанного. Этот
 * адаптер нельзя «оптимизировать» в рабочий — на такой границе стоит весь проект.
 */
public class SpringAiToolAdapter {

    private final ToolRegistry registry;

    public SpringAiToolAdapter(ToolRegistry registry) {
        this.registry = registry;
    }


    public List<ToolCallback> toolCallbacks() {
        return registry.tools().stream()
                .map(SpringAiToolAdapter::describe)
                .toList();
    }

    private static ToolCallback describe(Tool<?> tool) {
        ToolDefinition toolDefinition = ToolDefinition.builder()
                .name(tool.name())
                .description(tool.description())
                .inputSchema(tool.inputSchema())
                .build();
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return toolDefinition;
            }

            @Override
            public String call(String toolInput) {
                throw new IllegalStateException(
                        "инструменты выполняет ToolRegistry, а не Spring AI: " + tool.name());

            }
        };
    }
}
