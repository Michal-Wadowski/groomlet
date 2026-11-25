# Groomlet

Search for a commercial space to rent for a dog-grooming salon in Warsaw: **Mokotów and Ursynów**, Służew / Ksawerów
preferred. Every hour the app reads the Mokotów, Ursynów and whole-Warsaw search results of eleven portals, keeps the
offers in the range and the area range, labels each with its district, MSI quarter and street, joins the same place
shown on several portals into one entry, and shows them newest first, with photos, descriptions and links to the
originals. Keyword rules then read each description, in the background, for the floor, the unit's current or former
use, water, shop window, entrance and other facts that matter for a grooming salon.

- minipc (after deploy): <http://192.168.0.52/groomlet/> on the LAN; password-protected from outside.
- Locally: <http://localhost:8080/>.

## Using the app

| Tab | What it shows |
|---|---|
| Oferty | Active places in Mokotów and Ursynów, not dismissed. Text in the descriptions, sort order (incl. "Najlepsze dla groomera"), area and price ranges (area 30–50 m² by default), and "Filtry": chips per fact read from the descriptions (water, floor covering, floor, heating, hot water, air conditioning, parking, use, animals). A tap cycles a chip: ✓ must have, ✗ rule out, off. A place whose ad does not state a fact is never filtered out by it. |
| Ulubione | Places marked with the star, also after the offer ended. |
| Usunięte | Places removed with the trash button; "Przywróć" brings one back. |
| Poza strefą | Active offers in the area range that the range filter left out (another district, or a whole-Warsaw offer that does not say where it is), to check it. |
| Zakończone | Places whose offers all ended. |
| Status | Last and next run, result of every portal, "Szukaj teraz" (all portals or one), progress of reading the descriptions ("Odczytaj teraz"). |

- **A card** shows the location ("Mokotów › Stegny · ul. Bonifraterska", hover for the evidence), a "Służew/Ksawerów" badge
  for the preferred part, and chips with the facts read from the description (green yes, red no; "opis czeka…" until read).
- **Click a card** for the window with all photos of all portals, each portal's own description and details (a tab per
  portal), the links, and a map with the zone circles.
- **Star and link** sit top left on a card, **trash** top right. The star turns yellow at once. The trash takes the
  card off the list at once (to undo, open "Usunięte" or the place's window). In the window both are toggles: the star
  turns yellow, the trash red ("Usunięte — przywróć"), and a second click undoes it.
- **Star / trash** belong to the place, not to one portal's offer: a removed place stays removed when the same offer is
  re-published (it joins the old group), and a favourite is never deleted.
- **Wrong grouping:** in the window, "To inne miejsce — wydziel ofertę" takes one portal's offer out. Two cards that
  are the same place: the link icon on one, then on the other.

## Range and location

**Gazetteer.** `src/main/resources/warsaw.json.gz`: Warsaw's 18 districts, their MSI quarters (outlines, simplified to
8 m) and every named street with the quarters it runs through, from OpenStreetMap. Built by
`tools/gazetteer/build_gazetteer.py` from Geofabrik's Mazowieckie extract (the public Overpass servers were too
overloaded); the script's header has the commands. Rebuild it when OSM changes matter, rarely.

**Location** (`location/Locator.java`), the first that applies:

1. The portal's precise pin: the quarter whose outline holds it (150 m tolerance for the simplified outlines).
2. The title and address: quarter and district names anywhere, inflected ("na Stegnach", "w Ursynowie"); street names
   only where they read as an address: after "ul.", "al.", "pl.", "przy", as a whole part of the address field, or
   before a house number in the title. A street name alone in a sentence is too often a plain word ("Prosta"). A street
   through several districts gives all of them (Puławska: Mokotów/Ursynów). "Mokotowska" (a street in Śródmieście) is
   not Mokotów. Quarters named with a common word (Las, Koło, Zacisze, Lotnisko…) count only in the address field or
   after "osiedle".
3. The description, for Mokotów and Ursynów only: their quarters, the districts, their streets after "ul.". It labels
   only offers whose heading says nothing, and never places an offer in another district ("10 minut od Mokotowa").
4. The district search of the portal that found it.

**Range** (`zone/ZoneClassifier.java`):

- **Służew/Ksawerów** (preferred, "core") by the rules of `zone/SearchZone.java`, as before: inside the official MSI
  outlines (`zone.json`, OSM relations 11190504 and 11190505) or 100 m outside; without a precise position its streets
  (Wałbrzyska, Wernyhory, Bacha), metro Służew/Wilanowska, and Puławska/Niepodległości/Wilanowska in the title or address,
  but not with a street of the Służewiec office district in the heading.
