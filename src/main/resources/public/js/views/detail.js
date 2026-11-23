import {fetchGroup, setDismissed, setFavorite, splitOffer} from '../api.js';
import {details, el, errorBox, replaceChildren} from '../dom.js';
import {factChips, formatArea, formatDate, formatDateTime, formatLocation, formatPrice, formatRate, markdownBlocks} from '../format.js';
import {icon} from '../icons.js';

const ZONE_COLOR = '#7c3aed';
const MAP_ZOOM = 15;

let openedId = null;
/** The list's address, put back when the window closes (the window shows the place's own address meanwhile). */
let listHash = null;
let openedMap = null;
let onChange = () => {};

/** The list reloads after a change made in the window (favourite, dismiss, split). */
export function setUpDialog(changed) {
    onChange = changed;
    const dialog = document.getElementById('offer-dialog');
    dialog.addEventListener('close', () => {
        openedId = null;
        closeMap();
        if (location.hash.startsWith('#offer/')) {
            history.replaceState(null, '', listHash ?? '#offers');
        }
        listHash = null;
    });
    dialog.addEventListener('click', event => {
        if (event.target === dialog) {
            dialog.close();
        }
    });
}

export async function openDialog(id) {
    const dialog = document.getElementById('offer-dialog');
    const body = document.getElementById('offer-dialog-body');
    closeMap();
    openedId = id;
    if (!location.hash.startsWith('#offer/')) {
        listHash = location.hash || '#offers';
    }
    history.replaceState(null, '', `#offer/${encodeURIComponent(id)}`);
    replaceChildren(body, el('p', {class: 'empty'}, 'Wczytywanie…'));
    if (!dialog.open) {
        dialog.showModal();
    }
    try {
        const group = await fetchGroup(id);
        if (openedId !== id || !dialog.open) {
            return;
        }
        const map = el('div', {class: 'detail-map'});
        replaceChildren(body, view(group, map));
        if (group.geo) {
            openedMap = drawMap(map, group.geo);
        } else {
            map.remove();
        }
    } catch (error) {
        replaceChildren(body, errorBox(error));
    }
}

function closeMap() {
    openedMap?.remove();
    openedMap = null;
}

function view(group, map) {
    const summary = group.summary;
    const panel = el('div', {class: 'source-panel'});
    const tabs = el('div', {class: 'source-tabs'});
    const select = index => {
        [...tabs.children].forEach((tab, tabIndex) => tab.classList.toggle('active', tabIndex === index));
        replaceChildren(panel, offerPanel(summary, group.offers[index], group.offers.length > 1));
    };
    group.offers.forEach((offer, index) => tabs.append(el('button', {type: 'button', onclick: () => select(index)},
        offer.label, offer.active ? '' : ' (zakończone)')));
    const result = el('article', {},
        el('div', {class: 'detail-head'},
            el('h2', {}, summary.title ?? '(bez tytułu)'),
            el('div', {class: 'offer-figures'},
                el('span', {class: 'offer-price'}, formatPrice(summary.price), summary.priceMax ? ` – ${formatPrice(summary.priceMax)}` : ''),
                el('span', {class: 'offer-area'}, formatArea(summary.area)),
                el('span', {class: 'offer-rate'}, formatRate(summary.pricePerM2))),
            summary.address ? el('div', {class: 'offer-address'}, icon('pin'), summary.address) : null,
            summary.location || summary.core ? el('div', {class: 'offer-location'},
                summary.core ? el('span', {class: 'badge core'}, 'Służew/Ksawerów') : null,
                formatLocation(summary.location), summary.location ? el('span', {class: 'hint'}, ` (${summary.location.reason})`) : null) : null,
            el('div', {class: 'actions'},
                el('button', {type: 'button', class: summary.favorite ? '' : 'secondary', onclick: async () => {
                    await setFavorite(summary.id, !summary.favorite);
                    onChange();
                    openDialog(summary.id);
                }}, icon(summary.favorite ? 'starFilled' : 'star'), summary.favorite ? ' W ulubionych' : ' Do ulubionych'),
                el('button', {type: 'button', class: summary.dismissed ? '' : 'secondary', onclick: async () => {
                    await setDismissed(summary.id, !summary.dismissed);
                    onChange();
                    document.getElementById('offer-dialog').close();
                }}, icon(summary.dismissed ? 'undo' : 'thumbsDown'), summary.dismissed ? ' Przywróć' : ' Odrzuć'),
                el('a', {class: 'badge', href: `#offer/${encodeURIComponent(summary.id)}`, target: '_blank', rel: 'noopener'},
                    icon('external'), 'Nowa karta'),
                group.offers.map(offer => el('a', {class: 'badge', href: offer.url, target: '_blank', rel: 'noopener noreferrer'},
                    icon('external'), offer.label)))),
        gallery(group.images),
        factsCard(summary),
        tabs,
        panel,
        map,
        el('p', {class: 'hint'}, `Strefa: ${summary.zoneReason ?? '—'}. Pierwszy raz widziane ${formatDateTime(summary.firstSeenAt)}.`));
    select(0);
    return result;
}

