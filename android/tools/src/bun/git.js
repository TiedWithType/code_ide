// Changes since the last commit of a Git repository. Reads .git itself, so no git program is needed, nothing is written and no hook or setting of the repository runs.
// The repository may be hostile: names stay inside it, and sizes, numbers and depths have limits.
// stdin: {command: "status", root} | {command: "file", path}
// stdout: {top, branch, files: [{path, state: "new" | "changed" | "deleted"}], more} | {base: base64 of the file in the last commit or null} | {error: "git_none" | "git_format" | "git_large"}
const fs = require('node:fs'), path = require('node:path'), zlib = require('node:zlib'), crypto = require('node:crypto');
const MAX_FILES = 1000, MAX_WALK = 50000, MAX_TEXT = 2 << 20, MAX_OBJECT = 64 << 20, MAX_READ = 32 << 20, MAX_DEPTH = 100;
const MAX_META = 128 << 20, MAX_CHAIN = 256 << 20, MAX_TRACKED = 300000, MAX_STORES = 20, MAX_NAME = 4096;
class Refused extends Error {}

const q = JSON.parse(fs.readFileSync(0, 'utf8'));
const read = (f, max = MAX_META) => {
    try { const s = fs.statSync(f); if (!s.isFile()) return null; if (s.size > max) throw new Refused('git_large'); return fs.readFileSync(f); }
    catch (e) { if (e instanceof Refused) throw e; return null; }
};
const plain = name => name !== '' && name !== '.' && name !== '..' && name.toLowerCase() !== '.git' && !name.includes('/');
const line = f => read(f)?.toString().trim();
const stat = f => { try { return fs.lstatSync(f); } catch { return null; } };

let top = q.command === 'file' ? path.dirname(q.path) : q.root;
while (!stat(path.join(top, '.git'))) { const up = path.dirname(top); if (up === top) { top = null; break; } top = up; }

let dir, common;
const packs = [], stores = [];

function open() {
    dir = path.join(top, '.git');
    if (stat(dir).isFile()) dir = path.resolve(top, line(dir)?.match(/^gitdir: (.+)$/)?.[1] ?? '');   // worktree, submodule
    const c = line(path.join(dir, 'commondir'));
    common = c ? path.resolve(dir, c) : dir;
    const config = line(path.join(common, 'config')) ?? '';
    if (!stat(path.join(dir, 'HEAD'))) throw new Refused('git_none');
    if (/^\s*(objectformat\s*=\s*(?!sha1)|refstorage\s*=\s*(?!files))/im.test(config)) throw new Refused('git_format');
    const store = (d, depth) => {
        if (stores.includes(d) || stores.length >= MAX_STORES) return;
        stores.push(d);
        for (const n of fs.existsSync(path.join(d, 'pack')) ? fs.readdirSync(path.join(d, 'pack')) : []) if (n.endsWith('.idx')) packs.push({file: path.join(d, 'pack', n)});
        if (depth < 5) for (const l of (line(path.join(d, 'info/alternates')) ?? '').split('\n')) if (l && l[0] !== '#') store(path.resolve(d, l), depth + 1);
    };
    store(path.join(common, 'objects'), 0);
}

function ref(name, depth = 0) {
    const v = line(path.join(dir, name)) ?? line(path.join(common, name)) ??
        line(path.join(common, 'packed-refs'))?.split('\n').find(l => l.endsWith(' ' + name) && l[0] !== '#')?.slice(0, 40);
    return v?.startsWith('ref: ') ? depth < 5 ? ref(v.slice(5), depth + 1) : null : v || null;
}

// --- objects -----------------------------------------------------------------------------------------------------

