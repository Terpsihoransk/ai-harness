package ru.harness.agent;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import ru.harness.agent.event.AgentEvent;
import ru.harness.context.Compactor;
import ru.harness.context.ContextManager;
import ru.harness.tool.SpringAiToolAdapter;
import ru.harness.tool.TodoStore;
import ru.harness.tool.ToolRegistry;
import ru.harness.tool.ToolResult;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class Agent {

    private final ApplicationEventPublisher publisher;
    private final Conversation conversation;
    private final ToolRegistry toolRegistry;
    private final SpringAiToolAdapter springAiToolAdapter;
    private final AgentProperties agentProperties;
    private final TodoStore todos;
    private final Compactor compactor;
    static final String BLOCK_NOTICE = """
            TOOL CALL BLOCKED — HARD RESTRICTION

            The previous tool call was blocked. This operation and all previously failed approaches are strictly forbidden.

            You MUST NOT retry any blocked or previously failed operation, including with identical, equivalent, or superficially modified arguments.

            You MAY continue the original task ONLY if you can identify a genuinely different, untried approach that could make meaningful progress.

            If no such approach exists, you MUST STOP immediately and clearly explain to the user why the task cannot be completed and what is blocking you.

            Under no circumstances attempt a blocked operation again.
            """;

    public Agent(ChatModel chatModel,
                 ApplicationEventPublisher publisher,
                 ToolRegistry toolRegistry,
                 SpringAiToolAdapter springAiToolAdapter,
                 AgentProperties agentProperties,
                 ContextManager contextManager,
                 TodoStore todos,
                 Compactor compactor) {
        this.chatModel = chatModel;
        this.publisher = publisher;
        this.toolRegistry = toolRegistry;
        this.springAiToolAdapter = springAiToolAdapter;
        this.agentProperties = agentProperties;
        this.conversation = new Conversation(contextManager.systemPrompt());
        this.todos = todos;
        this.compactor = compactor;
    }

    public Conversation conversation() {
        return conversation;
    }

    private final ChatModel chatModel;


    @Nullable
    public String chatModel() {

        return chatModel.getOptions().getModel();
    }

    public String run(String userMessage) {
        Instant startTime = Instant.now();
        compactor.autocompact(conversation);
        conversation.addUserMessage(userMessage);
        todos.reminderAfterUserMessage().ifPresent(conversation::addSystemReminder);

        publisher.publishEvent(new AgentEvent.TurnStarted(userMessage));
        contextChanged("реплика человека");
        RepeatedCallGuard repeatedCallGuard = new RepeatedCallGuard();
        for (int iteration = 1; iteration <= agentProperties.maxTurns(); iteration++) {
            compactor.microcompact(conversation);
            ChatResponse response = askModel();
            AssistantMessage assistantMessage = response.getResult().getOutput();
            conversation.addAssistantMessage(assistantMessage);
            conversation.countedByModel(response.getMetadata().getUsage());
            publisher.publishEvent(new AgentEvent.AgentSpoke(assistantMessage.getText()));
            contextChanged("ответ модели");
            if (!assistantMessage.hasToolCalls()) {
                publisher.publishEvent(new AgentEvent.TurnFinished(Duration.between(startTime, Instant.now()), iteration));
                return assistantMessage.getText();
            }
            executeAll(assistantMessage, repeatedCallGuard);
            contextChanged("ответы инструментов");
        }
        publisher.publishEvent(new AgentEvent.TurnLimitReached(agentProperties.maxTurns()));
        publisher.publishEvent(new AgentEvent.TurnFinished(Duration.between(startTime, Instant.now()), agentProperties.maxTurns()));
        return "Достигнут предел в %d итераций — задача не завершена.".formatted(agentProperties.maxTurns());

    }

    private ChatResponse askModel() {
        Prompt prompt = Prompt.builder()
                .messages(conversation.toPromptMessages())
                .chatOptions(toolOptions())
                .build();

        return chatModel.call(prompt);
    }

    private void contextChanged(String cause) {
        publisher.publishEvent(new AgentEvent.ContextChanged(cause));
    }

    /**
     * Исполняет все вызовы хода и кладёт ответы в историю. Если хотя бы один вызов заблокирован
     * сторожем, вместо напоминания о плане модель получает жёсткое требование не повторяться.
     */
    private void executeAll(AssistantMessage assistantMessage, RepeatedCallGuard repeatedCallGuard) {
        List<ToolResponseMessage.ToolResponse> toolResponses = new ArrayList<>();
        boolean anyBlocked = false;
        for (AssistantMessage.ToolCall toolCall : assistantMessage.getToolCalls()) {
            ToolResult toolResult = repeatedCallGuard.execute(toolRegistry, toolCall, publisher);
            anyBlocked |= repeatedCallGuard.isBlocked();
            todos.countToolResult(toolCall.arguments(), toolResult);
            toolResponses.add(new ToolResponseMessage.ToolResponse(toolCall.id(), toolCall.name(), toolResult.content()));
        }
        conversation.addToolResponses(ToolResponseMessage.builder().responses(toolResponses).build());
        if (anyBlocked) {
            conversation.addUserMessage(BLOCK_NOTICE);
        } else {
            todos.reminderAfterToolResults().ifPresent(conversation::addSystemReminder);
        }
    }

    private ChatOptions toolOptions() {
        return chatModel
                .getOptions()
                .mutate()
                .combineWith(
                        ToolCallingChatOptions
                                .builder()
                                .toolCallbacks((springAiToolAdapter.toolCallbacks()))
                )
                .build();
    }

}