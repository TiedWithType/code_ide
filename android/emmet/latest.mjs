// Newest release directory android/<version> (4, 4.1, 4.1.2): default target of the build and of the tests.
import fs from 'node:fs';
import path from 'node:path';
const root = path.join(import.meta.dirname, '..');
const number = v => v.split('.').reduce((n, part, i) => n + Number(part) * 1000 ** (2 - i), 0);
const newest = fs.readdirSync(root).filter(d => /^\d+(\.\d+){0,2}$/.test(d)).sort((a, b) => number(a) - number(b)).pop();
export const dir = newest && path.join(root, newest, 'patches/assets/emmet');
export const bundle = () => fs.readFileSync(process.argv[2] || path.join(dir, 'emmet.js'), 'utf8');
