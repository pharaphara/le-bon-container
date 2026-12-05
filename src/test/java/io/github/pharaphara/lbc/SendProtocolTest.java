package io.github.pharaphara.lbc;

import java.util.ArrayList;
import java.util.List;

import io.github.pharaphara.lbc.site.Messages;
import io.github.pharaphara.lbc.site.Shapes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the counts say happened, which is the only thing that actually knows.
 *
 * <p>Every outcome is here because {@link Messages#verdict} is pure: it takes two
 * numbers and a reading and returns a word. A send is the one irreversible thing
 * this project does, so the part that decides whether it worked must be testable
 * without a browser, a network or a stranger.
 *
 * <p>The asymmetry is the thing to notice. Anything unclear comes back as "it may
 * have been sent", never as "try again", because one of those mistakes costs a
 * duplicate in front of a real person and the other costs somebody a look.
 */
class SendProtocolTest {

    private static final String TEXT = "Pas de souci, je comprends. A quel prix seriez-vous"
            + " pret a le laisser ? Sans urgence de mon cote.";

    /** A conversation of n messages, the last one from whoever is named. */
    private static Shapes.Reading thread(int n, String lastSide, String lastBody) {
        List<Shapes.Msg> msgs = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            boolean last = i == n;
            msgs.add(new Shapes.Msg("m-" + i, "2026-09-19 09:5" + (i % 10),
                    last ? lastSide : "them", last ? lastBody : "message " + i, 3));
        }
        Shapes.Convo c = new Shapes.Convo("c-7781", "1000000001", "Camille", null,
                null, msgs, 3);
        return new Shapes.Reading("ok", List.of(c), List.of(), List.of());
    }

    @Test
    void oneMoreMessageAndItIsOursMeansSent() {
        Messages.Confirmation v = Messages.verdict(9, TEXT, thread(10, "you", TEXT));
        assertEquals("ok", v.state());
        assertEquals(9, v.before());
        assertEquals(10, v.after());
        assertTrue(v.note().contains("one copy only"));
    }

    @Test
    void theSameCountMeansNothingWasSent() {
        // The measured failure: the text was typed perfectly, the click landed beside
        // the button, and nothing left. This is the cheap case, and it has to be said
        // plainly rather than reported as a success.
        Messages.Confirmation v = Messages.verdict(9, TEXT, thread(9, "them", "370 euros"));
        assertEquals("not_sent", v.state());
        assertTrue(v.note().contains("Read it again"),
                "it has to say to read before retrying, because that is the whole rule");
        assertFalse(v.note().toLowerCase().contains("try again"),
                "and it must not invite a blind retry");
    }

    @Test
    void twoMoreMessagesMeansItWentTwice() {
        Messages.Confirmation v = Messages.verdict(9, TEXT, thread(11, "you", TEXT));
        assertEquals("duplicate", v.state());
        assertTrue(v.note().contains("Stop"),
                "the expensive failure has to say stop, not carry on");
    }

    @Test
    void theSameTextTwiceInTheThreadIsADuplicateEvenIfTheCountLooksRight() {
        // The count can be made to look right by an arriving message. Counting our
        // own copies of this exact text catches what arithmetic alone would miss.
        List<Shapes.Msg> msgs = new ArrayList<>();
        msgs.add(new Shapes.Msg("m-1", "a", "you", TEXT, 3));
        msgs.add(new Shapes.Msg("m-2", "b", "you", TEXT, 3));
        Shapes.Reading r = new Shapes.Reading("ok",
                List.of(new Shapes.Convo("c", "a", "L", null, null, msgs, 3)),
                List.of(), List.of());
        assertEquals("duplicate", Messages.verdict(1, TEXT, r).state());
    }

    @Test
    void oneMoreMessageThatIsNotOursIsNotAConfirmation() {
        Messages.Confirmation v = Messages.verdict(9, TEXT, thread(10, "them", "370 euros"));
        assertEquals("unconfirmed", v.state());
        assertTrue(v.note().contains("do not"), "unclear never means send again: " + v.note());
    }

    @Test
    void aReadingThatCannotBeCountedIsUnconfirmedAndNotAFailure() {
        // Resolved towards "it may have landed", deliberately. Calling this not_sent
        // would invite exactly the resend that cannot be taken back.
        Shapes.Reading partial = new Shapes.Reading("partial_structure", List.of(),
                List.of("conversation"), List.of("who wrote each message"));
        assertEquals("unconfirmed", Messages.verdict(9, TEXT, partial).state());
        assertEquals("unconfirmed", Messages.verdict(9, TEXT, null).state());
    }

    @Test
    void everyUnclearOutcomeLeansTowardsPossiblySentAndNeverTowardsRetrying() {
        for (Messages.Confirmation v : List.of(
                Messages.verdict(9, TEXT, null),
                Messages.verdict(9, TEXT, thread(10, "them", "autre chose")),
                Messages.verdict(9, TEXT, thread(11, "you", TEXT)))) {
            assertFalse(v.note().toLowerCase().contains("send it again"),
                    "\"" + v.state() + "\" invited a resend");
            assertTrue(v.state().equals("unconfirmed") || v.state().equals("duplicate"),
                    "unclear resolved to \"" + v.state() + "\"");
        }
    }
}
