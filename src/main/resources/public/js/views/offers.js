import {fetchGroups, mergeGroups, setDismissed, setFavorite} from '../api.js';
import {el, empty, errorBox, replaceChildren, photoHandlers} from '../dom.js';
import {FACETS, factChips, formatAge, formatArea, formatLocation, formatPrice, formatRate, hiddenParameter, hiddenValues, UNKNOWN_LABEL,
    UNKNOWN_VALUE} from '../format.js';
import {icon} from '../icons.js';
import {replaceParameters} from '../app.js';
import {openDialog} from './detail.js';

/** The salon needs 30-50 m²; applied when the list is opened without filters. */
const DEFAULT_FILTERS = {areaMin: '30', areaMax: '50'};
const FILTER_NAMES = ['q', 'areaMin', 'areaMax', 'priceMin', 'priceMax', 'sort', 'exc', 'rest'];
const SEARCH_DELAY_MS = 300;
const SORTS = {newest: 'Najnowsze', grooming: 'Najlepsze dla groomera', price: 'Najtańsze', area: 'Najmniejsze', 'price-per-m2': 'Najtańsze za m²'};
/** Remembers whether the filter panel is open; a convenience, so failures are ignored. */
const PANEL_KEY = 'groomlet.filtersOpen';
const EMPTY_MESSAGES = {
    active: 'Brak ofert dla tych filtrów.',
    favorites: 'Brak ulubionych. Gwiazdka na ofercie dodaje ją tutaj.',
    dismissed: 'Nic nie usunięto.',
    outside: 'Brak ofert poza strefą.',
    ended: 'Brak zakończonych ofert.',
};

/** The group picked first when joining two groups that show the same place. */
let mergeSource = null;
let current = null;

function rerender() {
    return render(current.container, current.options);
}

export async function render(container, options) {
    current = {container, options};
    const {selection, parameters} = options;
    if (![...parameters.keys()].length && selection === 'active') {
        Object.entries(DEFAULT_FILTERS).forEach(([name, value]) => parameters.set(name, value));
        replaceParameters(parameters);
    }
    const list = el('div', {class: 'offer-list'});
    const count = el('span', {class: 'count'});
    let timer = null;
    const reload = () => load(list, count, selection, parameters);
    const changed = (name, value) => {
        if (value === '' || value === null) {
            parameters.delete(name);
        } else {
            parameters.set(name, value);
        }
        replaceParameters(parameters);
        clearTimeout(timer);
        timer = setTimeout(reload, SEARCH_DELAY_MS);
    };
    replaceChildren(container,
        el('section', {class: 'toolbar-card'},
            el('div', {class: 'filters'},
                el('input', {type: 'search', class: 'search', placeholder: 'Szukaj w opisach (np. witryna, parter)',
                    value: parameters.get('q') ?? '', oninput: event => changed('q', event.target.value.trim())}),
                select('sort', SORTS, parameters, changed)),
            el('div', {class: 'filters'},
                range('Metraż', 'areaMin', 'areaMax', 'm²', parameters, changed),
                range('Cena', 'priceMin', 'priceMax', 'zł', parameters, changed),
                count),
            facetPanel(parameters, changed)),
        mergeSource ? el('div', {class: 'banner banner-info'}, icon('link'),
            el('span', {}, 'Wybierz drugą ofertę (ikona łącza), aby połączyć je w jedno miejsce.'),
            el('a', {href: '#', onclick: event => {
                event.preventDefault();
                mergeSource = null;
                rerender();
            }}, 'Anuluj')) : null,
        list);
    await reload();
}

function range(label, minName, maxName, unit, parameters, changed) {
    const input = name => el('input', {type: 'number', inputmode: 'decimal', min: 0, placeholder: name === minName ? 'od' : 'do',
        value: parameters.get(name) ?? '', 'aria-label': `${label} ${name === minName ? 'od' : 'do'}`,
        oninput: event => changed(name, event.target.value)});
    return el('span', {class: 'range-field'}, label, input(minName), '–', input(maxName), unit);
}

