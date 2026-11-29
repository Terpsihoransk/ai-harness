package ru.harness.agent;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Настройки агента из {@code harness.agent.*}: предел итераций, рабочая папка и включён ли
 * характер. Проверяются при связывании конфигурации — неверное значение роняет старт, а не
 * превращается в тихую единицу.
 */
@ConfigurationProperties("harness.agent")
public record AgentProperties(
        @DefaultValue("20") int maxTurns,
        @DefaultValue(".") String workspaceRoot,
        @DefaultValue("true") boolean personalityEnabled
) {

    public AgentProperties {
        if (maxTurns < 1){
            throw new IllegalArgumentException("harness.agent.max-turns должен быть >= 1, получено: " + maxTurns);
        }
        if(workspaceRoot == null || workspaceRoot.isBlank()){
            throw new IllegalArgumentException("harness.agent.workspace-root не может быть пустым");
        }
    }
}
