package dev.opensesame;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class PhraseMatcher {

    private final List<String> longestFirst;

    public PhraseMatcher(Collection<String> phrases) {
        this.longestFirst = new ArrayList<>(new LinkedHashSet<>(phrases));
        this.longestFirst.sort(Comparator.comparingInt(PhraseMatcher::strippedLength).reversed());
    }

    public static String grammarJson(Collection<String> phrases) {
        JsonArray array = new JsonArray();
        phrases.forEach(array::add);
        array.add("[unk]");
        return array.toString();
    }

    public static String extractText(String voskJson) {
        if (voskJson == null || voskJson.isBlank())
            return "";
        try {
            JsonElement root = JsonParser.parseString(voskJson);
            if (root.isJsonObject()) {
                JsonObject object = root.getAsJsonObject();
                if (object.has("text") && object.get("text").isJsonPrimitive())
                    return object.get("text").getAsString();
            }
        } catch (RuntimeException ignored) {
        }
        return "";
    }

    public Set<String> match(String text) {
        String normalized = OpenSesameConfig.normalize(text);
        Set<String> found = new LinkedHashSet<>();
        if (normalized.isEmpty())
            return found;
        String[] words = normalized.split(" ");
        for (String phrase : longestFirst) {
            String target = phrase.replace(" ", "");
            for (int start = 0; start < words.length; start++) {
                StringBuilder joined = new StringBuilder();
                for (int end = start; end < words.length && words[end] != null
                        && joined.length() < target.length(); end++) {
                    joined.append(words[end]);
                    if (joined.toString().equals(target)) {
                        found.add(phrase);
                        Arrays.fill(words, start, end + 1, null);
                        break;
                    }
                }
            }
        }
        return found;
    }

    private static int strippedLength(String phrase) {
        return phrase.replace(" ", "").length();
    }
}