function select(name, options, parameters, changed) {
    return el('select', {'aria-label': 'Sortowanie', onchange: event => changed(name, event.target.value === 'newest' ? '' : event.target.value)},
        Object.entries(options).map(([value, text]) => el('option', {value, selected: (parameters.get(name) ?? 'newest') === value}, text)));
}

/**
 * "Filtry (n)" with the hidden values beside it, and the panel of all facets: every value is shown until tapped, a tap
 * hides the places that state it, and the last chip of a row ("nie podano") hides the places whose ad does not say.
 */
function facetPanel(parameters, changed) {
    const hidden = hiddenValues(parameters.get('exc'));
    const summary = el('div', {class: 'chip-summary'});
    const toggle = el('button', {type: 'button', class: 'secondary filters-toggle'});
    const panel = el('div', {class: 'facet-panel'});
    let open = false;
    try {
        open = localStorage.getItem(PANEL_KEY) === 'true';
    } catch (error) {
        open = false;
    }
    const label = key => {
        const [name, value] = key.split(':');
        const facet = FACETS.find(candidate => candidate.name === name);
        return facet ? `${facet.label}: ${value === UNKNOWN_VALUE ? UNKNOWN_LABEL : facet.values[value] ?? value}` : key;
    };
    const flip = key => {
        if (hidden.has(key)) {
            hidden.delete(key);
        } else {
            hidden.add(key);
        }
        changed('exc', hiddenParameter(hidden));
        show();
    };
    const show = () => {
        toggle.textContent = `Filtry${hidden.size ? ` (${hidden.size})` : ''} ${open ? '▴' : '▾'}`;
        panel.hidden = !open;
        replaceChildren(summary, [...hidden].map(key => el('button', {type: 'button', class: 'chip off', title: 'Pokaż znowu',
            onclick: () => flip(key)}, `bez: ${label(key)} ×`)));
        panel.querySelectorAll('.chip[data-key]').forEach(chip => {
            const off = hidden.has(chip.dataset.key);
            chip.classList.toggle('off', off);
            chip.setAttribute('aria-pressed', String(!off));
        });
    };
    toggle.addEventListener('click', () => {
        open = !open;
        try {
            localStorage.setItem(PANEL_KEY, String(open));
        } catch (error) {
            // Not remembered, still works
        }
        show();
    });
    const chip = (key, text, extraClass = '') => el('button', {type: 'button', class: `chip ${extraClass}`.trim(), 'data-key': key,
        onclick: () => flip(key)}, text);
    replaceChildren(panel, FACETS.map(facet => el('div', {class: 'facet-row'},
            el('span', {class: 'facet-label'}, facet.label),
            el('div', {class: 'facet-chips'},
                Object.entries(facet.values).map(([value, text]) => chip(`${facet.name}:${value}`, text)),
                chip(`${facet.name}:${UNKNOWN_VALUE}`, UNKNOWN_LABEL, 'unknown')))),
        el('p', {class: 'hint'}, 'Dotknij, żeby ukryć oferty z tą cechą; drugie dotknięcie pokazuje je znowu. „nie podano”: oferty, które o '
            + 'tym nie piszą. Cechy odczytane z opisów regułami.'));
    show();
    return el('div', {class: 'facets'}, el('div', {class: 'filters'}, toggle, summary), restSwitch(parameters, changed), panel);
}

