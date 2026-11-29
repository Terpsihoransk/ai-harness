package ru.harness;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Точка входа: поднимает контекст Spring; демонстрационный прогон запускает
 * {@link DemoRunner} в профиле {@code !test}.
 *
 * <p>{@code @ConfigurationPropertiesScan} здесь обязателен: настройки агента и разрешений —
 * это {@code record}-классы, а не бины, и без сканирования они не свяжутся с YAML.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class AiHarnessApplication {

	static void main(String[] args) {
		SpringApplication.run(AiHarnessApplication.class, args);
	}

}
