<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/brand/banner-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="assets/brand/banner-light.png">
  <img alt="le bon container. A browser with a head. A container with a purpose. MCP server, headed Chromium, Docker." src="assets/brand/banner-light.png" width="100%">
</picture>

[Français](README.md) · **English**

# le bon container

**A browser with a head. A container with a purpose.**

Browse [leboncoin.fr](https://www.leboncoin.fr) with an AI, through a real
browser, over [MCP](https://modelcontextprotocol.io).

![build](https://github.com/pharaphara/le-bon-container/actions/workflows/build.yml/badge.svg)

You talk to your assistant in plain words, and it uses leboncoin the way you would,
in a real browser and with your own session. It can **take the measure of a market**,
**dig into an ad**, **read your messages** and **answer in a conversation**, well
enough to carry a negotiation on one item.

An application to install on your machine, or a container if you prefer. Fourteen
tools, and answers written to be read by an assistant: the markers first, a compact
table next, the full detail on disk, and numbers that never move.

**Using it**
[What you can do with it](#what-you-can-do-with-it) ·
[Three ways to run it](#three-ways-to-run-it) ·
[The tools](#the-tools)

**Installing it**
[Installing it](#installing-it) ·
[Connecting a client](#connecting-a-client) ·
[Configuration](#configuration)

**Understanding it**
[How it works](#how-it-works) ·
[Messaging, and what it refuses to do](#messaging-and-what-it-refuses-to-do) ·
[No disguise](#no-disguise-ever) ·
[Roadmap](#roadmap)

## What you can do with it

Six uses, from the most common to the most committing. For each: what you say, what
the assistant calls, and what comes back. The examples are in the format of the real
answers, sometimes shortened, with invented contents.

Categories and filter values take the site's own words ("Voitures", "électrique",
"particulier"). The tools answer in English, like the code. Only the documentation
comes in two languages.

### 1. Taking the measure of a market

> "What does a second hand electric mountain bike go for around Rodez, under
> 1,500 euros?"

The assistant calls `search`, which brings back a hundred ads for one page render and
one call, then `stats` if it wants a median price per brand or per year.

```
search "vtt-electrique-8778" | 47 announced | 46 collected | 1 calls
prices: median 915 €, middle half 500 € to 1 250 €, range 30 € to 1 500 €
market: 45 private, 1 pro, median age 118 d, 6 bumped since first posted
---
  n      price  place              age   by   title
  1    1 050 €  Auriac-Lagast (1…  14 j  P    VTT electrique
  2      800 €  Rodez (12)         50 j  P    Vtt electrique giant
  3    1 400 €  Nauviale (12)      30 j  P    Vtt electrique
  …
!! condition the site applied: global_BDC
- more: results(offset=25) for the remaining 21
```

What matters is above the table: the median, the middle half of the prices, the
median age of the ads, and how many were bumped back to the top, which says an asking
price is not working. Lines starting with `!!` say what the site did with your
request without telling you.

### 2. Sorting and digging, without asking the site again

> "Show me only private sellers under 1,000, cheapest first. And give me the detail
> of number 7."

`results` filters and sorts what is already on disk, as many times as you like. `ad`
returns everything the site knows about one ad: the whole description, the
attributes, the seller, the photo count. **Neither touches the network**, because the
list of results already carries all of it. And 7 stays 7: a number is given the first
time an ad is seen and never changes, even after a sort.

### 3. Checking an ad is still what it was

> "Is number 7 still for sale, and at the same price?"

`ad(number=7, refresh=true)` goes back to the ad's page and says what changed since
it was collected:

```
!! changed since it was collected: price: 1 050 € becomes 950 €
```

That is the only thing a visit adds: whether the price moved, or whether it sold.

### 4. Reading your messages

> "Has anybody answered me?"

`threads` lists the conversations of the account signed into the browser:

```
read from the site | 2 conversations | autonomy: full | 0 of 3 new conversations used today
---
  n  with                 read    last  by     about
  1  Camille                 -     3 h  ?      Table en chêne avec rallonges
  2  Dominique               4    12 j  YOU    Lampe de bureau
```

Then `thread(number=1)` opens one, every message labelled with who wrote it:

```
with Camille | ad 1000000001 | 4 messages
about: Table en chêne avec rallonges
[1] YOU   2026-03-02T15:20:09+0000
    Bonjour, votre table est-elle toujours disponible ?
[2] them  2026-03-02T15:21:27+0000
    Bonjour, oui toujours disponible. On l'a depuis six ans.
[3] YOU   2026-03-10T15:59:47+0000
    Merci. Mon offre à 300 € reste valable si vous ne trouvez pas preneur.
[4] them  2026-03-10T18:25:24+0000
    D'accord, bonne soirée
they wrote last, about 3 h ago.
- to answer: reply(number=1, seen=4, text=…)
- facts here are only what they wrote to you and what their own photos show.
```

Three labels, and the third matters: `YOU`, `them`, and `site` for the messages the
platform sends by itself ("your offer was sent"). Those are nobody's words, and the
assistant must not quote them as if they were.

### 5. Answering, and carrying a negotiation

> "Tell her I can come by on Saturday morning if that suits her."

`reply` sends **one** message in a conversation that exists:

```
reply | ok | 4 to 5 messages | 27772 ms
sent, one copy only. The conversation now has 5 messages.
```

The message is typed into the page, the button is clicked by its name, then the
conversation is read again and the messages are counted: it is that count which says
"sent", not the click. The tool refuses by itself in three cases, before typing
anything: when the last message is already yours (two in a row reads as eagerness),
when the conversation has moved since you read it, or when that exact text has just
gone out. `sent` shows everything that ever left, in full, failures included.

One rule no code can keep on the assistant's behalf, written where it re-reads it at
every turn: **never state a fact that is not true.** No invented competitor, no
invented deadline. The only facts in a negotiation are what the other person wrote
and what their own photos show.

### 6. Writing to a seller for the first time

> "Ask the seller of ad 3 whether it is still available."

`contact` opens **one** conversation about an ad. It is the only capped tool: three
new conversations a day, never twice about the same ad, because many messages in one
thread is a negotiation and many threads opened with strangers is spam.

It is also the least proven, and you should know it: reading and replying were
measured end to end on the live site, while a first contact is measured as far as the
"Contacter" button and no further. Start with `contact(dry=true)`, which goes as far
as the button and clicks nothing. The detail is in [what was measured and what was
not](#messaging-and-what-it-refuses-to-do).

### And when something is off

| What you see | What it means | What to do |
|---|---|---|
| `state: wall` | The site wants proof there is a human. | Open the browser, pass the check by hand, run it again. Do not insist. |
| A search comes back too wide | The site ignored a filter without saying so. | `filters` compares the address asked for with what the site kept of it. |
| `unknown_structure` | A page was not recognised. **This is not an empty mailbox.** | Run it again with `debug=true`, which writes down what the page carried. |
| `not_sent` | The click happened and nothing left. | Read the conversation again, then retry. |
| `unconfirmed` | The message may have gone out. | Look at the conversation with your own eyes. **Do not send it again.** |
| "access temporarily restricted" | The site has put the address on the naughty step. | Stop and wait. Clicking changes nothing. |

`status` says how everything is wired, and `status(browser=true)` asks the browser
what it announces about itself.

## Three ways to run it

The same tool, three installs, depending on where you want the browser to live.

| | On your own computer | In a container, at home | With your own browser |
|---|---|---|---|
| Who it is for | You alone, on your machine. | A server, a NAS, several clients. | Anyone who already has a signed-in Chromium somewhere. |
| What gets installed | An `.msi` or a `.dmg`, about 100 MB. | `docker compose up -d`, a 2.2 GB image. | Either, plus `LBC_CDP_URL`. |
| The browser | The Chrome or Edge already on the machine. | A Chromium inside the container. | Yours, with its session. |
| Where to pass the check | In the window that opens. | At <http://localhost:7900>. | In your browser. |
| How the assistant talks to it | It starts it itself (`--stdio`). | Over HTTP, on port 8788. | Depends on the install chosen. |
| Stays running | For the length of the conversation. | All the time, session kept warm. | Depends on the install chosen. |
| Where a setting goes | `settings.yaml` | `compose.yaml` | Either. |

If in doubt: on your computer if you use it now and then, in a container if several
assistants must share one session or if you want it running with your machine off.

In all three, **one thing is yours to do, once**: open the browser, pass the anti
robot check if one appears, and sign in to your account if you want messaging. The
profile remembers it afterwards.

## Installing it

Two ways, and the first one needs nothing but the application itself.

### On your own computer, Windows or Mac

Three steps, no command line.

**1. Download the file that matches your machine.**

| Your machine | The file |
|---|---|
| Windows | [the `.msi` installer](https://github.com/pharaphara/le-bon-container/releases/download/edge/le-bon-container-edge-windows-x64.msi) |
| Mac with an Apple chip, M1 to M4 | [`le-bon-container-macos-arm64.dmg`](https://github.com/pharaphara/le-bon-container/releases/download/edge/le-bon-container-edge-macos-arm64.dmg) |
| Mac with an Intel processor | [`le-bon-container-macos-x64.dmg`](https://github.com/pharaphara/le-bon-container/releases/download/edge/le-bon-container-edge-macos-x64.dmg) |

If you are not sure which Mac you have: Apple menu, About This Mac. A line saying
"Chip" means Apple, a line saying "Processor" means Intel.

Nothing else has to be installed first, neither Docker nor Java. Expect about a
hundred megabytes to download, and as much on disk.

**2. Open it, and get past the warning.**

There will be one, and it is not a sign that something is wrong: this software is
signed by no paid developer account, and both systems treat that like any program
they do not recognise.

- **Windows**: double click the `.msi`. If "Windows protected your PC" appears,
  click More info, then Run anyway. No administrator password is asked for: it
  installs for your account.
- **Mac**: open the `.dmg`, drag the application into Applications, then launch
  it. macOS refuses the first time. Open System Settings, Privacy and Security,
  scroll to the bottom, and click Open anyway.

**3. Tell your assistant where to find it.**

This tool does not drive itself: it hands fourteen tools to an assistant that speaks
[MCP](https://modelcontextprotocol.io), the Claude desktop app for instance. In
your assistant's MCP servers configuration, add this.

On Windows, replacing `YOU` with your user name:

```json
{ "mcpServers": { "lbc": {
  "command": "C:\\Users\\YOU\\AppData\\Local\\le-bon-container\\le-bon-container.exe",
  "args": ["--stdio"] } } }
```

On a Mac:

```json
{ "mcpServers": { "lbc": {
  "command": "/Applications/le-bon-container.app/Contents/MacOS/le-bon-container",
  "args": ["--stdio"] } } }
```

Restart the assistant, and you can ask it, in French: "cherche des VTT électriques
à moins de 1 500 € autour de Rodez". There is nothing for you to launch: the
assistant starts the tool when it needs it, and stops it with itself.

**One thing has to be on the machine already**: Google Chrome, Microsoft Edge or
Chromium. The tool uses the browser you have rather than downloading one of its
own, and that is not thrift: [it is the difference between reading the site and
being stopped](#how-the-browser-is-started-and-why-that-matters-more-than-anything).

### The first time, one click that is yours to make

At startup a browser window opens by itself. Go to
[leboncoin.fr](https://www.leboncoin.fr) in it, and if the site shows an "I am not
a robot" check, pass it. Sign in to your account if you want to.

This is the one thing no software should do for you, and this project does not work
around it: nothing here forges a browser fingerprint and nothing buys a captcha
solution. One click, once, and the profile remembers it, restarts included.

It is not optional, and it is worth knowing why. Measured on a brand new profile:
the site renders its pages happily, but refuses the data calls with a 403 carrying
an anti robot marker, and after a few requests it starts challenging the page
itself. A brand new profile simply has no clearance. Whether an account buys
anything beyond that was not measured, so this document does not claim it.

### With Docker, on a server, a NAS, a shared machine

```bash
docker compose up -d
```

Then point your client at it: see [connecting a client](#connecting-a-client), for
Claude Code, Claude, ChatGPT and Codex.

Nothing to compile and no JDK to install: the image is built and published by CI.

The first time, run `docker compose up` without `-d`: the container prints a short
banner with both addresses and the state of the profile. Afterwards
`docker compose logs lbc` shows it again at any time. Docker prints nothing from
inside a detached container, which is a Docker limit rather than an oversight.

The click above happens through a page here: open <http://localhost:7900>, where
you are looking at the container's own browser, and pass the check in it.

## The desktop install, in detail

What [installing it](#on-your-own-computer-windows-or-mac) above leaves out,
because it does not need to be said for it to work.

**There are unzip-and-run versions too**, for anyone who would rather install
nothing: `…-windows-x64-portable.zip` holds `le-bon-container.exe`, and the
`…-macos-*.zip` files hold the same `.app` as the disk images. Nothing is written
anywhere but your data directory.

**macOS refuses a version number that starts with zero.** The application shows one
more than the project does — `1.1.x` for a project in `0.1.x` — and the file name
carries the real one.

**No Java to install**: every file carries a runtime cut to the modules this
application loads. Measured at build time, on the Windows side: 100 MB for the msi,
99 MB for the zip, of which 50 MB is the Java runtime and 33 MB the Node runtime
Playwright carries. The macOS images are the same order, 106 MB for Apple silicon
and 109 MB for Intel. Around 120 MB on disk once installed, against 2.2 GB for the
Docker image, because the browser and the screen are already there.

**Updates follow the same rhythm as the image.** Two channels, both built and
published by CI:

| | Docker image | Windows and Mac |
|---|---|---|
| On every change to `main` | `ghcr.io/pharaphara/lbc:latest` | the [`edge`](https://github.com/pharaphara/le-bon-container/releases/tag/edge) prerelease |
| On every published version | `ghcr.io/pharaphara/lbc:0.1.0` | the numbered release |

The `edge` addresses never change, and always serve the newest build. They are the
ones linked above:

```
…/releases/download/edge/le-bon-container-edge-windows-x64.msi
…/releases/download/edge/le-bon-container-edge-windows-x64-portable.zip
…/releases/download/edge/le-bon-container-edge-macos-arm64.dmg
…/releases/download/edge/le-bon-container-edge-macos-x64.dmg
```

Every `edge` build carries a higher version than the one before, on purpose:
Windows decides between installing and doing nothing by comparing versions, so two
installers that both call themselves `0.1.0` are one product it already has. With a
number that climbs, an installer installs over the previous one and nothing has to
be uninstalled.

**Nothing updates itself on your machine**, though: it is an installer to run
again, or a folder to replace. The profile and the searches live elsewhere, so
reinstalling touches neither your session nor your data.

**On both systems being suspicious**, whose gestures are given above: a Windows
signing certificate costs a few hundred a year, and Apple notarising needs a
developer account. This project has neither, and saying so is more honest than
pretending the warning is not there. From a terminal on a Mac,
`xattr -dr com.apple.quarantine /Applications/le-bon-container.app` does what the
settings button does.

What the desktop install changes against the container, mostly in its favour:

| | Container | Desktop install |
|---|---|---|
| Browser | a downloaded Chromium, brand new profile | your own Chrome or Edge |
| Seeing the page | <http://localhost:7900>, a viewer | the window is on your desktop |
| Profile and data | Docker volumes | `%LOCALAPPDATA%\le-bon-container\` or `~/Library/Application Support/le-bon-container/` |
| How it is talked to | HTTP on `localhost:8788` | HTTP, or standard input with the client starting everything |
| To install first | Docker | nothing |

The browser opens on a **profile of its own**, not the one you browse with: Chrome
refuses to open a debugging port on a profile that is already open, and mixing the
two would be unpleasant anyway.

To stop it: close the console window on Windows, quit the application on a Mac, or
close the assistant if it was the one that started it. The browser closes with it,
and cleanly, so there is no "restore session" bar on the next start.

To build it yourself, with a JDK 21:

```powershell
mvn -B -DskipTests package
pwsh package/windows/package.ps1          # -Type msi or -Type portable
```

```bash
mvn -B -DskipTests package
./package/macos/package.sh                # --type dmg or --type portable
```

The msi needs [WiX 3](https://github.com/wixtoolset/wix3/releases); without it the
script says so and still produces the zip. Each script builds for the machine it
runs on: jpackage knows no other way.

## Connecting a client

Two ways to be talked to, and they do not serve the same thing.

**Over HTTP**, at `http://localhost:8788/mcp`: a server that runs, that several
clients can share, and whose browser and profile stay warm between conversations.
That is what the container does, and the only mode that suits a ChatGPT or a
machine somewhere else.

**Over standard input**, with `--stdio`: the client starts the program itself, so
there is nothing to launch first and nothing left running afterwards. With the
Windows or macOS install, this is usually what you want.

### Over HTTP

The server listens at `http://localhost:8788/mcp`. Here are the four common cases.

**Claude Code**

```bash
claude mcp add --transport http lbc http://localhost:8788/mcp
```

**Claude desktop app**

In the MCP servers configuration file:

```json
{ "mcpServers": { "lbc": { "type": "http", "url": "http://localhost:8788/mcp" } } }
```

Recent versions also let you add a custom connector from the settings, with the
same address.

**ChatGPT**

This one needs a **public HTTPS address**: ChatGPT will never reach your
`localhost`. Put a reverse proxy with TLS in front of port 8788, say
`lbc.example.org`, then add it as a custom connector in your account settings.
Whether that feature is available depends on your plan and settings, which this
document cannot know for you. And do not expose it without authentication in
front: these tools drive a browser carrying your session.

**Codex**

In `~/.codex/config.toml`:

```toml
[mcp_servers.lbc]
command = "npx"
args = ["-y", "mcp-remote", "http://localhost:8788/mcp"]
```

That form goes through a bridge, so it works whatever the version. If yours takes
an http address directly, declaring it that way skips the bridge.

**Any other client that only speaks stdio** connects the same way, through a
bridge such as `mcp-remote` pointed at the same address — or, with the desktop
install, through no bridge at all: see just below.

### Over standard input

The path to the program, then `--stdio`. Nothing to launch first: the client starts
the server when it needs it, and stops it with itself. This is what the desktop
install does, and the configuration for the Claude desktop app is given [right at
the top](#on-your-own-computer-windows-or-mac).

**Claude Code**:

```bash
claude mcp add lbc -- /Applications/le-bon-container.app/Contents/MacOS/le-bon-container --stdio
```

**Codex**, in `~/.codex/config.toml`:

```toml
[mcp_servers.lbc]
command = "/Applications/le-bon-container.app/Contents/MacOS/le-bon-container"
args = ["--stdio"]
```

In this mode standard output belongs to the protocol: a log line landing there
would not be noise, it would be a parse error at the other end. So the logs go to
a file, and the banner to standard error, which clients know how to show:

```
%LOCALAPPDATA%\le-bon-container\lbc.log
~/Library/Application Support/le-bon-container/lbc.log
```

The browser opens when the client starts the server, and closes with it. Start two
clients and the second attaches to the first one's browser rather than opening a
second.

## The tools

Fourteen, grouped by what they are for. The right hand column says what a call costs
the site, because that is what decides whether it can be repeated without a thought.

**Searching and comparing**

| Tool | What it does | What it asks of the site |
|---|---|---|
| `search` | Collects a search. Returns the market markers, then a table. | One page render, then one call per hundred ads. |
| `results` | Re-reads what was collected: filter, sort, page. | Nothing. |
| `ad` | Everything about one ad. `refresh=true` goes back to see whether the price moved. | Nothing, or one render with `refresh`. |
| `stats` | The market in numbers, optionally by brand, year, city or seller. | Nothing. |
| `filters` | What the site kept of a search address, and what it quietly threw away. | One render. |
| `categories` | The 45 measured categories, or a probe of one id. | Nothing, or one render per probe. |

**Reading your messages**

| Tool | What it does | What it asks of the site |
|---|---|---|
| `threads` | The conversations in the mailbox: with whom, about which ad, since when. | One render, or nothing with `offline`. |
| `thread` | One conversation, every message, each labelled with who wrote it. | One render, or nothing with `offline`. |

**Writing**

| Tool | What it does | What it asks of the site |
|---|---|---|
| `reply` | **One** message in a conversation that exists. One click, no retry. | One render, the send, one re-read. |
| `contact` | Opens **one** conversation about an ad. The only capped tool. | One render, the send, one re-read. |
| `sent` | Everything that ever left here, in full, failures included. | Nothing. |

**Housekeeping**

| Tool | What it does | What it asks of the site |
|---|---|---|
| `searches` | The searches on disk, and the one the other tools default to. | Nothing. |
| `forget` | Deletes a search and its ads. Conversations are never touched. | Nothing. |
| `status` | How everything is wired, and where to click if a wall appears. | Nothing. |

`reply` and `contact` take `dry=true`: every check is run, the box and the button are
found and named, and nothing is sent.

## How it works

Four things were measured rather than assumed, and they are the whole design.

**The page hands over its own search payload.** A results page embeds the exact
query the site derived from the URL. So LBC never invents a filter name: it builds
a URL out of parameters that were each measured against the total the site
announces, renders it once, then replays the site's own payload to page through the
rest. Rendering is the expensive part, and it happens once.

**Paging is on `offset` alone.** The `pivot` the site returns looks like a cursor
but is a list of ids already shown, and replaying it from offset zero hands back
the same ads. `max_pages` comes out at 2 for 122 ads, so it is reported and never
trusted.

**The list already carries everything.** Measured on one ad: 6588 characters of
description in the search results, exactly as many as on the ad's own page, plus
every attribute and every photo. So `ad` costs nothing and touches no network.
Visiting an ad only tells you one thing the list cannot: whether the price moved
or it has been sold since.

**The api repeats itself.** Three responses totalling 224 lines once carried only
120 distinct ids. Deduplication is a requirement here, not a precaution, and the
count you read is always the count of unique ads.

**And when the data calls are refused, the rendered pages still work.** Until a
profile has clearance, LBC reads what the page itself renders, about thirty five
ads at a time, and pages by url instead. It is slower, one render per page, and the
answer says so in as many words rather than pretending otherwise. Pass the check
once and the fast path opens by itself.

**And messaging asks for nothing the page did not ask for.** Measured: the mailbox
page carries no conversation at all. It is drawn by the browser, which fetches the
list once the page is open, then the messages of the conversation on screen. So LBC
opens the page the way a person does, and reads **the answers the page received for
itself**. It makes no request of its own and keeps no address to call: which of those
answers is the mailbox is decided by its **shape**, never by where it came from, so
the day the site moves its calls nothing here notices. A results blob runs close to a
megabyte, so ads are recognised inside the page; a mailbox is tens of conversations,
so the recognising happens in Java, where a frozen sample can pin it. That single move
is what makes "we do not guess" and "all of it is testable offline" the same sentence.

And one thing that is not about the site at all: **numbers never move.** An ad
keeps the number it was given the first time it was seen. `ad(number=7)` means the
same ad ten messages later, after two more pages and a sort by price. So do a
conversation and a message, and there for one more reason: a mailbox is listed newest
first, so a position means something different every time somebody writes to you. That
single property is what makes a long conversation with a marketplace bearable.

## Categories are measured, not copied

Forty five of them, and every id came from the site's own data rather than from
somebody's notes. Each ad carries both its `category_id` and its `category_name`,
so browsing the whole site sorted by date hands back canonical pairs by the dozen:
210 ads over six pages gave 44 of them in one sitting.

That method immediately corrected two ids that looked right and were not. Toys is
41, while 40 is Collection. Garden is 52, and 32 is industrial equipment. Either
one would have returned an empty market with no error at all, which is the failure
that matters here: a wrong id does not fail, it just quietly finds nothing.

So a name that was never measured is refused rather than used. Any numeric id works
directly, and `categories(verify=["70"])` probes one on the spot and tells you what
the site calls it.

## No disguise, ever

The wall on this kind of site is a JavaScript challenge, not a fingerprint. Six
sessions across four spoofed fingerprints were all refused, while one real browser
with a real session walked straight through. A better disguise is the wrong
dimension.

So LBC drives a real browser with your own session. It does not patch `navigator`,
it does not forge a user agent, it does not even pass the flag that hides
automation, and it never calls a captcha solving service. Faced with a check it
waits, because a real browser usually clears one on its own, then ticks at most one
checkbox. A puzzle is where it stops and tells you to look at
<http://localhost:7900>. A test enforces all of this: fifteen patterns are banned
from the source tree, and the scanner is itself tested against a known disguise.

## How the browser is started, and why that matters more than anything

This is the most useful thing this project learned, and it was measured by
comparing this container against a browser that has been reading this kind of site
daily for months without ever being restricted.

| Seen from inside a page | Browser started by the library | Browser started normally |
|---|---|---|
| `navigator.webdriver` | `true` | `false` |
| `navigator.plugins` | 0 | 5 |

Letting Playwright launch the browser adds the automation flag, and the page can
see it. Starting an ordinary desktop browser with a debugging port open, then
merely attaching to it, does not. That was the only structural difference between
the two setups.

So the application starts an ordinary browser itself, with a debugging port open,
and attaches to it. That is what `LBC_BROWSER: attach` does. Nothing is forged and
nothing is hidden: a flag is simply not added. No `navigator` is patched, the well
known flag that hides automation is still not passed, and the whole difference
comes down to how the program is started.

Which browser it starts depends on the machine, and the order is not innocent:
your Chrome, Edge or Chromium first, Playwright's Chromium last. A browser somebody
installed and reads the web with carries a profile, a history and a reputation; the
copy a test library downloaded carries none of that, and the sites that hand out
walls can tell. In the container that copy is the only one there is, which is one
more reason to prefer the Windows install when you have the choice.

If a browser is already listening on port 9222, that one is used and nothing is
started: yours, with your session, still beats ours.

`LBC_BROWSER: launch` gives the old behaviour back, where the library launches the
browser itself: simpler, and louder. `LBC_BROWSER: off` starts nothing at all.

## Nothing silent

Every reduction is counted and shown, on a line starting with `!!`. A criterion the
site ignored, an ad set aside because it came from another section, a duplicate, a
collection that stopped early, a search served from disk: each one produces a
number in the output.

This is the failure the project is built against. A table that dropped a third of
its rows without saying so reads exactly like a thin market, and an assistant has
no way to tell the difference.

## Messaging, and what it refuses to do

An assistant can read its conversations and answer in them, well enough to carry a
negotiation on one item by itself. This is the part of the project that writes to
real people, so it is the only part built out of failures rather than out of an
idea.

**Depth, not breadth.** Many exchanges in one conversation is a negotiation. Many
conversations opened with strangers is spam, and no setting in this container will
make it anything else. So the cap sits on conversations **opened** and never on
replies: three a day, and never twice about the same ad. A second message about an ad
you already wrote about is a reply. The counter is a file that only grows, so
restarting does not hand back a free attempt, and it counts **attempts** rather than
confirmations: a message that may have reached somebody counts as one that did.

**Three levels, and the one that ships sends.**

| level | `threads` `thread` `sent` | `reply` | `contact` |
|---|---|---|---|
| `read` | yes | no | no |
| `reply` | yes | yes | no |
| `full` (**shipped**) | yes | yes | yes, within the cap |

That is a choice and not an oversight: a tool built to negotiate and shipped mute
does not negotiate. `read` is there for anyone who wants the opposite. No level buys,
pays or touches a purchase button, because no code in here does. And the level is not
an `if` somebody can forget: the method that types into a page requires a permit that
only the gate makes, a test checks that there is exactly one place where text is
typed, and at `read` the browser is not even started.

**A send is not a send until it has been counted again.** Three things were measured
on a real negotiation, in September 2026, and each one cost something.

A second process attaching to the same browser times out after twenty seconds, then
after ninety. So there is no second process: sending goes through the session that is
already open, as a human gesture.

A click aimed by **position** landed beside the button, because the composer grows
with a long text and pushes the page down. The message was typed perfectly and
nothing was sent. So the button is found by its **accessible name**, and a test bans
from the repository the verbs that would let a position back in.

Hence the rest: after the click, the conversation is read again and the messages are
counted. `reply` asks you for the count `thread` just gave you, and refuses if that
count has moved. This is not a politeness, it is what makes "always re-read before
retrying" **arithmetic**: if an earlier send actually landed, the count moved, and the
retry is refused by a subtraction.

Each outcome has a name. `not_sent`, nothing left. `duplicate`, it went twice, and
that is the expensive failure: the counterpart reads eagerness, and it cannot be taken
back. `unconfirmed`, nobody knows. Anything unclear resolves towards "it may have been
sent" and never towards "try again", because one of those mistakes is paid in front of
a real person and the other costs somebody a look.

**The record cannot be rewritten.** Every attempt leaves two lines under one id: one
before anything is typed, one after the re-read. An attempt with no outcome line is
therefore the honest minute of "something clicked and never found out", which is
exactly what you want to find after a crash. The full text is in there, never clipped:
the exact words are the whole leverage of a negotiation, and a shortened record of
what you said to a stranger is not a record.

**And an unreadable mailbox is not an empty one.** `threads` returns three distinct
answers: conversations recognised, a mailbox recognised and holding nothing, or a page
nobody could read, that last one with the keys the page did expose. From outside, an
empty mailbox and an unreadable page look identical and mean opposite things;
confusing them would be the worst mistake this tool could make, because every number
after it would be wrong without looking wrong. A test forbids it by name.

**A message nobody wrote is not theirs.** Also measured: a conversation carries
messages the site sends by itself, "your offer was sent", "your payment is confirmed",
and they arrive flagged exactly like something the other person said. LBC labels them
`site`, apart from `them` and `YOU`. Without that, an assistant could quote a platform
notice back to a seller as the seller's own words, which is precisely the untrue
statement it is told never to make.

**What was measured on the live site, and what was not.** On 5 December 2026, on a
signed-in session: the mailbox, two conversations checked message for message against
a journal kept by hand (thirteen messages in the journal, fourteen read: the thirteen
in order and with the right authors, plus a reply that arrived after the journal ended
and that nobody had seen), and **one real send**, to the account of the very person
running the measurement, confirmed by counting: six messages before, seven after, one
copy only. The three guards that refuse before typing were exercised on the site,
sending nothing.

That pass contradicted four things the code had assumed, and each would have been a
wrong answer rather than an error. The mailbox was not at the address assumed. Its
conversations were not in the page. The first box on a conversation page is the site's
search bar, not the composer: "the first box that can be typed into" would have typed
a message into a search for ads. And after the first send, the conversation on disk
was one message longer than the real one. Each now has its test.

What is **not** measured: the form that opens behind an ad's "Contacter" button. The
ad's page and the button's name are, without clicking; opening that form on a
stranger's ad was outside what the person had agreed to. So `contact` goes as far as
the button with certainty, and past it types nothing unless it finds the box and the
button it expects, saying what it found instead. `contact(dry=true)` stops at the
button and clicks nothing.

The day the site changes shape, `threads(debug=true)` and `thread(debug=true)` write
to disk what the page carried and what it was sent: that is the instrument all of
this was measured with.

## What it takes to run

Measured, not estimated, on a six core machine.

| | Measured |
|---|---|
| Image | 2.2 GB |
| RAM at rest | 467 MiB, browser running included |
| RAM during a search | 960 MiB at peak |
| CPU at rest | 0.5% |
| Data | about 8 kB per ad, so 8 MB per thousand |

The Windows install needs far less disk, because everything it does not carry is
already on the machine: the browser, and a screen.

| | Measured |
|---|---|
| msi installer | 100 MB |
| Portable zip | 99 MB |
| Of which the Java runtime | 50 MB, cut to the modules loaded, against 286 MB for a whole JDK |
| On disk | around 120 MB |

Memory was not measured on Windows, and this document will not invent it: it is
the same browser and the same Java runtime, without the display server and the
viewer.

In practice: **1.5 GB of RAM for the container, 3 GB of disk, two cores**, and no
graphics card. On a machine that is already busy, `LBC_BROWSER: launch` keeps no
browser running between calls, at the cost of a startup per session and a browser
that announces being driven.

A container carrying a real browser cannot be small, and here is where the 2.2 GB
go: 780 MB for Chromium and its libraries, 520 MB for the display server and the
viewer, 250 MB for the Java runtime, the rest for the application. The first lead
for slimming down is a variant without the viewer, for people attaching to their
own browser: that alone removes 520 MB.

## Configuration

Everything has a working default. Set only what you need.

**In the container**, in `compose.yaml`, as environment variables.

**On a Windows or Mac install**, in a file, because an environment variable is the
right way to configure a container and the wrong way to configure something somebody
double clicks. Setting one for a `.app` opened from the Finder is a genuinely
unpleasant exercise. The file is called `settings.yaml` and it sits next to the
profile and the searches, where this application already keeps what belongs to it:

| | Where `settings.yaml` goes |
|---|---|
| Windows | `%LOCALAPPDATA%\le-bon-container\settings.yaml` |
| macOS | `~/Library/Application Support/le-bon-container/settings.yaml` |
| Linux | `~/.local/share/le-bon-container/settings.yaml` |

It does not exist to begin with, and nothing minds its absence. The names are the
ones in the table below without the prefix, lower case and hyphenated:

```yaml
lbc:
  autonomy: read          # a mailbox you can only read
  talk:
    threads-per-day: 1
  pace:
    call-min-ms: 3000
```

An environment variable always wins over the file, **setting by setting**: the file
is for what you want every time, the variable for the once you want something else.
Setting `autonomy` in the file and starting once with `LBC_AUTONOMY=full` does
exactly what you would hope, and the file's other values stay where they are.

| Variable | Default | What it is |
|---|---|---|
| `LBC_DATA` | `/data`, else `%LOCALAPPDATA%\le-bon-container\data` | One folder per search. Mount it to keep your searches. |
| `LBC_PROFILE` | `/profile`, else `…\le-bon-container\profile` | The browser profile, so a sign in survives a restart. |
| `LBC_BROWSER` | `attach` | `attach` starts an ordinary browser and talks to it, `launch` lets the library start it, `off` starts nothing. |
| `LBC_HEADLESS` | `false` | A human must be able to see the page to pass a check. |
| `LBC_CDP_URL` | unset | Attach to a browser already running instead of starting one. |
| `LBC_VNC_URL` | the viewer's address in the image, unset elsewhere | Where to send a human when a wall needs a click. Unset, the messages point at the window on the desktop. |
| `LBC_VNC_PASSWORD` | unset | Set this before exposing port 7900 anywhere but localhost. |
| `LBC_VIEWER` | `on` | `off` skips the display and the viewer entirely. Container only. |
| `LBC_PACE_CALL_MIN_MS` | `1500` | Shortest pause between two data calls. |
| `LBC_PACE_CALL_MAX_MS` | `3500` | Longest, picked at random in between. |
| `LBC_PACE_RENDER_MIN_MS` | `6000` | Between two page renders, which cost the site far more. |
| `LBC_PACE_RENDER_MAX_MS` | `10000` | Same, upper bound. |
| `LBC_PACE_CALLS_PER_MINUTE` | `20` | Ceiling, whatever the pauses say. |
| `LBC_PACE_PAGES_MAX` | `20` | Hard stop on pages per collection. |
| `LBC_PACE_RENDERED_PAGES_MAX` | `3` | Pages per call on the slow way in. |
| `LBC_MAX_ADS` | `2000` | Hard stop on ads per search. |
| `LBC_AUTONOMY` | `full` | What messaging may do: `read`, `reply` or `full`. The shipped value sends. |
| `LBC_TALK_THREADS_PER_DAY` | `3` | Conversations **opened** per day. Never a cap on replies. |
| `LBC_TALK_CONFIRM_WAIT_MS` | `15000` | How long to re-read a conversation before calling a send unconfirmed. |
| `LBC_TALK_QUIET_MINUTES` | `60` | Under this, replying is flagged rather than refused. |
| `LBC_TALK_SEND_BUTTON_NAMES` | `Envoyer mon message,…` | The names accepted for the send button. The first is measured. |
| `LBC_TALK_COMPOSER_NAMES` | `Ecrire mon message,…` | The names accepted for the box a message is typed into. The first is measured, spelled the way the site spells it. |
| `SERVER_PORT` | `8788` | Where MCP listens, over HTTP. |

And one command line argument, `--stdio`, which replaces the HTTP server with a
conversation on standard input: see [connecting a
client](#over-standard-input).

**Bring your own browser.** With `LBC_CDP_URL` pointing at a Chromium that is
already running with remote debugging on, LBC attaches to it and uses its first
context, which is the real profile with the real session. Nothing is launched and
nothing is closed: the browser is yours.

**Behind a reverse proxy.** Port 7900 is a web page, so any reverse proxy can put
it behind a name of your own, for instance `lbc.example.org`. Do set
`LBC_VNC_PASSWORD` first: whoever opens that page drives a browser that carries
your session, which is exactly why the compose file binds both ports to localhost
until you decide otherwise.

**Behind a VPN.** Nothing to build: Docker already does this with
`network_mode: "service:<vpn>"`, moving the published ports onto the VPN
container. Think first though, because it usually backfires here. A commercial VPN
exit is a datacenter address, and address reputation is exactly what anti robot
checks score: the wall will show up more often, not less. The case that does make
sense is the opposite one, a VPN back to your own network, which keeps a
residential address and lets the container run elsewhere while still coming out of
your home.

**Where your data lives.** One folder per search under `/data`:

```
/data/<search>/
  search.json    the url, the payload the site derived, totals, where paging stopped
  ads.jsonl      one line per ad, the site's own object, numbered
  skipped.jsonl  ads set aside, with the reason, so you can check the filter was fair
  seen.tsv       the id to number registry, which is why numbers never move
  ads/<id>.json  what a refresh brought back
```

The raw object is what gets stored, not a compact view. The full description is in
there anyway, and recomputing the view on read avoids stale columns the day the
formula changes.

Conversations live beside that, in `/data/.talk`, and not inside a search: a
conversation outlives the search that found the ad, and forgetting a search must not
take one with it.

```
/data/.talk/
  opened.tsv      date, time, ad, conversation. Append only, and it IS the daily counter.
  sent.jsonl      every attempt, confirmed or not, in full. Append only.
  convos.tsv      the number to conversation registry, which is why numbers never move
  last-inbox.json   only on threads(debug=true): what the page carried and what it was sent
  last-thread.json  the same for thread(debug=true)
  <conversation>/
    thread.json     the ad, the counterpart, the address, the state of the last read
    messages.jsonl  one line per message ever seen, numbered, with who wrote it. Append only.
    seen.tsv        message key to number
    live.txt        the messages the site held at its last complete reading
```

What is shown and counted is the conversation as the site last gave it whole, not
everything that ever passed through here. The count is what a reply is checked
against, so it has to be the site's: a message written to disk twice must not make
the conversation look longer than it is. Nothing is thrown away for all that, and a
number is never handed out again.

The daily count is never stored as a number: it is counted by reading the lines of a
file that only grows. A derived count cannot drift, cannot be double counted by a
crash between two writes, and survives a restart for free. Exactly the reasoning that
makes `seen.tsv` **be** the numbering rather than a cache of it.

**The pace is set in the compose file.** These are the numbers that decide whether
the site treats you as a visitor or as a nuisance. The defaults come from a browser
that has been reading this kind of site daily for months: one to three seconds
between calls, six to ten between page renders. Going faster does not collect more,
it collects for less time.

## If access gets temporarily restricted

It happens, and it was measured: a profile with no clearance that keeps pushing
ends up seeing "access temporarily restricted". That is not a check to pass, it is
a pause to take. Clicking will not help, and retrying makes it worse.

The tool recognises it and words it differently from a plain wall: it asks you to
stop rather than to go and click. Two things worth keeping in mind. Your address is
probably shared with your other tools, so leaning on it from this container
degrades what works elsewhere. And the way out is not a workaround: it is a profile
with a real session and a slower pace.

## Development

```bash
mvn verify              # the domain logic: no browser, no network, frozen samples
mvn spring-boot:run     # run it on your machine
docker build -t lbc .   # the image
```

```powershell
pwsh package/windows/package.ps1   # the msi and the zip, on Windows, after mvn package
```

Run by hand, the server picks up the machine's own browser and writes under your
data directory: no container needed for everyday development.

CI does not only build: it installs the msi, mounts the disk image, starts the
container, and then asks all three installed applications the questions that
matter — does the browser announce being driven, is there anything but protocol on
standard output, does a browser outlive the server. Each machine leaves a
screenshot of what was on its screen, attached to the build.

Playwright ships its own Node runtime for five platforms, which is how it
guarantees the version it needs. The image keeps the one it runs and drops the
other four, saving 155 MB; the Windows install does the same sort and goes from
204 MB to 35 MB.

## Roadmap

**Measuring a first contact all the way.** Reading and replying are proven on the live
site. Opening a conversation from an ad is proven as far as the "Contacter" button and
no further: it takes a real first message, written to somebody one actually means to
write to, to see the form and confirm the send by counting.

One reversal, worth stating rather than leaving to be discovered: this roadmap said
autonomy would be "an explicit level rather than a default". The shipped level sends. A
tool built to negotiate and shipped mute does not negotiate, and the friction would
have landed on the one person who had already decided. The cap on conversations opened
got tighter in exchange, because it is now the only barrier in front of the
irreversible.

**Paging a mailbox and a conversation.** LBC reads what the page loads when it opens:
the site announces pages of fifty messages, and one page of the list. Past that it
**says so** rather than pretending. A list that goes on returns a `!!` line, and a
conversation longer than its first page can be read but refuses a reply, because a
partial count cannot confirm a send. Scrolling the way a person does would lift that
limit. And **attachments and photos** in a conversation, which are not read at all
today.

**Slimming the image.** 2.2 GB is what a real browser costs, but some of it
comes back. A variant without the viewer removes 520 MB for anyone attaching to
their own browser. A tailored Java runtime removes another hundred or so. And the
libraries installed alongside Chromium are a superset of what it actually links.
First gain already taken: 942 MB, by reordering two Dockerfile instructions so the
browser is not stored twice.

**Signing in** without touching the viewer, for people who would rather put
credentials in the compose file. It will stay an option and not the default: a
marketplace password sitting in plain text is a poor trade for a gesture you make
once.

## Responsible use

This is a personal automation tool. It drives your own browser and your own
session, at a human pace, and reads pages you could open yourself. Automated
access is against the site's terms of use, so what you do with it is on you. Keep
it to your own searches and your own conversations: there is deliberately no way
to message many people at once, and there never will be.

That sentence was an intention for as long as there was no messaging. Now that there
is, three things hold it up: one conversation per ad and for good, a cap on
conversations opened rather than on replies, and no loop anywhere in the send path,
which a test checks. Plus one rule no code can hold up for you, written where an
assistant re-reads it at every turn: never state a fact that is not true. The only
facts in a negotiation are what the other person wrote to you and what their own
photos show.

## Licence

MIT. See [LICENSE](LICENSE).

Independent project, not affiliated with Leboncoin.
