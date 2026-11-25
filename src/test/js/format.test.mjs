import {test} from 'node:test';
import assert from 'node:assert/strict';
import {factChips, hiddenParameter, hiddenValues, formatAge, formatArea, formatLocation, formatPrice, formatRate, markdownBlocks} from '../../main/resources/public/js/format.js';

test('prices and areas in Polish notation', () => {
    // Polish notation groups thousands only from five digits
    assert.equal(formatPrice(4950), '4950 zł');
    assert.equal(formatPrice(12000).replace(/\s/g, ' '), '12 000 zł');
    assert.equal(formatPrice(null), 'cena?');
    assert.equal(formatArea(41.25), '41,25 m²');
    assert.equal(formatRate(null), '');
});

test('age is relative for two weeks', () => {
    const now = new Date(2026, 10, 15, 12, 0);
    assert.equal(formatAge(new Date(2026, 10, 15, 8, 0).toISOString(), now), 'dziś');
    assert.equal(formatAge(new Date(2026, 10, 14, 23, 0).toISOString(), now), 'wczoraj');
    assert.equal(formatAge(new Date(2026, 10, 10).toISOString(), now), '5 dni temu');
    assert.equal(formatAge(new Date(2026, 9, 1).toISOString(), now), '01.10.2026');
});

test('location label from the most to the least precise', () => {
    assert.equal(formatLocation({district: 'Mokotów', quarter: 'Stegny', street: 'Bonifraterska', districts: ['Mokotów']}),
        'Mokotów › Stegny · ul. Bonifraterska');
    assert.equal(formatLocation({district: null, quarter: null, street: 'Puławska', districts: ['Mokotów', 'Ursynów']}),
        'Mokotów/Ursynów · ul. Puławska');
    assert.equal(formatLocation({district: 'Ursynów', quarter: null, street: null, districts: ['Ursynów']}), 'Ursynów');
    assert.equal(formatLocation({districts: []}), '');
    assert.equal(formatLocation(null), '');
});

test('fact chips show only what is known', () => {
    const chips = factChips({floor: 'GROUND', use: 'BEAUTY', useText: null, water: true, shopWindow: false, residential: true, toilet: null});
    assert.deepEqual(chips.map(chip => chip.text), ['parter', 'fryzjer/kosmetyka', 'bez witryny', 'woda',
        'budynek mieszkalny']);
    assert.equal(chips.find(chip => chip.text === 'budynek mieszkalny').positive, false);
    assert.deepEqual(factChips(null), []);
});

test('markdown description becomes paragraphs and lists with bold spans', () => {
    const blocks = markdownBlocks('**Lokal** na parterze.\nWitryna.\n\n* WC\n* woda\n\nKoniec');
    assert.equal(blocks.length, 3);
    assert.deepEqual(blocks[0], {type: 'p', lines: [[{text: 'Lokal', bold: true}, {text: ' na parterze.', bold: false}],
        [{text: 'Witryna.', bold: false}]]});
    assert.deepEqual(blocks[1].items.map(item => item[0].text), ['WC', 'woda']);
    assert.equal(blocks[2].type, 'p');
});

test('hidden values round-trip through the query', () => {
    const hidden = hiddenValues('use:office, water:unknown,junk');
    assert.deepEqual([...hidden], ['use:office', 'water:unknown']);
    hidden.delete('use:office');
    assert.equal(hiddenParameter(hidden), 'water:unknown');
});

test('grooming facts as labels', () => {
    const texts = factChips({heating: 'ELECTRIC', flooring: ['TILES', 'CARPET'], bathPoint: true, animals: 'BANNED'})
        .map(chip => `${chip.text}${chip.positive === true ? '+' : chip.positive === false ? '-' : ''}`);
    assert.deepEqual(texts, ['ogrzewanie elektryczne', 'płytki+', 'wykładzina', 'prysznic/odpływ+', 'zakaz zwierząt-']);
});
