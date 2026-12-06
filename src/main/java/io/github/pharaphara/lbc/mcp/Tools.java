package io.github.pharaphara.lbc.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import io.github.pharaphara.lbc.Json;
import io.github.pharaphara.lbc.Lbc;
import io.github.pharaphara.lbc.LbcException;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * The tools an assistant sees. Their descriptions are the manual it reads, so
 * they say what was measured rather than what would sound good.
 */
@Component
public class Tools {

    private final Lbc lbc;

    public Tools(Lbc lbc) {
        this.lbc = lbc;
    }

    @McpTool(name = "search", description = """
            Search leboncoin and collect the results. Renders the results page once, then pages
            through the rest by asking the site for data the way the page itself does, so a few
            hundred ads cost one render and a handful of calls.

            Returns market markers first (median price, middle half, age, share of professionals)
            then a compact table, at most `rows` lines. Every ad keeps the number it is given
            here for good: `ad(number=7)` means the same ad later in the conversation, after more
            pages and after any sort.

            Filters: `category` and `place` and `priceMin`/`priceMax` are the common ones. Anything
            else goes in `extra`, for example {"mileage": "-80000", "year": "2020-", "fuel":
            "electrique", "seller": "particulier", "brand": "RENAULT", "seats": 5}. Values take
            the site's own words or their English equivalent. A span is written "min-max",
            "2020-" or "-15000". Whatever the site has no filter for comes back in the
            warnings and is applied here instead, never dropped in silence.

            The most reliable entry is `url`: build the search by hand in the browser, copy the
            address, pass it here, and nothing needs translating.

            Read the lines starting with !! . They say when the site widened the search, ignored a
            filter, or when the collection stopped before the end.""")
    public String search(
            @McpToolParam(description = "Free text, as you would type it in the search box",
                    required = false) String query,
            @McpToolParam(description = "The category, named the way leboncoin names it:"
                    + " \"Voitures\", \"Vélos\", \"Jeux & Jouets\", \"Ameublement\"..."
                    + " Case, accents and punctuation do not matter, a few English words work"
                    + " too, and a numeric id always works. Call the categories tool for the"
                    + " list. A name nobody measured is refused on purpose.",
                    required = false) String category,
            @McpToolParam(description = "Postcode, or \"d_12\" for a whole department. Never"
                    + " coordinates: the site silently returns nothing for those.",
                    required = false) String place,
            @McpToolParam(description = "Lowest price", required = false) Integer priceMin,
            @McpToolParam(description = "Highest price", required = false) Integer priceMax,
            @McpToolParam(description = "Any other filter, see the description",
                    required = false) Map<String, Object> extra,
            @McpToolParam(description = "A ready made search url, which bypasses all translation",
                    required = false) String url,
            @McpToolParam(description = "\"latitude,longitude\" to get a distance per ad. It is an"
                    + " approximation: the site blurs a private seller to the middle of their town.",
                    required = false) String near,
            @McpToolParam(description = "\"relevance\" or \"date\". Sorting by price is done"
                    + " offline with the results tool.", required = false) String sort,
            @McpToolParam(description = "Pages of 100 ads to collect, 3 by default",
                    required = false) Integer pages,
            @McpToolParam(description = "Collect again even if this search is recent. Without it, a"
                    + " search repeated within twelve hours is served from disk with no network at all.",
                    required = false) Boolean refresh,
            @McpToolParam(description = "Name this search, to keep several apart",
                    required = false) String name,
            @McpToolParam(description = "Lines to show, 25 by default", required = false) Integer rows,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false) String format) {
        Map<String, Object> criteria = new LinkedHashMap<>(extra == null ? Map.of() : extra);
        if (priceMin != null || priceMax != null) {
            Map<String, Object> span = new LinkedHashMap<>();
            span.put("min", priceMin);
            span.put("max", priceMax);
            criteria.put("price", span);
        }
        return run(() -> lbc.search(url, query, category, place, near, criteria, sort,
                or(pages, 3), 0, Boolean.TRUE.equals(refresh), name, or(rows, 25)), format);
    }

    @McpTool(name = "results", description = """
            Read the ads already collected, with no network at all. Filter and sort them as many
            times as you like: this only touches the file on disk.

            Numbers do not change, so the table can be sorted by price without `ad(number=7)`
            meaning something else afterwards. Sold ads are hidden by default and counted in the
            line about what was hidden, because what something actually sold for is worth knowing.""")
    public String results(
            @McpToolParam(description = "number, price, mileage, year, date or distance",
                    required = false) String sort,
            @McpToolParam(description = "Highest price", required = false) Integer priceMax,
            @McpToolParam(description = "Highest mileage", required = false) Integer mileageMax,
            @McpToolParam(description = "Earliest year", required = false) Integer yearMin,
            @McpToolParam(description = "\"private\" or \"pro\"", required = false) String seller,
            @McpToolParam(description = "A word that must appear in the title or the description",
                    required = false) String contains,
            @McpToolParam(description = "Show sold ads too", required = false) Boolean sold,
            @McpToolParam(description = "Highest approximate distance in km, needs `near` on the"
                    + " search", required = false) Integer distanceMax,
            @McpToolParam(description = "Where to start, for reading past the first page",
                    required = false) Integer offset,
            @McpToolParam(description = "Lines to show, 25 by default", required = false) Integer rows,
            @McpToolParam(description = "Which search, the current one by default",
                    required = false) String name,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false) String format) {
        Map<String, Object> filter = new LinkedHashMap<>();
        put(filter, "priceMax", priceMax);
        put(filter, "mileageMax", mileageMax);
        put(filter, "yearMin", yearMin);
        put(filter, "seller", seller);
        put(filter, "contains", contains);
        put(filter, "sold", sold);
        put(filter, "distanceMax", distanceMax);
        return run(() -> lbc.results(name, sort, filter, or(offset, 0), or(rows, 25)), format);
    }

    @McpTool(name = "ad", description = """
            Everything the site knows about one ad: the whole description, every attribute, the
            seller, the photo count.

            This does NOT touch the network. The search results already carry all of it, which was
            measured: 6588 characters of description in the list, exactly as many as on the ad's
            own page. So detail is free, and worth asking for on two or three ads rather than
            skimming twenty rows.

            Pass refresh=true to load the ad's page again and find out whether the price moved or
            it has been sold since. That is the only thing a visit adds.""")
    public String ad(
            @McpToolParam(description = "The number from the table, or the site's own ad id")
            String number,
            @McpToolParam(description = "Check the ad on the site again and report what changed",
                    required = false) Boolean refresh,
            @McpToolParam(description = "Where to start in the description, for long ones",
                    required = false) Integer offset,
            @McpToolParam(description = "Characters of description to return, 2000 by default",
                    required = false) Integer chars,
            @McpToolParam(description = "Which search, the current one by default",
                    required = false) String name,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false) String format) {
        return run(() -> lbc.ad(name, number, Boolean.TRUE.equals(refresh),
                or(offset, 0), or(chars, 2000)), format);
    }

    @McpTool(name = "stats", description = """
            The market, in numbers, from what is already on disk. Median and quartiles, share of
            professionals, how many are sold, median age, how many were bumped back to the top
            (which says an asking price is not working), sellers with several ads, likely
            duplicates, and medians for mileage and year.

            Group by brand, year, city, seller or category to get a median price per group, which
            is the beginning of a price guide. This tool reports and does not score: no weighting,
            no ranking, no opinion.""")
    public String stats(
            @McpToolParam(description = "brand, year, city, seller or category",
                    required = false) String group,
            @McpToolParam(description = "Same keys as the results tool, to measure a subset",
                    required = false) Map<String, Object> filter,
            @McpToolParam(description = "Which search, the current one by default",
                    required = false) String name,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false) String format) {
        return run(() -> lbc.stats(name, filter, group), format);
    }

    @McpTool(name = "filters", description = """
            What the site keeps of a search url, and what it throws away.

            Useful when a search comes back wider than you asked for. The results page carries the
            query the site derived from the url, so this compares the two and names every parameter
            that was ignored. It confirms a filter, it cannot discover the name of one nobody
            knows: for that, apply the filter by hand in the browser and pass the resulting url
            here.

            Never judge a filter by the number of ads on the first page, which is always around
            35. Judge it by the total the site announces, which this returns.""")
    public String filters(
            @McpToolParam(description = "The url to examine", required = false) String url,
            @McpToolParam(description = "Or a category, to build one", required = false) String category,
            @McpToolParam(description = "Criteria to put in it", required = false) Map<String, Object> extra,
            @McpToolParam(description = "Postcode or d_12", required = false) String place,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false) String format) {
        return run(() -> lbc.filters(url, category, extra, place), format);
    }

    @McpTool(name = "categories", description = """
            List the categories, and measure any id on demand.

            They are named the way leboncoin names them, because inventing an English key would be
            inventing something. Matching ignores case, accents and punctuation.

            Category ids are measured here, never copied from somewhere else. Ads carry their own
            category name, which makes a free oracle: probing an id and reading the label back says
            whether it is the right one. An unverified id is refused rather than used, because a
            wrong one drops every ad in silence and looks exactly like an empty market.

            Some ids are groups of sections rather than a section. The probe spots those too: the
            ads come back under several different labels.""")
    public String categories(
            @McpToolParam(description = "Category names to probe on the site, for example"
                    + " [\"gardening\"]. Each probe renders one page.", required = false)
            List<String> verify,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false) String format) {
        return run(() -> lbc.categories(verify == null ? List.of() : verify), format);
    }

    @McpTool(name = "searches", description = """
            The searches kept on disk, newest first, with how many ads each holds and why its
            collection stopped. The starred one is what the other tools use when no name is given.""")
    public String searches(
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false) String format) {
        return run(lbc::searches, format);
    }

    @McpTool(name = "forget", description = """
            Delete a search and its ads. Use it when a search was a dead end, or to free the
            disk.""")
    public String forget(
            @McpToolParam(description = "Which search, the current one by default",
                    required = false) String name) {
        return run(() -> lbc.forget(name), "text");
    }

    @McpTool(name = "status", description = """
            How the container is set up: which browser it drives, where the data lives, and the
            address to open when a wall needs a human click. Worth calling once if a tool reports a
            wall or an empty result you did not expect.

            With browser=true it also asks the browser what it looks like from inside a page, which
            costs no request to anyone and answers the question that matters when one setup sails
            through and another gets stopped.""")
    public String status(
            @McpToolParam(description = "Also ask the browser what it looks like from inside a"
                    + " page: whether it announces being driven, its user agent, its languages."
                    + " Reads a blank page, so it costs no request to anyone. Starts the browser"
                    + " if it is not running yet.", required = false) Boolean browser,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false) String format) {
        return run(() -> lbc.status(Boolean.TRUE.equals(browser)), format);
    }

    // ------------------------------------------------------------------ messaging

    @McpTool(name = "threads", description = """
            The conversations in the mailbox of whichever account this browser is signed into.

            Opens the mailbox page and reads what that page was sent for itself, which is where
            the conversations are: measured, the page carries none of them. Nothing is asked of
            the site that the page did not ask. Conversations are recognised by their shape
            rather than by a fixed path of keys, because the site reorganises its structure
            regularly.

            A mailbox says who each conversation is with, which ad it is about and when the
            last message was sent. It does not say what was said: the "read" column counts the
            messages read so far and stays empty until the thread tool opens the conversation.

            Three answers, and they are not the same thing. "ok" means conversations were
            recognised. "inbox_empty" means a mailbox was recognised and it holds nothing.
            "unknown_structure" means nothing on that page could be recognised as a mailbox at
            all, and that comes back as itself rather than as an empty list, with the keys the
            page did expose. An empty mailbox and an unreadable page look identical from the
            outside, and reporting one as the other would be the worst mistake this tool could
            make: every number after it would be a lie with a count on it. Never present an
            unknown_structure as "you have no messages".

            Numbers are stable, here as everywhere: thread(number=2) means the same
            conversation later in the conversation, even after somebody writes to you and the
            mailbox reorders itself.""")
    public String threads(
            @McpToolParam(description = "Read what is already on disk and touch no network",
                    required = false) Boolean offline,
            @McpToolParam(description = "Lines to show, 25 by default", required = false)
            Integer rows,
            @McpToolParam(description = "Also write the page's own data, pruned, next to the"
                    + " conversations on disk. For the one pass where somebody has to look at"
                    + " what the site actually sends.", required = false) Boolean debug,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false)
            String format) {
        return run(() -> lbc.threads(Boolean.TRUE.equals(offline), or(rows, 25),
                Boolean.TRUE.equals(debug)), format);
    }

    @McpTool(name = "thread", description = """
            One conversation, every message, oldest first, each one labelled who wrote it.

            Three labels, and the third matters. YOU wrote it, "them" is the other person, and
            "site" is a message nobody wrote: the platform's own notices, "your offer was
            sent", "your payment is confirmed". Those arrive looking exactly like something the
            other person said. They are not, and quoting one back to a seller as the seller's
            own words is stating something that is not true.

            Only two things here are facts: what the counterpart actually wrote to you, and
            what is visible in the public photos of the ad. Everything else is not, and saying
            it as though it were is out of bounds. It is not a tactic, it is a lie told to a
            real person, and it costs every other thing you say in the same conversation.

            The header says how long ago they wrote. Read it before answering. Replying in the
            same turn as their message reads as eager, and that is measured rather than
            assumed: in the negotiation this tool was built from, a seller who had received
            five messages in five days answered a price offer by pointing out how interested we
            evidently were. Patience is the only thing that moved the price, 400 to 370, and it
            moved after days of silence.

            The message count in the header is what the reply tool wants in `seen`. A send is
            refused when that count has moved, because something arrived since you read it.""")
    public String thread(
            @McpToolParam(description = "The number from the threads table, or the site's own"
                    + " conversation id") String number,
            @McpToolParam(description = "Read from disk only, with no network",
                    required = false) Boolean offline,
            @McpToolParam(description = "Where to start, for a long conversation",
                    required = false) Integer offset,
            @McpToolParam(description = "Messages to show, 25 by default", required = false)
            Integer rows,
            @McpToolParam(description = "Also write what the page carried and what it was"
                    + " sent, next to the conversations on disk. For the day the site changes"
                    + " shape and somebody has to look.", required = false) Boolean debug,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false)
            String format) {
        return run(() -> lbc.thread(number, Boolean.TRUE.equals(offline), or(offset, 0),
                or(rows, 25), Boolean.TRUE.equals(debug)), format);
    }

    @McpTool(name = "reply", description = """
            Send one message in a conversation that already exists. One gesture, one click, and
            no retry, ever.

            Never state a fact that is not true. Not an invented deadline, not a competing offer
            you do not have, not a budget or a reason you made up. Cite only what the
            counterpart wrote to you, or what their own photos show. This is the rule that
            matters most in this whole tool and it is the one thing no code here can enforce.

            Not capped, on purpose: depth is what this tool is for. The cap is on contact, which
            is what opens conversations.

            It refuses when the last message in the conversation is already yours. Two in a row
            from you reads as eagerness, which was measured the expensive way. Pass force=true
            if you really mean it.

            How it sends, and why it sends this way. All of it was measured on a real
            negotiation, not imagined.
            - It goes through the browser session that is already open, as a person would: open
              the conversation, fill the composer, click the send button. A second process
              attaching to the same browser timed out at twenty seconds and then at ninety, so
              there is no second process.
            - It clicks the send button BY ITS ACCESSIBLE NAME, never by position. A positional
              click once landed beside the button, because the composer grows with a long text
              and pushes the page down. The message was typed perfectly and nothing was sent.
              The box it types into is found by its name too, and that was also measured: the
              first box on a conversation page is the site's search bar.
            - Before typing it checks that the page is still on the conversation you asked for,
              because whatever is on screen is what receives the message.
            - So it then re-reads the conversation and counts the messages. A send that a
              re-read has not confirmed is not a send. That is why `seen` matters: pass the
              count the thread tool gave you, and if it has moved this refuses rather than
              writing into a conversation you have not read.
            - It never retries by itself, and you should not either, blind. A duplicate is the
              expensive failure here: the counterpart sees eagerness and it cannot be undone.
              "not_sent" means nothing left, so read the conversation again and call again.
              "unconfirmed" means it may well have landed: look at the conversation with your
              own eyes and do NOT send it a second time.

            Needs autonomy reply or full. The shipped default is full, so this sends.""")
    public String reply(
            @McpToolParam(description = "Which conversation, from the threads table")
            String number,
            @McpToolParam(description = "The message, exactly as it will be sent. It goes on"
                    + " record in full.") String text,
            @McpToolParam(description = "The message count you just read with the thread tool."
                    + " If the conversation has moved since, the send is refused.",
                    required = false) Integer seen,
            @McpToolParam(description = "Send even though the last message is already yours",
                    required = false) Boolean force,
            @McpToolParam(description = "Run every check, find the composer and the send"
                    + " button, and send nothing. Returns what it found.", required = false)
            Boolean dry,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false)
            String format) {
        return run(() -> lbc.reply(number, text, seen, Boolean.TRUE.equals(force),
                Boolean.TRUE.equals(dry)), format);
    }

    @McpTool(name = "contact", description = """
            Open ONE new conversation about one ad, from that ad's own contact form.

            This tool is different from every other one here. It reaches a real person who did
            not ask to hear from you, and it cannot be undone. There is deliberately no way to
            write to several people at once, and there will never be one.

            Depth, not breadth. Many messages in one conversation is a negotiation; many
            conversations opened with strangers is spam, and no setting in this container will
            make it anything else. So the cap sits here rather than on replies: a few new
            conversations a day, counted from a file that only ever grows, so restarting the
            container does not reset it. Counted as soon as the send button was clicked and not
            on confirmations, because a message that may have gone out counts as one that did.
            And never twice about the same ad: a second message about an ad you already wrote
            about is a reply.

            Less proven than reply, and you should know it. Replying was measured end to end on
            the live site. Here, the ad page and its contact button are measured, and the form
            that button opens is not: nobody has let this tool click it on a stranger's ad. If
            that form is not what is expected, this types nothing and says what it found. Use
            dry=true first, which goes as far as the button and clicks nothing.

            Never state a fact that is not true, and it starts here. At this point you have
            almost nothing you are allowed to cite: what the ad says and what its own photos
            show, and that is all, because they have not written to you yet. A first message
            that opens with an invented constraint, an invented deadline or an invented budget
            poisons every turn after it.

            What actually worked, measured: ask one open question, say you are not in a hurry,
            and let them tell you things you are then allowed to quote back. In the negotiation
            this tool was built from, the first reply volunteered why the item was being sold,
            and every honest argument later in that conversation came from it.

            Needs autonomy full. At reply it refuses, which is the point: an assistant allowed
            to negotiate for weeks is still not automatically allowed to go and talk to
            strangers.""")
    public String contact(
            @McpToolParam(description = "The ad number from a search, or the site's own ad id")
            String ad,
            @McpToolParam(description = "The first message, exactly as it will be sent")
            String text,
            @McpToolParam(description = "Which search the ad number came from, the current one"
                    + " by default", required = false) String name,
            @McpToolParam(description = "Run every check and send nothing", required = false)
            Boolean dry,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false)
            String format) {
        return run(() -> lbc.contact(ad, text, name, Boolean.TRUE.equals(dry)), format);
    }

    @McpTool(name = "sent", description = """
            Everything this container has ever tried to send, oldest first, with the full text,
            whether a re-read confirmed it, and the message count before and after.

            Append only, and that includes the attempts that sent nothing. Each attempt is two
            lines under one id: one written before anything was typed, one written after the
            re-read. An attempt with no outcome line beside it is therefore the honest record of
            "something clicked and never found out", which is exactly what you want to see after
            a crash and exactly what a record rewritten in place would have erased.

            A record that can be edited cannot answer the only question that matters about a
            tool like this one, which is what it actually said to a real person.""")
    public String sent(
            @McpToolParam(description = "Lines to show, 20 by default", required = false)
            Integer rows,
            @McpToolParam(description = "Only one conversation, by its number",
                    required = false) String number,
            @McpToolParam(description = "\"text\" (default) or \"json\"", required = false)
            String format) {
        return run(() -> lbc.sent(or(rows, 20), number), format);
    }

    // ------------------------------------------------------------------ plumbing

    /**
     * Turn a refusal into something an assistant can act on.
     *
     * <p>A wall is not a crash: it is a state with a way out. Handing back a stack
     * trace would only invite a retry loop, which is exactly what must not happen.
     */
    private String run(Supplier<Lbc.Result> work, String format) {
        try {
            Lbc.Result result = work.get();
            if ("json".equalsIgnoreCase(format)) {
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("state", result.state());
                out.putAll(result.data());
                return Json.pretty(out);
            }
            List<String> lines = new ArrayList<>();
            if (!"ok".equals(result.state())) {
                lines.add("state: " + result.state());
            }
            lines.addAll(result.lines());
            return String.join("\n", lines);
        } catch (LbcException e) {
            List<String> lines = new ArrayList<>();
            lines.add("state: " + e.state());
            lines.add(e.getMessage());
            if (e.advice() != null) {
                lines.add(e.advice());
            }
            return String.join("\n", lines);
        } catch (RuntimeException e) {
            return "state: error\n" + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    private static void put(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static int or(Integer value, int fallback) {
        return value == null ? fallback : value;
    }
}
