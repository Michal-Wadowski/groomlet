import {fetchGroups, mergeGroups, setDismissed, setFavorite} from '../api.js';
import {el, empty, errorBox, replaceChildren} from '../dom.js';
import {formatAge, formatArea, formatPrice, formatRate} from '../format.js';
import {icon} from '../icons.js';
import {replaceParameters} from '../app.js';
import {openDialog} from './detail.js';

/** The salon needs 30-50 m²; applied when the list is opened without filters. */
const DEFAULT_FILTERS = {areaMin: '30', areaMax: '50'};
const FILTER_NAMES = ['q', 'areaMin', 'areaMax', 'priceMin', 'priceMax', 'source', 'sort'];
const SEARCH_DELAY_MS = 300;
const SORTS = {newest: 'Najnowsze', price: 'Najtańsze', area: 'Najmniejsze', 'price-per-m2': 'Najtańsze za m²'};
const EMPTY_MESSAGES = {
    active: 'Brak ofert dla tych filtrów.',
    favorites: 'Brak ulubionych. Gwiazdka na ofercie dodaje ją tutaj.',
    dismissed: 'Nic nie odrzucono.',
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
    const {selection, parameters, status} = options;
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
                select('sort', SORTS, parameters, changed),
                sourceSelect(status, parameters, changed)),
            el('div', {class: 'filters'},
                range('Metraż', 'areaMin', 'areaMax', 'm²', parameters, changed),
                range('Cena', 'priceMin', 'priceMax', 'zł', parameters, changed),
                count)),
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

function sourceSelect(status, parameters, changed) {
    const sources = status?.sources ?? [];
    return el('select', {'aria-label': 'Portal', onchange: event => changed('source', event.target.value)},
        el('option', {value: ''}, 'Wszystkie portale'),
        sources.map(source => el('option', {value: source.id, selected: parameters.get('source') === source.id}, source.label)));
}

async function load(list, count, selection, parameters) {
    const query = new URLSearchParams([...parameters].filter(([name]) => FILTER_NAMES.includes(name)));
    query.set('view', selection);
    try {
        const groups = await fetchGroups(query.toString());
        count.textContent = `${groups.length} ${plural(groups.length)}`;
        replaceChildren(list, groups.length ? groups.map(group => card(group, selection, list, count, parameters))
            : empty(EMPTY_MESSAGES[selection]));
    } catch (error) {
        replaceChildren(list, errorBox(error));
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

export function offerHref(id) {
    return `#offer/${encodeURIComponent(id)}`;
}

function plainClick(event) {
    return event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey;
}

function card(group, selection, list, count, parameters) {
    const reload = () => load(list, count, selection, parameters);
    const action = (iconName, title, onclick, extraClass = '') => el('button', {type: 'button', class: `icon-button ${extraClass}`, title,
        'aria-label': title, onclick: async event => {
            event.stopPropagation();
            await onclick();
        }}, icon(iconName));
    const photos = group.images.length
        ? group.images.map(url => el('img', {src: url, alt: '', loading: 'lazy', referrerpolicy: 'no-referrer',
            onerror: event => event.target.remove()}))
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
        el('div', {class: 'card-actions'},
            action(group.favorite ? 'starFilled' : 'star', group.favorite ? 'Usuń z ulubionych' : 'Dodaj do ulubionych', async () => {
                await setFavorite(group.id, !group.favorite);
                await reload();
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
            }),
            group.dismissed
                ? action('undo', 'Przywróć', async () => {
                    await setDismissed(group.id, false);
                    await reload();
                })
                : action('thumbsDown', 'Odrzuć', async () => {
                    await setDismissed(group.id, true);
                    await reload();
                }, 'danger-hover')),
        el('div', {class: 'offer-body'},
            el('div', {class: 'offer-figures'},
                el('span', {class: 'offer-price'}, formatPrice(group.price), group.priceMax ? ` – ${formatPrice(group.priceMax)}` : ''),
                el('span', {class: 'offer-area'}, formatArea(group.area)),
                el('span', {class: 'offer-rate'}, formatRate(group.pricePerM2))),
            el('a', {class: 'offer-title', href, onclick: openHere}, group.title ?? '(bez tytułu)'),
            group.address ? el('div', {class: 'offer-address'}, icon('pin'), group.address) : null,
            el('div', {class: 'offer-meta'},
                group.isNew ? el('span', {class: 'badge new'}, 'nowe') : null,
                group.kind === 'NOTICE' ? el('span', {class: 'badge notice'}, 'ogłoszenie miejskie') : null,
                !group.inZone ? el('span', {class: 'badge zone-out'}, group.zoneReason ?? 'poza strefą') : null,
                group.sources.map(source => el('a', {class: `badge${source.active ? '' : ' ended'}`, href: source.url, target: '_blank',
                    rel: 'noopener noreferrer', onclick: event => event.stopPropagation()}, source.label)),
                el('span', {}, `· ${formatAge(group.publishedAt)}`))));
}
