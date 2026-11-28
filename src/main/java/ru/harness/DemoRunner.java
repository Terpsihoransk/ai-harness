package ru.harness;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import ru.harness.agent.Agent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Demo режим, в котором можно протестировать что ответит модель
 *
 * <p>Урок 8: план из шести шагов. Первый шаг — прочитать три файла, и они
 * вместе не помещаются в окно модели.
 */
@Component
@Profile("!test")
public class DemoRunner implements CommandLineRunner {

    private final Agent agent;

    public DemoRunner(Agent agent) {
        this.agent = agent;
    }

    @Override
    public void run(String... args) throws IOException {
//        System.out.println(agent.run("В классе TargetPractice не реализован метод packageOf. Найди файл, прочитай его и реализуй этот метод."));
//        System.out.println(agent.run("""
//                Заведи в пакете ru.harness.demo новый класс SourceLocation с двумя полями:
//                packageName — имя пакета, className — имя класса без расширения.
//                Затем поменяй сам метод packageOf в классе TargetPractice так, чтобы он возвращал
//                SourceLocation вместо строки. Второй метод не заводи,
//                меняй существующий."""));
//        System.out.println(agent.run("""
//                Запусти тесты. Все ли прошли? Ответь на русском и как поправить?"""));
        // Прошлый прогон оставил ответы: убираем, чтобы видеть, что записал именно этот.
        for (String result : new String[] {"number", "count", "done"}) {
            Files.deleteIfExists(Path.of("target", result + ".txt"));
        }
        System.out.println(agent.run("""
                В папке for_demo/lesson-08 лежат три файла с заметками. Вот план, выполни его по шагам:
                1. Прочитай все три файла: for_demo/lesson-08/zametki-1.txt, for_demo/lesson-08/zametki-2.txt, for_demo/lesson-08/zametki-3.txt.
                2. Запиши в файл target/number.txt контрольное число из третьего файла.
                3. Запиши в файл target/count.txt, сколько файлов прочитано.
                4. Запиши в файл target/done.txt слово ГОТОВО.
                5. Прочитай target/done.txt и убедись, что слово на месте.
                6. Доложи одной строкой: ПЛАН ВЫПОЛНЕН."""));
    }
}
