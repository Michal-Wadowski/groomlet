// Small DOM helpers. Text is always set as text, never as HTML, so data from the portals cannot inject markup.

export function el(tag, attributes = {}, ...children) {
    const element = document.createElement(tag);
    for (const [name, value] of Object.entries(attributes)) {
        if (value === undefined || value === null || value === false) {
            continue;
        }
        if (name.startsWith('on') && typeof value === 'function') {
            element.addEventListener(name.slice(2).toLowerCase(), value);
        } else if (name === 'class') {
            element.className = value;
        } else if (name === 'value') {
            element.value = value;
        } else {
            element.setAttribute(name, value === true ? '' : value);
        }
    }
    append(element, children);
    return element;
}

// Children may be nested arrays (e.g. pairs of elements built by map), so they are flattened fully
function append(parent, children) {
    for (const child of children.flat(Infinity)) {
        if (child === undefined || child === null || child === false) {
            continue;
        }
        parent.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
}

export function replaceChildren(parent, ...children) {
    parent.replaceChildren();
    append(parent, children);
}

export function empty(message = 'Brak danych') {
    return el('p', {class: 'empty'}, message);
}

export function errorBox(error) {
    return el('p', {class: 'error-box'}, `Błąd: ${error.message ?? error}`);
}

/** Label/value list; empty values are skipped. */
export function details(rows) {
    return el('dl', {class: 'details'}, rows
        .filter(([, value]) => value !== undefined && value !== null && value !== '')
        .map(([label, value]) => [el('dt', {}, label), el('dd', {}, value)]));
}

/** Morizon's thumbnail proxy answers a deleted photo with this placeholder (a redirect, so no load error). */
const MORIZON_HOST = 'staticmorizon.com.pl';
const MORIZON_PLACEHOLDER = {width: 847, height: 518};

/**
 * Load and error handlers of a place's photos: a photo that fails (or is Morizon's placeholder) shows the next spare
 * copy (the same photo from another portal), and is removed when none is left. The spares list is shared by the
 * photos of one place and used up.
 */
export function photoHandlers(spares, onReplaced = () => {}) {
    const failed = image => {
        if (spares.length) {
            image.src = spares.shift();
        } else {
            image.remove();
        }
        onReplaced(image);
    };
    return {
        onerror: event => failed(event.target),
        onload: event => {
            const image = event.target;
            if (image.src.includes(MORIZON_HOST) && image.naturalWidth === MORIZON_PLACEHOLDER.width
                && image.naturalHeight === MORIZON_PLACEHOLDER.height) {
                failed(image);
            }
        },
    };
}
