package io.github.pharaphara.lbc.config;

import java.nio.file.Path;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Everything an operator can change, and nothing else.
 *
 * @param profile    browser profile directory. The session lives here, so a manual
 *                   sign in only ever happens once. Defaults to this machine's own
 *                   data directory, which the container overrides by environment.
 * @param data       where searches are stored, one folder per search.
 * @param headless   false by default: a human must be able to see the page to pass
 *                   a check, and that needs a display.
 * @param browser    how to get one. "attach" starts an ordinary desktop browser
 *                   with a debugging port and talks to it, which is the only way it
 *                   does not announce being automated. "launch" lets the library
 *                   start it instead, which is simpler and louder. "off" never
 *                   starts anything, for a browser you start yourself.
 * @param cdpUrl     attach to a browser that is already running instead of starting
 *                   one. Bring your own browser, and its session.
 * @param vncUrl     where a human can reach the browser when a wall needs a click.
 *                   Empty on a desktop, where the window is simply there.
 * @param chromeArgs extra browser arguments, for the rare host that needs one.
 * @param maxAds     hard stop on ads per search.
 * @param autonomy   what the messaging tools are allowed to do. "read" reads and
 *                   sends nothing. "reply" also answers in a conversation that
 *                   already exists. "full", the default, also opens a conversation
 *                   about an ad, within the daily cap. Shipped sending, deliberately:
 *                   a tool whose point is to negotiate and which has to be switched
 *                   on first does not negotiate. "read" is here for anyone who wants
 *                   the opposite, and no level buys, pays or touches a purchase
 *                   button, because no code here does.
 * @param pace       how gently to ask. See {@link Pace}.
 * @param talk       the messaging numbers. See {@link Talk}.
 */
