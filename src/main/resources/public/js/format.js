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

/**
 * Short labels of the known facts: floor, use, then the yes/no facts.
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
        chips.push({text: facts.useText || USE_LABELS[facts.use] || facts.use, positive: null});
    }
    for (const [field, yes, no] of FACT_LABELS) {
        if (facts[field] === true || facts[field] === false) {
            chips.push({text: facts[field] ? yes : no, positive: field === 'residential' ? !facts[field] : facts[field]});
        }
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