function factsCard(summary) {
    const chips = factChips(summary.facts);
    if (!chips.length && !summary.facts?.notes) {
        return summary.factsPending ? el('p', {class: 'hint'}, 'Opis czeka na odczytanie przez lokalny model językowy (piętro, przeznaczenie, media).') : null;
    }
    return el('section', {class: 'facts-card'},
        el('h3', {}, 'Z opisu (AI)'),
        el('div', {class: 'offer-facts'}, chips.map(chip =>
            el('span', {class: `fact${chip.positive === true ? ' yes' : chip.positive === false ? ' no' : ''}`}, chip.text))),
        summary.facts?.notes ? el('p', {class: 'notes'}, summary.facts.notes) : null,
        el('p', {class: 'hint'}, 'Odczytane z opisów przez lokalny model językowy; może się mylić — sprawdź w ogłoszeniu.'));
}

/** The description's Markdown as elements; text only, never HTML. */
function description(text) {
    if (!text) {
        return el('div', {class: 'description'}, 'Brak opisu.');
    }
    const line = spans => spans.map(span => span.bold ? el('strong', {}, span.text) : span.text);
    return el('div', {class: 'description markdown'}, markdownBlocks(text).map(block => block.type === 'ul'
        ? el('ul', {}, block.items.map(item => el('li', {}, line(item))))
        : el('p', {}, block.lines.map((spans, index) => [index ? el('br') : null, line(spans)]))));
}

function gallery(images) {
    if (!images.length) {
        return el('p', {class: 'empty'}, 'Brak zdjęć.');
    }
    const main = el('img', {class: 'gallery-main', src: images[0], alt: '', referrerpolicy: 'no-referrer'});
    const thumbs = el('div', {class: 'gallery-thumbs'});
    const show = index => {
        main.src = images[index];
        [...thumbs.children].forEach((thumb, thumbIndex) => thumb.classList.toggle('active', thumbIndex === index));
    };
    images.forEach((url, index) => thumbs.append(el('img', {src: url, alt: '', loading: 'lazy', referrerpolicy: 'no-referrer',
        class: index === 0 ? 'active' : '', onclick: () => show(index), onerror: event => event.target.remove()})));
    main.addEventListener('click', () => {
        const active = [...thumbs.children].findIndex(thumb => thumb.classList.contains('active'));
        show((active + 1) % thumbs.children.length);
    });
    return el('div', {}, main, thumbs);
}

function offerPanel(summary, offer, canSplit) {
    const attributes = Object.entries(offer.attributes ?? {}).filter(([, value]) => value);
    return el('div', {},
        details([
            ['Portal', el('a', {href: offer.url, target: '_blank', rel: 'noopener noreferrer', class: 'external'}, offer.label, icon('external'))],
            ['Tytuł', offer.title],
            ['Cena', offer.price !== null ? formatPrice(offer.price) : null],
            ['Metraż', offer.area !== null ? formatArea(offer.area) : null],
            ['Adres', offer.address],
            ['Dodano', offer.postedAt ? formatDate(offer.postedAt) : null],
            ['Widziane', `${formatDateTime(offer.firstSeenAt)} – ${formatDateTime(offer.lastSeenAt)}`],
            ['Stan', offer.active ? 'aktywne' : `zakończone: ${offer.inactiveReason ?? ''}`],
            ['Strefa', offer.zoneReason],
            ['Położenie', offer.location ? `${formatLocation(offer.location) || '—'} (${offer.location.reason})` : null],
            ['AI', offer.factsError ? `nie udało się odczytać: ${offer.factsError}` : null],
            ...attributes.map(([name, value]) => [name, value]),
        ]),
        description(offer.description),
        canSplit ? el('div', {class: 'actions'}, el('button', {type: 'button', class: 'secondary', onclick: async () => {
            await splitOffer(summary.id, offer.id);
            onChange();
            openDialog(summary.id);
        }}, `To inne miejsce — wydziel ofertę z ${offer.label}`)) : null);
}

function drawMap(container, geo) {
    const map = L.map(container, {scrollWheelZoom: false}).setView([geo.lat, geo.lon], MAP_ZOOM);
    // OpenStreetMap's tile policy refuses requests without a Referer; photos of the portals are the ones sent without
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        maxZoom: 19, attribution: '&copy; OpenStreetMap', referrerPolicy: 'strict-origin-when-cross-origin',
    }).addTo(map);
    L.marker([geo.lat, geo.lon]).addTo(map).bindPopup(geo.precise ? 'Pozycja z ogłoszenia' : 'Przybliżona pozycja (środek dzielnicy)');
    (window.groomletZone ?? []).forEach(area => L.polygon(area.points, {color: ZONE_COLOR, weight: 1.5, fillOpacity: 0.06})
        .bindTooltip(area.name).addTo(map));
    return map;
}
