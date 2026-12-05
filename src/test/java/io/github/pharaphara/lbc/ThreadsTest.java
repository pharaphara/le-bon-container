package io.github.pharaphara.lbc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.pharaphara.lbc.site.Shapes;
import io.github.pharaphara.lbc.store.Store;
import io.github.pharaphara.lbc.store.Threads;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Conversations on disk: numbers that do not move, and a record that only grows. */
class ThreadsTest {

    @TempDir
    Path dir;

    private Threads talk() {
        return new Threads(dir);
    }

    private static List<Shapes.Msg> messagesOf(String fixture) {
        Shapes.Reading r = Shapes.thread(Fixtures.object(fixture));
        return r.convos().get(0).messages();
    }

    @Test
    void numbersDoNotMoveWhenAConversationGrows() {
        Threads t = talk();
        List<Shapes.Msg> thirteen = messagesOf("thread-thirteen.json");
        t.create("camille", Map.of("who", "Camille", "adId", "1000000001"));
        t.add("camille", thirteen);
        List<Threads.Message> before = t.load("camille");
        assertEquals(13, before.size());

        // The fourteenth message, built from the thirteenth rather than kept in a
        // second fixture: two copies of the same conversation would drift apart and
        // the drift would be invisible.
        List<Shapes.Msg> fourteen = new ArrayList<>(thirteen);
        fourteen.add(new Shapes.Msg(null, "2026-09-23 08:00:00", "them",
                "Finalement je peux descendre a 330, dites moi.", 3));
        t.add("camille", fourteen);

        List<Threads.Message> after = t.load("camille");
        assertEquals(14, after.size(), "one new message, and the other thirteen were seen again");
        for (int i = 0; i < 13; i++) {
            assertEquals(before.get(i).n(), after.get(i).n(),
                    "message " + before.get(i).n() + " was renumbered, which breaks the one"
                            + " promise this store makes");
            assertEquals(before.get(i).key(), after.get(i).key());
        }
        assertEquals(14, after.get(13).n());
    }

    @Test
    void readingTheSameConversationTwiceAddsNothing() {
        Threads t = talk();
        t.create("camille", Map.of("who", "Camille"));
        Threads.Added first = t.add("camille", messagesOf("thread-thirteen.json"));
        Threads.Added again = t.add("camille", messagesOf("thread-thirteen.json"));
        assertEquals(13, first.fresh());
        assertEquals(0, again.fresh());
        assertEquals(13, again.duplicates());
    }

    @Test
    void aMessageKeepsTheSameKeyAcrossTwoReadings() {
        // Pinned by value, because this is what a number is attached to. A key that
        // moved with whitespace would renumber a conversation on every refresh, and a
        // rendered page and a data call do disagree about whitespace.
        String one = Threads.key("you", "2026-09-14 17:20:00", "Bonjour,  est-il   disponible ?");
        String two = Threads.key("you", "2026-09-14 17:20:00", "Bonjour, est-il disponible ?");
        assertEquals(one, two, "squeezed first, so spacing cannot renumber a conversation");
        assertEquals(16, one.length());
    }

    @Test
    void theRecordOnlyEverGrows() throws IOException {
        Threads t = talk();
        t.journal(new Threads.Ledger(null, "a1", "attempt", "camille", "325", "reply",
                13, 0, false, "typing", "Bonjour"));
        long afterOne = Files.size(dir.resolve(".talk/sent.jsonl"));
        t.journal(new Threads.Ledger(null, "a1", "outcome", "camille", "325", "reply",
                13, 14, true, "ok", "Bonjour"));
        long afterTwo = Files.size(dir.resolve(".talk/sent.jsonl"));
        assertTrue(afterTwo > afterOne, "the second line was written beside the first");
        assertEquals(2, t.sent(0).size());
        assertEquals("attempt", t.sent(0).get(0).half());
        assertEquals("outcome", t.sent(0).get(1).half());
        assertTrue(t.unresolved().isEmpty(), "the attempt was answered");
    }

    @Test
    void anAttemptWithNoOutcomeStaysVisible() {
        // The whole reason the record is written in two halves. A send that crashed
        // between the click and the re-read is exactly what somebody needs to find,
        // and a record rewritten in place would have erased it.
        Threads t = talk();
        t.journal(new Threads.Ledger(null, "a1", "attempt", "camille", "325", "reply",
                13, 0, false, "typing", "Bonjour"));
        t.journal(new Threads.Ledger(null, "a2", "attempt", "alex", "299", "contact",
                0, 0, false, "typing", "Bonjour"));
        t.journal(new Threads.Ledger(null, "a2", "outcome", "alex", "299", "contact",
                0, 1, true, "ok", "Bonjour"));
        List<Threads.Ledger> open = t.unresolved();
        assertEquals(1, open.size());
        assertEquals("a1", open.get(0).attempt());
    }

