package com.stemotion.domain.curriculum;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Brings the spellings a teacher types and the ones the programme prints to one form. */
final class CurriculumText {
    private CurriculumText() {}

    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");
    /** "hóa", "thủy" are typed; "hoá", "thuỷ" are printed. */
    private static final Pattern TONE_ON_GLIDE = Pattern.compile("(?<![\\p{L}])(\\p{L}*?)([óòỏõọ])([ae])(?!\\p{L})|(?<![\\p{L}])(\\p{L}*?)([úùủũụ])(y)(?!\\p{L})");
    /** "vật lý", "kỹ thuật" are typed; "vật lí", "kĩ thuật" are printed. */
    private static final Pattern FINAL_Y = Pattern.compile("(?<![\\p{L}])([hklmst])([yýỳỷỹỵ])(?!\\p{L})");
    private static final Map<Character, String> TONES = Map.of(
        'a', "áàảãạ", 'e', "éèẻẽẹ", 'y', "ýỳỷỹỵ", 'i', "íìỉĩị", 'o', "óòỏõọ", 'u', "úùủũụ");

    /**
     * Names teachers still type, and the ones the 2018 programme prints instead. Keys are in {@link #words} form;
     * CurriculumCatalogTest checks that every printed name really occurs in the programme.
     */
    static final Map<String, String> PRINTED_NAMES = Map.ofEntries(
        Map.entry("ôm", "ohm"), Map.entry("niu tơn", "newton"), Map.entry("pi ta go", "pythagore"),
        Map.entry("pytago", "pythagore"), Map.entry("pythagoras", "pythagore"), Map.entry("ác si mét", "archimedes"),
        Map.entry("acsimet", "archimedes"), Map.entry("vi ét", "viète"), Map.entry("viet", "viète"),
        Map.entry("ta lét", "thalès"), Map.entry("talet", "thalès"), Map.entry("cu lông", "coulomb"),
        Map.entry("fa ra đây", "faraday"), Map.entry("bôi lơ", "boyle"), Map.entry("mômen", "moment"),
        Map.entry("momen", "moment"), Map.entry("êlectron", "electron"), Map.entry("prôtêin", "protein"),
        Map.entry("adn", "dna"), Map.entry("arn", "rna"), Map.entry("enzim", "enzyme"), Map.entry("glucôzơ", "glucose"),
        Map.entry("glucozơ", "glucose"), Map.entry("axit", "acid"), Map.entry("bazơ", "base"),
        Map.entry("hiđro", "hydrogen"), Map.entry("nitơ", "nitrogen"), Map.entry("lưu huỳnh", "sulfur"),
        Map.entry("natri", "sodium"), Map.entry("cacbon", "carbon"), Map.entry("ancol", "alcohol"),
        Map.entry("anđehit", "aldehyde"), Map.entry("este", "ester"), Map.entry("ankan", "alkane"));

    /** The phrase with old names replaced by the printed ones; the same phrase when it has none. */
    static String withPrintedNames(String words, boolean unmarked) {
        String s = words;
        for (Map.Entry<String, String> name : PRINTED_NAMES.entrySet()) {
            String from = unmarked ? withoutMarks(name.getKey()) : name.getKey();
            String to = unmarked ? withoutMarks(name.getValue()) : name.getValue();
            s = s.replace(" " + from + " ", " " + to + " ");
        }
        return s;
    }

    /** Lower case words separated by one space, with a space at both ends so whole words can be looked up. */
    static String words(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        s = " " + NOT_WORD.matcher(s).replaceAll(" ").trim() + " ";
        s = TONE_ON_GLIDE.matcher(s).replaceAll(m -> Matcher.quoteReplacement(m.group(2) != null
            ? m.group(1) + "o" + sameTone('o', m.group(2), m.group(3))
            : m.group(4) + "u" + sameTone('u', m.group(5), m.group(6))));
        return FINAL_Y.matcher(s).replaceAll(m -> Matcher.quoteReplacement(m.group(1)
            + ("y".equals(m.group(2)) ? "i" : sameTone('y', m.group(2), "i"))));
    }

    static String withoutMarks(String words) {
        return Normalizer.normalize(words, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace('đ', 'd');
    }

    private static String sameTone(char from, String marked, String to) {
        return String.valueOf(TONES.get(to.charAt(0)).charAt(TONES.get(from).indexOf(marked)));
    }
}
