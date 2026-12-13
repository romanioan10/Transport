import assert from 'node:assert/strict';
import { resolveGateway } from '../frontend/dev-gateway.mjs';

assert.equal(resolveGateway('').origin, 'http://127.0.0.1:8080');
assert.equal(resolveGateway('http://localhost:5190').origin, 'http://localhost:5190');
console.log('PASS: default and explicit gateway targets');
