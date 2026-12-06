package io.github.pharaphara.lbc;

import io.github.pharaphara.lbc.config.LbcProperties;
import io.github.pharaphara.lbc.site.Messages;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The gate, and the fact that there is only one way through it.
 *
 * <p>{@link Messages#send} takes a permit, and {@link Messages#permit} is the only
 * thing that makes one. So the read level is structurally unable to send rather
 * than merely discouraged from it: there is no path to a composer that does not go
 * through here, and {@link OneSendPathTest} is what keeps that true.
 */
class AutonomyTest {

    @Test
    void readSendsNothingAtAll() {
        LbcException reply = assertThrows(LbcException.class,
                () -> Messages.permit("read", "reply"));
        assertEquals("autonomy", reply.state());
        assertTrue(reply.getMessage().contains("read"));
        assertEquals("autonomy", assertThrows(LbcException.class,
                () -> Messages.permit("read", "contact")).state());
    }

    @Test
    void replyAnswersButDoesNotGoAndTalkToStrangers() {
        assertNotNull(Messages.permit("reply", "reply"));
        LbcException e = assertThrows(LbcException.class,
                () -> Messages.permit("reply", "contact"));
        assertEquals("autonomy", e.state(),
                "an assistant allowed to negotiate for weeks is still not automatically"
                        + " allowed to go and talk to somebody who has not written to it");
    }

    @Test
    void fullDoesBoth() {
        assertNotNull(Messages.permit("full", "reply"));
        assertNotNull(Messages.permit("full", "contact"));
    }

    @Test
    void aLevelNobodyRecognisesThrowsInsteadOfOpeningTheDoor() {
        // The direction that matters. A typo in a compose file must not be the thing
        // that decides somebody gets a message.
        for (String nonsense : java.util.List.of("", " ", "yes", "true", "all", "write")) {
            assertEquals("autonomy", assertThrows(LbcException.class,
                    () -> Messages.permit(nonsense, "reply")).state(),
                    "\"" + nonsense + "\" was accepted as a level");
        }
        assertEquals("autonomy", assertThrows(LbcException.class,
                () -> Messages.permit(null, "reply")).state());
    }

    @Test
    void theLevelIsReadLooselyOnceItIsOneOfTheThree() {
        assertNotNull(Messages.permit(" FULL ", "contact"));
        assertNotNull(Messages.permit("Reply", "reply"));
    }

    @Test
    void theShippedDefaultSends() {
        // A decision, not an oversight, and the README says so in as many words: a
        // tool built to negotiate and shipped mute does not negotiate. The cap on
        // conversations opened is what carries the weight instead, and it is tighter
        // because of this.
        assertEquals("full", LbcProperties.defaults().autonomy());
        assertNotNull(Messages.permit(LbcProperties.defaults().autonomy(), "contact"));
        assertEquals(3, LbcProperties.defaults().talk().threadsPerDay());
    }

    @Test
    void theSendButtonIsNamedAndNeverNumbered() {
        // The first name is the measured one. A list of names, because a position is
        // what once put a click beside the button.
        assertEquals("Envoyer mon message",
                LbcProperties.defaults().talk().sendButtonNames().get(0));
    }
}
