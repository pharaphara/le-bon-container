package io.github.pharaphara.lbc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.pharaphara.lbc.browser.Browser;
import io.github.pharaphara.lbc.site.Messages;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A mailbox is looked for in two places, and only one of them may say "empty".
 *
 * <p>A mailbox the server renders carries its conversations in the page. One the
 * browser draws carries nothing there, asks for them once it is open, and has them
 * in the answer. Both are read, and what an answer looks like decides whether it is
 * the mailbox, never where it came from.
 *
 * <p>The asymmetry is the point of this file. An answer the page received can make
 * a reading better. It can never make one emptier, because a stray answer with an
 * empty list under a likely name must not be able to turn a page nobody could read
 * into a mailbox with nothing in it.
 */
class ChooseTest {

    private static final String SOMEWHERE = "https://api.example.invalid/somewhere";

    /** A page the browser draws: its own data says nothing about a mailbox. */
    private static Map<String, Object> shell() {
        return Fixtures.object("inbox-unknown.json");
    }

    private static Browser.Heard heard(String fixture) {
        return new Browser.Heard(SOMEWHERE, Fixtures.object(fixture));
    }

    @Test
    void theMailboxIsFoundInAnAnswerWhenThePageCarriesNone() {
        Messages.Choice c = Messages.choose(shell(), List.of(heard("inbox-rendered.json")),
                true, null);
        assertEquals("ok", c.reading().state());
        assertEquals(2, c.reading().convos().size());
        assertTrue(c.source().contains(SOMEWHERE),
                "where a reading came from is the first question when it looks wrong: "
                        + c.source());
    }

    @Test
    void thePageIsPreferredWhenItCarriesTheMailbox() {
        Messages.Choice c = Messages.choose(Fixtures.object("inbox-rendered.json"),
                List.of(heard("inbox-renamed.json")), true, null);
        assertEquals("ok", c.reading().state());
        assertEquals("the page's own data", c.source());
    }

    @Test
    void anAnswerAmongOthersIsPickedByItsShape() {
        // The page receives a dozen answers while opening: who is signed in, what is
        // being advertised, the mailbox. Nothing says which is which but the shape.
        Messages.Choice c = Messages.choose(shell(), List.of(
                new Browser.Heard(SOMEWHERE + "/me", Map.of("user", Map.of("logged", true))),
                new Browser.Heard(SOMEWHERE + "/flags", List.of("a", "b")),
                heard("inbox-renamed.json")), true, null);
        assertEquals("ok", c.reading().state());
        assertEquals("Camille", c.reading().convos().get(0).who());
    }

    @Test
    void aStrayEmptyListCannotTurnAnUnreadablePageIntoAnEmptyMailbox() {
        // The one confusion this whole feature exists to prevent. An answer about
        // something else entirely, carrying an empty list under a likely name, is
        // exactly what would otherwise report "you have no messages" about a mailbox
        // nobody managed to read.
        Map<String, Object> stray = new LinkedHashMap<>();
        stray.put("messages", List.of());
        Messages.Choice c = Messages.choose(shell(),
                List.of(new Browser.Heard(SOMEWHERE + "/notifications", stray)), true, null);
        assertEquals("unknown_structure", c.reading().state(),
                "only the page itself may say the mailbox is empty");
        assertTrue(c.reading().keys().contains("featureFlags"),
                "and the keys reported are still the page's own: " + c.reading().keys());
    }

    @Test
    void thePageItselfMayStillSayEmpty() {
        Messages.Choice c = Messages.choose(Fixtures.object("inbox-empty.json"),
                List.of(), true, null);
        assertEquals("inbox_empty", c.reading().state());
    }

    @Test
    void aConversationIsFoundInAnAnswerAndForTheRightId() {
        // The answer holds two conversations, as a sidebar would. The one asked for
        // is the one read, and its count is its own.
        Messages.Choice c = Messages.choose(shell(), List.of(heard("inbox-rendered.json")),
                false, "c-2104");
        assertEquals("ok", c.reading().state());
        assertEquals(1, c.reading().count());
        assertEquals("Dominique", c.reading().convos().get(0).who());
    }

    @Test
    void theNewestAnswerThatReadsWellIsTheOneUsed() {
        // Answers arrive newest first. After a send, the conversation is asked for
        // again, and the reading must come from that and not from before the click.
        Messages.Choice c = Messages.choose(shell(), List.of(
                heard("thread-thirteen.json"), heard("thread-partial.json")), false, null);
        assertEquals("ok", c.reading().state());
        assertEquals(13, c.reading().count());
    }

    @Test
    void nothingHeardAndNothingInThePageIsStillUnreadable() {
        for (List<Browser.Heard> none : List.of(List.<Browser.Heard>of())) {
            assertEquals("unknown_structure",
                    Messages.choose(shell(), none, true, null).reading().state());
        }
        assertEquals("unknown_structure",
                Messages.choose(shell(), null, true, null).reading().state());
    }
}
