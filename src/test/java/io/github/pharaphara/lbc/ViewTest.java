package io.github.pharaphara.lbc;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import io.github.pharaphara.lbc.render.View;
import io.github.pharaphara.lbc.stats.Market;
import io.github.pharaphara.lbc.store.Ads;
import io.github.pharaphara.lbc.store.Store.AdRecord;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bounded output. This is what keeps a conversation from being buried. */
class ViewTest {

    private static final Pattern ENGLISH = Pattern.compile("[0-9],[0-9]{3}");

    private List<AdRecord> ads() {
        return Fixtures.records("finder-offset0.json");
    }

    @Test
    void anAdFitsOnOneLine() {
        for (List<String> cols : List.of(List.<String>of(), List.of("km", "year"))) {
            for (String line : View.table(ads(), cols)) {
                assertFalse(line.contains("\n"));
                assertTrue(line.length() <= View.WIDTH,
                        line.length() + " > " + View.WIDTH + ": " + line);
            }
        }
    }

    @Test
    void aDescriptionNeverAppearsInATable() {
        // Ad number 8 carries 6588 characters of description.
        List<String> lines = View.table(ads(), List.of("km", "year"));
        assertTrue(lines.stream().noneMatch(l -> l.contains("state of health")));
    }

    @Test
    void columnsFollowWhatIsBeingLookedAt() {
        assertEquals(List.of("km", "year"), View.columns("cars", List.of()));
        assertEquals(List.of(), View.columns("furniture", List.of()));
        // With no known category, look at what the ads actually carry.
        assertEquals(List.of("km", "year"), View.columns(null, ads()));
    }

    @Test
    void aSoldAdSaysSoEvenWithALongTitle() {
        AdRecord sold = ads().stream()
                .filter(r -> Ads.isSold(r.ad())).findFirst().orElseThrow();
        assertTrue(View.row(sold, List.of("km", "year")).contains("[sold]"));
    }

    @Test
    void theDetailViewPagesTheDescription() {
        AdRecord big = ads().stream()
                .filter(r -> Ads.body(r.ad()).length() > 6000).findFirst().orElseThrow();
        String view = View.ad(big, 0, 2000);
        assertTrue(view.contains("of 6588 characters"), view.substring(view.length() - 200));
        assertTrue(view.contains("offset=2000"));
        String rest = View.ad(big, 2000, 2000);
        assertFalse(rest.equals(view));
        // The list already carries what the ad page carries. Nothing to fetch.
        assertTrue(view.contains("mileage:"));
        assertTrue(view.contains("photos"));
    }

    @Test
    void noOutputCarriesAnEnglishSeparator() {
        // "19,994 EUR" has no business in a French listing. One formatter is the
        // only reason this holds, and this sweep is what keeps it true.
        List<String> rendered = new ArrayList<>(View.table(ads(), List.of("km", "year")));
        rendered.addAll(View.table(ads(), List.of()));
        rendered.addAll(View.summary(Market.of(
                Market.withDistances(ads(), new double[]{44.35, 2.57}), new double[]{44.35, 2.57})));
        rendered.add(View.ad(ads().get(7), 0, 500));
        for (String line : rendered) {
            assertFalse(ENGLISH.matcher(line).find(), "english separator in: " + line);
        }
    }

    @Test
    void aConversationListFitsTheSameWidth() {
        List<io.github.pharaphara.lbc.store.Threads.ThreadInfo> all = List.of(
                new io.github.pharaphara.lbc.store.Threads.ThreadInfo(1, "camille-7781",
                        "Camille avec un nom tres long qui doit etre coupe", "1000000001",
                        "/messagerie/c-7781", 13, 71.4, "you", "ok",
                        "Table en chene avec rallonges et un titre vraiment tres long pour voir", "2026-03-10T18:25:24+0000"),
                new io.github.pharaphara.lbc.store.Threads.ThreadInfo(2, "alex-2104",
                        null, null, null, 0, 0.3, null, "ok", null, null));
        for (String line : View.threads(all)) {
            assertTrue(line.length() <= View.WIDTH,
                    line.length() + " > " + View.WIDTH + ": " + line);
            assertFalse(ENGLISH.matcher(line).find(), "english separator in: " + line);
        }
    }

    @Test
    void aMessageSaysWhoWroteItOnEveryLine() {
        // Labelled on every message rather than once at the top, because the line
        // between what may be quoted back to somebody and what may not is exactly the
        // line between the two sides, and a reader skimming for a quote should not
        // have to count turns to find it.
        List<io.github.pharaphara.lbc.store.Threads.Message> msgs = List.of(
                new io.github.pharaphara.lbc.store.Threads.Message(1, "k1",
                        "2026-09-14 17:20:00", "you", "Bonjour, toujours disponible ?", null),
                new io.github.pharaphara.lbc.store.Threads.Message(2, "k2",
                        "2026-09-14 17:21:00", "them", "Oui, il a peu servi", null));
        List<String> out = View.thread("Camille", "1000000001", msgs, 0, 25);
        assertTrue(out.stream().anyMatch(l -> l.contains("YOU")));
        assertTrue(out.stream().anyMatch(l -> l.contains("them")));
        assertTrue(out.get(0).contains("Camille") && out.get(0).contains("2 messages"));
    }

    @Test
    void aLongConversationSaysHowToReadTheRest() {
        List<io.github.pharaphara.lbc.store.Threads.Message> msgs = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            msgs.add(new io.github.pharaphara.lbc.store.Threads.Message(i, "k" + i,
                    "2026-09-14 17:20:00", i % 2 == 0 ? "them" : "you", "message " + i, null));
        }
        List<String> out = View.thread("Camille", "325", msgs, 0, 10);
        assertTrue(out.get(out.size() - 1).startsWith("- more: thread(offset=10)"),
                "whatever was cut has to say so and give the way to read the rest: "
                        + out.get(out.size() - 1));
    }

    @Test
    void bigNumbersGetASpaceNotAComma() {
        assertEquals("19 994", View.number(19994));
        assertEquals("1 234 567", View.number(1234567));
        assertEquals("999", View.number(999));
        assertEquals("--", View.number(null));
        assertEquals("19 995", View.number(19994.6));
        assertEquals("119 990 €", View.euros(119990));
    }

    @Test
    void aYearKeepsItsFourDigitsTogether() {
        // "median year: 2 024" means nothing at all.
        assertEquals("2024", View.year(2024));
        List<String> summary = View.summary(Market.of(ads(), null));
        String year = summary.stream().filter(l -> l.startsWith("median year")).findFirst().orElseThrow();
        assertFalse(year.contains("2 0"), year);
    }

    @Test
    void medianMileageIsReadable() {
        List<String> summary = View.summary(Market.of(ads(), null));
        String km = summary.stream().filter(l -> l.startsWith("median mileage"))
                .findFirst().orElseThrow();
        assertTrue(km.contains(" km"), km);
        assertFalse(ENGLISH.matcher(km).find(), km);
    }
}
