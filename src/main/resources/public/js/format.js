// Formatting in Polish notation. Pure functions, tested with node --test (src/test/js).

const MS_PER_DAY = 24 * 60 * 60 * 1000;
const DAYS_SHOWN_AS_RELATIVE = 14;

const money = new Intl.NumberFormat('pl-PL', {maximumFractionDigits: 0});
const decimal = new Intl.NumberFormat('pl-PL', {maximumFractionDigits: 2});

export function formatPrice(value) {
    return value === null || value === undefined ? 'cena?' : `${money.format(value)} zł`;
}

export function formatArea(value) {
    return value === null || value === undefined ? 'metraż?' : `${decimal.format(value)} m²`;
}

export function formatRate(value) {
    return value === null || value === undefined ? '' : `${decimal.format(value)} zł/m²`;
}

export function formatDate(iso) {
    if (!iso) {
        return '';
    }
    const date = new Date(iso);
    return `${String(date.getDate()).padStart(2, '0')}.${String(date.getMonth() + 1).padStart(2, '0')}.${date.getFullYear()}`;
}

export function formatDateTime(iso) {
    if (!iso) {
        return '—';
    }
    const date = new Date(iso);
    return `${formatDate(iso)} ${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
}

/** "dziś", "wczoraj", "5 dni temu", then the date. */
export function formatAge(iso, now = new Date()) {
    if (!iso) {
        return '';
    }
    const startOfDay = value => new Date(value.getFullYear(), value.getMonth(), value.getDate()).getTime();
    const days = Math.round((startOfDay(now) - startOfDay(new Date(iso))) / MS_PER_DAY);
    if (days <= 0) {
        return 'dziś';
    }
    if (days === 1) {
        return 'wczoraj';
    }
    return days < DAYS_SHOWN_AS_RELATIVE ? `${days} dni temu` : formatDate(iso);
}

/** "Mokotów › Stegny · ul. Bonifraterska"; a street through several districts: "Mokotów/Ursynów · ul. Puławska". */
export function formatLocation(location) {
    if (!location || !location.districts?.length) {
        return '';
    }
    const place = location.district
        ? [location.district, location.quarter].filter(Boolean).join(' › ')
        : location.districts.join('/');
    return location.street ? `${place} · ul. ${location.street}` : place;
}

export const USE_LABELS = {
    BEAUTY: 'fryzjer/kosmetyka', ANIMALS: 'zwierzęta', MEDICAL: 'gabinet medyczny', SHOP: 'sklep', GASTRONOMY: 'gastronomia',
    OFFICE: 'biuro', SERVICES: 'usługi', STORAGE: 'magazyn', RAW: 'stan surowy', OTHER: 'inne',
};

export const FLOOR_LABELS = {
    BASEMENT: 'suterena', GROUND: 'parter', HIGH_GROUND: 'wysoki parter', FIRST: '1. piętro', SECOND: '2. piętro',
    THIRD: '3. piętro', FOURTH_OR_HIGHER: '4. piętro lub wyżej', SEVERAL: 'kilka kondygnacji',
};

/** Yes/no facts in the order shown; each with what "yes" and "no" read as. */
export const FACT_LABELS = [
    ['streetEntrance', 'wejście od ulicy', 'wejście z klatki/korytarza'],
    ['shopWindow', 'witryna', 'bez witryny'],
    ['water', 'woda', 'bez wody'],
    ['sewage', 'kanalizacja', 'bez kanalizacji'],
    ['toilet', 'WC', 'bez WC'],
    ['ventilation', 'wentylacja', 'bez wentylacji'],
    ['parking', 'parking', 'bez parkingu'],
    ['residential', 'budynek mieszkalny', 'budynek niemieszkalny'],
    ['noSteps', 'bez schodów', 'schody przy wejściu'],
];

const HEAT_LABELS = {CENTRAL: 'miejskie/centralne', ELECTRIC: 'elektryczne', GAS: 'gazowe', OTHER: 'inne'};
export const FLOORING_LABELS = {TILES: 'płytki', VINYL: 'PCV/linoleum', CARPET: 'wykładzina', WOOD: 'parkiet/drewno', PANELS: 'panele'};
/** Floor coverings a groomer can wash: tiles best, vinyl usable. */
const WASHABLE_FLOORS = {TILES: true, VINYL: true, CARPET: false, WOOD: false, PANELS: false};

/**
 * Facets the list can be filtered by, in the panel's order: API name, label and the values with their labels (the API
 * values: GroupFilter / Facet on the server).
 */
export const FACETS = [
    {name: 'water', label: 'Woda', values: {yes: 'jest', no: 'brak'}},
    {name: 'toilet', label: 'WC', values: {yes: 'w lokalu', no: 'brak w lokalu (np. wspólne)'}},
    {name: 'ventilation', label: 'Wentylacja', values: {yes: 'jest', no: 'brak'}},
    {name: 'flooring', label: 'Podłoga', values: Object.fromEntries(Object.entries(FLOORING_LABELS).map(([key, label]) => [key.toLowerCase(), label]))},
    {name: 'floor', label: 'Piętro', values: {basement: 'suterena', ground: 'parter', first: '1.', above1: 'wyżej niż 1.'}},
    {name: 'heating', label: 'Ogrzewanie', values: {central: 'miejskie', electric: 'elektryczne', gas: 'gazowe', other: 'inne'}},
    {name: 'hotWater', label: 'Ciepła woda', values: {central: 'z sieci', electric: 'elektryczna', gas: 'gazowa', other: 'inna'}},
    {name: 'airConditioning', label: 'Klimatyzacja', values: {yes: 'jest', no: 'brak'}},
    {name: 'parking', label: 'Parking', values: {yes: 'jest', no: 'brak'}},
    {name: 'use', label: 'Przeznaczenie', values: Object.fromEntries(Object.entries(USE_LABELS).map(([key, label]) => [key.toLowerCase(), label]))},
    {name: 'animals', label: 'Zwierzęta', values: {allowed: 'mile widziane', banned: 'zakaz'}},
];

/** The last chip of every facet: the places whose ad does not state it (GroupFilter.UNKNOWN on the server). */
export const UNKNOWN_VALUE = 'unknown';
export const UNKNOWN_LABEL = 'nie podano';

/** The hidden values ("facet:value") from the "exc" query value, and back. */
export function hiddenValues(exc) {
    return new Set((exc ?? '').split(',').map(item => item.trim()).filter(item => item.includes(':')));
}

export function hiddenParameter(hidden) {
    return [...hidden].join(',');
}

/**
 * Short labels of the known facts: floor, use, the yes/no facts, then heating, hot water, floor coverings, air
 * conditioning, a place to bathe animals, animals welcome and grooming named in the ad.
 * @returns {{text: string, positive: boolean|null}[]}
 */
export function factChips(facts) {
    if (!facts) {
        return [];
    }
    const chips = [];
    if (facts.floor) {
        chips.push({text: FLOOR_LABELS[facts.floor] ?? facts.floor, positive: null});
    }
    if (facts.use) {
        chips.push({text: facts.useText || USE_LABELS[facts.use] || facts.use, positive: facts.use === 'OFFICE' ? false : null});
    }
    for (const [field, yes, no] of FACT_LABELS) {
        if (facts[field] === true || facts[field] === false) {
            chips.push({text: facts[field] ? yes : no, positive: field === 'residential' ? !facts[field] : facts[field]});
        }
    }
    if (facts.heating) {
        chips.push({text: `ogrzewanie ${HEAT_LABELS[facts.heating] ?? facts.heating}`, positive: null});
    }
    if (facts.hotWater) {
        chips.push({text: `ciepła woda: ${HEAT_LABELS[facts.hotWater] ?? facts.hotWater}`, positive: null});
    }
    for (const flooring of facts.flooring ?? []) {
        chips.push({text: FLOORING_LABELS[flooring] ?? flooring, positive: WASHABLE_FLOORS[flooring] ? true : null});
    }
    if (facts.airConditioning === true || facts.airConditioning === false) {
        chips.push({text: facts.airConditioning ? 'klimatyzacja' : 'bez klimatyzacji', positive: facts.airConditioning});
    }
    if (facts.bathPoint) {
        chips.push({text: 'prysznic/odpływ', positive: true});
    }
    if (facts.animals) {
        chips.push({text: facts.animals === 'ALLOWED' ? 'zwierzęta mile widziane' : 'zakaz zwierząt', positive: facts.animals === 'ALLOWED'});
    }
    if (facts.grooming) {
        chips.push({text: 'grooming/zwierzęta w opisie', positive: true});
    }
    return chips;
}

const LIST_ITEM = /^\s*[-*•]\s+/;
const BOLD = /\*\*(.+?)\*\*/g;

/**
 * The Markdown of a description as blocks to render safely (no HTML): paragraphs of lines and lists of items, each line
 * a list of spans with a bold flag. Plain text (older offers) comes out as paragraphs.
 * @returns {({type: 'p', lines: {text: string, bold: boolean}[][]} | {type: 'ul', items: {text: string, bold: boolean}[][]})[]}
 */
export function markdownBlocks(text) {
    const blocks = [];
    for (const chunk of (text ?? '').split(/\n{2,}/)) {
        const lines = chunk.split('\n').filter(line => line.trim() !== '');
        if (!lines.length) {
            continue;
        }
        let current = null;
        for (const line of lines) {
            const type = LIST_ITEM.test(line) ? 'ul' : 'p';
            if (!current || current.type !== type) {
                current = type === 'ul' ? {type, items: []} : {type, lines: []};
                blocks.push(current);
            }
            (type === 'ul' ? current.items : current.lines).push(spans(line.replace(LIST_ITEM, '').trim()));
        }
    }
    return blocks;
}

function spans(line) {
    const result = [];
    let last = 0;
    for (const match of line.matchAll(BOLD)) {
        if (match.index > last) {
            result.push({text: line.slice(last, match.index), bold: false});
        }
        result.push({text: match[1], bold: true});
        last = match.index + match[0].length;
    }
    if (last < line.length) {
        result.push({text: line.slice(last), bold: false});
    }
    return result;
}
