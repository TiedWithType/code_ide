// Test of the Git extension against the git program. bun git.test.mjs [git.js]
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import zlib from 'node:zlib';
import {execFileSync, spawnSync} from 'node:child_process';

const SCRIPT = path.resolve(process.argv[2] ?? path.join(import.meta.dirname, '../../extensions/tools/git/tools/git.js'));
const work = fs.mkdtempSync(path.join(os.tmpdir(), 'code-ide-git-')), D = path.join(work, 'repo');
let failed = 0, count = 0;
const env = {...process.env, GIT_CONFIG_GLOBAL: '/dev/null', GIT_CONFIG_SYSTEM: '/dev/null', GIT_AUTHOR_NAME: 'a', GIT_AUTHOR_EMAIL: 'a@example.com', GIT_COMMITTER_NAME: 'a', GIT_COMMITTER_EMAIL: 'a@example.com'};
const git = (...a) => execFileSync('git', a, {cwd: D, env, stdio: ['ignore', 'pipe', 'ignore'], maxBuffer: 1 << 26});
const put = (n, t) => { fs.mkdirSync(path.dirname(path.join(D, n)), {recursive: true}); fs.writeFileSync(path.join(D, n), t); };
const ask = o => { const r = spawnSync(process.execPath, [SCRIPT], {input: JSON.stringify(o), encoding: 'utf8', maxBuffer: 1 << 26}); return r.status === 0 ? JSON.parse(r.stdout) : {crash: r.stderr}; };
const eq = (name, a, b) => { count++; if (JSON.stringify(a) !== JSON.stringify(b)) { failed++; console.log(`FAIL ${name}\n  expected ${JSON.stringify(b)}\n  got      ${JSON.stringify(a)}`); } };

/** The same answer as `git status`, compared with the last commit instead of the index. */
function status(name) {
    const want = new Map();
    for (const l of git('status', '--porcelain', '-uall', '--no-renames', '-z').toString().split('\0').filter(Boolean)) {
        const p = l.slice(3), here = fs.lstatSync(path.join(D, p), {throwIfNoEntry: false}), old = spawnSync('git', ['cat-file', '-e', 'HEAD:' + p], {cwd: D, env}).status === 0;
        if (!here && !old) continue;
        want.set(p, !here ? 'deleted' : old ? 'changed' : 'new');
    }
    const r = ask({command: 'status', root: D});
    eq(name, r.files ?? r, [...want].map(([path, state]) => ({path, state})).sort((a, b) => a.path < b.path ? -1 : 1));
    return r;
}
const base = n => { const r = ask({command: 'file', path: path.join(D, n)}); return r.base == null ? r : Buffer.from(r.base, 'base64').toString(); };