/** Offset of [sha] in the pack, or -1. */
function find(p, sha) {
    if (!p.idx) {
        p.idx = read(p.file);
        if (!p.idx || p.idx.readUInt32BE(0) !== 0xff744f63 || p.idx.readUInt32BE(4) !== 2) throw new Refused('git_format');
        p.count = p.idx.readUInt32BE(8 + 255 * 4);
    }
    const b = p.idx, names = 8 + 1024;
    let lo = sha[0] ? b.readUInt32BE(8 + (sha[0] - 1) * 4) : 0, hi = b.readUInt32BE(8 + sha[0] * 4);
    while (lo < hi) {
        const m = (lo + hi) >> 1, c = sha.compare(b, names + m * 20, names + m * 20 + 20);
        if (c === 0) {
            const at = b.readUInt32BE(names + p.count * 24 + m * 4);
            return at < 0x80000000 ? at : Number(b.readBigUInt64BE(names + p.count * 28 + (at - 0x80000000) * 8));
        }
        if (c < 0) hi = m; else lo = m + 1;
    }
    return -1;
}

let spent = 0;   // bytes unpacked for one object, with everything it is a delta of
function spend(size, depth) {
    if (depth === 0) spent = 0;
    if (size > MAX_OBJECT || (spent += size) > MAX_CHAIN) throw new Refused('git_large');
}

function packed(p, at, depth = 0) {
    if (depth > 5000) throw new Refused('git_format');
    p.fd ??= fs.openSync(p.file.replace(/idx$/, 'pack'));
    const bytes = (from, n) => { const b = Buffer.alloc(n); return b.subarray(0, fs.readSync(p.fd, b, 0, n, from)); };
    const h = bytes(at, 64);
    let i = 0, c = h[i++], size = c & 15, shift = 4;
    const type = (c >> 4) & 7;
    while (c & 128) { c = h[i++]; size += (c & 127) * 2 ** shift; shift += 7; }
    spend(size, depth);
    let base;
    if (type === 6) {
        c = h[i++]; let back = c & 127;
        while (c & 128) { c = h[i++]; back = (back + 1) * 128 + (c & 127); }
        if (back <= 0 || back >= at) throw new Refused('git_format');
        base = () => packed(p, at - back, depth + 1);
    } else if (type === 7) { const sha = h.subarray(i, i += 20); base = () => object(sha.toString('hex'), depth + 1); }
    const data = zlib.inflateSync(bytes(at + i, size + (size >> 8) + 1024), {maxOutputLength: Math.max(size, 1)});
    return base ? delta(base(), data) : {type: ['', 'commit', 'tree', 'blob', 'tag'][type], data};
}

function delta({type, data: from}, d) {
    let i = 0;
    const number = () => { let n = 0, s = 0, c; do { c = d[i++]; n += (c & 127) * 2 ** s; s += 7; } while (c & 128); return n; };
    number();
    const size = number();
    spend(size);
    const out = Buffer.alloc(size);
    let to = 0;
    while (i < d.length) {
        const c = d[i++];
        if (c & 128) {
            let at = 0, n = 0;
            for (let b = 0; b < 4; b++) if (c & (1 << b)) at += d[i++] * 2 ** (8 * b);
            for (let b = 0; b < 3; b++) if (c & (16 << b)) n += d[i++] * 2 ** (8 * b);
            n ||= 0x10000;
            from.copy(out, to, at, at + n); to += n;
        } else { d.copy(out, to, i, i + c); i += c; to += c; }
    }
    return {type, data: out};
}

function object(sha, depth = 0) {
    for (const s of stores) {
        const raw = read(path.join(s, sha.slice(0, 2), sha.slice(2)));
        if (!raw) continue;
        const all = zlib.inflateSync(raw, {maxOutputLength: MAX_OBJECT}), end = all.indexOf(0);
        return {type: all.toString('latin1', 0, end).split(' ')[0], data: all.subarray(end + 1)};
    }
    const b = Buffer.from(sha, 'hex');
    for (const p of packs) { const at = find(p, b); if (at >= 0) return packed(p, at, depth); }
    throw new Refused('git_format');   // damaged, or a partial clone that has not downloaded it
}

function* entries(sha) {
    const {data} = object(sha);
    for (let i = 0; i < data.length;) {
        const space = data.indexOf(32, i), end = data.indexOf(0, space);
        if (space < 0 || end < 0) throw new Refused('git_format');
        const name = data.toString('utf8', space + 1, end);
        if (plain(name)) yield {mode: data.toString('latin1', i, space), name, sha: data.toString('hex', end + 1, end + 21)};
        i = end + 21;
    }
}

