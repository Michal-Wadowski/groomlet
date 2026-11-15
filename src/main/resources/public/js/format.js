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