try {
    fs.mkdirSync(D);
    eq('no repository', ask({command: 'status', root: D}), {error: 'git_none'});
    git('init', '-q', '-b', 'main');
    put('a.txt', 'one\n');
    eq('before the first commit', [status('unborn').branch, base('a.txt')], ['main', {base: null}]);
    const long = Array.from({length: 3000}, (_, i) => `line ${i} ${i * 7919 % 1000}`).join('\n');
    put('.gitignore', '*.log\n!keep.log\n/build/\nout/\ndoc/**/x.md\n# note\n\\#a\n[ab]?.tmp\nsp\\ ace\ntrail.txt   \n');
    put('src/.gitignore', '/only.txt\nsub/no.txt\n'); put('src/long.js', long); put('src/ąę ż.txt', 'ż\n'); put('build/tracked.txt', 't\n'); put('del.txt', 'x'); put('crlf.txt', 'a\r\nb\r\n'); put('bin', Buffer.from([0, 1, 2, 255]));
    put('empty', ''); put('src/deep/er/f.txt', 'f'); fs.symlinkSync('a.txt', path.join(D, 'link'));
    git('add', '-A'); git('add', '-f', 'build/tracked.txt'); git('commit', '-qm', '1');
    status('clean');
    for (let i = 0; i < 6; i++) { put('src/long.js', long.replace('line ' + i * 400 + ' ', 'changed ')); git('commit', '-qam', 'c' + i); }
    const change = () => {
        put('a.txt', 'two\n'); put('src/long.js', long + '\nend'); fs.rmSync(path.join(D, 'del.txt')); put('build/new.txt', 'ignored'); put('build/tracked.txt', 'T\n');
        for (const n of ['x.log', 'keep.log', 'src/only.txt', 'only.txt', 'src/sub/no.txt', 'sub/no.txt', 'z/out/f', 'z/out2/f', 'doc/x.md', 'doc/a/b/x.md', 'doc/a/y.md', '#a', 'a1.tmp', 'c1.tmp', 'sp ace', 'trail.txt', 'staged.txt', 'nowy ł.txt']) put(n, n);
        git('add', 'staged.txt'); fs.rmSync(path.join(D, 'link')); fs.symlinkSync('empty', path.join(D, 'link'));
    };
    change();
    status('loose objects');
    eq('file from the last commit', [base('a.txt'), base('src/ąę ż.txt'), base('empty'), base('new'), base('link'), base('src'), base('x.log/y')], ['one\n', 'ż\n', '', {base: null}, {base: null}, {base: null}, {base: null}]);
    git('repack', '-adfq', '--depth=50', '--window=50'); git('pack-refs', '--all');
    eq('packed objects', [status('packed').branch, base('src/long.js') === git('show', 'HEAD:src/long.js').toString()], ['main', true]);
    git('update-index', '--index-version', '4'); status('index 4');
    git('-c', 'core.splitIndex=true', 'update-index', '--split-index'); status('split index'); git('update-index', '--no-split-index');
    fs.rmSync(path.join(D, '.git/index')); eq('without index', ask({command: 'status', root: path.join(D, 'src')}).files.filter(f => f.path === 'src/deep/er/f.txt'), []);
    git('reset', '-q');
    put('crlf.txt', 'a\nb\n'); git('commit', '-qam', 'lf'); put('crlf.txt', 'a\r\nb\r\n'); git('config', 'core.autocrlf', 'true'); git('add', 'crlf.txt'); status('autocrlf');
    git('checkout', '-q', '--detach'); eq('detached', ask({command: 'status', root: D}).branch, git('rev-parse', 'HEAD').toString().slice(0, 7));
    git('worktree', 'add', '-q', '-b', 'side/x', path.join(work, 'tree'));
    eq('worktree', [ask({command: 'status', root: path.join(work, 'tree')})].map(r => [r.branch, r.files]), [['side/x', []]]);
    put('many/.keep', ''); for (let i = 0; i < 1100; i++) put('many/' + i, ''); eq('limit', [ask({command: 'status', root: D})].map(r => [r.files.length, r.more]), [[1000, true]]); fs.rmSync(path.join(D, 'many'), {recursive: true});
    const before = git('rev-parse', 'HEAD').toString() + fs.statSync(path.join(D, '.git/index')).mtimeMs; ask({command: 'status', root: D});
    eq('nothing written', git('rev-parse', 'HEAD').toString() + fs.statSync(path.join(D, '.git/index')).mtimeMs, before);
    // hostile repositories
    const raw = (type, data) => execFileSync('git', ['hash-object', '-t', type, '-w', '--stdin', '--literally'], {cwd: D, env, input: data}).toString().trim();
    const treeOf = (...es) => raw('tree', Buffer.concat(es.map(([mode, name, sha]) => Buffer.concat([Buffer.from(`${mode} ${name}\0`), Buffer.from(sha, 'hex')]))));
    const head = git('rev-parse', 'HEAD').toString().trim(), commit = t => git('update-ref', 'HEAD', git('commit-tree', '-m', 'x', t).toString().trim());
    fs.writeFileSync(path.join(work, 'secret'), 's'); fs.mkdirSync(path.join(work, 'private')); fs.writeFileSync(path.join(work, 'private/f.txt'), 's');
    const blob = raw('blob', 'x'), index = path.join(D, '.git/index');
    put('aa/bb/cc', 'x'); git('add', 'aa/bb/cc'); fs.writeFileSync(index, Buffer.from(fs.readFileSync(index).toString('latin1').replace('aa/bb/cc', '..///..s').replace('..///..s', '../secre'), 'latin1'));
    fs.copyFileSync(path.join(work, 'secret'), path.join(work, 'secre'));
    eq('index: outside', ask({command: 'status', root: D}).files.filter(f => f.path.includes('..')), []);
    fs.rmSync(index); fs.rmSync(path.join(D, 'aa'), {recursive: true});
    commit(treeOf(['40000', '..', treeOf(['100644', 'secret', blob])], ['100644', '../secret', blob], ['40000', 'l', treeOf(['100644', 'f.txt', blob])]));
    fs.symlinkSync(path.join(work, 'private'), path.join(D, 'l'));
    eq('tree: outside and through a link', ask({command: 'status', root: D}).files.filter(f => /secret|f\.txt$/.test(f.path) && f.state !== 'new'), [{path: 'l/f.txt', state: 'deleted'}]);
    let bomb = treeOf(['100644', 'f', blob]); for (let i = 0; i < 12; i++) bomb = treeOf(...'abcdefghij'.split('').map(n => ['40000', n, bomb]));
    commit(bomb); eq('tree bomb', ask({command: 'status', root: D}), {error: 'git_large'});
    git('update-ref', 'HEAD', head);
    fs.writeFileSync(path.join(D, '.git/objects/info/alternates'), (path.join(D, '.git/objects') + '\n').repeat(500)); eq('alternates loop', ask({command: 'status', root: D}).branch, head.slice(0, 7));
    // a pack whose only object is a delta of itself
    const sha = Buffer.from('ab'.repeat(20), 'hex'), idx = Buffer.alloc(8 + 1024 + 20 + 4 + 4 + 40), pack = Buffer.concat([Buffer.from('PACK'), Buffer.from([0, 0, 0, 2, 0, 0, 0, 1]), Buffer.from([0x61, 0x00]), zlib.deflateSync(Buffer.from([1]))]);
    idx.writeUInt32BE(0xff744f63, 0); idx.writeUInt32BE(2, 4); for (let i = 0xab; i < 256; i++) idx.writeUInt32BE(1, 8 + i * 4); sha.copy(idx, 1032); idx.writeUInt32BE(12, 1056);
    fs.writeFileSync(path.join(D, '.git/objects/pack/pack-x.idx'), idx); fs.writeFileSync(path.join(D, '.git/objects/pack/pack-x.pack'), pack); fs.writeFileSync(path.join(D, '.git/HEAD'), sha.toString('hex'));
    eq('delta of itself', ask({command: 'status', root: D}), {error: 'git_format'});
    fs.writeFileSync(path.join(D, '.git/HEAD'), head);
    git('config', 'extensions.objectformat', 'sha256'); eq('other format', ask({command: 'status', root: D}), {error: 'git_format'});
} finally { fs.rmSync(work, {recursive: true, force: true}); }
console.log(failed ? `FAIL ${failed} of ${count}` : `OK (${count})`);
process.exit(failed ? 1 : 0);
