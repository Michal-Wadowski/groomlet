# Groomlet

Search for a commercial space to rent for a dog-grooming salon in Warsaw, **Służew / Ksawerów only** (Mokotów).
Every hour the app reads the Mokotów search results of eleven portals, keeps the offers in the zone and the area
range, joins the same place shown on several portals into one entry, and shows them newest first, with photos,
descriptions and links to the originals.

- minipc (after deploy): <http://192.168.0.52/groomlet/> on the LAN; password-protected from outside.
- Locally: <http://localhost:8080/>.

## Using the app

| Tab | What it shows |
|---|---|
| Oferty | Active places in the zone, not dismissed. Filters: text in the descriptions, area and price ranges (area 30–50 m² by default), portal, sort order. |
| Ulubione | Places marked with the star, also after the offer ended. |
| Odrzucone | Places dismissed with the thumbs-down; "Przywróć" brings one back. |
| Poza strefą | Active offers in the area range that the zone filter left out, to check it. |
| Zakończone | Places whose offers all ended. |
| Status | Last and next run, result of every portal, "Szukaj teraz" (all portals or one). |

- **Click a card** for the window with all photos of all portals, each portal's own description and details (a tab per
  portal), the links, and a map with the zone circles.
- **Star / thumbs-down** belong to the place, not to one portal's offer: a dismissed place stays dismissed when the same offer is
  re-published (it joins the old group), and a favourite is never deleted.
- **Wrong grouping:** in the window, "To inne miejsce — wydziel ofertę" takes one portal's offer out. Two cards that
  are the same place: the link icon on one, then on the other.

## Zone

In `zone/SearchZone.java`, outlines in `src/main/resources/zone.json`: the official MSI quarters Służew and Ksawerów
from OpenStreetMap (relations 11190504 and 11190505).

- **Precise position** (a pin at the address): inside one of the two outlines, or at most 100 m outside (pins are
  often on the street in front).
- **No precise position** (only a street, or the pin is the district centre): the text decides.
  - A street of the office district next door (Służewiec: Domaniewska, Marynarska, Postępu, Wołoska…) or another part
    of Mokotów in the title or address: out. Their offices often advertise "near metro Wilanowska".
  - Anywhere in title, address or description: Służew (not Służewiec, the office district), Ksawerów, Wałbrzyska,
    Wernyhory, Bacha, metro Służew, metro Wilanowska.
  - Only in the title or address: Puławska, Niepodległości, Wilanowska. These run far beyond the zone, and "near
    Puławska" in a description says little.
- City notices (ETO) are kept when the title names Mokotów or a zone keyword. Garages, parking places, storage rooms
  and renewals for the current tenant are dropped.

The "Poza strefą" tab and the map in the window (outlines drawn) are there to tune it. A changed rule applies to all
stored offers on the next start of the app.

## Sources

| Portal | How it is read | Area filter | Notes |
|---|---|---|---|
| Otodom | `__NEXT_DATA__` JSON of search and offer pages | portal | coordinates on the offer page |
| OLX | the JSON API the search page itself loads (`/api/v1/offers`, district Mokotów) | portal | results already complete, so single offers are never requested (OLX answers 403 to its per-offer endpoint); an offer missing from 2 searches ends; pin precise only when the seller shows it |
| Gratka, Morizon | same Nuxt platform: schema.org list, `__NUXT_DATA__` on the offer page | portal | pin precise only with a street |
| Nieruchomości-online | schema.org on search and offer pages | portal | |
| Domiporta | HTML cards, schema.org + microdata on the offer page | portal | |
| Adresowo | HTML (Mokotów list, all pages) | app | only the first photo without logging in |
| Lento | HTML (Mokotów list) | app | promoted ads from elsewhere dropped; map pin is the district |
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
- Search results first. An offer page is read only for a new offer, or when the price changed and the results lack
  details. A run with nothing new is a handful of requests per portal.
- Offers outside the area range (25–60 m² kept, `groomlet.area-min/max`) are not opened when the list shows the area.
  Out-of-zone offers are kept (tab "Poza strefą") but their photos are not fingerprinted.
- An offer missing from the results for 2 runs gets its page checked. 404/410, a redirect elsewhere, or an "ended" or
  "archived" mark ends it. A failed search ends nothing.
- Offers published more than 180 days ago are ended as outdated, city notices at their publication end. Ended offers
  are deleted 60 days later, unless their place is a favourite or dismissed.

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
pooled without repeating the same agent's photos re-hosted by another portal. Every portal's description is kept and
shown in its own tab, so nothing has to be summarised.

After changing the rules: Status → "Przelicz grupowanie" builds all groups again. Stars and dismissals stay; manual
splits and merges do not.

## Development

Java 25, Maven wrapper, Micronaut 5.2, MongoDB, jsoup, Jackson 3, vanilla-JS single page app in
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