    @Test
    void theFullTextIsKeptAndNeverClipped() {
        Threads t = talk();
        String long_ = "x".repeat(5000);
        t.journal(new Threads.Ledger(null, "a1", "outcome", "camille", "325", "reply",
                1, 2, true, "ok", long_));
        assertEquals(5000, t.sent(0).get(0).text().length(),
                "the exact words are the whole leverage of a negotiation");
    }

    @Test
    void theCapCountsTodayAndNothingElse() {
        Threads t = talk();
        t.noteOpened("1000000001", "camille");
        t.noteOpened("1000000002", "alex");
        assertEquals(2, t.openedToday());
        assertTrue(t.everOpened("1000000001"));
        assertFalse(t.everOpened("4040404040"));
    }

    @Test
    void yesterdaysConversationsDoNotCountAgainstToday() throws IOException {
        Threads t = talk();
        t.noteOpened("1000000001", "camille");
        Path f = dir.resolve(".talk/opened.tsv");
        Files.writeString(f, LocalDate.now().minusDays(1) + "\t09:00\t111\told\n"
                + Files.readString(f));
        assertEquals(1, t.openedToday(), "the line from yesterday is on record and not counted");
        assertTrue(t.everOpened("111"), "but it still counts as an ad already written about");
    }

    @Test
    void theCapSurvivesARestart() {
        // A second instance over the same directory IS the restart: the count is
        // derived from the lines of a file rather than held in memory, which is why
        // restarting cannot hand back a free attempt.
        talk().noteOpened("1000000001", "camille");
        talk().noteOpened("1000000002", "alex");
        assertEquals(2, new Threads(dir).openedToday());
    }

    @Test
    void aConversationNumberDoesNotMoveEither() {
        Threads t = talk();
        assertEquals(1, t.numberFor("camille"));
        assertEquals(2, t.numberFor("alex"));
        assertEquals(1, t.numberFor("camille"), "asked twice, answered the same");
        // A mailbox is listed newest first, so a position means something different
        // every time somebody writes to you.
        assertEquals(1, new Threads(dir).numberFor("camille"));
        assertEquals("camille", t.find("1").orElseThrow());
        assertTrue(t.find("9").isEmpty());
    }

    @Test
    void listingTheConversationsWritesNothing() throws IOException {
        // status lists the conversations too, and a tool somebody calls to find out
        // why something is broken must not write to the directory that may well be
        // the broken thing. Numbering is a write, so it happens where a write is
        // expected and not in a listing.
        Threads t = talk();
        t.create("camille", Map.of("who", "Camille"));
        t.create("alex", Map.of("who", "Alex"));
        Path registry = dir.resolve(".talk/convos.tsv");
        assertFalse(Files.exists(registry), "nothing has asked for a number yet");

        List<Threads.ThreadInfo> listed = t.threads();
        assertEquals(2, listed.size());
        assertFalse(Files.exists(registry), "listing them created the registry");
        assertEquals(0, listed.get(0).n(), "an unnumbered conversation reads as zero");

        t.numberTheRest();
        assertTrue(Files.exists(registry));
        for (Threads.ThreadInfo info : t.threads()) {
            assertTrue(info.n() > 0, info.slug() + " was left without a number");
        }
        // And a second pass hands out nothing new, so a number still does not move.
        long size = Files.size(registry);
        t.numberTheRest();
        assertEquals(size, Files.size(registry));
    }

    @Test
    void conversationsAreInvisibleToTheSearchesAndSurvivePruning() {
        // Checked rather than assumed, because this is the kind of thing a later
        // change to pruning would break in silence, and the loss would be a
        // negotiation rather than a cache.
        Threads t = talk();
        t.create("camille", Map.of("who", "Camille"));
        t.add("camille", messagesOf("thread-thirteen.json"));

        Store store = new Store(dir);
        store.create("vtt-electrique-8778", Map.of("demand", "vtt electrique"));
        assertEquals(1, store.searches().size(),
                "a conversation is not a search and must not be listed as one");

        store.prune(0, 0);
        assertTrue(t.exists("camille"), "pruning the searches took a conversation with it");
        assertEquals(13, t.load("camille").size());
    }

    @Test
    void noSearchCanEverLandInTheConversationsFolder() {
        // Store.slug turns everything that is not a letter or a digit into a dash and
        // then trims the dashes, so it cannot produce a name that starts with a dot.
        // That is what keeps the two sets of folders apart, whatever anyone calls a
        // search.
        for (String nasty : List.of(".talk", "..", "./.talk", "  .talk  ", "-.talk-")) {
            String slug = Store.slugify(nasty, nasty);
            assertFalse(slug.startsWith("."),
                    "\"" + nasty + "\" slugified to \"" + slug + "\"");
        }
    }
}
