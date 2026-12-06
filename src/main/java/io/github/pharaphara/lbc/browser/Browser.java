package io.github.pharaphara.lbc.browser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import io.github.pharaphara.lbc.LbcException;
import jakarta.annotation.PreDestroy;
import io.github.pharaphara.lbc.config.LbcProperties;
import org.springframework.stereotype.Component;

/**
 * One real browser, one tab, one lock.
 *
 * <p>Two ways to get one. Either this process starts Chromium on a profile
 * directory, which is the turnkey case, or it attaches over the devtools
 * protocol to a browser that is already running, which lets you bring your own
 * and keep the session you already signed into.
 *
 * <p>Nothing here disguises anything. No user agent is forged, no navigator
 * property is patched, and the flag that hides automation is deliberately not
 * passed. A real browser with a real session is the answer to a wall, and when
 * that is not enough a human clicks once.
 */
@Component
@SuppressWarnings("unchecked")
public class Browser implements AutoCloseable {

    /** What a page looks like from the outside: enough to spot a wall. */
    public record PageView(String title, String url, String text, List<String> frames) {
    }

    /** One call the page made for itself. Written down, never made from here. */
    public record Call(String method, String url, boolean keyed, long at) {
    }

    /**
     * One answer the page was sent, for itself.
     *
     * @param url  where it came from, without its query string
     * @param json what it carried, parsed
     */
    public record Heard(String url, Object json) {
    }

    /** The last few calls kept, which is plenty to read what a page does. */
    private static final int CALLS_KEPT = 50;

    /** Answers kept while listening. A mailbox page makes a dozen calls, not sixty. */
    private static final int ANSWERS_KEPT = 60;

    /** Past this, an answer is not a mailbox, it is a bundle. */
    private static final int ANSWER_MAX_CHARS = 2_000_000;

    /** A path that is about messaging rather than about ads. */
    private static final List<String> MESSAGING = List.of(
            "conversation", "message", "/msg", "/mc/", "inbox", "thread");

    private final LbcProperties props;
    private final Chrome chrome;
    private final ReentrantLock lock = new ReentrantLock();

    private Playwright playwright;
    private BrowserContext context;
    private com.microsoft.playwright.Browser attached;
    private Page page;
    private volatile String webKey;
    private final List<Call> calls = new ArrayList<>();
    private final List<com.microsoft.playwright.Response> overheard = new ArrayList<>();
    private volatile boolean listening;
    private int everything;
    private int pushedOut;
    private volatile long moves;
    private volatile String lastListening = "nothing was listened to";

    public Browser(LbcProperties props, Chrome chrome) {
        this.props = props;
        this.chrome = chrome;
    }

    /**
     * Run some work with the tab, one caller at a time.
     *
     * <p>Every browser step goes through here. Without it a second request could
     * navigate the tab midway through a collection, and we would page through one
     * search's payload against another search's results.
     */
    public <T> T with(Function<Page, T> work) {
        lock.lock();
        try {
            return work.apply(page());
        } finally {
            lock.unlock();
        }
    }

    public synchronized Page page() {
        if (page != null && !page.isClosed()) {
            return page;
        }
        if (context == null) {
            start();
        }
        List<Page> open = context.pages();
        page = open.isEmpty() ? context.newPage() : open.get(0);
        tidy(open);
        watchForTheWebKey(page);
        return page;
    }

    /**
     * Close the empty tabs that pile up, and only those.
     *
     * <p>Measured: the browser brings its tabs back when it starts, and it is also
     * started on an empty page, so every restart leaves one more empty tab than the
     * one before. An empty tab holds nobody's work, so closing the spare ones is
     * safe. A tab with a page in it is left alone whoever opened it: that may be the
     * tab somebody is signing in through. And a browser that was attached by hand is
     * not touched at all, because it is somebody else's.
     */
    private void tidy(List<Page> open) {
        if (props.attachedByHand()) {
            return;
        }
        for (Page extra : open) {
            if (extra == page) {
                continue;
            }
            try {
                if ("about:blank".equals(extra.url())) {
                    extra.close();
                }
            } catch (RuntimeException ignored) {
                // A tab that will not close is not worth a failed start.
            }
        }
    }