@ConfigurationProperties("lbc")
public record LbcProperties(
        Path profile,
        Path data,
        boolean headless,
        String browser,
        String cdpUrl,
        String vncUrl,
        List<String> chromeArgs,
        int maxAds,
        String autonomy,
        Pace pace,
        Talk talk) {

    /**
     * How gently to ask.
     *
     * <p>These are the numbers that decide whether the site treats you as a visitor
     * or as a nuisance, and they were not guessed: a browser that has been reading
     * this kind of site daily for months settles around one to three seconds between
     * requests, and slower still between full page renders. Going faster does not
     * collect more, it collects for less time, because a restricted address collects
     * nothing at all.
     *
     * @param callMinMs        shortest pause between two data calls
     * @param callMaxMs        longest pause between two data calls
     * @param renderMinMs      shortest pause between two page renders, which cost the
     *                         site far more than a data call
     * @param renderMaxMs      longest pause between two page renders
     * @param callsPerMinute   ceiling, whatever the pauses say
     * @param pagesMax         hard stop on pages per collection
     * @param renderedPagesMax pages per call when reading rendered pages, which is
     *                         the slow way in and should stay modest
     */
    public record Pace(int callMinMs, int callMaxMs, int renderMinMs, int renderMaxMs,
                       int callsPerMinute, int pagesMax, int renderedPagesMax) {

        public Pace {
            callMinMs = callMinMs > 0 ? callMinMs : 1500;
            callMaxMs = callMaxMs > callMinMs ? callMaxMs : callMinMs + 2000;
            renderMinMs = renderMinMs > 0 ? renderMinMs : 6000;
            renderMaxMs = renderMaxMs > renderMinMs ? renderMaxMs : renderMinMs + 4000;
            callsPerMinute = callsPerMinute > 0 ? callsPerMinute : 20;
            pagesMax = pagesMax > 0 ? pagesMax : 20;
            renderedPagesMax = renderedPagesMax > 0 ? renderedPagesMax : 3;
        }

        public static Pace defaults() {
            return new Pace(0, 0, 0, 0, 0, 0, 0);
        }

        /** A pause between two data calls, never the same twice. */
        public long callPause() {
            return callMinMs + (long) (Math.random() * (callMaxMs - callMinMs));
        }

        /** A pause between two page renders. */
        public long renderPause() {
            return renderMinMs + (long) (Math.random() * (renderMaxMs - renderMinMs));
        }
    }

    /**
     * How a negotiation is paced, and what it is not allowed to become.
     *
     * <p>Measured on one real negotiation rather than imagined, and every number
     * below is there because something went wrong without it.
     *
     * @param threadsPerDay    conversations that may be OPENED in a day. The cap
     *                         sits here and never on replies, which is the whole
     *                         line: many exchanges in one conversation is a
     *                         negotiation, many conversations with strangers is
     *                         spam. Three, because sending works out of the box and
     *                         this is the barrier that is left.
     * @param confirmWaitMs    how long to keep re-reading before calling a send
     *                         unconfirmed. Fifteen seconds: every confirmed send in
     *                         the journal showed up inside the same minute, which
     *                         bounds this number without measuring it.
     * @param quietMinutes     under this, replying is flagged in the answer and not
     *                         refused. Measured the expensive way: a counterpart who
     *                         had received five messages in five days answered a
     *                         price offer by telling us how interested we evidently
     *                         were. Frequency is how interest is read, so it is
     *                         worth saying out loud, and it is still the caller's
     *                         call.
     * @param sendButtonNames  the accessible names accepted for the send button, in
     *                         order. The first one is measured. It is a list of NAMES
     *                         and not a position because a positional click once
     *                         landed beside the button: the composer grows with a
     *                         long text and pushes the page down. The text was typed
     *                         perfectly and nothing was sent.
     * @param composerNames    the accessible names accepted for the box a message is
     *                         typed into, in order. The first is measured, spelled as
     *                         the site spells it, without its accent. A list of names
     *                         for the same reason as the button, and for one more that
     *                         was measured on the first dry run against the live site:
     *                         the first box on a conversation page is the site's own
     *                         search bar.
     */
    public record Talk(int threadsPerDay, int confirmWaitMs, int quietMinutes,
                       List<String> sendButtonNames, List<String> composerNames) {

        public Talk {
            threadsPerDay = threadsPerDay > 0 ? threadsPerDay : 3;
            confirmWaitMs = confirmWaitMs > 0 ? confirmWaitMs : 15_000;
            quietMinutes = quietMinutes > 0 ? quietMinutes : 60;
            sendButtonNames = sendButtonNames != null && !sendButtonNames.isEmpty()
                    ? List.copyOf(sendButtonNames)
                    : List.of("Envoyer mon message", "Envoyer", "Send");
            composerNames = composerNames != null && !composerNames.isEmpty()
                    ? List.copyOf(composerNames)
                    : List.of("Ecrire mon message", "Écrire mon message",
                            "Écrivez votre message");
        }

        public static Talk defaults() {
            return new Talk(0, 0, 0, null, null);
        }
    }

    public LbcProperties {
        // No absolute path belongs in here: the container is told where its two
        // directories are, and anywhere else they follow the convention of the
        // machine. See Home.
        profile = profile != null ? profile : Home.dir("profile");
        data = data != null ? data : Home.dir("data");
        browser = browser != null && !browser.isBlank() ? browser : "attach";
        chromeArgs = chromeArgs != null ? chromeArgs : List.of();
        maxAds = maxAds > 0 ? maxAds : 2000;
        // Sending works without being switched on first. That was a decision, not an
        // oversight, and the README says so: a tool built to negotiate and shipped
        // mute does not negotiate. The cap on conversations opened is what carries
        // the weight instead, and it got tighter because of this.
        autonomy = autonomy != null && !autonomy.isBlank() ? autonomy : "full";
        pace = pace != null ? pace : Pace.defaults();
        talk = talk != null ? talk : Talk.defaults();
    }

    public static LbcProperties defaults() {
        return new LbcProperties(null, null, false, null, null, null, null, 0, null, null, null);
    }

    /** Kept for readability at the call sites. */
    public int maxPages() {
        return pace.pagesMax();
    }

    /** True when the browser is somebody else's, named by its debugging port. */
    public boolean attachedByHand() {
        return cdpUrl != null && !cdpUrl.isBlank();
    }

    /**
     * Where to send a human who has to look at the page.
     *
     * <p>In a container the browser runs on a screen nobody watches, so there is a
     * page to open. On a desktop the window is on the desktop, and telling someone
     * to open a URL to find it would be nonsense.
     */
    public String viewer() {
        return vncUrl != null && !vncUrl.isBlank() ? vncUrl : null;
    }
}
