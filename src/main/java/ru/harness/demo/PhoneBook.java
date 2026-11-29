package ru.harness.demo;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Мишень урока 11: поиск по чужому телефонному справочнику.
 *
 * <p>Справочник лежит в папке {@code phonebook}, по файлу на регион. Каждый файл —
 * JSON-массив плоских карточек. Данные чужие и не нормализованы: одно и то же поле
 * в разных карточках называется по-разному, например {@code phone} и {@code phone_number}.
 * Привести их к одному виду нельзя — искать приходится по всем названиям сразу.
 *
 * <p>Как и {@link TargetPractice}, после демонстрации возвращается на место:
 *
 * <pre>git checkout -- src/main/java/ru/harness/demo/PhoneBook.java</pre>
 */
public final class PhoneBook {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Словарь синонимов: каноническое поле → все его названия в справочнике. */
    private static final Map<String, List<String>> SYNONYMS = Map.of(
            "first_name", List.of("first_name", "fname", "given_name"),
            "last_name", List.of("last_name", "lname", "surname"),
            "phone", List.of("phone", "tel", "phone_number"),
            "address", List.of("address", "street"),
            "city", List.of("city", "city_name"),
            "zip", List.of("zip", "postal_code", "zip_code")
    );

    private PhoneBook() {
    }

    /**
     * Все карточки справочника, подходящие под критерии. Ищет по всем названиям из {@link #SYNONYMS}:
     * значение поля под любым его названием возвращает {@link #valueOf}.
     *
     * <p>{@code find(Path.of("phonebook"), Map.of("first_name", "Sarah", "last_name", "Connor"))}
     *
     * @param phonebook папка со справочником
     * @param criteria  поле → искомое значение. Поля: {@code first_name}, {@code last_name},
     *                  {@code phone}, {@code address}, {@code city}, {@code zip}. Карточка подходит,
     *                  если для каждого критерия {@code valueOf(card, поле)} равно искомому значению
     * @return подходящие карточки как есть, с их собственными названиями полей
     */
    public static List<Map<String, Object>> find(Path phonebook, Map<String, String> criteria) {
        List<Map<String, Object>> cards = readCards(phonebook);
        List<Map<String, Object>> result = new ArrayList<>();
        
        for (Map<String, Object> card : cards) {
            boolean match = true;
            for (Map.Entry<String, String> entry : criteria.entrySet()) {
                if (!Objects.equals(entry.getValue(), valueOf(card, entry.getKey()))) {
                    match = false;
                    break;
                }
            }
            if (match) {
                result.add(card);
            }
        }
        
        return result;
    }

    /** Все карточки из всех файлов справочника, как они записаны. */
    private static List<Map<String, Object>> readCards(Path phonebook) {
        List<Map<String, Object>> cards = new ArrayList<>();
        try (Stream<Path> files = Files.list(phonebook)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).sorted().toList()) {
                cards.addAll(JSON.readValue(Files.readString(file), new TypeReference<List<Map<String, Object>>>() {}));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return cards;
    }

    /**
     * Значение поля в карточке, под каким бы названием из {@link #SYNONYMS} оно ни было записано.
     *
     * @param field каноническое поле, например {@code city}
     * @return значение или {@code null}, если поля в карточке нет ни под одним названием
     */
    private static Object valueOf(Map<String, Object> card, String field) {
        if (card.containsKey(field)) {
            return card.get(field);
        }
        for (String name : SYNONYMS.getOrDefault(field, List.of())) {
            if (card.containsKey(name)) {
                return card.get(name);
            }
        }
        return null;
    }
}