/** "Pasujące" lists what the filters leave, "Reszta" everything else they drop (within the area, price and search). */
function restSwitch(parameters, changed) {
    const buttons = {};
    const pick = rest => {
        Object.entries(buttons).forEach(([name, button]) => {
            button.classList.toggle('active', name === String(rest));
            button.setAttribute('aria-pressed', String(name === String(rest)));
        });
        changed('rest', rest ? 'true' : '');
    };
    buttons.false = el('button', {type: 'button', class: 'segment', onclick: () => pick(false)}, 'Pasujące');
    buttons.true = el('button', {type: 'button', class: 'segment', onclick: () => pick(true)}, 'Reszta');
    const rest = parameters.get('rest') === 'true';
    Object.entries(buttons).forEach(([name, button]) => button.classList.toggle('active', name === String(rest)));
    return el('div', {class: 'segments', role: 'group', 'aria-label': 'Pasujące do filtrów albo reszta'}, buttons.false, buttons.true);
}

async function load(list, count, selection, parameters) {
    const query = new URLSearchParams([...parameters].filter(([name]) => FILTER_NAMES.includes(name)));
    query.set('view', selection);
    try {
        const groups = await fetchGroups(query.toString());
        count.textContent = `${groups.length} ${plural(groups.length)}`;
        replaceChildren(list, groups.length ? groups.map(group => card(group, selection, list, count))
            : empty(EMPTY_MESSAGES[selection]));
    } catch (error) {
        replaceChildren(list, errorBox(error));
    }
}

function favoriteTitle(on) {
    return on ? 'Usuń z ulubionych' : 'Dodaj do ulubionych';
}

/** Shows the new state at once; the server call follows. */
export function showFavorite(button, on) {
    button.classList.toggle('on', on);
    button.title = favoriteTitle(on);
    button.setAttribute('aria-label', button.title);
    button.querySelector('.icon').replaceWith(icon(on ? 'starFilled' : 'star'));
}

function updateCount(list, count, selection) {
    const shown = list.querySelectorAll('.offer-card').length;
    count.textContent = `${shown} ${plural(shown)}`;
    if (!shown) {
        replaceChildren(list, empty(EMPTY_MESSAGES[selection]));
    }
}

function plural(count) {
    if (count === 1) {
        return 'miejsce';
    }
    const lastDigit = count % 10;
    const lastTwo = count % 100;
    return lastDigit >= 2 && lastDigit <= 4 && (lastTwo < 12 || lastTwo > 14) ? 'miejsca' : 'miejsc';
}

function locationLine(group) {
    const label = formatLocation(group.location);
    if (!label && !group.core) {
        return null;
    }
    return el('div', {class: 'offer-location', title: group.location?.reason ?? ''},
        group.core ? el('span', {class: 'badge core'}, 'Służew/Ksawerów') : null, label);
}

function factLine(group) {
    const chips = factChips(group.facts);
    if (!chips.length) {
        return group.factsPending && group.inZone ? el('div', {class: 'offer-facts pending'}, 'opis czeka na odczytanie') : null;
    }
    return el('div', {class: 'offer-facts', title: 'Odczytane z opisu regułami; może się mylić.'},
        chips.map(chip => el('span', {class: `fact${chip.positive === true ? ' yes' : chip.positive === false ? ' no' : ''}`}, chip.text)));
}

/** How well the place suits a groomer (GroomingFit on the server), when positive. */
export function fitBadge(score) {
    return score > 0 ? el('span', {class: 'badge fit', title: 'Punkty dopasowania pod salon groomerski: woda, prysznic, płytki, wcześniej zwierzęta lub fryzjer; minus za brak wody, biuro, piętro >1'},
        `dopasowanie +${score}`) : null;
}

export function offerHref(id) {
    return `#offer/${encodeURIComponent(id)}`;
}

function plainClick(event) {
    return event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey;
}

