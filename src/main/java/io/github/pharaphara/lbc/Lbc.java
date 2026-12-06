package io.github.pharaphara.lbc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.pharaphara.lbc.config.LbcProperties;
import io.github.pharaphara.lbc.query.Query;
import io.github.pharaphara.lbc.render.View;
import io.github.pharaphara.lbc.site.Leboncoin;
import io.github.pharaphara.lbc.stats.Market;
import io.github.pharaphara.lbc.store.Ads;
import io.github.pharaphara.lbc.store.Selection;
import io.github.pharaphara.lbc.store.Store;
import io.github.pharaphara.lbc.store.Store.AdRecord;
import org.springframework.stereotype.Service;

/**
 * What the tools actually do, in one place.
 *
 * <p>Each method hands back a state, a few bounded lines meant to be read, and
 * the same thing as data for a caller that would rather compute. The lines are
 * the point: an assistant reading a ready made table spends a fraction of what it
 * would spend parsing a page of json, and the table never grows past its ceiling.
 */
@Service
public class Lbc {

    /** Twelve hours. Under that, a repeated search is served from disk, and that
     * means no call and not even a page render. */
    private static final long FRESH_FOR_MS = 12 * 3600 * 1000L;
    private static final int DEFAULT_ROWS = 25;
    private static final double GAP_TOLERANCE = 0.10;

    public record Result(String state, List<String> lines, Map<String, Object> data) {

        public String text() {
            return String.join("\n", lines);
        }
    }

    private final Store store;
    private final Query query;
    private final Leboncoin site;
    private final LbcProperties props;
    private final io.github.pharaphara.lbc.browser.Browser browser;
    private final io.github.pharaphara.lbc.store.Threads talk;
    private final io.github.pharaphara.lbc.site.Messages messages;

    public Lbc(Store store, Query query, Leboncoin site, LbcProperties props,
               io.github.pharaphara.lbc.browser.Browser browser,
               io.github.pharaphara.lbc.store.Threads talk,
               io.github.pharaphara.lbc.site.Messages messages) {
        this.store = store;
        this.query = query;
        this.site = site;
        this.props = props;
        this.browser = browser;
        this.talk = talk;
        this.messages = messages;
    }

    // ------------------------------------------------------------------ search

    public Result search(String url, String text, String category, String place, String near,
                         Map<String, Object> criteria, String sort, int pages, int ceiling,
                         boolean refresh, String name, int rows) {
        List<String> ignored = new ArrayList<>();
        String target;
        if (url != null && !url.isBlank()) {
            target = url.trim();
        } else {
            Query.Built built = query.buildUrl(text, category, criteria, place, sort, null);
            target = built.url();
            ignored.addAll(built.ignored());
        }
        String demand = text != null && !text.isBlank() ? text
                : category != null && !category.isBlank() ? category : target;
        String slug = name != null && !name.isBlank() ? name : Store.slugify(demand, target);
        String categoryId = category == null || category.isBlank() ? null : query.categoryId(category);
        double[] ref = reference(near);

        boolean known = store.exists(slug);
        Map<String, Object> meta = known ? store.meta(slug) : new LinkedHashMap<>();
        long age = known ? System.currentTimeMillis() - lastTouched(slug) : Long.MAX_VALUE;
        boolean fromDisk = known && !refresh && target.equals(meta.get("url"))
                && age < FRESH_FOR_MS && !store.load(slug).isEmpty();

        if (!fromDisk) {
            Map<String, Object> seed = new LinkedHashMap<>();
            seed.put("demand", demand);
            seed.put("url", target);
            seed.put("category", category);
            seed.put("categoryId", categoryId);
            seed.put("criteria", criteria);
            seed.put("near", near);
            seed.put("ignored", ignored);
            meta = store.create(slug, seed);

            int offset = refresh ? 0 : intOf(Json.map(meta.get("pagination")).get("offset"));
            Leboncoin.Collected got = site.collect(slug, target, categoryId, pages, ceiling,
                    offset, Json.map(meta.get("payload")));

            Query.Reflection reflection = Query.reflect(target, got.payload());
            Map<String, Object> pagination = new LinkedHashMap<>();
            pagination.put("offset", got.offset());
            pagination.put("pages", got.pages());
            pagination.put("calls", got.calls());
            pagination.put("read", got.read());
            pagination.put("duplicates", got.duplicates());
            pagination.put("outOfCategory", got.outOfCategory());
            pagination.put("stop", got.stop());
            meta.put("pagination", pagination);
            meta.put("payload", got.payload());
            meta.put("totals", got.totals());
            meta.put("condition", got.totals().get("human_readable_applied_condition"));
            meta.put("dropped", reflection.dropped());
            meta.put("kept", reflection.kept());
            if (got.note() != null) {
                meta.put("note", got.note());
            }
            store.writeMeta(slug, meta);
        }
        store.setCurrent(slug);

        Result view = view(slug, meta, null, sort, 0, rows, ref);
        List<String> warnings = new ArrayList<>(strings(view.data().get("warnings")));
        if (!ignored.isEmpty()) {
            warnings.add("criteria the site has no filter for: " + String.join(", ", ignored)
                    + " (reapplied here when possible)");
        }
        for (String p : strings(meta.get("dropped"))) {
            warnings.add("parameter the site threw away: " + p
                    + ", so the search came back wider than asked for");
        }
        if (meta.get("condition") != null) {
            warnings.add("condition the site applied: " + meta.get("condition"));
        }
        Map<String, Object> pagination = Json.map(meta.get("pagination"));
        int outOfCategory = intOf(pagination.get("outOfCategory"));
        if (outOfCategory > 0) {
            warnings.add(outOfCategory + " ads set aside because they come from another section"
                    + " (kept in skipped.jsonl)");
        }
        Double announced = Ads.num(Json.map(meta.get("totals")).get("total_all"));
        int unique = intOf(view.data().get("ads"));
        if (announced != null && announced > 0 && unique > 0
                && Math.abs(announced - unique) > GAP_TOLERANCE * announced) {
            warnings.add("collected " + unique + " of " + announced.intValue() + " announced"
                    + " (stopped on " + pagination.get("stop") + "): call search again with"
                    + " more pages to continue");
        }
        if (fromDisk) {
            warnings.add("served from disk, collected " + Math.round(age / 3600000.0)
                    + " h ago. Pass refresh=true to collect again.");
        }
        String state = "ok";
        String stop = str(pagination.get("stop"));
        if (meta.get("note") != null) {
            warnings.add(String.valueOf(meta.get("note")));
            // Reading the rendered pages is a working way in, not a broken site. Only
            // a structure nobody recognises deserves a state that says so, otherwise
            // an assistant concludes the site changed when it simply went slower.
            if (stop != null && stop.startsWith("unknown_structure")) {
                state = "partial_structure";
            }
        }
        if ("ok".equals(state) && announced != null && announced == 0 && unique == 0
                && (text == null || text.isBlank()) && (criteria == null || criteria.isEmpty())) {
            state = "suspiciously_empty";
            warnings.add("the site announces zero ads and no filter explains it: the session may"
                    + " have expired. Open the browser and check.");
        }

        Map<String, Object> data = new LinkedHashMap<>(view.data());
        data.put("search", slug);
        data.put("url", target);
        data.put("network", !fromDisk);
        data.put("totals", meta.get("totals"));
        data.put("collection", pagination);
        data.put("warnings", warnings);
        return new Result(state, lines(slug, target, data, warnings, "results"), data);
    }

