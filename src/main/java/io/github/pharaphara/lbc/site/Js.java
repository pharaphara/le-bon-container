package io.github.pharaphara.lbc.site;

/**
 * The few pieces of JavaScript this tool runs inside the page.
 *
 * <p>All of them read. None of them pretends to be anything: no property is
 * patched, no fingerprint is forged. The api call below is the very same call the
 * page makes for itself, sent from the page, so it carries the real cookies and
 * the real origin because they are real.
 */
final class Js {

    private Js() {
    }

    /**
     * The payload the site derived from our URL, plus its totals.
     *
     * <p>Ads are stripped out on purpose: the embedded blob runs close to a
     * megabyte, and none of it should cross a process boundary just to read a
     * handful of counters.
     */
    static final String PAYLOAD = """
            () => {
              const n = document.getElementById('__NEXT_DATA__');
              if (!n) return {missing: true, keys: []};
              let p;
              try { p = (JSON.parse(n.textContent).props || {}).pageProps || {}; }
              catch (e) { return {missing: true, keys: []}; }
              const d = p.searchData || {};
              const totals = {};
              for (const k of Object.keys(d)) {
                if (k !== 'ads' && k !== 'ads_widget') totals[k] = d[k];
              }
              return {keys: Object.keys(p), search: p.search || null,
                      totals: totals, rendered: (d.ads || []).length};
            }""";

    /** One page of results, asked for the way the page asks for it. */
    static final String CALL = """
            async ([url, key, payload]) => {
              let r;
              try {
                r = await fetch(url, {method: 'POST',
                  headers: {'Content-Type': 'application/json', 'api_key': key},
                  body: JSON.stringify(payload), credentials: 'include'});
              } catch (e) { return {status: 0, reason: String(e).slice(0, 200)}; }
              if (!r.ok) {
                let body = '';
                try { body = (await r.text()).slice(0, 400); } catch (e) {}
                return {status: r.status, body: body};
              }
              try { return {status: 200, data: await r.json()}; }
              catch (e) { return {status: 200, reason: 'unreadable response'}; }
            }""";

    /**
     * Ads found by their shape rather than by a fixed path of keys.
     *
     * <p>The site reorganises its structure regularly. A walk that looks for any
     * object carrying a list_id and a subject keeps working when a path stops
     * existing, which is what turns a redesign into a warning instead of an
     * empty result.
     */
    static final String ADS_BY_SHAPE = """
            () => {
              const found = [];
              const walk = (x) => {
                if (!x || typeof x !== 'object' || found.length > 500) return;
                if (!Array.isArray(x) && 'list_id' in x && ('subject' in x || 'title' in x)) {
                  found.push(x); return;
                }
                for (const v of (Array.isArray(x) ? x : Object.values(x))) walk(v);
              };
              for (const s of document.querySelectorAll('script')) {
                const t = s.textContent || '';
                if (!t.includes('list_id')) continue;
                const a = t.indexOf('{'), b = t.lastIndexOf('}');
                if (a < 0 || b <= a) continue;
                try { walk(JSON.parse(t.slice(a, b + 1))); } catch (e) {}
              }
              return found;
            }""";

    /**
     * The ads the page has already rendered, all of them, as full objects.
     *
     * <p>This is the way in when the data calls are refused, which is what happens
     * without a session. A rendered page carries about thirty five complete ads,
     * so paging by url still works: slower, one render per page, but it works for
     * anyone who just started the container.
     */
    static final String RENDERED_ADS = """
            () => {
              const n = document.getElementById('__NEXT_DATA__');
              if (!n) return [];
              try {
                const p = (JSON.parse(n.textContent).props || {}).pageProps || {};
                return (p.searchData || {}).ads || [];
              } catch (e) { return []; }
            }""";

    /** One ad, from its own page. */
    static final String ONE_AD = """
            () => {
              const n = document.getElementById('__NEXT_DATA__');
              if (!n) return null;
              let pp;
              try { pp = (JSON.parse(n.textContent).props || {}).pageProps; }
              catch (e) { return null; }
              const found = [];
              (function walk(x) {
                if (!x || typeof x !== 'object' || found.length) return;
                if (!Array.isArray(x) && 'list_id' in x && ('subject' in x || 'title' in x)) {
                  found.push(x); return;
                }
                for (const v of (Array.isArray(x) ? x : Object.values(x))) walk(v);
              })(pp);
              return found[0] || null;
            }""";

