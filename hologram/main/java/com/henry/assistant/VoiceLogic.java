package com.henry.assistant;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class VoiceLogic {
    private static final Pattern WAKE = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])(?:джарвис|джар вис|джервис|джервиса|джарвиса|генри|г[еэ]нри|jarvis|henry)(?![\\p{L}\\p{N}])");
    static String normalize(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[^\\p{L}\\p{N} ]"," ").replaceAll("\\s+"," ").trim();
    }
    static boolean hasWake(String s) { return WAKE.matcher(normalize(s)).find(); }
    static String afterWake(String s) {
        String n = normalize(s);
        Matcher m = WAKE.matcher(n);
        return m.find() ? n.substring(m.end()).trim() : "";
    }
    static String reply(String s) {
        String n = normalize(s);
        if(n.isEmpty()) return "Я на связи. Скажите команду.";
        if(n.contains("привет") || n.contains("здравствуй")) return "Здравствуйте. Система готова к работе.";
        if(n.contains("как дела") || n.contains("статус") || n.contains("провер")) return "Все демонстрационные системы работают. Связь установлена.";
        if(n.contains("который час") || n.contains("сколько времени") || n.equals("время"))
            return "Сейчас " + new java.text.SimpleDateFormat("HH:mm", new Locale("ru","RU")).format(new java.util.Date()) + ".";
        if(n.contains("кто ты")) return "Я Генри. Сейчас работаю в демонстрационном режиме. Искусственный интеллект пока не подключён.";
        return "Я услышал: " + n + ". Сейчас доступен только демонстрационный режим.";
    }
}