    private void start() {
        // Either somebody named a browser to talk to, or one is started here the way
        // a person would start it. Only when this machine has none at all does the
        // library launch its own, and that one announces being automated.
        String cdp = props.attachedByHand() ? props.cdpUrl() : chrome.start();
        settleTheDriver();
        try {
            playwright = Playwright.create(new Playwright.CreateOptions()
                    .setEnv(Drivers.env(cdp != null && !cdp.isBlank())));
            claimTheDriver();
            if (cdp != null && !cdp.isBlank()) {
                attached = playwright.chromium().connectOverCDP(cdp);
                // The first context is THE profile, with the consents already
                // accepted and the session signed in by hand. A fresh one would
                // start from nothing.
                context = attached.contexts().isEmpty()
                        ? attached.newContext() : attached.contexts().get(0);
            } else {
                List<String> args = new ArrayList<>(List.of(
                        // A container has no sandbox helper, and a small /dev/shm.
                        "--no-sandbox", "--disable-dev-shm-usage"));
                args.addAll(props.chromeArgs());
                // The last resort: no browser on this machine to start, or someone
                // asked for this explicitly with lbc.browser=launch.
                context = playwright.chromium().launchPersistentContext(props.profile(),
                        new BrowserType.LaunchPersistentContextOptions()
                                .setHeadless(props.headless())
                                .setLocale("fr-FR")
                                .setTimezoneId("Europe/Paris")
                                .setViewportSize(1440, 900)
                                .setArgs(args));
            }
        } catch (RuntimeException e) {
            close();
            throw new LbcException(LbcException.Kind.BROWSER,
                    "cannot start the browser: " + e,
                    cdp == null
                            ? "check that this machine has a browser and a display"
                            : "check that " + cdp + " is reachable");
        }
    }

