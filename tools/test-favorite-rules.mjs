// Run against an isolated Firestore emulator using this repository's firestore.rules.
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';

const host = process.env.FIRESTORE_EMULATOR_HOST;
assert.match(host ?? '', /^(localhost|127\.0\.0\.1):\d+$/);
const database = 'projects/demo-stocktrace/databases/(default)';
const api = `http://${host}/v1/${database}/documents`;
const suffix = randomUUID();
const uidA = 'a-' + suffix;
const uidB = 'b-' + suffix;
const path = uid => `users/${uid}/favorites/005930`;

function emulatorToken(uid) {
    const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
    const now = Math.floor(Date.now() / 1000);
    return encode({ alg: 'none', typ: 'JWT' }) + '.' + encode({
        sub: uid, user_id: uid, aud: 'demo-stocktrace', iat: now, exp: now + 3600,
        iss: 'https://securetoken.google.com/demo-stocktrace',
        firebase: { sign_in_provider: 'google.com', identities: {} }
    }) + '.';
}

async function check(method, url, token, status, body) {
    const headers = { 'Content-Type': 'application/json' };
    if (token) headers.Authorization = 'Bearer ' + token;
    const response = await fetch(url, { method, headers, body: JSON.stringify(body) });
    const result = await response.json();
    assert.equal(response.status, status, JSON.stringify(result));
    return result;
}

function register(uid, code, fieldCode = code) {
    return { writes: [{
        update: { name: `${database}/documents/users/${uid}/favorites/${code}`,
            fields: { stockCode: { stringValue: fieldCode } } },
        updateTransforms: [{ fieldPath: 'createdAt', setToServerValue: 'REQUEST_TIME' }]
    }] };
}

const a = emulatorToken(uidA);
const b = emulatorToken(uidB);
const catalog = { listings: [{ stockCode: '005930', stockName: '삼성전자', companyName: '삼성전자', isin: 'KR7005930003' }] };
for (const { stockCode, stockName } of catalog.listings) {
    assert.match(stockCode, /^[0-9A-Z]{6}$/);
    await check('PATCH', api + '/stocks/' + stockCode, 'owner', 200,
        { fields: { stockName: { stringValue: stockName } } });
}
await check('POST', api + ':commit', a, 403, register(uidA, '000000'));
await check('POST', api + ':commit', a, 403, register(uidA, '005930', '000660'));
await check('POST', api + ':commit', a, 200, register(uidA, '005930'));
await check('POST', api + ':commit', b, 200, register(uidB, '005930'));
const first = await check('GET', api + '/' + path(uidA), a, 200);
await check('POST', api + ':commit', a, 403, register(uidA, '005930'));
assert.deepEqual((await check('GET', api + '/' + path(uidA), a, 200)).fields, first.fields);
await check('GET', api + '/' + path(uidA), null, 403);
await check('GET', api + '/' + path(uidA), b, 403);
await check('DELETE', api + '/' + path(uidA), b, 403);
await check('DELETE', api + '/' + path(uidA), a, 200);
await check('GET', api + '/' + path(uidA), a, 404);
await check('GET', api + '/' + path(uidB), b, 200);
await check('DELETE', api + '/' + path(uidB), b, 200);
// A delisted code disappears from the next completed listing fixture.
await check('PATCH', api + '/stocks/090909', 'owner', 200, { fields: {} });
await check('POST', api + ':commit', a, 200, register(uidA, '090909'));
await check('DELETE', api + '/stocks/090909', 'owner', 200);
await check('POST', api + ':commit', b, 403, register(uidB, '090909'));
await check('DELETE', api + '/users/' + uidA + '/favorites/090909', a, 200);
console.log('Firestore emulator: owner access, isolated accounts, immutable timestamp and invalid writes passed.');
