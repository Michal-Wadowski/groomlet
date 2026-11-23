// Access to the Groomlet API. URLs are relative, so the app also works behind a path prefix (nginx /groomlet/).

async function request(method, url, body) {
    const options = {method, headers: {Accept: 'application/json'}};
    if (body !== undefined) {
        options.headers['Content-Type'] = 'application/json';
        options.body = JSON.stringify(body);
    }
    const response = await fetch(url, options);
    const text = await response.text();
    const data = text ? JSON.parse(text) : {};
    if (!response.ok) {
        throw new Error(data.message ?? `${response.status} ${response.statusText}`);
    }
    return data;
}

export const fetchGroups = parameters => request('GET', `api/groups?${parameters}`);
export const fetchGroup = id => request('GET', `api/groups/${encodeURIComponent(id)}`);
export const setFavorite = (id, on) => request('POST', `api/groups/${encodeURIComponent(id)}/favorite`, {on});
export const setDismissed = (id, on) => request('POST', `api/groups/${encodeURIComponent(id)}/dismiss`, {on});
export const splitOffer = (id, offerId) => request('POST', `api/groups/${encodeURIComponent(id)}/split`, {offerId});
export const mergeGroups = (id, otherGroupId) => request('POST', `api/groups/${encodeURIComponent(id)}/merge`, {otherGroupId});
export const fetchStatus = () => request('GET', 'api/status');
export const startCrawl = source => request('POST', `api/crawl${source ? `?source=${encodeURIComponent(source)}` : ''}`);
export const regroup = () => request('POST', 'api/regroup');
export const startEnrichment = () => request('POST', 'api/enrich');
