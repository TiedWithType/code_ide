// Newest release directory android/X.Y.Z (default target of the build and of the tests).
const fs = require('node:fs');
const path = require('node:path');
const root = path.join(__dirname, '..');
const newest = fs.readdirSync(root).filter(d => /^\d+\.\d+\.\d+$/.test(d))
  .sort((x, y) => { const a = x.split('.').map(Number), b = y.split('.').map(Number); return a[0] - b[0] || a[1] - b[1] || a[2] - b[2]; }).pop();
exports.dir = newest && path.join(root, newest, 'patches/assets/emmet');
exports.bundle = () => process.argv[2] || path.join(exports.dir, 'emmet.js');