- **Mokotów, Ursynów:** a pin in them or 100 m outside; else the location above lies only in them.
- Out: a pin or a heading in another district; a whole-Warsaw offer that names neither district.
- City notices (ETO) are kept when the title names Mokotów, Ursynów or a core keyword. Garages, parking places, storage
  rooms and renewals for the current tenant are dropped.

The "Poza strefą" tab and the map in the window are there to tune it. A changed rule (or a rebuilt gazetteer) applies
to all stored offers on the next start of the app. Offers stored before the Ursynów and whole-Warsaw searches count as
found by the Mokotów search.

## Sources

Every portal is searched three times per run (Mokotów, Ursynów, whole Warsaw; an offer keeps the first search that
found it), except OLX (no whole-Warsaw search: every OLX offer carries its district) and ETO (one city-wide list).
A whole-Warsaw result whose card already shows another district is dropped before its page is read ("Inna dzielnica"
on the status page). An offer outside the range that disappears from the results ends after 2 runs without its page
being checked.

| Portal | How it is read | Area filter | Notes |
|---|---|---|---|
| Otodom | `__NEXT_DATA__` JSON of search and offer pages | portal | coordinates on the offer page |
| OLX | the JSON API the search page itself loads (`/api/v1/offers`, districts 353 Mokotów, 373 Ursynów) | portal | results already complete, so single offers are never requested (OLX answers 403 to its per-offer endpoint); an offer missing from 2 searches ends; pin precise only when the seller shows it |
| Gratka, Morizon | same Nuxt platform: schema.org list, `__NUXT_DATA__` on the offer page | portal | pin precise only with a street |
| Nieruchomości-online | schema.org on search and offer pages | portal | |
| Domiporta | HTML cards, schema.org + microdata on the offer page | portal | |
| Adresowo | HTML (district lists `mokotow-u`, `ursynow-Q`, all pages) | app | only the first photo without logging in |
| Lento | HTML (district lists `?d=`) | app | promoted ads from elsewhere and rows of other districts dropped; map pin is the district |
| Sprzedajemy | HTML | app | no position |
| Szybko | HTML, schema.org on the offer page | app | area from price ÷ price per m², then from the offer |
| Miasto (ETO) | the city's notice board, category "najem" | — | notices, usually no price or photos; ZGN Mokotów publishes there too |

**Not read:** tabelaofert.pl (Cloudflare challenge page) and okolica.pl (blocks automated clients outright). Getting
past either would take bot-detection evasion, which this app does not do. Tabelaofert lists mostly developers' new
units, which also appear on Otodom.

Each adapter is a `SourceAdapter` in `source/adapters`. Its test reads real pages captured on 2026-11-15
(`src/test/resources/fixtures`, gzipped). When a portal changes its layout, the run of that portal fails with the
reason on the Status page. Capture the new page as a fixture, fix the adapter and its test.

## How a run works

- Every hour ± 10 min, every portal (`groomlet.crawl.interval`, `jitter`). The job checks every 5 minutes whether a run is due.
- Portals run in parallel. Each portal is read **one request at a time, 2–5 s apart**, with a browser's headers, at most
  150 offer pages per run. A 403 or 429 stops that portal's run; server errors are retried twice.
- Search results first. An offer page is read only for a new offer, when the price changed and the results lack
  details, or when the stored offer has no photos. A run with nothing new is a handful of requests per portal.
- After an adapter fix, `POST /api/groups/{id}/refresh` reads one place's offer pages again at once.
- Offers outside the area range (25–60 m² kept, `groomlet.area-min/max`) are not opened when the list shows the area.
  Out-of-zone offers are kept (tab "Poza strefą") but their photos are not fingerprinted.
- An offer missing from the results for 2 runs gets its page checked. 404/410, a redirect elsewhere, or an "ended" or
  "archived" mark ends it. A failed search ends nothing.
- Offers published more than 180 days ago are ended as outdated, city notices at their publication end. Ended offers
  are deleted 60 days later, unless their place is a favourite or dismissed.

## Descriptions as text

