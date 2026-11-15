import {regroup, startCrawl} from '../api.js';
import {el, errorBox, replaceChildren} from '../dom.js';
import {formatDateTime} from '../format.js';
import {icon} from '../icons.js';

export async function render(container, {refreshStatus}) {
    const status = await refreshStatus();
    if (!status) {
        replaceChildren(container, errorBox('Brak połączenia z aplikacją'));
        return;
    }
    const message = el('div');
    const start = async source => {
        try {
            await startCrawl(source);
            replaceChildren(message, el('p', {class: 'ok-box'}, 'Wyszukiwanie uruchomione. Pierwsze potrwa kilkanaście minut (strony czytane są powoli).'));
            await refreshStatus();
        } catch (error) {
            replaceChildren(message, errorBox(error));
        }
    };
    replaceChildren(container,
        el('section', {class: 'card'},
            el('h2', {}, icon('refresh'), 'Wyszukiwanie'),
            el('p', {class: 'hint'}, `Co godzinę (± 10 min) każdy portal jest przeszukiwany, kilka sekund między stronami. Strefa: ${status.zone} `
                + '(granice z OpenStreetMap, 100 m tolerancji), a bez dokładnej pozycji — słowa: Służew, Ksawerów, Wałbrzyska, Wernyhory, Bacha, metro Służew/Wilanowska, '
                + 'w tytule lub adresie także Puławska, Niepodległości, Wilanowska.'),
            details(status),
            el('div', {class: 'actions'},
                el('button', {type: 'button', disabled: status.running, onclick: () => start()}, status.running ? 'Trwa…' : 'Szukaj teraz'),
                el('button', {type: 'button', class: 'secondary', disabled: status.running, title: 'Łączy oferty w miejsca od nowa '
                        + 'według obecnych reguł. Gwiazdki i odrzucenia zostają, ręczne rozdzielenia i połączenia nie.', onclick: async () => {
                    try {
                        const result = await regroup();
                        replaceChildren(message, el('p', {class: 'ok-box'}, `Grupowanie przeliczone: ${result.groups} miejsc.`));
                    } catch (error) {
                        replaceChildren(message, errorBox(error));
                    }
                }}, 'Przelicz grupowanie')),
            message),
        el('section', {class: 'card'},
            el('h2', {}, icon('pulse'), 'Portale'),
            el('div', {class: 'table-scroll'}, el('table', {class: 'table'},
                el('thead', {}, el('tr', {}, ['Portal', 'Ostatnio', 'Wynik', 'Ofert', 'W strefie', 'Nowe', 'Zakończone', 'Pominięte',
                    'Zapytań', ''].map(heading => el('th', {}, heading)))),
                el('tbody', {}, status.sources.map(source => row(source, status.running, start)))))));
}

function details(status) {
    return el('dl', {class: 'details'},
        el('dt', {}, 'Ostatnie'), el('dd', {}, formatDateTime(status.state.lastRunAt)),
        el('dt', {}, 'Następne'), el('dd', {}, status.running ? 'trwa teraz' : formatDateTime(status.state.nextRunAt)));
}

function row(source, running, start) {
    const run = source.lastRun;
    return el('tr', {},
        el('td', {}, source.label),
        el('td', {}, run ? formatDateTime(run.finishedAt) : '—'),
        el('td', {}, !run ? '—' : run.ok ? el('span', {class: 'status-ok'}, 'OK')
            : el('span', {class: 'status-error', title: run.error}, `błąd: ${run.error}`)),
        el('td', {}, run?.listed ?? ''),
        el('td', {}, run?.inZone ?? ''),
        el('td', {}, run?.added ?? ''),
        el('td', {}, run?.ended ?? ''),
        el('td', {}, run?.skipped ?? ''),
        el('td', {}, run?.requests ?? ''),
        el('td', {}, el('button', {type: 'button', class: 'secondary', disabled: running, onclick: () => start(source.id)}, 'Tylko ten')));
}
