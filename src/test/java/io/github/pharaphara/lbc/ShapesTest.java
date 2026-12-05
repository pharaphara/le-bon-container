package io.github.pharaphara.lbc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.pharaphara.lbc.site.Shapes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Recognising a mailbox, and knowing when you have not.
 *
 * <p>The test that carries this file is {@link #anUnrecognisablePageIsNeverAnEmptyInbox}.
 * Everything else is a conversation being read correctly, which is nice to have;
 * that one is the property the whole feature rests on, because a page nobody can
 * read and a mailbox with nothing in it are the two answers that look identical
 * from outside and mean opposite things.
 */
class ShapesTest {

    @Test
    void aMailboxIsRecognisedByItsShape() {
        Shapes.Reading r = Shapes.inbox(Fixtures.object("inbox-rendered.json"));
        assertEquals("ok", r.state());
        assertEquals(2, r.convos().size());
        assertEquals("Camille", r.convos().get(0).who());
        assertEquals("1000000001", r.convos().get(0).adId());
        assertEquals("c-7781", r.convos().get(0).id());
    }

    @Test
    void theSameMailboxWithEveryKeyRenamed() {
        // Not a nicety. If this passes, the reader is working on shape; if it only
        // ever passed on the first fixture, it would be following a path of keys and
        // would quietly find nothing the day the site renames one.
        Shapes.Reading named = Shapes.inbox(Fixtures.object("inbox-rendered.json"));
        Shapes.Reading renamed = Shapes.inbox(Fixtures.object("inbox-renamed.json"));
        assertEquals("ok", renamed.state());
        assertEquals(named.convos().size(), renamed.convos().size());
        assertEquals("Camille", renamed.convos().get(0).who());
        assertEquals("1000000001", renamed.convos().get(0).adId());
    }

    @Test
    void anUnrecognisablePageIsNeverAnEmptyInbox() {
        Shapes.Reading r = Shapes.inbox(Fixtures.object("inbox-unknown.json"));
        assertEquals("unknown_structure", r.state());
        assertNotEquals("inbox_empty", r.state(),
                "an unreadable page must not borrow the name of an ordinary empty mailbox");
        assertTrue(r.convos().isEmpty());
        assertFalse(r.usable());
        // The keys it did see are the whole point: they turn a dead end into
        // something somebody can measure in one pass instead of guessing.
        assertTrue(r.keys().contains("featureFlags"),
                "the keys the page exposed have to come back, or nobody can tell what it"
                        + " became: " + r.keys());
        assertFalse(r.missing().isEmpty(), "it has to say what it looked for");
    }

    @Test
    void aSearchPageIsNotAMailboxEither() {
        // next-data-renamed.json was already in the repository and no test read it: it
        // froze a results page whose keys the site had renamed, which is the same
        // problem this reader exists for. Put to work here, it pins the other half of
        // the property: a page that is readable but is simply not a mailbox must come
        // back as unreadable rather than as nothing.
        Shapes.Reading r = Shapes.inbox(Fixtures.object("next-data-renamed.json"));
        assertEquals("unknown_structure", r.state());
        assertTrue(r.convos().isEmpty());
        assertFalse(r.keys().isEmpty(), "it still has to say what the page did carry");
    }

    @Test
    void anEmptyMailboxSaysSoAndIsNotTheSameAnswer() {
        Shapes.Reading r = Shapes.inbox(Fixtures.object("inbox-empty.json"));
        assertEquals("inbox_empty", r.state());
        assertTrue(r.convos().isEmpty());
        // Measured, not imagined: on 14 September 2026 the account this was built
        // against had exactly this, an empty mailbox and no conversation at all.
        assertNotEquals("unknown_structure", r.state());
    }

    @Test
    void aThreadReadsEveryMessageAndWhoWroteIt() {
        Shapes.Reading r = Shapes.thread(Fixtures.object("thread-thirteen.json"));
        assertEquals("ok", r.state());
        assertEquals(13, r.count(), "the real conversation had thirteen messages");
        assertTrue(r.countable());
        assertEquals("you", r.convos().get(0).messages().get(0).side());
        assertEquals("them", r.convos().get(0).messages().get(1).side());
        Shapes.Msg last = r.last();
        assertEquals("you", last.side());
        assertTrue(last.body().contains("300"), "the closing message named the price");
    }

    @Test
    void aThreadThatDoesNotSayWhoWroteWhatCannotBeRepliedTo() {
        Shapes.Reading r = Shapes.thread(Fixtures.object("thread-partial.json"));
        assertEquals("partial_structure", r.state());
        // This is what stops a send. Confirming one means counting our own messages
        // before and after, and a reading that cannot tell them apart cannot count.
        assertFalse(r.countable());
        assertTrue(r.missing().stream().anyMatch(m -> m.contains("who")),
                "it has to name the signal that was missing: " + r.missing());
        assertEquals("unknown", r.convos().get(0).messages().get(0).side());
    }

    @Test
    void aBooleanAboutThemReadsTheOtherWayRound() {
        // A field called is_me and a field called is_from_partner carry the same
        // boolean and mean opposite things. Reading either one straight would label
        // every message in the conversation backwards, which is the kind of bug that
        // quotes a seller their own words back as if they were ours.
        Map<String, Object> mine = message("is_me", true);
        Map<String, Object> theirs = message("own", false);
        assertEquals("you", Shapes.thread(wrap(mine)).convos().get(0).messages().get(0).side());
        assertEquals("them", Shapes.thread(wrap(theirs)).convos().get(0).messages().get(0).side());
    }

    @Test
    void aPageHoldingSeveralConversationsIsReadForTheOneAskedFor() {
        // A conversation page carries the list down the side as well, each entry
        // with its own last message. Counting those as part of the open conversation
        // would be wrong by exactly the number of other conversations, and that count
        // is what a send is confirmed against.
        Map<String, Object> both = Fixtures.object("inbox-rendered.json");
        Shapes.Reading second = Shapes.thread(both, "c-2104");
        assertEquals("ok", second.state());
        assertEquals(1, second.count(), "only the messages of the conversation asked for");
        assertEquals("Dominique", second.convos().get(0).who());
        assertEquals("them", second.last().side());

        Shapes.Reading first = Shapes.thread(both, "c-7781");
        assertEquals("Camille", first.convos().get(0).who());
        assertEquals("you", first.last().side());
    }

    @Test
    void severalConversationsAndNoWayToTellWhichIsRefused() {
        // Guessing which conversation is the open one would be guessing the one
        // number everything downstream depends on.
        Map<String, Object> both = Fixtures.object("inbox-rendered.json");
        for (String unhelpful : new String[] {null, "c-nowhere"}) {
            Shapes.Reading r = Shapes.thread(both, unhelpful);
            assertEquals("unknown_structure", r.state());
            assertFalse(r.countable());
            assertTrue(r.missing().get(0).contains("2 conversations"),
                    "it has to say how many it found: " + r.missing());
        }
    }

    @Test
    void theWalkStopsInsteadOfRunningForever() {
        // A blob can be pathological, and a reader that never returns is worse than
        // one that returns something short and says so.
        Map<String, Object> deep = new LinkedHashMap<>();
        Map<String, Object> cursor = deep;
        for (int i = 0; i < 200; i++) {
            Map<String, Object> next = new LinkedHashMap<>();
            cursor.put("down", next);
            cursor = next;
        }
        cursor.put("body", "buried");
        cursor.put("created_at", "2026-01-01 00:00:00");
        cursor.put("is_me", true);
        Shapes.Reading r = Shapes.thread(deep);
        assertSame(String.class, r.state().getClass(), "it returned at all, which is the test");
    }

    private static Map<String, Object> message(String whoKey, Object whoValue) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "m-1");
        m.put("created_at", "2026-09-14 17:20:00");
        m.put(whoKey, whoValue);
        m.put("body", "Bonjour, votre table est-elle toujours disponible ?");
        return m;
    }

    private static Map<String, Object> wrap(Map<String, Object> message) {
        List<Object> msgs = new ArrayList<>();
        msgs.add(message);
        Map<String, Object> convo = new LinkedHashMap<>();
        convo.put("id", "c-1");
        convo.put("messages", msgs);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("conversation", convo);
        return props;
    }
}
