package com.lowdragmc.photon;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * en_us and zh_cn translate the same keys, each once: a key missing in zh_cn shows English in the Chinese UI, as
 * Animated glTF did, and one only in zh_cn shows the raw key in English.
 */
class LangParityTest {

    private static JsonObject lang(String name) throws IOException {
        try (var in = new InputStreamReader(Objects.requireNonNull(
                LangParityTest.class.getResourceAsStream("/assets/photon/lang/" + name + ".json")), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    @Test
    void everyEnglishKeyIsTranslated() throws IOException {
        var en = lang("en_us");
        var zh = lang("zh_cn");
        var missing = en.keySet().stream().filter(key -> !zh.has(key)).toList();
        assertTrue(missing.isEmpty(), "zh_cn.json lacks " + missing);
    }

    @Test
    void everyChineseKeyIsInEnglish() throws IOException {
        var en = lang("en_us");
        var zh = lang("zh_cn");
        var missing = zh.keySet().stream().filter(key -> !en.has(key)).toList();
        assertTrue(missing.isEmpty(), "en_us.json lacks " + missing);
    }

    /** A repeated key parses fine, the last one silently winning. */
    @Test
    void noKeyTwice() throws IOException {
        for (var name : List.of("en_us", "zh_cn")) {
            var seen = new HashSet<String>();
            var repeated = new TreeSet<String>();
            try (var reader = new JsonReader(new InputStreamReader(Objects.requireNonNull(
                    LangParityTest.class.getResourceAsStream("/assets/photon/lang/" + name + ".json")), StandardCharsets.UTF_8))) {
                reader.beginObject();
                while (reader.hasNext()) {
                    var key = reader.nextName();
                    if (!seen.add(key)) repeated.add(key);
                    reader.skipValue();
                }
            }
            assertTrue(repeated.isEmpty(), name + ".json repeats " + repeated);
        }
    }
}
