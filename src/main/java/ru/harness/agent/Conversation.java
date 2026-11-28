package ru.harness.agent;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import ru.harness.context.TokenEstimator;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Хранит в себе историю разговора, системный промпт
 */
public class Conversation {

    private final String systemPrompt;
    private final List<Message> messages = new ArrayList<>();

    /** Сколько токенов насчитала модель, когда отвечала последний раз: промпт, описания инструментов, история и сам ответ. */
    private int countedTokens;

    /** Сколько сообщений было тогда в истории. Всё, что пришло после, модель ещё не считала. */
    private int countedMessages;

    public Conversation(String systemPrompt) {
        this.systemPrompt = systemPrompt;
        // Модель ещё ничего не считала — начинаем с оценки.
        this.countedTokens = TokenEstimator.estimate(systemPrompt);
    }

    public void addUserMessage(String userMessage) {
        messages.add(new UserMessage(userMessage));
    }

    /**
     * Служебная врезка — отдельной репликой, как в Claude Code. Роли «система» посреди
     * разговора нет, поэтому говорим голосом человека, а тег отличает врезку от просьбы.
     */
    public void addSystemReminder(String text) {
        messages.add(new UserMessage("<system-reminder>\n" + text + "\n</system-reminder>"));
    }

    public void addAssistantMessage(AssistantMessage assistantMessage) {
        messages.add(assistantMessage);
    }

    // Строит промпт - сначала системный, затем остальное в том же порядке
    public List<Message> toPromptMessages() {
        ArrayList<Message> prompt = new ArrayList<>(messages.size() + 1);
        prompt.add(new SystemMessage(systemPrompt));
        prompt.addAll(messages);
        return prompt;
    }

    public void addToolResponses(ToolResponseMessage toolResponseMessage) {
        messages.add(toolResponseMessage);
    }

    /** Модель вернула счёт токенов вместе с ответом. Ответ уже в истории. */
    public void countedByModel(Usage usage) {
        Integer total = usage.getTotalTokens();
        if (total == null || total == 0) return; // счёта нет — остаёмся на оценке
        countedTokens = total;
        countedMessages = messages.size();
    }

    /**
     * Сколько места разговор занимает в окне. Как в Claude Code: что посчитала модель — точно,
     * что пришло после её ответа — оценкой.
     */
    public int tokens() {
        return countedTokens + messages.subList(countedMessages, messages.size()).stream()
                .mapToInt(TokenEstimator::estimate)
                .sum();
    }

    public void replaceWithSummary(String summary) {
        countedTokens -= messages.subList(0, countedMessages).stream().mapToInt(TokenEstimator::estimate).sum();
        countedMessages = 0;
        messages.clear();
        messages.add(new UserMessage(summary));
    }

    public int clearToolResults(Set<String> tools, int keepRecent, String replacement) {
        int freed = 0;
        int seen = 0;
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (!(messages.get(i) instanceof ToolResponseMessage toolResponses)) continue;
            List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>(toolResponses.getResponses());
            for (int j = responses.size() - 1; j >= 0; j--) {
                ToolResponseMessage.ToolResponse response = responses.get(j);
                if (!tools.contains(response.name()) || ++seen <= keepRecent) continue;
                int saved = TokenEstimator.estimate(response.responseData()) - TokenEstimator.estimate(replacement);
                if (saved <= 0) continue; // уже стёрт или короче заглушки
                freed += saved;
                // Модель этот ответ уже считала — вычитаем из её счёта то, что стёрли.
                if (i < countedMessages) countedTokens -= saved;
                responses.set(j, new ToolResponseMessage.ToolResponse(response.id(), response.name(), replacement));
            }
            messages.set(i, ToolResponseMessage.builder().responses(responses).build());
        }
        return freed;
    }

}