Descriptions arrive as HTML and are stored as Markdown (flexmark html2md: paragraphs, lists, bold kept; links and
images reduced to text). The app renders that Markdown itself, as text, never as HTML. When an offer's own page is read,
its main content is also extracted with Readability4J (Mozilla's Readability) and stored as Markdown (`pageText`, not
shown): it often has the portal's parameters that the description lacks (Otodom's "Media: woda prąd kanalizacja",
"Piętro"). Readability fails on some layouts (Adresowo) and finds nothing in a bare description fragment; then there is no
page text. ETO notices take their text from Readability first, from their own selectors otherwise.

## Facts read from the descriptions

`enrich/`: keyword rules read each offer's text and store what they found apart from the offer (collection
`enrichments`). The crawl never waits for them: an offer is shown at once and gets its facts at the next tick (5 min).

- **Fields:** floor (suterena, parter, wysoki parter, 1, 2, 3, 4+, kilka), current or former use (fryzjer/kosmetyka,
  zwierzęta, medyczny, sklep, gastronomia, biuro, magazyn, surowy), street entrance, shop window, water, sewage, WC,
  ventilation, parking, residential building, step-free entrance, and up to two of the ad's own sentences on animals,
  noise, trade restrictions, shower, floor drain or the housing association. For a grooming salon also: heating and
  hot water and their source (central/city, electric, gas, other), floor coverings (tiles, PCV/linoleum, carpet, wood,
  panels), air conditioning, a shower or floor drain in the unit, animals welcome or banned, and grooming, a vet or pet
  care named for the unit (what it was or what it suits). Unknown when the text does not say.
- **Grooming fit** (`GroomingFit`): water +3, shower/drain +2, tiles +2, past grooming/pet use +3, past hairdresser +2,
  grooming named +2, animals welcome +1, WC +1; no water −5, office −2, animals banned −3, above the 1st floor −1. Only
  sorts ("Najlepsze dla groomera") and shows a "dopasowanie +N" badge; it never hides a place.
- **Input** (`OfferText`): title, address, the portal's parameters, the description without boilerplate, phone numbers
  and links, then the "key: value" lines and bullets of the page text that the description lacks. Boilerplate: a
  sentence of 8+ words found in the descriptions of 3+ places (an agency's or a building manager's standard text),
  unless it has a fact word (witryna, toaleta, piętro…), which may be a fact repeated across the units of one building.