    // ------------------------------------------------------------------ reading

    public Result results(String name, String sort, Map<String, Object> filter,
                          int offset, int rows) {
        String slug = store.resolve(name);
        Map<String, Object> meta = store.meta(slug);
        Result view = view(slug, meta, filter, sort, offset, rows, reference(str(meta.get("near"))));
        Map<String, Object> data = new LinkedHashMap<>(view.data());
        data.put("search", slug);
        data.put("network", false);
        data.put("totals", meta.get("totals"));
        return new Result("ok", lines(slug, str(meta.get("url")), data,
                strings(data.get("warnings")), "results"), data);
    }

    public Result ad(String name, String number, boolean refresh, int offset, int chars) {
        String slug = store.resolve(name);
        Map<String, Object> meta = store.meta(slug);
        AdRecord found = store.byNumber(slug, number).orElseThrow(() -> new LbcException(
                LbcException.Kind.NOT_FOUND,
                "\"" + number + "\" is not in search \"" + slug + "\"",
                "the results tool lists the numbers that exist"));
        List<AdRecord> one = Market.withDistances(List.of(found), reference(str(meta.get("near"))));
        AdRecord rec = one.get(0);
        List<String> changes = new ArrayList<>();
        if (refresh) {
            Map<String, Object> before = rec.ad();
            Map<String, Object> now = site.adPage(rec.id());
            if (!String.valueOf(Ads.price(before)).equals(String.valueOf(Ads.price(now)))) {
                changes.add("price: " + View.euros(Ads.price(before))
                        + " becomes " + View.euros(Ads.price(now)));
            }
            if (Ads.isSold(before) != Ads.isSold(now)) {
                changes.add("now " + (Ads.isSold(now) ? "sold" : "available again"));
            }
            rec = rec.refreshed(now, Store.now());
            store.replace(slug, rec);
            store.writeAd(slug, rec.id(), now);
        }
        List<String> lines = new ArrayList<>();
        lines.add(View.ad(rec, offset, chars));
        for (String c : changes) {
            lines.add("!! changed since it was collected: " + c);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("search", slug);
        data.put("number", rec.number());
        data.put("id", rec.id());
        data.put("network", refresh);
        data.put("changes", changes);
        data.put("ad", rec.ad());
        return new Result("ok", lines, data);
    }

    public Result stats(String name, Map<String, Object> filter, String group) {
        String slug = store.resolve(name);
        Map<String, Object> meta = store.meta(slug);
        double[] ref = reference(str(meta.get("near")));
        List<AdRecord> all = Market.withDistances(store.load(slug), ref);
        Selection.Kept kept = Selection.filter(all, filter);
        Market market = Market.of(kept.ads(), ref);

        List<String> lines = new ArrayList<>();
        lines.add("search \"" + slug + "\" | " + View.number(all.size()) + " collected"
                + (kept.ads().size() == all.size() ? ""
                : " | " + View.number(kept.ads().size()) + " kept")
                + " | offline");
        lines.addAll(View.summary(market));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("search", slug);
        data.put("ads", all.size());
        data.put("kept", kept.ads().size());
        data.put("dropped", kept.dropped());
        data.put("market", market);
        data.put("network", false);
        if (group != null && !group.isBlank()) {
            List<Market.Group> groups = Market.groupBy(kept.ads(), group, 10);
            lines.add("---");
            lines.add(pad("by " + group, 24) + pad("ads", 6) + "median price");
            for (Market.Group g : groups) {
                lines.add(pad(g.value(), 24) + pad(View.number(g.count()), 6)
                        + View.euros(g.medianPrice()));
            }
            data.put("groups", groups);
        }
        return new Result("ok", lines, data);
    }

    // ------------------------------------------------------------------ the site itself

    public Result filters(String url, String category, Map<String, Object> criteria, String place) {
        List<String> ignored = new ArrayList<>();
        String target;
        if (url != null && !url.isBlank()) {
            target = url.trim();
        } else {
            Query.Built built = query.buildUrl(null, category, criteria, place, null, null);
            target = built.url();
            ignored.addAll(built.ignored());
        }
        Leboncoin.Payload payload = site.inspect(target);
        Query.Reflection reflection = Query.reflect(target, payload.search());
        Map<String, Object> totals = payload.totals();

        List<String> lines = new ArrayList<>();
        lines.add(target);
        lines.add("the site announces " + View.number(totals.get("total_all")) + " ads ("
                + View.number(totals.get("total_private")) + " private, "
                + View.number(totals.get("total_pro")) + " pro, "
                + View.number(totals.get("total_inactive")) + " inactive)");
        lines.add("kept by the site: " + join(reflection.kept()));
        lines.add("THROWN AWAY by the site: " + join(reflection.dropped()));
        if (!ignored.isEmpty()) {
            lines.add("not translated here: " + join(ignored));
        }
        if (totals.get("human_readable_applied_condition") != null) {
            lines.add("condition applied: " + totals.get("human_readable_applied_condition"));
        }
        if (category != null && !category.isBlank()) {
            lines.add("known filters for " + category + ": "
                    + join(strings(query.filterHelp(category).get("filters"))));
            List<String> traps = strings(query.filterHelp(category).get("traps"));
            traps.forEach(t -> lines.add("trap: " + t));
        }
        lines.add("A parameter listed as thrown away widens the search without saying so. To"
                + " teach the tool a filter it does not know, apply it by hand in the browser"
                + " and pass the resulting url here.");

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("url", target);
        data.put("kept", reflection.kept());
        data.put("dropped", reflection.dropped());
        data.put("ignored", ignored);
        data.put("totals", totals);
        data.put("payload", payload.search());
        return new Result(payload.usable() ? "ok" : "partial_structure", lines, data);
    }

    public Result categories(List<String> verify) {
        List<Map<String, Object>> outcomes = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        for (String wanted : verify == null ? List.<String>of() : verify) {
            Query.Category known = query.category(wanted);
            if (known == null && wanted.trim().matches("\\d+")) {
                // A bare number is probed as is, so no id is out of reach.
                Leboncoin.Probed probed = site.probe(wanted.trim());
                String seen = probed.labels().isEmpty() ? "" : probed.labels().get(0);
                String verdict = probed.labels().size() > 1 ? "group of sections"
                        : probed.labels().isEmpty() ? "no ads to read" : "reads as \"" + seen + "\"";
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", wanted.trim());
                row.put("seenAs", seen);
                row.put("labels", probed.labels());
                row.put("total", probed.total());
                row.put("verdict", verdict);
                outcomes.add(row);
                lines.add(pad("id " + wanted.trim(), 20) + pad(verdict, 28)
                        + View.number(probed.total()) + " ads");
                continue;
            }
            if (known == null) {
                lines.add(wanted + ": unknown name. A numeric id can be probed directly.");
                continue;
            }
            List<Integer> candidates = known.id() != null
                    ? List.of(known.id()) : known.candidates();
            if (candidates.isEmpty()) {
                lines.add(known.name() + ": no candidate left to try, pass a numeric id instead");
                continue;
            }
            for (int id : candidates) {
                Leboncoin.Probed probed;
                try {
                    probed = site.probe(String.valueOf(id));
                } catch (LbcException e) {
                    lines.add(known.name() + " id " + id + ": probe failed, " + e.getMessage());
                    continue;
                }
                String seen = probed.labels().isEmpty() ? "" : probed.labels().get(0);
                String verdict;
                boolean ok = false;
                if (probed.labels().size() > 1) {
                    verdict = "group of sections";
                } else if (probed.labels().isEmpty()) {
                    verdict = "no ads to read";
                } else if (matches(known.label() == null ? known.name() : known.label(), seen)) {
                    verdict = "verified";
                    ok = true;
                } else {
                    verdict = "mismatch";
                }
                query.markCategory(known.name(), id, seen, ok);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("name", known.name());
                row.put("id", id);
                row.put("seenAs", seen);
                row.put("labels", probed.labels());
                row.put("total", probed.total());
                row.put("confirmedBySite", probed.confirmed());
                row.put("verdict", verdict);
                outcomes.add(row);
                lines.add(pad(known.name(), 20) + pad("id " + id, 8) + pad(verdict, 20)
                        + "seen as \"" + seen + "\" (" + View.number(probed.total()) + " ads)");
                if (ok) {
                    break;
                }
            }
        }
        if (!outcomes.isEmpty()) {
            lines.add("---");
        }
        Map<String, Object> known = new LinkedHashMap<>();
        query.categories().forEach((name, c) -> {
            known.put(name, Map.of("id", c.id() == null ? "" : c.id(),
                    "verified", c.verified() == null ? false : c.verified(),
                    "label", c.label() == null ? "" : c.label()));
            lines.add(pad(name, 20) + pad(c.id() == null ? "" : "id " + c.id(), 8)
                    + (c.verified() != null ? "verified " + c.verified()
                    : "not verified" + (c.candidates().isEmpty() ? "" : ", candidates "
                    + join(c.candidates().stream().map(String::valueOf).toList()))));
        });
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("probes", outcomes);
        data.put("categories", known);
        return new Result("ok", lines, data);
    }

    public Result searches() {
        List<Store.SearchInfo> all = store.searches();
        List<String> lines = new ArrayList<>();
        if (all.isEmpty()) {
            lines.add("no search yet: start with the search tool");
        }
        for (Store.SearchInfo s : all) {
            lines.add((s.current() ? "* " : "  ") + pad(s.slug(), 40)
                    + pad(View.number(s.ads()) + " ads", 12)
                    + pad(s.ageHours() + " h ago", 14)
                    + (s.stop() == null ? "" : "(" + s.stop() + ")"));
        }
        if (!all.isEmpty()) {
            lines.add("* is the current search, the one the other tools use by default");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("searches", all);
        data.put("current", store.current());
        return new Result("ok", lines, data);
    }

    public Result forget(String name) {
        Store.Forgotten gone = store.forget(store.resolve(name));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("removed", gone.removed());
        data.put("bytes", gone.bytes());
        return new Result("ok", List.of(gone.removed()
                ? "removed, " + View.number(gone.bytes() / 1024) + " kB freed"
                : "nothing to remove"), data);
    }

    public Result status(boolean askTheBrowser) {
        // Asked first, because asking starts the browser, and "how is it being
        // driven" then has an answer about a browser that exists rather than one
        // that is about to.
        Map<String, Object> identity = askTheBrowser ? browser.identity() : null;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("version", "0.1.0");
        data.put("browser", browser.driving());
        data.put("headless", props.headless());
        data.put("viewer", props.viewer() != null ? props.viewer() : "this machine's desktop");
        data.put("dataDir", props.data().toString());
        data.put("searches", store.searches().size());
        data.put("autonomy", props.autonomy());
        List<String> lines = new ArrayList<>();
        lines.add("lbc 0.1.0 | " + data.get("browser"));
        lines.add("searches on disk: " + data.get("searches") + " | autonomy: "
                + data.get("autonomy"));
        if (identity != null) {
            Map<String, Object> id = identity;
            data.put("identity", id);
            lines.add("the browser says: webdriver " + id.get("webdriver")
                    + " | " + id.get("languages") + " | " + id.get("cores") + " cores");
            lines.add(String.valueOf(id.get("userAgent")));
            if (Boolean.TRUE.equals(id.get("webdriver"))) {
                lines.add("!! this browser announces that it is driven by software. Nothing here"
                        + " hides that, and nothing will. A browser that somebody started and that"
                        + " we merely talk to does not announce it, which is what LBC_CDP_URL is"
                        + " for.");
            }
        }
        List<io.github.pharaphara.lbc.browser.Browser.Call> calls = browser.calls();
        data.put("messagingCalls", calls);
        data.put("cap", props.talk().threadsPerDay());
        data.put("openedToday", talk.openedToday());
        lines.add("messaging: " + talk.threads().size() + " conversation(s) on disk | "
                + talk.openedToday() + " of " + props.talk().threadsPerDay()
                + " new ones used today");
        if (!calls.isEmpty()) {
            // Written down from requests the page made for itself, and never called
            // from here. This is the measurement a person reads once, with their own
            // eyes, instead of somebody inventing an endpoint and shipping it.
            lines.add("calls the mailbox page made for itself, observed and never made from"
                    + " here:");
            for (io.github.pharaphara.lbc.browser.Browser.Call c : calls) {
                lines.add("  " + c.method() + " " + c.url() + (c.keyed() ? "  (keyed)" : ""));
            }
        }
        int unresolved = talk.unresolved().size();
        if (unresolved > 0) {
            lines.add("!! " + unresolved + " send attempt(s) have no outcome on record. The"
                    + " sent tool shows them, and they are worth looking at before writing"
                    + " into those conversations again.");
        }
        lines.add("if a tool reports a wall, " + io.github.pharaphara.lbc.site.Walls
                .where(props.viewer()) + " and pass the check by hand once. The profile"
                + " remembers the session, so signing in is a one time gesture too.");
        return new Result("ok", lines, data);
    }

    // ------------------------------------------------------------------ messaging

    /**
     * The conversations in the mailbox of whichever account this browser holds.
     *
     * <p>Three answers, and they are not interchangeable. Conversations were
     * recognised; a mailbox was recognised and holds nothing; or nothing on that
     * page could be recognised as a mailbox at all. The last one returns early and
     * never reaches a table, because an unreadable page rendered as "no
     * conversations" is a lie with a number on it, and it is the one mistake this
     * whole feature is built to avoid.
     */
    public Result threads(boolean offline, int rows, boolean debug) {
        List<String> warnings = new ArrayList<>();
        Map<String, Object> data = new LinkedHashMap<>();
        String state = "ok";
        String from = null;

        if (!offline) {
            io.github.pharaphara.lbc.site.Messages.Read read = messages.inbox();
            io.github.pharaphara.lbc.site.Shapes.Reading seen = read.reading();
            data.put("reading", seen.state());
            data.put("keys", seen.keys());
            data.put("source", read.source());
            data.put("listening", read.ears());
            data.put("heard", described(read.heard()));
            if (debug) {
                warnings.add(writtenDown(read, "last-inbox.json"));
            }
            // Only worth saying when the page's own data is what was being read. A
            // mailbox that arrived as an answer was not shortened by anything.
            if (read.pruned() > 0 && !seen.usable()) {
                warnings.add(read.pruned() + " long value(s) were shortened on the way out of"
                        + " the page, which is a limit of this reader and not of the mailbox");
            }
            if ("unknown_structure".equals(seen.state())) {
                List<String> lines = new ArrayList<>();
                lines.add("the mailbox page was not recognised, so NOTHING BELOW is a count of"
                        + " your conversations");
                lines.add("looked for: " + join(seen.missing()));
                lines.add("keys the page exposed: " + join(seen.keys()));
                List<String> answers = described(read.heard());
                lines.add("listening: " + read.ears());
                lines.add("answers the page received while opening: "
                        + (answers.isEmpty() ? "none" : String.valueOf(answers.size())));
                answers.forEach(a -> lines.add("  " + a));
                lines.add("!! this is not an empty mailbox. An empty mailbox and an unreadable"
                        + " page are different answers and this is the second one.");
                lines.add("- " + io.github.pharaphara.lbc.site.Walls.where(props.viewer())
                        + ", open the messages yourself, and call this again with debug=true to"
                        + " write down what the page carries.");
                warnings.forEach(w -> lines.add("!! " + w));
                data.put("threads", List.of());
                return new Result("unknown_structure", lines, data);
            }
            if ("inbox_empty".equals(seen.state())) {
                state = "inbox_empty";
            }
            for (io.github.pharaphara.lbc.site.Shapes.Convo c : seen.convos()) {
                remember(c);
            }
            if (!seen.convos().isEmpty()) {
                from = brief(read.source());
                // A reading can be good and still not be everything: a mailbox with
                // another page reads perfectly and is not the whole mailbox.
                seen.missing().forEach(m -> warnings.add("not read: " + m));
            }
        }

        // Numbering happens here, where a write is expected, and never in a listing:
        // status lists the conversations too, and a tool somebody calls to find out
        // why something is broken must not write to the directory in question.
        talk.numberTheRest();

        List<io.github.pharaphara.lbc.store.Threads.ThreadInfo> all = talk.threads();
        List<String> lines = new ArrayList<>();
        lines.add((offline ? "offline" : "read from the site") + " | " + all.size()
                + " conversation" + (all.size() == 1 ? "" : "s")
                + " | autonomy: " + props.autonomy()
                + " | " + talk.openedToday() + " of " + props.talk().threadsPerDay()
                + " new conversations used today");
        if (from != null) {
            // Said every time, because which of the two places a mailbox was read from
            // is the first question when a reading looks wrong.
            lines.add("recognised in " + from);
        }
        if ("inbox_empty".equals(state)) {
            lines.add("the mailbox was recognised and it holds nothing: no conversation at all.");
        }
        if (!all.isEmpty()) {
            lines.add("---");
            lines.addAll(View.threads(all));
            lines.add("numbers do not move: thread(number=2) means the same conversation later.");
        }
        int unresolved = talk.unresolved().size();
        if (unresolved > 0) {
            warnings.add(unresolved + " send attempt(s) have no outcome written beside them:"
                    + " something clicked and never found out. The sent tool shows them.");
        }
        warnings.forEach(w -> lines.add("!! " + w));
        data.put("threads", all);
        data.put("openedToday", talk.openedToday());
        data.put("cap", props.talk().threadsPerDay());
        data.put("autonomy", props.autonomy());
        return new Result(state, lines, data);
    }

    /** One conversation, every message, each one labelled who wrote it. */
    public Result thread(String number, boolean offline, int offset, int rows,
                         boolean debug) {
        String slug = whichThread(number);
        Map<String, Object> meta = talk.meta(slug);
        List<String> warnings = new ArrayList<>();
        String state = "ok";

        if (!offline) {
            String url = str(meta.get("url"));
            if (url == null || url.isBlank()) {
                throw new LbcException(LbcException.Kind.NOT_FOUND,
                        "conversation \"" + slug + "\" has no address stored",
                        "call the threads tool first, which is what learns where it lives");
            }
            io.github.pharaphara.lbc.site.Messages.Read read =
                    messages.thread(url, str(meta.get("id")));
            io.github.pharaphara.lbc.site.Shapes.Reading seen = read.reading();
            state = seen.state();
            if (debug) {
                warnings.add(writtenDown(read, "last-thread.json"));
            }
            meta.put("state", seen.state());
            if (!seen.convos().isEmpty()) {
                io.github.pharaphara.lbc.site.Shapes.Convo c = seen.convos().get(0);
                // What the conversation itself says about who and what, kept when the
                // listing had not said it.
                meta.putIfAbsent("who", c.who());
                meta.putIfAbsent("adId", c.adId());
                meta.putIfAbsent("about", c.about());
                meta.values().removeIf(java.util.Objects::isNull);
                // Stored only when every message says who wrote it. A message kept
                // under "unknown" would keep that label for good, since a number is
                // given once, and a later reading that does know could not correct it.
                if (c.messages().stream().noneMatch(m -> "unknown".equals(m.side()))) {
                    talk.add(slug, c.messages());
                }
                // And when the site gave the whole conversation, that reading is what
                // the conversation IS from now on: what is shown and counted is what
                // it held, not everything that ever passed through here.
                if (seen.countable()) {
                    talk.live(slug, c.messages());
                }
            }
            talk.writeMeta(slug, meta);
            if ("unknown_structure".equals(seen.state())) {
                warnings.add("this conversation was not recognised (" + join(seen.missing())
                        + "), so what follows is only what was already on disk. Keys the page"
                        + " exposed: " + join(seen.keys()) + ". Listening: " + read.ears());
            }
            if ("partial_structure".equals(seen.state())) {
                warnings.add("this conversation cannot be counted reliably (missing: "
                        + join(seen.missing()) + "), so a reply is refused: confirming a send"
                        + " means counting our own messages before and after, and that cannot"
                        + " be done here.");
            }
        }
        talk.setCurrent(slug);

        List<io.github.pharaphara.lbc.store.Threads.Message> msgs = talk.load(slug);
        List<String> lines = new ArrayList<>(View.thread(str(meta.get("who")),
                str(meta.get("adId")), msgs, offset, rows <= 0 ? DEFAULT_ROWS : rows));

        io.github.pharaphara.lbc.store.Threads.Message last =
                msgs.isEmpty() ? null : msgs.get(msgs.size() - 1);
        if (about(meta) != null) {
            lines.add(1, "about: " + about(meta));
        }
        if (last != null && "site".equals(last.side())) {
            lines.add("the last message is an automatic one from the site, not something the"
                    + " other person wrote.");
        } else if (last != null && !last.mine()) {
            // When THEY wrote, by the site's own stamp. The first live reading said
            // "a minute ago" about a message eleven weeks old, because it was counting
            // from the moment this tool first saw the message. Our own stamp is only
            // the fallback, for a date the site wrote in a way nobody has measured.
            Double mins = minutesSinceSite(last.at());
            if (mins == null) {
                mins = minutesSince(last.seen());
            }
            if (mins != null) {
                lines.add("they wrote last, about " + View.hours(mins / 60.0) + " ago.");
                if (mins < props.talk().quietMinutes()) {
                    warnings.add("they wrote less than " + props.talk().quietMinutes()
                            + " minutes ago. Answering in the same turn reads as eager, which"
                            + " was measured rather than assumed: a counterpart who had had"
                            + " five messages in five days answered a price offer by saying how"
                            + " interested we evidently were. Patience is what moved the price."
                            + " Your call.");
                }
            }
        } else if (last != null) {
            lines.add("you wrote last, so a reply is refused unless you pass force=true.");
        }
        warnings.forEach(w -> lines.add("!! " + w));
        int itsNumber = talk.numberFor(slug);
        lines.add("- to answer: reply(number=" + itsNumber + ", seen=" + msgs.size()
                + ", text=…). The count is how a send refuses to write into a conversation"
                + " nobody has read.");
        lines.add("- " + View.ONLY_WHAT_THEY_WROTE);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("thread", slug);
        data.put("number", itsNumber);
        data.put("who", meta.get("who"));
        data.put("adId", meta.get("adId"));
        data.put("messages", msgs.size());
        data.put("seen", msgs.size());
        data.put("network", !offline);
        data.put("rows", msgs);
        return new Result(state, lines, data);
    }

    /**
     * Answer in a conversation that already exists.
     *
     * <p>Not capped, on purpose: depth is what this is for. The gate and the token
     * are both checked before the browser is touched, so a refusal costs nothing
     * and changes nothing.
     */
    public Result reply(String number, String text, Integer seen, boolean force, boolean dry) {
        io.github.pharaphara.lbc.site.Messages.Permit permit =
                io.github.pharaphara.lbc.site.Messages.permit(props.autonomy(), "reply");
        String slug = whichThread(number);
        Map<String, Object> meta = talk.meta(slug);
        String url = str(meta.get("url"));
        if (url == null || url.isBlank()) {
            throw new LbcException(LbcException.Kind.NOT_FOUND,
                    "conversation \"" + slug + "\" has no address stored",
                    "call the threads tool first");
        }
        List<io.github.pharaphara.lbc.store.Threads.Message> known = talk.load(slug);
        io.github.pharaphara.lbc.store.Threads.Message last =
                known.isEmpty() ? null : known.get(known.size() - 1);
        if (last != null && last.mine() && !force) {
            return new Result("already_yours", List.of(
                    "the last message in this conversation is already yours, so nothing was"
                            + " sent.",
                    "Two in a row reads as eagerness, and that is measured: frequency is how a"
                            + " counterpart judges interest, and one of them said so in"
                            + " writing.",
                    "- pass force=true if you really mean it."),
                    Map.of("thread", slug, "messages", known.size()));
        }
        return deliver(permit, slug, str(meta.get("adId")), "reply", text, dry,
                () -> messages.send(permit, url, str(meta.get("id")), text,
                        seen == null ? -1 : seen, dry));
    }

    /**
     * Open one new conversation about one ad.
     *
     * <p>The capped one, and the cap is here rather than on replies because that is
     * the actual line: many exchanges in one conversation is a negotiation, many
     * conversations with strangers is spam. Both refusals happen before the browser
     * is touched.
     */
    public Result contact(String ad, String text, String searchName, boolean dry) {
        io.github.pharaphara.lbc.site.Messages.Permit permit =
                io.github.pharaphara.lbc.site.Messages.permit(props.autonomy(), "contact");
        String adId = whichAd(ad, searchName);
        if (talk.everOpened(adId)) {
            throw new LbcException(LbcException.Kind.CAP,
                    "a conversation about ad " + adId + " was already opened from here",
                    "which makes a second message a reply and not a new conversation: find it"
                            + " with the threads tool and use reply.");
        }
        int used = talk.openedToday();
        if (used >= props.talk().threadsPerDay()) {
            throw new LbcException(LbcException.Kind.CAP,
                    used + " conversation(s) already opened today, which is the cap",
                    "this cap is on conversations OPENED and never on replies: many messages in"
                            + " one conversation is a negotiation, many conversations with"
                            + " strangers is spam. Carry on in the conversations that exist."
                            + " lbc.talk.threads-per-day in the compose file, if three is"
                            + " genuinely not enough for what you are doing.");
        }
        String slug = Store.slugify("ad " + adId, adId);
        Result out = deliver(permit, slug, adId, "contact", text, dry,
                () -> messages.contact(permit, adId, text, dry));
        // Counted as a conversation opened as soon as the send button was clicked,
        // whatever the re-read said afterwards. A message that may have reached a
        // stranger counts as one that did: counting only the confirmed ones would
        // hand back a free attempt every time a confirmation was missed, and that is
        // the one direction this must not lean.
        //
        // And not counted when nothing was clicked. A dry run, a page with no contact
        // button, a box that could not be found: nothing left, nobody was written to,
        // and writing that down as a conversation would both spend one of the day's
        // three and mark the ad as contacted for good, when it never was. Found on the
        // first dry run against the live site, which left a conversation on disk with
        // nobody in it.
        if (List.of("ok", "not_sent", "unconfirmed", "duplicate").contains(out.state())) {
            talk.noteOpened(adId, slug);
            Map<String, Object> seed = new LinkedHashMap<>();
            seed.put("adId", adId);
            seed.put("opened", Store.now());
            talk.create(slug, seed);
            talk.numberFor(slug);
        }
        return out;
    }

    /** Everything this container ever tried to send. */
    public Result sent(int rows, String number) {
        String only = number == null || number.isBlank() ? null : whichThread(number);
        List<io.github.pharaphara.lbc.store.Threads.Ledger> all = talk.sent(0);
        List<io.github.pharaphara.lbc.store.Threads.Ledger> kept = new ArrayList<>();
        for (io.github.pharaphara.lbc.store.Threads.Ledger l : all) {
            if (only == null || only.equals(l.thread())) {
                kept.add(l);
            }
        }
        int from = rows <= 0 || rows >= kept.size() ? 0 : kept.size() - rows;
        List<io.github.pharaphara.lbc.store.Threads.Ledger> window =
                kept.subList(from, kept.size());

        List<String> lines = new ArrayList<>();
        lines.add(kept.size() + " attempt line(s) on record"
                + (only == null ? "" : " for \"" + only + "\"")
                + " | append only, failures included");
        for (io.github.pharaphara.lbc.store.Threads.Ledger l : window) {
            lines.add("---");
            lines.add(l.at() + "  " + l.kind() + "  " + l.half() + "  " + l.state()
                    + "  " + l.before() + " to " + l.after()
                    + (l.confirmed() ? "  CONFIRMED" : "")
                    + "  " + (l.thread() == null ? "" : l.thread()));
            if (l.text() != null && !l.text().isBlank()) {
                lines.add("    " + io.github.pharaphara.lbc.render.Text.clip(l.text(), 400));
            }
        }
        List<io.github.pharaphara.lbc.store.Threads.Ledger> open = talk.unresolved();
        if (!open.isEmpty()) {
            lines.add("!! " + open.size() + " attempt(s) have no outcome line: something"
                    + " clicked and never found out whether it landed. Look at those"
                    + " conversations before sending anything into them.");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("sent", window);
        data.put("unresolved", open);
        return new Result("ok", lines, data);
    }

    // ------------------------------------------------------------------ messaging plumbing

    /**
     * Write the attempt down, make the gesture, write what became of it.
     *
     * <p>The attempt line goes first, before anything is typed, so an attempt that
     * dies halfway leaves a line with no outcome beside it. That is the honest
     * minute of "we clicked and never found out", and it is exactly what a record
     * rewritten in place would have erased.
     */
    private Result deliver(io.github.pharaphara.lbc.site.Messages.Permit permit, String slug,
                           String adId, String kind, String text, boolean dry,
                           java.util.function.Supplier<io.github.pharaphara.lbc.site.Messages.Sent> gesture) {
        String attempt = Long.toHexString(System.nanoTime());
        if (!dry) {
            talk.journal(new io.github.pharaphara.lbc.store.Threads.Ledger(Store.now(), attempt,
                    "attempt", slug, adId, kind, talk.load(slug).size(), 0, false, "typing", text));
        }
        io.github.pharaphara.lbc.site.Messages.Sent out;
        try {
            out = gesture.get();
        } catch (LbcException e) {
            if (!dry) {
                talk.journal(new io.github.pharaphara.lbc.store.Threads.Ledger(Store.now(),
                        attempt, "outcome", slug, adId, kind, 0, 0, false, e.state(), text));
            }
            throw e;
        }
        if (!dry) {
            talk.journal(new io.github.pharaphara.lbc.store.Threads.Ledger(Store.now(), attempt,
                    "outcome", slug, adId, kind, out.before(), out.after(), out.ok(),
                    out.state(), text));
        }
        if (!out.now().isEmpty()) {
            // What the site returned after the click, and nothing of our own. The
            // first live send stored a copy of its own message here, expecting the
            // site's copy to replace it. It did not, the two had different
            // identities, and the conversation on disk was one message longer than
            // the real one: the next reply would have been refused for a conversation
            // that had "moved" when nothing had.
            talk.add(slug, out.now());
            talk.live(slug, out.now());
        }
        List<String> lines = new ArrayList<>();
        lines.add(kind + " | " + out.state() + " | " + out.before() + " to " + out.after()
                + " messages | " + out.tookMs() + " ms");
        if (out.note() != null) {
            lines.add(out.note());
        }
        if (!out.ok() && !"dry".equals(out.state())) {
            lines.add("!! nothing here retries by itself and neither should you, blind. Read"
                    + " the conversation again first: the message count is what knows.");
        }
        if ("duplicate".equals(out.state()) || "unconfirmed".equals(out.state())) {
            lines.add("!! do NOT send this again. "
                    + io.github.pharaphara.lbc.site.Walls.where(props.viewer())
                    + " and look at the conversation with your own eyes.");
        }
        if (!dry) {
            lines.add("- the full text is on record either way: the sent tool shows it.");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("thread", slug);
        data.put("attempt", attempt);
        data.put("state", out.state());
        data.put("before", out.before());
        data.put("after", out.after());
        data.put("confirmed", out.ok());
        data.put("names", out.names());
        return new Result(out.state(), lines, data);
    }

    /**
     * What the page was sent, in a line each: where from, and the keys it carried.
     *
     * <p>Keys and never values. This is printed when a mailbox could not be read,
     * to show its shape to whoever has to teach the reader about it, and the shape
     * is in the names. The contents are somebody's conversations.
     */
    private static List<String> described(List<io.github.pharaphara.lbc.browser.Browser.Heard> heard) {
        List<String> out = new ArrayList<>();
        for (io.github.pharaphara.lbc.browser.Browser.Heard h : heard) {
            if (out.size() >= 15) {
                out.add("and " + (heard.size() - 15) + " more");
                break;
            }
            Object j = h.json();
            String shape = j instanceof Map<?, ?> m
                    ? "{" + String.join(", ", m.keySet().stream().map(String::valueOf)
                            .limit(12).toList()) + "}"
                    : j instanceof List<?> l ? "a list of " + l.size() : "a bare value";
            out.add(brief(h.url()) + "  " + shape);
        }
        return out;
    }

    /**
     * A source, without the ids in it.
     *
     * <p>An address the page called carries the account's id and the conversation's.
     * What matters to a reader is which kind of answer it was, and a line an
     * assistant may well quote somewhere is no place for either.
     */
    private static String brief(String source) {
        return source == null ? null : source.replaceAll(
                "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "<id>");
    }

    /** Remember a conversation, and deliberately not its messages. */
    private void remember(io.github.pharaphara.lbc.site.Shapes.Convo c) {
        String name = c.who() != null && !c.who().isBlank() ? c.who()
                : c.adId() != null ? "ad " + c.adId() : "conversation";
        String seedUrl = c.url() != null && !c.url().isBlank() ? absolute(c.url())
                : c.id() != null ? io.github.pharaphara.lbc.site.Messages.conversationUrl(c.id())
                : null;
        // Found by the site's own id before anything else. A folder is named after
        // who the conversation is with, and a name can arrive later than the
        // conversation did, or change: naming it afresh each time would turn one
        // conversation into two, each with half the messages.
        String slug = c.id() == null ? null : talk.byId(c.id()).orElse(null);
        if (slug == null) {
            // Or the one opened from here, from the ad's page, before the site had
            // given it an id.
            slug = talk.openedAbout(c.adId()).orElse(null);
        }
        if (slug == null) {
            slug = Store.slugify(name, c.id() != null ? c.id() : seedUrl);
        }
        Map<String, Object> seed = new LinkedHashMap<>();
        seed.put("id", c.id());
        seed.put("who", c.who());
        seed.put("adId", c.adId());
        seed.put("about", c.about());
        seed.put("url", seedUrl);
        seed.put("lastAt", c.lastAt());
        // A listing gives the start of the last message and nothing else, which is
        // kept as a preview and never stored as a message: it would take number 1 and
        // leave every earlier message to be numbered after it, so the conversation
        // would read back newest first for ever. The numbering is chronological
        // because only a full read of a conversation writes messages.
        seed.put("preview", c.preview());
        talk.create(slug, seed);
        talk.numberFor(slug);
    }

    private static String absolute(String url) {
        return url.startsWith("http") ? url : "https://www.leboncoin.fr"
                + (url.startsWith("/") ? url : "/" + url);
    }

    private String whichThread(String number) {
        return talk.find(number).orElseThrow(() -> new LbcException(
                LbcException.Kind.NOT_FOUND,
                "\"" + number + "\" is not a conversation on disk",
                "the threads tool lists the numbers that exist"));
    }

    /** An ad number from a search, or the site's own id. */
    private String whichAd(String ad, String searchName) {
        String t = ad == null ? "" : ad.trim();
        if (t.isEmpty()) {
            throw new LbcException(LbcException.Kind.NOT_FOUND, "no ad was named");
        }
        // A long number is the site's own id. A short one is a row in a search, and
        // telling them apart by length is how every other tool here already does it.
        if (t.matches("\\d{5,}")) {
            return t;
        }
        String slug = store.resolve(searchName);
        return store.byNumber(slug, t).map(AdRecord::id).orElseThrow(() -> new LbcException(
                LbcException.Kind.NOT_FOUND,
                "\"" + t + "\" is not in search \"" + slug + "\"",
                "the results tool lists the numbers that exist, or pass the site's own ad id"));
    }

    /**
     * Write down what a page carried and what it was sent, for somebody to read.
     *
     * <p>The instrument the shapes in this tool were measured with. It writes real
     * conversations to the data directory, which is the user's own and nowhere else,
     * and it only happens when asked for.
     */
    private String writtenDown(io.github.pharaphara.lbc.site.Messages.Read read, String file) {
        Map<String, Object> dump = new LinkedHashMap<>();
        dump.put("props", read.props());
        List<Map<String, Object>> answers = new ArrayList<>();
        for (io.github.pharaphara.lbc.browser.Browser.Heard h : read.heard()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("url", h.url());
            one.put("json", h.json());
            answers.add(one);
        }
        dump.put("heard", answers);
        java.nio.file.Path f = talk.note(file, Json.pretty(dump));
        return "the page's own data, pruned, and the " + answers.size()
                + " answer(s) it received were written to " + f
                + " so somebody can read what the site actually sends";
    }

    private static String about(Map<String, Object> meta) {
        String a = str(meta.get("about"));
        return a == null || a.isBlank() ? null : a;
    }

    /** Minutes since a stamp the site wrote, or null when it is not one we can read. */
    private static Double minutesSinceSite(String stamp) {
        if (stamp == null || stamp.isBlank()) {
            return null;
        }
        for (String pattern : List.of("yyyy-MM-dd'T'HH:mm:ssZ", "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX")) {
            try {
                java.time.OffsetDateTime then = java.time.OffsetDateTime.parse(stamp.trim(),
                        java.time.format.DateTimeFormatter.ofPattern(pattern));
                return java.time.Duration.between(then, java.time.OffsetDateTime.now())
                        .toSeconds() / 60.0;
            } catch (RuntimeException ignored) {
                // Not this format. The next one, or null.
            }
        }
        return null;
    }

    /** Minutes since one of our own stamps, or null when it cannot be read. */
    private static Double minutesSince(String stamp) {
        if (stamp == null || stamp.isBlank()) {
            return null;
        }
        try {
            java.time.LocalDateTime then = java.time.LocalDateTime.parse(stamp.trim(),
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            return java.time.Duration.between(then, java.time.LocalDateTime.now())
                    .toSeconds() / 60.0;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ plumbing

    /** Load, place, filter, sort, window. No network anywhere in here. */
    private Result view(String slug, Map<String, Object> meta, Map<String, Object> filter,
                        String sort, int offset, int rows, double[] ref) {
        List<AdRecord> all = Market.withDistances(store.load(slug), ref);
        Map<String, Object> local = query.localFilter(Json.map(meta.get("criteria")),
                str(meta.get("category")), strings(meta.get("dropped")), strings(meta.get("ignored")));
        Map<String, Object> merged = new LinkedHashMap<>(local);
        if (filter != null) {
            merged.putAll(filter);
        }
        Selection.Kept kept = Selection.filter(all, merged);
        List<AdRecord> sorted = Selection.sort(kept.ads(), sort);
        Selection.Window window = Selection.window(sorted, offset, rows <= 0 ? DEFAULT_ROWS : rows);
        List<String> columns = View.columns(str(meta.get("category")), all);
        Market market = Market.of(kept.ads(), ref);

        List<String> warnings = new ArrayList<>();
        int broken = store.unreadable(slug);
        if (broken > 0) {
            warnings.add(broken + " unreadable line(s) in ads.jsonl: the count is incomplete,"
                    + " and refreshing an ad will refuse to rewrite the file");
        }
        if (!local.isEmpty()) {
            warnings.add("criteria the site does not apply, reapplied here: " + local);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ads", all.size());
        data.put("kept", kept.ads().size());
        data.put("dropped", kept.dropped());
        data.put("offset", window.offset());
        data.put("next", window.next());
        data.put("rest", window.rest());
        data.put("market", market);
        data.put("rows", window.ads().stream().map(r -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("n", r.number());
            row.put("id", r.id());
            row.put("price", Ads.price(r.ad()));
            row.put("title", io.github.pharaphara.lbc.render.Text.clip(Ads.title(r.ad()), 80));
            row.put("city", Ads.place(r.ad()).city());
            row.put("pro", Ads.isPro(r.ad()));
            row.put("sold", Ads.isSold(r.ad()));
            row.put("url", Ads.url(r.ad()));
            return row;
        }).toList());
        data.put("warnings", warnings);
        data.put("table", View.table(window.ads(), columns));
        return new Result("ok", List.of(), data);
    }

    /** The head, the markers, the table, then how to read the rest. */
    private List<String> lines(String slug, String url, Map<String, Object> data,
                               List<String> warnings, String continuation) {
        List<String> out = new ArrayList<>();
        Map<String, Object> totals = Json.map(data.get("totals"));
        Map<String, Object> collection = Json.map(data.get("collection"));
        List<String> head = new ArrayList<>();
        head.add("search \"" + slug + "\"");
        if (totals.get("total_all") != null) {
            head.add(View.number(totals.get("total_all")) + " announced");
        }
        head.add(View.number(data.get("ads")) + " collected");
        if (intOf(collection.get("duplicates")) > 0) {
            head.add(View.number(collection.get("duplicates")) + " duplicates dropped");
        }
        if (!String.valueOf(data.get("ads")).equals(String.valueOf(data.get("kept")))) {
            head.add(View.number(data.get("kept")) + " kept");
        }
        head.add(Boolean.FALSE.equals(data.get("network")) ? "offline"
                : View.number(collection.get("calls")) + " calls");
        out.add(String.join(" | ", head));
        out.addAll(View.summary((Market) data.get("market")));
        out.add("---");
        out.addAll(strings(data.get("table")));
        Map<String, Object> dropped = Json.map(data.get("dropped"));
        if (!dropped.isEmpty()) {
            out.add("hidden from this view: " + dropped);
        }
        warnings.forEach(w -> out.add("!! " + w));
        if (data.get("next") != null) {
            out.add("- more: " + continuation + "(offset=" + data.get("next") + ") for the"
                    + " remaining " + data.get("rest"));
        }
        String stop = str(collection.get("stop"));
        if (stop != null && List.of("pages", "ceiling", "pace").contains(stop)) {
            out.add("- stopped on \"" + stop + "\": call search again to continue where it left off");
        }
        return out;
    }

    private long lastTouched(String slug) {
        try {
            return java.nio.file.Files.getLastModifiedTime(
                    store.dir(slug, false).resolve("search.json")).toMillis();
        } catch (java.io.IOException e) {
            return 0;
        }
    }

    private static double[] reference(String near) {
        if (near == null || near.isBlank()) {
            return null;
        }
        String[] bits = near.split(",");
        if (bits.length < 2) {
            return null;
        }
        try {
            return new double[]{Double.parseDouble(bits[0].trim()),
                    Double.parseDouble(bits[1].trim())};
        } catch (NumberFormatException e) {
            throw new LbcException(LbcException.Kind.NOT_FOUND,
                    "near wants \"latitude,longitude\", got \"" + near + "\"");
        }
    }

    private static String join(List<String> items) {
        return items == null || items.isEmpty() ? "none" : String.join(", ", items);
    }

    private static List<String> strings(Object value) {
        List<String> out = new ArrayList<>();
        for (Object o : Json.list(value)) {
            out.add(String.valueOf(o));
        }
        return out;
    }

    private static int intOf(Object value) {
        Double d = Ads.num(value);
        return d == null ? 0 : d.intValue();
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String pad(String s, int width) {
        String t = s == null ? "" : s;
        return t.length() >= width ? t.substring(0, width - 1) + " "
                : t + " ".repeat(width - t.length());
    }

    private static boolean matches(String expected, String seen) {
        String a = fold(expected);
        String b = fold(seen);
        return !a.isEmpty() && !b.isEmpty() && (a.contains(b) || b.contains(a));
    }

    /** One folding rule for the whole tool, in Query. */
    private static String fold(String s) {
        return Query.fold(s);
    }
}
