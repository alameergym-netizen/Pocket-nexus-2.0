package com.limelight.pocket.keyboard;

import android.app.Application;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/** What the controller keyboard suggests, from the word lists as they ship. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class SuggesterTest {

    private final Suggester words = new Suggester();

    @Before
    public void read() throws Exception {
        words.read(name -> RuntimeEnvironment.getApplication().getAssets().open("keyboard/" + name));
        assertTrue(words.ready());
    }

    private String first(String before) {
        List<Suggestion> all = words.suggest(before, "en", false);
        return all.isEmpty() ? "" : all.get(0).text;
    }

    private boolean offers(String before, String word) {
        for (Suggestion s : words.suggest(before, Words.arabic(before) ? "ar" : "en", false)) {
            if (s.text.equals(word)) {
                return true;
            }
        }
        return false;
    }

    @Test
    public void itFinishesTheWord() {
        assertEquals("what", first("wha"));
        assertEquals("what", first("so wha"));
        assertTrue(offers("gam", "game"));
        assertTrue(offers("contr", "controller"));
        assertTrue(offers("cyb", "Cyberpunk"));
        assertEquals("مرحبا", first("مرح"));
        assertTrue(offers("شكر", "شكرا"));
        assertTrue(offers("المبا", "المباراة"));
        assertTrue(offers("مبرو", "مبروك"));
    }

    @Test
    public void whatCameBeforeMatters() {
        assertEquals("ring", first("elden "));
        assertEquals("redemption", first("red dead r"));
        assertTrue(offers("call of ", "duty"));
        assertTrue(offers("كيف ح", "حالك"));
        assertTrue(offers("السلام ", "عليكم"));
    }

    @Test
    public void whatWasLeftOutComesBack() {
        assertEquals("don't", first("dont"));
        assertEquals("I", first("i"));
        assertEquals("I'm", first("im"));
        assertTrue("a hamza", offers("انا", "أنا"));
    }

    @Test
    public void itSeesPastASlip() {
        assertEquals("the", first("hte"));
        assertEquals("receive", first("recieve"));
        assertTrue(offers("helo", "hello"));
        assertTrue(offers("ganme", "game"));
        assertTrue(offers("thnaks", "thanks"));
    }

    @Test
    public void capitalsAreKept() {
        assertEquals("What", first("Wha"));
        assertEquals("WHAT", first("WHA"));
        List<Suggestion> next = words.suggest("elden ", "en", true);
        assertEquals("Ring", next.get(0).text);
    }

    @Test
    public void neverMoreThanThreeNeverTwiceNeverWhatStandsThere() {
        for (String before : new String[]{"a", "th", "the", "love", "Good ", "fire", "red ", "x", "ال", "وال", "شكرا ", "م", "بدي "}) {
            boolean ar = Words.arabic(before);
            List<Suggestion> all = words.suggest(before, ar ? "ar" : "en", false);
            assertTrue(before + " " + all, all.size() <= Suggester.MOST);
            assertFalse(before, all.isEmpty());
            HashSet<String> seen = new HashSet<>();
            for (Suggestion s : all) {
                assertTrue("twice " + s + " for " + before, seen.add(s.text));
                assertNotEquals(Words.at(before).typed, s.text);
                assertEquals("it takes the place of what is typed", Words.at(before).typed.length(), s.over);
            }
        }
    }

    @Test
    public void nothingInsideAnAddressOrANumber() {
        assertTrue(words.suggest("www.exam", "en", false).isEmpty());
        assertTrue(words.suggest("192.168.a", "en", false).isEmpty());
        assertTrue(words.suggest("user@ho", "en", false).isEmpty());
    }

    @Test
    public void aWordWithAnEmojiOffersItLast() {
        List<Suggestion> all = words.suggest("love", "en", false);
        assertEquals(Suggestion.EMOJI, all.get(all.size() - 1).kind);
        assertEquals(4, all.get(all.size() - 1).over);
        all = words.suggest("love ", "en", false);
        assertEquals(Suggestion.EMOJI, all.get(all.size() - 1).kind);
        assertEquals("after the space it is added", 0, all.get(all.size() - 1).over);
    }

    @Test
    public void theLanguageOfTheLettersCounts() {
        for (Suggestion s : words.suggest("كي", "en", false)) {
            assertTrue(s.text, s.kind == Suggestion.EMOJI || Words.arabic(s.text));
        }
        for (Suggestion s : words.suggest("ho", "ar", false)) {
            assertFalse(s.text, Words.arabic(s.text));
        }
    }

    @Test
    public void yourOwnWordsAreLearnedTheSecondTime() {
        assertFalse(offers("zorb", "zorblax"));
        words.finished("hey zorblax");
        assertFalse("once could be a slip", offers("zorb", "zorblax"));
        words.finished("hey zorblax");
        assertEquals("zorblax", first("zorb"));
        assertEquals("what you say after a word comes first", "zorblax", first("hey "));

        // Written down, and read again
        LearnedWords again = new LearnedWords();
        assertTrue(words.learned.changed());
        again.load(words.learned.save());
        assertFalse(words.learned.changed());
        assertEquals(2, again.count("zorblax"));
        assertEquals(Arrays.asList("zorblax"), again.after("Hey"));

        words.learned.forget();
        assertFalse(offers("zorb", "zorblax"));
    }

    @Test
    public void aWordTakenBackIsNotLearned() {
        words.picked("my zorb", "zorblax");
        words.picked("my zorb", "zorblax");
        assertEquals(Arrays.asList("zorblax"), words.learned.after("my"));
        words.unpicked("my zorb", "zorblax");
        assertEquals(1, words.learned.count("zorblax"));
        assertTrue(words.learned.after("my").isEmpty());
        words.unpicked("my zorb", "zorblax");
        assertEquals(0, words.learned.count("zorblax"));
    }

    @Test
    public void aSentencesCapitalIsNotLearned() {
        words.finished("Zorblax");
        words.finished("Fine. Zorblax");
        assertEquals(2, words.learned.count("zorblax"));
        words.finished("English");
        assertEquals("a name keeps its own", 1, words.learned.count("English"));
        words.finished("hey Zorblax");
        assertEquals(1, words.learned.count("Zorblax"));
    }

    @Test
    public void onlyWordsAreLearned() {
        for (String not : new String[]{"x", "aaaaaah", "p4ssword", "a.b", "1234", ""}) {
            words.finished("hey " + not);
        }
        assertFalse(words.learned.changed());
        assertTrue(LearnedWords.fit("don't"));
        assertFalse(LearnedWords.fit("abcdefghijklmnopqrstuvwxyz"));
    }

    @Test
    public void aSpellingOfYoursIsLeftAlone() {
        assertTrue(offers("انا", "أنا"));
        words.finished("انا");
        words.finished("انا");
        assertFalse("you write it so", offers("انا", "أنا"));
    }

    @Test
    public void addressesAreFinished() {
        assertEquals("@gmail.com", Suggester.mail("me").get(0).text);
        Suggestion gmail = Suggester.mail("me@gm").get(0);
        assertEquals("gmail.com", gmail.text);
        assertEquals(2, gmail.over);
        assertTrue(Suggester.mail("me@gmail.com").isEmpty());
        assertEquals("www.", Suggester.site("").get(0).text);
        assertEquals(".com", Suggester.site("example").get(0).text);
        assertEquals(".com", Suggester.site("https://www.example").get(0).text);
        assertEquals("com", Suggester.site("example.c").get(0).text);
        assertEquals(1, Suggester.site("example.c").get(0).over);
        assertTrue(Suggester.site("example.com/a").isEmpty());
        assertTrue(Suggester.site("https:").isEmpty());
    }

    @Test
    public void theAppsOwnNamesCome() {
        List<String> games = Arrays.asList("Elden Ring", "Cyberpunk 2077", "Red Dead Redemption 2", "Dead Cells");
        List<Suggestion> found = Suggester.names(games, "dead");
        assertEquals("what begins with it comes first", "Dead Cells", found.get(0).text);
        assertEquals("Red Dead Redemption 2", found.get(1).text);
        assertEquals(2, found.size());
        assertEquals(Suggestion.APP, found.get(0).kind);
        assertTrue(Suggester.names(games, "").isEmpty());
        assertTrue("it stands there already", Suggester.names(games, "elden ring").isEmpty());
    }

    @Test
    public void whereTheCursorStands() {
        Words.Place at = Words.at("I don't kno");
        assertEquals("kno", at.typed);
        assertEquals("don't", at.last);
        assertEquals("I", at.second);
        assertFalse(at.opens);
        at = Words.at("Fine. ");
        assertEquals("", at.typed);
        assertEquals("", at.last);
        assertTrue(at.opens);
        assertTrue(Words.at("").opens);
        assertTrue(Words.at("one\nTw").opens);
        assertFalse("a list goes on", Words.at("one, tw").opens);
        assertFalse(Words.at("file.tx").free);
    }

    @Test
    public void oneWordHoweverItIsSpelled() {
        assertEquals("dont", Words.fold("Don\u2019t"));
        assertEquals(Words.fold("اريد"), Words.fold("أُرِيد"));
        assertEquals(Words.fold("مدرسه"), Words.fold("مدرسة"));
        assertEquals(Words.fold("علي"), Words.fold("على"));
    }

    @Test
    public void theFormsGrowRight() {
        assertEquals("stopped", Lexicon.english("stop", 'D'));
        assertEquals("tries", Lexicon.english("try", 's'));
        assertEquals("watches", Lexicon.english("watch", 's'));
        assertEquals("making", Lexicon.english("make", 'g'));
        assertEquals("seeing", Lexicon.english("see", 'g'));
        assertEquals("dying", Lexicon.english("die", 'g'));
        assertEquals("easily", Lexicon.english("easy", 'y'));
        assertEquals("possibly", Lexicon.english("possible", 'y'));
        assertEquals("uniquely", Lexicon.english("unique", 'y'));
        assertEquals("safely", Lexicon.english("safe", 'y'));
        assertEquals("truly", Lexicon.english("true", 'y'));
        assertEquals("basically", Lexicon.english("basic", 'y'));
        List<String> now = Arrays.asList(Lexicon.arabicNow("كتب"));
        assertTrue(now.contains("أكتب") && now.contains("بيكتب") && now.contains("يكتبوا"));
        List<String> past = Arrays.asList(Lexicon.arabicPast("حكى"));
        assertTrue(past.contains("حكيت") && past.contains("حكوا"));
    }

    @Test
    public void everyEmojiIsOnThePageOnce() {
        HashSet<String> seen = new HashSet<>();
        int all = 0;
        for (Emoji.Group group : Emoji.groups(RuntimeEnvironment.getApplication())) {
            assertFalse(group.all.isEmpty());
            for (String one : group.all) {
                assertTrue("twice " + one, seen.add(one));
                all++;
            }
        }
        assertTrue("" + all, all == 0 || all > 100);
    }
}
