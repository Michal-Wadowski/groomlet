import {test} from 'node:test';
import assert from 'node:assert/strict';
import {formatAge, formatArea, formatPrice, formatRate} from '../../main/resources/public/js/format.js';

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