function card(group, selection, list, count) {
    const action = (iconName, title, onclick, extraClass = '') => el('button', {type: 'button', class: `icon-button ${extraClass}`, title,
        'aria-label': title, onclick: async event => {
            event.stopPropagation();
            await onclick(event.currentTarget);
        }}, icon(iconName));
    const spares = [...(group.spareImages ?? [])];
    const shown = group.images.length ? group.images : spares.splice(0, spares.length);
    const handlers = photoHandlers(spares);
    const photos = shown.length
        ? shown.map(url => el('img', {src: url, alt: '', loading: 'lazy', referrerpolicy: 'no-referrer', ...handlers}))
        : [el('div', {class: 'no-photo'}, icon('photo'), ' brak zdjęć')];
    const href = offerHref(group.id);
    // Real links, so a middle click or Ctrl/Cmd+click opens the place in a new tab; a plain click opens the window here
    const openHere = event => {
        if (plainClick(event)) {
            event.preventDefault();
            openDialog(group.id);
        }
    };
    return el('article', {class: `offer-card${group.active ? '' : ' ended'}${mergeSource === group.id ? ' merge-source' : ''}`,
            onclick: event => {
                if (plainClick(event) && !event.target.closest('a, button')) {
                    openDialog(group.id);
                }
            }},
        el('a', {class: 'strip', href, onclick: openHere}, photos),
        group.imageCount > 1 ? el('span', {class: 'photo-count'}, `${group.imageCount} zdjęć`) : null,
        el('div', {class: 'card-actions left'},
            action(group.favorite ? 'starFilled' : 'star', favoriteTitle(group.favorite), async button => {
                group.favorite = !group.favorite;
                showFavorite(button, group.favorite);
                try {
                    await setFavorite(group.id, group.favorite);
                } catch (error) {
                    group.favorite = !group.favorite;
                    showFavorite(button, group.favorite);
                }
            }, group.favorite ? 'on' : ''),
            action('link', mergeSource ? 'Połącz z zaznaczoną' : 'Połącz z inną ofertą (to samo miejsce)', async () => {
                if (!mergeSource) {
                    mergeSource = group.id;
                } else if (mergeSource !== group.id) {
                    const source = mergeSource;
                    mergeSource = null;
                    await mergeGroups(source, group.id);
                } else {
                    mergeSource = null;
                }
                await rerender();
            })),
        el('div', {class: 'card-actions right'},
            // Restoring in the "removed" view takes the place out of that view too
            action(group.dismissed ? 'undo' : 'trash', group.dismissed ? 'Przywróć' : 'Usuń', async button => {
                const article = button.closest('.offer-card');
                const next = article.nextSibling;
                article.remove();
                updateCount(list, count, selection);
                try {
                    await setDismissed(group.id, !group.dismissed);
                } catch (error) {
                    list.insertBefore(article, next);
                    updateCount(list, count, selection);
                }
            }, group.dismissed ? '' : 'danger-hover')),
        el('div', {class: 'offer-body'},
            el('div', {class: 'offer-figures'},
                el('span', {class: 'offer-price'}, formatPrice(group.price), group.priceMax ? ` – ${formatPrice(group.priceMax)}` : ''),
                el('span', {class: 'offer-area'}, formatArea(group.area)),
                el('span', {class: 'offer-rate'}, formatRate(group.pricePerM2))),
            el('a', {class: 'offer-title', href, onclick: openHere}, group.title ?? '(bez tytułu)'),
            group.address ? el('div', {class: 'offer-address'}, icon('pin'), group.address) : null,
            locationLine(group),
            factLine(group),
            el('div', {class: 'offer-meta'},
                group.isNew ? el('span', {class: 'badge new'}, 'nowe') : null,
                fitBadge(group.groomingScore),
                group.kind === 'NOTICE' ? el('span', {class: 'badge notice'}, 'ogłoszenie miejskie') : null,
                !group.inZone ? el('span', {class: 'badge zone-out'}, group.zoneReason ?? 'poza strefą') : null,
                group.sources.map(source => el('a', {class: `badge${source.active ? '' : ' ended'}`, href: source.url, target: '_blank',
                    rel: 'noopener noreferrer', onclick: event => event.stopPropagation()}, source.label)),
                el('span', {}, `· ${formatAge(group.publishedAt)}`))));
}