/** Tree of the last commit; null before the first one. */
function tree() {
    const head = ref('HEAD');
    return head && object(head).data.toString('latin1').match(/^tree ([0-9a-f]{40})/)[1];
}

function committed() {
    const all = new Map(), root = tree();
    let count = 0;
    const go = (sha, at, depth) => { for (const e of entries(sha)) if (++count > MAX_TRACKED) throw new Refused('git_large'); else if (e.mode !== '40000') all.set(at + e.name, e); else if (depth < MAX_DEPTH) go(e.sha, at + e.name + '/', depth + 1); };
    if (root) go(root, '', 0);
    return all;
}

// --- index -------------------------------------------------------------------------------------------------------

/** What Git remembers about files, so unchanged ones need no reading: path → {sha, size, time, skip}. */
function index() {
    const file = path.join(dir, 'index'), b = read(file), all = new Map();
    if (!b || b.toString('latin1', 0, 4) !== 'DIRC') return all;
    const version = b.readUInt32BE(4), written = Math.floor(stat(file).mtimeMs / 1000);
    let i = 12, name = Buffer.alloc(0);
    for (let n = b.readUInt32BE(8); n > 0; n--) {
        const from = i, flags = b.readUInt16BE(i + 60), more = version > 2 && flags & 0x4000;
        const e = {time: b.readUInt32BE(i + 8), size: b.readUInt32BE(i + 36), sha: b.toString('hex', i + 40, i + 60), skip: !!(more && b.readUInt16BE(i + 62) & 0x4000)};
        i += more ? 64 : 62;
        if (version === 4) {
            let c = b[i++], cut = c & 127;
            while (c & 128) { c = b[i++]; cut = (cut + 1) * 128 + (c & 127); }
            const end = b.indexOf(0, i);
            name = Buffer.concat([name.subarray(0, name.length - cut), b.subarray(i, end)]); i = end < 0 ? b.length : end + 1;
        } else { const end = b.indexOf(0, i); name = b.subarray(i, end); i = from + ((end - from + 8) & ~7); }
        if (e.time >= written) e.time = -1;   // written in the same second: may have changed since
        if (i > b.length || name.length > MAX_NAME) throw new Refused('git_format');
        const s = name.toString();
        if (s.split('/').every(plain)) all.set(s, e);
    }
    return all;
}

const hash = data => crypto.createHash('sha1').update(`blob ${data.length}\0`).update(data).digest('hex');

function same(file, st, e, known) {
    if (known && known.sha === e.sha && known.size === st.size % 2 ** 32 && known.time === Math.floor(st.mtimeMs / 1000)) return true;
    if (st.isSymbolicLink()) return hash(Buffer.from(fs.readlinkSync(file))) === e.sha;
    if (!st.isFile() || st.size > MAX_READ) return false;
    const data = read(file);
    if (!data) return true;   // unreadable: nothing to say about it
    if (hash(data) === e.sha) return true;
    return data.includes('\r\n') && !data.includes(0) && hash(Buffer.from(data.toString('latin1').replaceAll('\r\n', '\n'), 'latin1')) === e.sha;   // core.autocrlf
}

// --- .gitignore --------------------------------------------------------------------------------------------------

