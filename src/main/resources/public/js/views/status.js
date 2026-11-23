import {regroup, startCrawl, startEnrichment} from '../api.js';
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
            el('p', {class: 'hint'}, `Co godzinę (± 10 min) każdy portal jest przeszukiwany (Mokotów, Ursynów i cała Warszawa), kilka sekund `
                + `między stronami. Zakres: ${status.zone}. Położenie: pinezka w granicach dzielnicy (100 m tolerancji), inaczej ulica, osiedle `
                + 'lub dzielnica z tytułu i adresu, potem z opisu, potem dzielnica wyszukiwania portalu. Oferty z wyszukiwania całej Warszawy '
                + 'bez wzmianki o Mokotowie lub Ursynowie trafiają do „Poza strefą”.'),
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
        factsCard(status, refreshStatus),
        el('section', {class: 'card'},
            el('h2', {}, icon('pulse'), 'Portale'),
            el('div', {class: 'table-scroll'}, el('table', {class: 'table'},
                el('thead', {}, el('tr', {}, ['Portal', 'Ostatnio', 'Wynik', 'Ofert', 'W strefie', 'Nowe', 'Zakończone', 'Pominięte',
                    'Inna dzielnica', 'Zapytań', ''].map(heading => el('th', {}, heading)))),
                el('tbody', {}, status.sources.map(source => row(source, status.running, start)))))));
}

function factsCard(status, refreshStatus) {
    const facts = status.facts;
    const message = el('div');
    return el('section', {class: 'card'},
        el('h2', {}, icon('pulse'), 'Odczyt opisów'),
        el('p', {class: 'hint'}, `Reguły (${facts.version}) odczytują z opisów piętro, przeznaczenie lokalu, media, witrynę, `
            + 'wejście i uwagi ważne dla salonu groomerskiego. Oferta jest czytana ponownie, gdy zmieni się jej opis albo reguły.'
            + (facts.enabled ? '' : ' W tym środowisku automatyczny odczyt jest wyłączony.')),
        el('dl', {class: 'details'},
            el('dt', {}, 'Odczytane'), el('dd', {}, String(facts.done)),
            el('dt', {}, 'Czeka'), el('dd', {}, facts.running ? `${facts.pending} (trwa odczyt)` : String(facts.pending)),
            el('dt', {}, 'Nieudane'), el('dd', {}, String(facts.failed)),
            el('dt', {}, 'Ostatni odczyt'), el('dd', {}, formatDateTime(facts.lastAt)),
            facts.lastError ? [el('dt', {}, 'Ostatni błąd'), el('dd', {}, facts.lastError)] : null),
        el('div', {class: 'actions'}, el('button', {type: 'button', class: 'secondary', disabled: facts.running || !facts.pending, onclick: async () => {
            try {
                await startEnrichment();
                replaceChildren(message, el('p', {class: 'ok-box'}, 'Odczyt uruchomiony.'));
                await refreshStatus();
            } catch (error) {
                replaceChildren(message, errorBox(error));
            }
        }}, 'Odczytaj teraz')),
        message);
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
        el('td', {title: 'Z wyszukiwania całej Warszawy, wynik pokazuje inną dzielnicę: strona oferty nie jest czytana'}, run?.elsewhere ?? ''),
        el('td', {}, run?.requests ?? ''),
        el('td', {}, el('button', {type: 'button', class: 'secondary', disabled: running, onclick: () => start(source.id)}, 'Tylko ten')));
}
