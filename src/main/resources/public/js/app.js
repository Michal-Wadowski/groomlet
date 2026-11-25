import {fetchStatus} from './api.js';
import {el, replaceChildren} from './dom.js';
import {formatDateTime} from './format.js';
import {icon} from './icons.js';
import * as offers from './views/offers.js';
import * as detail from './views/detail.js';
import * as status from './views/status.js';

const STATUS_REFRESH_MS = 30 * 1000;
const STATUS_REFRESH_WHILE_RUNNING_MS = 5 * 1000;

/** Views by hash route; the list views share one page with a different selection. */
const VIEWS = {
    offers: {view: offers, label: 'Oferty', icon: 'list', selection: 'active'},
    favorites: {view: offers, label: 'Ulubione', icon: 'star', selection: 'favorites'},
    dismissed: {view: offers, label: 'Usunięte', icon: 'trash', selection: 'dismissed'},
    outside: {view: offers, label: 'Poza strefą', icon: 'compass', selection: 'outside'},
    ended: {view: offers, label: 'Zakończone', icon: 'archive', selection: 'ended'},
    status: {view: status, label: 'Status', icon: 'pulse'},
};
const DEFAULT_ROUTE = 'offers';

let lastStatus = null;
let statusTimer = null;
let wasRunning = false;

/** "#offer/<id>" opens one place over the list, e.g. from a link sent to someone. */
const OFFER_ROUTE = 'offer';

function route() {
    const [path, query = ''] = location.hash.slice(1).split('?');
    const [name, argument] = path.split('/');
    if (name === OFFER_ROUTE) {
        return {...listRoute(detail.listAddress() ?? ''), offer: argument};
    }
    return {...listRoute(location.hash), offer: null};
}

/** The list view and its filters from a list address ("#offers?areaMin=30"). */
function listRoute(hash) {
    const [name, query = ''] = hash.replace(/^#/, '').split('?');
    return {name: VIEWS[name] ? name : DEFAULT_ROUTE, parameters: new URLSearchParams(query)};
}

/** Replaces only the query of the current view (filters), without a history entry per keystroke. */
export function replaceParameters(parameters) {
    const {name, offer} = route();
    if (offer) {
        return;
    }
    const query = parameters.toString();
    history.replaceState(null, '', `#${name}${query ? `?${query}` : ''}`);
}

function renderTabs(current) {
    replaceChildren(document.getElementById('tabs'), Object.entries(VIEWS).map(([name, entry]) => el('button', {
        type: 'button',
        class: name === current ? 'active' : '',
        'aria-current': name === current ? 'page' : null,
        onclick: () => {
            location.hash = name;
        },
    }, icon(entry.icon), entry.label)));
}

/** The place's window first, so a place opened in a new tab shows at once; the list fills in behind it. */
async function render() {
    const current = route();
    if (current.offer) {
        detail.openDialog(decodeURIComponent(current.offer));
    }
    renderTabs(current.name);
    const entry = VIEWS[current.name];
    await entry.view.render(document.getElementById('content'), {
        selection: entry.selection, parameters: current.parameters, status: lastStatus, refreshStatus,
    });
}

function renderStatus(statusView) {
    const state = statusView.state;
    const failed = statusView.sources.filter(source => source.lastRun && !source.lastRun.ok);
    replaceChildren(document.getElementById('banners'), [
        statusView.running ? el('div', {class: 'banner banner-info'}, icon('refresh'), el('span', {}, 'Wyszukiwanie trwa — nowe oferty pojawiają się na bieżąco.')) : null,
        failed.length ? el('div', {class: 'banner banner-warn'}, icon('pulse'),
            el('span', {}, `Ostatnio nie udało się przeszukać: ${failed.map(source => source.label).join(', ')}.`),
            el('a', {href: '#status'}, 'Status')) : null,
    ]);
    replaceChildren(document.getElementById('status'), [
        statusView.running ? 'Wyszukiwanie trwa…' : `Ostatnie wyszukiwanie: ${formatDateTime(state.lastRunAt)}`,
        state.nextRunAt && !statusView.running ? ` · następne: ${formatDateTime(state.nextRunAt)}` : '',
        ` · strefa: ${statusView.zone}`,
    ].join(''));
}

export async function refreshStatus() {
    clearTimeout(statusTimer);
    try {
        lastStatus = await fetchStatus();
        window.groomletZone = lastStatus.areas;
        renderStatus(lastStatus);
        // A finished run brings new offers: show them
        if (wasRunning && !lastStatus.running && route().name !== 'status') {
            render();
        }
        wasRunning = lastStatus.running;
    } catch (error) {
        replaceChildren(document.getElementById('status'), `Brak połączenia z aplikacją: ${error.message}`);
    }
    statusTimer = setTimeout(refreshStatus, lastStatus?.running ? STATUS_REFRESH_WHILE_RUNNING_MS : STATUS_REFRESH_MS);
    return lastStatus;
}

detail.setUpDialog(() => render());
window.addEventListener('hashchange', render);
const opened = route().offer;
if (opened) {
    detail.openDialog(decodeURIComponent(opened));
}
refreshStatus().then(render);