    /**
     * Give the library's node runtime a home of its own.
     *
     * <p>Playwright ships a node runtime inside a jar and unpacks it every time it
     * starts, by default into the system temp directory. On Windows that is a
     * directory the system empties behind your back, which pulls the runtime out
     * from under a running session. So it goes into a directory next to the profile.
     *
     * <p>Which makes clearing it our job, and for a while nobody did it: see
     * {@link Drivers}. The runtimes left by starts that are over are removed here,
     * before a new one is unpacked.
     */
    private static void settleTheDriver() {
        String already = System.getProperty("playwright.driver.tmpdir");
        java.nio.file.Path dir = already != null ? java.nio.file.Path.of(already)
                : io.github.pharaphara.lbc.config.Home.dir("driver");
        try {
            java.nio.file.Files.createDirectories(dir);
            System.setProperty("playwright.driver.tmpdir", dir.toString());
            Drivers.sweep(dir, ProcessHandle.current().pid(),
                    pid -> ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false),
                    System.currentTimeMillis());
        } catch (java.io.IOException | RuntimeException ignored) {
            // The default temp directory is a perfectly good fallback.
        }
    }

    /** Sign the runtime that was just unpacked, so a later start knows it is ours. */
    private static void claimTheDriver() {
        String dir = System.getProperty("playwright.driver.tmpdir");
        if (dir != null) {
            Drivers.claim(java.nio.file.Path.of(dir), ProcessHandle.current().pid());
        }
    }

    /**
     * Learn the site's public web key from a request the page makes itself.
     *
     * <p>It is not a secret: every visitor's browser sends it in the clear. But it
     * does change now and then, so listening beats hardcoding, and the constant
     * stays only as a starting point.
     */
    private void watchForTheWebKey(Page p) {
        p.onRequest(request -> {
            String url = request.url();
            if (url.contains("api.leboncoin.fr")) {
                String k = request.headers().get("api_key");
                if (k != null && !k.isBlank()) {
                    webKey = k;
                }
            }
            noteIfMessaging(request.method(), url, request.headers().get("api_key"));
        });
        p.onResponse(response -> {
            if (!listening) {
                return;
            }
            // Sorted here, by what costs nothing to know: whose it is and what kind of
            // call it was. Measured the hard way: a page of this site receives several
            // hundred responses while it opens, pictures and scripts and advertising,
            // and the handful that carry the mailbox arrive early. Keeping the last
            // sixty of everything kept sixty of the wrong thing, and said nothing.
            boolean candidate;
            try {
                String url = response.url();
                String kind = response.request().resourceType();
                candidate = url != null && url.contains("leboncoin")
                        && ("xhr".equals(kind) || "fetch".equals(kind));
            } catch (RuntimeException e) {
                candidate = false;
            }
            // Only kept, never read: reading a body from inside the callback that
            // announces it is asking the library a question while it is still in the
            // middle of answering one. The reading happens later, from the caller,
            // once the page has gone quiet.
            synchronized (overheard) {
                everything++;
                if (!candidate) {
                    return;
                }
                overheard.add(response);
                while (overheard.size() > ANSWERS_KEPT) {
                    overheard.remove(0);
                    pushedOut++;
                }
            }
        });
    }

    /**
     * Say that the tab was taken somewhere by someone other than the search.
     *
     * <p>One tab is shared by everything here. A search remembers where it parked
     * the tab so as not to render the same page twice, and that memory is only good
     * for as long as nobody else has driven. This is how they tell each other.
     */
    public void moved() {
        moves++;
    }

    /** How many times the tab has been taken elsewhere. Compared, never counted. */
    public long moves() {
        return moves;
    }

    /**
     * What the last listening amounted to, in a sentence.
     *
     * <p>Counted, because the first version of this dropped every answer that
     * mattered and reported an empty list, which reads exactly like a page that was
     * sent nothing. Whatever is set aside here has a number and a reason.
     */
    public String listened() {
        return lastListening;
    }

    /**
     * Start keeping what the page is sent, from nothing.
     *
     * <p>A mailbox that is drawn in the browser does not carry its conversations in
     * the page: the page asks for them once it is open, and what matters is in the
     * answer. So the answers the page receives for itself are kept, and read
     * afterwards by the same shape walk that reads a page's own data.
     *
     * <p>This is listening, not asking. Nothing is requested from here, no address
     * is written down as a thing to call, and which answer holds the mailbox is
     * decided by what the answer looks like and not by where it came from. If the
     * site moves its calls tomorrow, this does not notice.
     */
    public void listen() {
        synchronized (overheard) {
            overheard.clear();
            everything = 0;
            pushedOut = 0;
        }
        listening = true;
    }

    /** Stop keeping answers, and let go of the ones kept. */
    public void stopListening() {
        listening = false;
        synchronized (overheard) {
            overheard.clear();
        }
    }

    /**
     * The json answers the page received since {@link #listen}, newest first.
     *
     * <p>Only what the page fetched for itself from the site, only json, only what
     * arrived whole. Anything else is skipped without a word, because a body that
     * cannot be read is the ordinary case here: a redirect, an image, a page that
     * has moved on.
     */
    public List<Heard> heard() {
        List<com.microsoft.playwright.Response> kept;
        int all;
        int dropped;
        synchronized (overheard) {
            kept = new ArrayList<>(overheard);
            all = everything;
            dropped = pushedOut;
        }
        List<Heard> out = new ArrayList<>();
        int refused = 0;
        int notJson = 0;
        int unreadable = 0;
        String why = null;
        for (int i = kept.size() - 1; i >= 0; i--) {
            com.microsoft.playwright.Response r = kept.get(i);
            try {
                String url = r.url();
                if (r.status() != 200) {
                    refused++;
                    continue;
                }
                String type = r.headers().get("content-type");
                if (type == null || !type.contains("json")) {
                    notJson++;
                    continue;
                }
                String text = r.text();
                if (text == null || text.isBlank() || text.length() > ANSWER_MAX_CHARS) {
                    unreadable++;
                    continue;
                }
                int q = url.indexOf('?');
                out.add(new Heard(q > 0 ? url.substring(0, q) : url,
                        io.github.pharaphara.lbc.Json.any(text)));
            } catch (RuntimeException e) {
                // Gone, or not json after all. The next one may be the mailbox, so it
                // is counted and the first reason is kept, rather than passed over.
                unreadable++;
                if (why == null) {
                    why = String.valueOf(e.getMessage()).lines().findFirst().orElse("")
                            .strip();
                }
            }
        }
        lastListening = all + " responses went by, " + kept.size()
                + " were calls the page made to the site for itself, " + out.size()
                + " were read"
                + (dropped > 0 ? ", " + dropped + " were pushed out before they could be" : "")
                + (refused > 0 ? ", " + refused + " were not a 200" : "")
                + (notJson > 0 ? ", " + notJson + " were not json" : "")
                + (unreadable > 0 ? ", " + unreadable + " could not be read"
                + (why == null ? "" : " (" + why + ")") : "");
        return out;
    }

    /**
     * Write down a messaging call the page made for itself.
     *
     * <p>Learning what the site does by listening to the site is already how the
     * web key is learned, and this is the same mechanism for the same reason:
     * guessing a url is the one thing this project does not do.
     *
     * <p>Nothing here ever calls any of them. They are written down so that a
     * person can read what the site actually does, once, with their own eyes,
     * instead of somebody inventing an endpoint and shipping it. Until that has
     * happened, the messaging tools read the page and nothing else.
     */
    private void noteIfMessaging(String method, String url, String apiKey) {
        if (url == null) {
            return;
        }
        // The query string goes first, before anything is decided. Measured: an
        // advertising tracker on another site carries this page's address in its
        // query, so it matched "leboncoin" and "messages" and was written down as a
        // call the mailbox made. What a call is has to be judged on its own address.
        int q = url.indexOf('?');
        String bare = q > 0 ? url.substring(0, q) : url;
        String low = bare.toLowerCase(java.util.Locale.ROOT);
        if (!low.contains("leboncoin.fr/")) {
            return;
        }
        boolean about = false;
        for (String m : MESSAGING) {
            if (low.contains(m)) {
                about = true;
                break;
            }
        }
        if (!about) {
            return;
        }
        // And the ids go too. This list exists to show the shape of a call, to
        // somebody reading a status line that may well be quoted elsewhere: which
        // account and which conversation is nobody's business there.
        String clean = bare.replaceAll(
                "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "<id>");
        synchronized (calls) {
            Call call = new Call(method, clean, apiKey != null && !apiKey.isBlank(),
                    System.currentTimeMillis());
            calls.removeIf(c -> c.url().equals(clean) && c.method().equals(method));
            calls.add(call);
            while (calls.size() > CALLS_KEPT) {
                calls.remove(0);
            }
        }
    }

    /** The messaging calls seen so far, oldest first. A measurement, not a path. */
    public List<Call> calls() {
        synchronized (calls) {
            return List.copyOf(calls);
        }
    }

    /**
     * What this browser looks like from inside a page.
     *
     * <p>Read on a blank page, so it costs no request anywhere. Worth having: the
     * difference between a browser somebody launched and a browser some code
     * launched is visible from JavaScript, and it is the first thing to check when
     * one setup sails through and another gets stopped.
     */
    public Map<String, Object> identity() {
        return with(p -> {
            if (p.url() == null || p.url().isBlank() || "about:blank".equals(p.url())) {
                p.navigate("about:blank");
            }
            Object raw = p.evaluate("""
                    () => ({
                      webdriver: navigator.webdriver,
                      userAgent: navigator.userAgent,
                      languages: (navigator.languages || []).join(','),
                      plugins: (navigator.plugins || []).length,
                      cores: navigator.hardwareConcurrency,
                      platform: navigator.platform
                    })""");
            return raw instanceof Map<?, ?> m ? new java.util.LinkedHashMap<String, Object>(
                    (Map<String, Object>) m) : new java.util.LinkedHashMap<String, Object>();
        });
    }

    /**
     * How this browser is being driven, in the words of what actually happened.
     *
     * <p>Worth saying precisely, because it is the whole difference between a
     * setup that reads the site and one that collects walls, and "started here"
     * covered two cases that could not be less alike: an ordinary browser we
     * started and merely talk to, and one the library launched with the flag that
     * announces it.
     */
    public synchronized String driving() {
        if (props.attachedByHand()) {
            return "attached to " + props.cdpUrl();
        }
        if (attached != null) {
            java.nio.file.Path exe = chrome.executable();
            return (exe != null ? "started " + exe.getFileName() + " and talking to it"
                    : "attached to a browser that was already running")
                    + " over its debugging port, profile " + props.profile();
        }
        if (context != null) {
            return "launched by the library, which announces automation, profile "
                    + props.profile();
        }
        java.nio.file.Path exe = chrome.available();
        return exe != null
                ? "not started yet: " + exe.getFileName() + " will be, profile " + props.profile()
                : "not started yet, and this machine has no desktop browser to start, so the"
                        + " library will launch its own, which announces automation";
    }

    /** The key seen on the wire, or null if the page has not called home yet. */
    public String webKey() {
        return webKey;
    }

    public boolean running() {
        return context != null && page != null && !page.isClosed();
    }

    public PageView view() {
        Page p = page();
        String text;
        try {
            text = p.innerText("body");
        } catch (RuntimeException e) {
            text = "";
        }
        List<String> frames = new ArrayList<>();
        for (Frame f : p.frames()) {
            if (f.url() != null && !f.url().isBlank()) {
                frames.add(f.url());
            }
        }
        return new PageView(safe(p::title), p.url(), text, frames);
    }

    private static String safe(java.util.function.Supplier<String> s) {
        try {
            return s.get();
        } catch (RuntimeException e) {
            return "";
        }
    }

    /**
     * Let go of the browser.
     *
     * <p>A browser somebody else started is theirs: we disconnect and leave its tabs
     * alone, because closing the last tab of a real profile would quit it and take
     * the signed in session down with it. A browser we started ourselves is ours to
     * close, and asking it to close itself over the protocol is what keeps the
     * profile from being marked as crashed, which is the difference between a clean
     * next start and a bar offering to restore the session.
     *
     * <p>Annotated, and not merely AutoCloseable: Spring infers a destroy method
     * for an {@code @Bean} and not for a scanned component, so without this the
     * browser outlived the process that started it. In a container nothing noticed,
     * because stopping the container took everything with it. On a desktop it left
     * an orphaned window and a profile marked as crashed.
     */
    @Override
    @PreDestroy
    public synchronized void close() {
        try {
            if (attached != null) {
                if (chrome.ours()) {
                    attached.close();
                    // Said out loud, because it decides whether the launcher waits
                    // for the browser to finish leaving or terminates it.
                    chrome.closingItself();
                }
                attached = null;
            } else if (context != null) {
                context.close();
            }
        } catch (RuntimeException ignored) {
            // Shutting down is not worth an exception.
        } finally {
            context = null;
            page = null;
            chrome.close();
            if (playwright != null) {
                try {
                    playwright.close();
                } catch (RuntimeException ignored) {
                    // Same.
                }
                playwright = null;
            }
        }
    }
}