    /**
     * The page's own data, pruned, for a page whose shape nobody has measured.
     *
     * <p>The search payload has a known path, so {@link #PAYLOAD} walks straight to
     * it. A mailbox does not: its shape is exactly the thing that has not been
     * measured, so the whole of {@code pageProps} comes back and the recognising
     * happens in Java, where a frozen sample can pin it.
     *
     * <p>Pruned on the way out, and the pruning is reported rather than silent. A
     * long string becomes its own length and a long array is cut, because a mailbox
     * can carry whole message histories and none of that needs to cross a process
     * boundary twice. {@code pruned} says how many times it happened, so a reading
     * that came back thin can never be mistaken for a page that was thin.
     */
    static final String NEXT_DATA = """
            () => {
              const n = document.getElementById('__NEXT_DATA__');
              if (!n) return {missing: true, keys: [], props: null, pruned: 0};
              let pp;
              try { pp = (JSON.parse(n.textContent).props || {}).pageProps; }
              catch (e) { return {missing: true, keys: [], props: null, pruned: 0}; }
              if (!pp || typeof pp !== 'object') {
                return {missing: true, keys: [], props: null, pruned: 0};
              }
              let pruned = 0;
              const prune = (x, depth) => {
                if (depth > 24 || x === null || typeof x !== 'object') {
                  if (typeof x === 'string' && x.length > 4000) { pruned++; return x.length + ' chars'; }
                  return x;
                }
                if (Array.isArray(x)) {
                  const cut = x.length > 200;
                  if (cut) pruned++;
                  return (cut ? x.slice(0, 200) : x).map((v) => prune(v, depth + 1));
                }
                const out = {};
                for (const k of Object.keys(x)) out[k] = prune(x[k], depth + 1);
                return out;
              };
              const props = prune(pp, 0);
              return {missing: false, keys: Object.keys(pp), props: props, pruned: pruned};
            }""";

    /**
     * What a page offers to type into and click, by name.
     *
     * <p>Reads and only reads: it types nothing and clicks nothing. It exists
     * because of one measured failure. A click aimed at a button by its position
     * once landed beside it, since the composer grows with a long text and pushes
     * the page down, and the message was typed perfectly and never sent. So the
     * send button is found by its accessible NAME, and this is what reports which
     * names a page actually has when none of the expected ones is there.
     */
    static final String COMPOSER = """
            () => {
              const seen = (el) => {
                const r = el.getBoundingClientRect();
                const s = getComputedStyle(el);
                return r.width > 0 && r.height > 0 && s.visibility !== 'hidden'
                       && s.display !== 'none';
              };
              const name = (el) => (el.getAttribute('aria-label')
                || el.getAttribute('title') || el.getAttribute('placeholder')
                || (el.innerText || '').trim() || el.getAttribute('name') || '').slice(0, 80);
              const boxes = [];
              for (const el of document.querySelectorAll(
                      'textarea, input[type=text], [contenteditable=true], [role=textbox]')) {
                if (!seen(el)) continue;
                boxes.push({name: name(el), tag: el.tagName.toLowerCase(),
                            editable: el.isContentEditable === true,
                            value: (el.value !== undefined ? el.value : el.innerText || '').slice(0, 400)});
              }
              const buttons = [];
              for (const el of document.querySelectorAll('button, [role=button], input[type=submit]')) {
                if (!seen(el)) continue;
                const t = name(el);
                if (t) buttons.push(t);
              }
              return {boxes: boxes, buttons: buttons, title: document.title};
            }""";

    /**
     * What the site answers for one category id.
     *
     * <p>Every label on the page is read, not just the first one: some ids are
     * GROUPS of sections. Measured on one that the site happily confirms
     * understanding, which then returns tens of millions of ads with a different
     * label on every probe.
     */
    static final String PROBE = """
            () => {
              const n = document.getElementById('__NEXT_DATA__');
              if (!n) return {missing: true};
              let p;
              try { p = (JSON.parse(n.textContent).props || {}).pageProps || {}; }
              catch (e) { return {missing: true}; }
              const d = p.searchData || {};
              const labels = {};
              for (const a of (d.ads || [])) {
                if (a.category_name) labels[a.category_name] = 1;
              }
              return {confirmed: (((p.search || {}).filters || {}).category || {}).id || null,
                      total: d.total_all, labels: Object.keys(labels),
                      ads: (d.ads || []).length, title: document.title};
            }""";
}