- **Rules** (`KeywordFacts`, `UseAndNotes`) on normalized text (lower case, no diacritics):
  - the portal's own fields win: Piętro/Poziom/Kondygnacja, Typ budynku, Typ nieruchomości;
  - negation and "Klimatyzacja: Nie" are no; toilets in the common parts, on the corridor or outside the unit are no
    toilet in the unit and say nothing about a drain;
  - floor: a stated "Piętro: 2" wins, else the only storey mentioned, else the one tied to the unit ("lokal znajduje
    się na…"), not the reception's or the building's ("4-piętrowy budynek");
  - use: what the unit is or was, never a suggestion ("idealny na salon"), not the neighbourhood ("w okolicy sklepy"); a
    salon, shop or surgery in the body counts only when it runs or ran there ("prosperujący", "dawny", "po sklepie");
  - grooming facts (`GroomingFacts`, `Phrase`) on base forms of words from the Polish dictionary PoliMorf
    (`morfologik-polish`, `PolishWords`): "psów", "psem", "psa" are all "pies", "wodą" is "woda", "dwóch" is "dwa", so one
    rule covers every inflection; words the dictionary lacks ("groomingu", an ad without Polish letters) keep their form.
    Heating takes the source named next to "ogrzewanie" ("ogrzewanie miejskie", "centralne ogrzewanie"), not a list of
    costs ("energia elektryczna, c.o."); tiles not on the wall nor carpet tiles; PCV not of the windows; a shower not of
    the building's gym or cyclists ("prysznice dla rowerzystów"); grooming not of the neighbours ("w pobliżu: weterynarz").
- **Quality:** 57 hand-labelled offers (`src/test/resources/facts/labelled-offers.json.gz`, checked by
  `FactsExtractorTest`), one known miss in 900+ fields. A language model (LFM3 1.7B of redmi-llm) was tried first and
  dropped: on the same offers it guessed and misread negation, shared toilets and suggestions (about 75 % right alone,
  worse when judging its own quotes). It served once, offline, to find phrasings the rules missed: from its quotes in 767
  offers, 7 rules were added, each with a labelled offer.
- **Re-reading:** an offer is read again when its text changes or the rules do (`FactsExtractor.VERSION`, part of the
  input hash): raise it with every rule change. Enabled on minipc (`groomlet.facts.enabled`); locally Status →
  "Odczytaj teraz" (`POST /api/enrich`).
- **Keyword analyzer** (`src/test/java/.../enrich/KeywordReport.java`, a developer tool) on a JSON-lines export of the
  offers (`mongoexport -d groomlet -c offers`): `words <file> pies woda` lists each base form's contexts across the ads
  (to find phrasings the rules miss), `facts <file>` counts each fact's values with evidence, `offers <file>` prints
  every offer's facts (to label offers). Run with the test classpath:
  `java -cp "target/test-classes:target/classes:$(./mvnw -q dependency:build-classpath -Dmdep.includeScope=test -Dmdep.outputFile=/dev/stdout)" ddns.wadosm.groomlet.enrich.KeywordReport words offers.jsonl pies`.

## Joining the same place from several portals

No language model, no vector database (`group/OfferSimilarity.java`). The same place on two portals is nearly always
the same agent's text and photos, often word for word. Cheap exact signals catch that better than semantic similarity.
Embeddings would also merge two different units that an agency describes with one template, e.g. five units in one
building differing only in area. MongoDB 7 Community on minipc has no vector search either.

Two offers are the same place unless their areas clearly differ (> 8 %, at least 2 m²) or both have precise
positions more than 800 m apart. Then any one of these makes them the same place:

- **shared description:** at least half of the 4-word sequences of the shorter description occur in the other one;
- **shared photo:** a perceptual fingerprint (dHash, 64 bits) of one of the first 4 photos within 6 bits of the other's;
- **same area (±3 %), same price (±5 %) and same place:** precise positions within 150 m, or the same street name.

A new offer joins the group of the most similar stored offer, ended ones included, so a re-published offer keeps the
decision made on its place. The card shows the richest offer: active, complete, most photos. Photos of all portals are
pooled without repeating the same agent's photos re-hosted by another portal; those copies are sent as spares, which
the page shows in place of a photo that no longer loads (or Morizon's placeholder). Every portal's description is kept and
shown in its own tab, so nothing has to be summarised.

After changing the rules: Status → "Przelicz grupowanie" builds all groups again. Stars and dismissals stay; manual
splits and merges do not.

## Development

Java 25, Maven wrapper, Micronaut 5.2, MongoDB, jsoup, Jackson 3, flexmark html2md, Readability4J, vanilla-JS single page app in
`src/main/resources/public`. Same stack and layout as footprint.

```bash
./mvnw test                                  # unit tests
node --test src/test/js/format.test.mjs      # frontend helpers
```

**Running locally.** Use the "Groomlet local" run configuration, or:

```bash
./mvnw -q package -DskipTests
MICRONAUT_ENVIRONMENTS=local MICRONAUT_CONFIG_FILES=.groomlet/secrets.yml java -jar target/groomlet-0.1.jar
```

- `.groomlet/secrets.yml` (gitignored) holds the MongoDB URI, see `config/secrets.example.yml`.
- Locally the app uses **the same database as minipc** (`groomlet` on minipc's MongoDB). A crawl done locally is
  therefore already there after deploy; no migration.
- Scheduled runs are off locally: use "Szukaj teraz". Stop the local app once minipc runs, so the two never crawl at
  the same time.

## Deployment

`groomlet-service` on minipc: Java 25 JRE container, host port 8096, nginx route `/groomlet/`. No password on the
LAN, password from outside.

```bash
./deploy/deploy-minipc.sh
```

The script:

1. Sends the sources git knows to redmi-node and builds and tests the jar there.
2. Puts the jar with `deploy/Dockerfile` into `~/docker/groomlet-build/` on minipc.
3. Rebuilds only `groomlet-service`, reloads nginx and waits for `/health`.

Set up once on minipc:

- `minipc-docker` repo, `docker-compose.yml`: service `groomlet-service` (build `./groomlet-build`, port `8096:8080`,
  `MICRONAUT_ENVIRONMENTS=minipc`, `MICRONAUT_CONFIG_FILES=/run/secrets/groomlet.yml`, `TZ=Europe/Warsaw`, secret
  `groomlet.yml`).
- Secret file `~/.secrets/groomlet.yml`, mode 600: the MongoDB URI with host `mongodb-service`.
- `minipc-docker` repo, `nginx.conf.d/routes.inc`: `location /groomlet/` proxying to `http://groomlet-service:8080/`.