function rules(file, base) {
    return (read(file, MAX_TEXT)?.toString() ?? '').split(/\r?\n/).flatMap(l => {
        l = l.replace(/^\uFEFF/, '').replace(/(?<!\\) +$/, '');
        if (!l || l[0] === '#') return [];
        const no = l[0] === '!';
        if (no) l = l.slice(1);
        const folder = l.endsWith('/');
        if (folder) l = l.slice(0, -1);
        const fixed = l.includes('/');
        l = l.replace(/^\//, '');
        let r = '';
        for (let i = 0; i < l.length; i++) {
            const c = l[i];
            if (c === '*' && l[i + 1] === '*' && (i === 0 || l[i - 1] === '/') && (l[i + 2] === '/' || i + 2 === l.length)) {
                if (l[i + 2] === '/') { r += '(?:.*/)?'; i += 2; } else { r += '.+'; i++; }
            } else if (c === '*') { r += '[^/]*'; while (l[i + 1] === '*') i++; }
            else if (c === '?') r += '[^/]';
            else if (c === '[' && l.indexOf(']', i + 2) > 0) { const end = l.indexOf(']', i + 2); r += '(?!/)[' + l.slice(i + 1, end).replace(/^!/, '^').replace(/\\?([[\\])/g, '\\$1') + ']'; i = end; }
            else r += (c === '\\' && i + 1 < l.length ? l[++i] : c).replace(/[\\^$.*+?()[\]{}|/]/g, '\\$&');
        }
        try { return [{no, folder, base, test: new RegExp('^' + (fixed ? '' : '(?:.*/)?') + r + '$')}]; } catch { return []; }
    });
}

function ignored(list, name, folder) {
    for (let i = list.length - 1; i >= 0; i--) { const r = list[i]; if ((folder || !r.folder) && r.test.test(name.slice(r.base.length))) return !r.no; }
    return false;
}

// --- commands ----------------------------------------------------------------------------------------------------

function status() {
    const head = committed(), known = index(), files = [];
    let walked = 0, more = false;
    // a folder replaced by a link: its files are gone, what the link shows is not in the repository
    const inside = new Map([['.', true]]);
    const real = d => { let r = inside.get(d); if (r === undefined) inside.set(d, r = real(path.dirname(d)) && !!stat(path.join(top, d))?.isDirectory()); return r; };
    const here = name => real(path.dirname(name)) ? stat(path.join(top, name)) : null;
    const add = (name, state) => { if (files.length < MAX_FILES) files.push({path: name, state}); else more = true; };
    for (const [name, e] of head) {
        const file = path.join(top, name), st = here(name);
        if (e.mode === '160000') continue;   // submodule
        if (!st || st.isDirectory()) { if (!known.get(name)?.skip) add(name, 'deleted'); }
        else if (!same(file, st, e, known.get(name))) add(name, 'changed');
    }
    const go = (at, list, depth) => {
        let all;
        try { all = fs.readdirSync(path.join(top, at), {withFileTypes: true}); } catch { return; }
        if (all.some(e => e.name === '.gitignore')) list = [...list, ...rules(path.join(top, at, '.gitignore'), at)];
        for (const e of all) {
            const name = at + e.name;
            if (e.name === '.git' || head.has(name)) continue;
            if (++walked > MAX_WALK) { more = true; return; }
            const folder = e.isDirectory();
            if (ignored(list, name, folder)) continue;
            if (!folder) { if (!known.has(name)) add(name, 'new'); }
            else if (depth < MAX_DEPTH && !stat(path.join(top, name, '.git'))) go(name + '/', list, depth + 1);
        }
    };
    go('', rules(path.join(common, 'info/exclude'), ''), 0);
    for (const name of known.keys()) if (!head.has(name) && here(name)?.isDirectory() === false) add(name, 'new');   // added, not committed yet
    const at = line(path.join(dir, 'HEAD'));
    return {top, branch: at.startsWith('ref: ') ? at.slice(5).replace(/^refs\/heads\//, '') : at.slice(0, 7), files: files.sort((a, b) => a.path < b.path ? -1 : 1), more};
}

function file() {
    let sha = tree(), left = path.relative(top, q.path).split(path.sep);
    while (sha && left.length) {
        const e = entries(sha).find(e => e.name === left[0]);
        left = left.slice(1);
        sha = e && (left.length ? e.mode === '40000' : e.mode.startsWith('100')) ? e.sha : null;
    }
    const data = sha && object(sha).data;
    if (data?.length > MAX_TEXT) throw new Refused('git_large');
    return {base: data?.toString('base64') ?? null};
}

let answer;
try {
    if (!top) throw new Refused('git_none');
    open();
    answer = q.command === 'file' ? file() : status();
} catch (e) { if (!(e instanceof Refused)) throw e; answer = {error: e.message}; }
process.stdout.write(JSON.stringify(answer));
