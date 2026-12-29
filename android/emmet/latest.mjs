// The Emmet extension: default target of the build and of the tests.
import fs from 'node:fs';
import path from 'node:path';
export const dir = path.join(import.meta.dirname, '../../extensions/app/emmet/parts');
export const bundle = () => fs.readFileSync(process.argv[2] || path.join(dir, 'emmet.js'), 'utf8');
