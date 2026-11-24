import {fetchGroups, mergeGroups, setDismissed, setFavorite} from '../api.js';
import {el, empty, errorBox, replaceChildren, photoHandlers} from '../dom.js';
import {factChips, formatAge, formatArea, formatLocation, formatPrice, formatRate, USE_LABELS} from '../format.js';
import {icon} from '../icons.js';
import {replaceParameters} from '../app.js';
import {openDialog} from './detail.js';

/** The salon needs 30-50 m²; applied when the list is opened without filters. */
const DEFAULT_FILTERS = {areaMin: '30', areaMax: '50'};
const FILTER_NAMES = ['q', 'areaMin', 'areaMax', 'priceMin', 'priceMax', 'source', 'sort', 'district', 'quarter', 'core', 'maxFloor', 'use',
    'features'];
const FLOORS = {'': 'Dowolne piętro', '-1': 'Suterena', '0': 'Parter', '1': 'Do 1. piętra'};
/** Facts read from the descriptions that a place must have; the API names (GroupFilter.Feature). */
const FEATURES = {
    'street-entrance': 'wejście od ulicy', 'shop-window': 'witryna', water: 'woda', toilet: 'WC', parking: 'parking',
    'no-steps': 'bez schodów', 'not-residential': 'nie w bloku',
};
const SEARCH_DELAY_MS = 300;
const SORTS = {newest: 'Najnowsze', price: 'Najtańsze', area: 'Najmniejsze', 'price-per-m2': 'Najtańsze za m²'};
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
                count),
            el('div', {class: 'filters'},
                districtSelect(status, parameters, changed),
                quarterSelect(status, parameters, changed),
                checkbox('core', 'Tylko Służew/Ksawerów', parameters, changed)),
            el('div', {class: 'filters'},
                plainSelect('maxFloor', 'Piętro', FLOORS, parameters, changed),
                plainSelect('use', 'Przeznaczenie', {'': 'Dowolne przeznaczenie',
                    ...Object.fromEntries(Object.entries(USE_LABELS).map(([key, label]) => [key.toLowerCase(), label]))}, parameters, changed),
                featureChecks(parameters, changed),
                el('span', {class: 'hint', title: 'Piętro, przeznaczenie i cechy są odczytywane z opisów regułami (słowa kluczowe), '
                        + 'nie zawsze bezbłędnie. Filtr pokazuje tylko miejsca, których opis to podaje.'}, '(z opisu)'))),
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

function plainSelect(name, label, options, parameters, changed) {
    return el('select', {'aria-label': label, onchange: event => changed(name, event.target.value)},
        Object.entries(options).map(([value, text]) => el('option', {value, selected: (parameters.get(name) ?? '') === value}, text)));
}

function districtSelect(status, parameters, changed) {
    const districts = status?.districts ?? [];
    return el('select', {'aria-label': 'Dzielnica', onchange: event => {
            parameters.delete('quarter');
            changed('district', event.target.value);
            rerender();
        }},
        el('option', {value: ''}, 'Mokotów i Ursynów'),
        districts.map(district => el('option', {value: district.name, selected: parameters.get('district') === district.name}, district.name)));
}

function quarterSelect(status, parameters, changed) {
    const chosen = parameters.get('district');
    const districts = (status?.districts ?? []).filter(district => !chosen || district.name === chosen);
    return el('select', {'aria-label': 'Osiedle (obszar MSI)', onchange: event => changed('quarter', event.target.value)},
        el('option', {value: ''}, 'Każde osiedle'),
        districts.map(district => el('optgroup', {label: district.name}, district.quarters.map(quarter =>
            el('option', {value: quarter, selected: parameters.get('quarter') === quarter}, quarter)))));
}

function checkbox(name, label, parameters, changed) {
    return el('label', {class: 'check'}, el('input', {type: 'checkbox', checked: parameters.get(name) === 'true',
        onchange: event => changed(name, event.target.checked ? 'true' : '')}), label);
}

function featureChecks(parameters, changed) {
    const selected = new Set((parameters.get('features') ?? '').split(',').filter(Boolean));
    return Object.entries(FEATURES).map(([value, label]) => el('label', {class: 'check'},
        el('input', {type: 'checkbox', checked: selected.has(value), onchange: event => {
            if (event.target.checked) {
                selected.add(value);
            } else {
                selected.delete(value);
            }
            changed('features', [...selected].join(','));
        }}), label));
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
                group.kind === 'NOTICE' ? el('span', {class: 'badge notice'}, 'ogłoszenie miejskie') : null,
                !group.inZone ? el('span', {class: 'badge zone-out'}, group.zoneReason ?? 'poza strefą') : null,
                group.sources.map(source => el('a', {class: `badge${source.active ? '' : ' ended'}`, href: source.url, target: '_blank',
                    rel: 'noopener noreferrer', onclick: event => event.stopPropagation()}, source.label)),
                el('span', {}, `· ${formatAge(group.publishedAt)}`))));
}
