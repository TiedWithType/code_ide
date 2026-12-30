// Script of the page of tools/ToolHost.kt (host.html); WORKER = text of worker.ts, put in by build.mjs. Each tool of an extension runs in its own Web Worker: no DOM, no network – every request of
// this WebView is answered by the app. Messages through one port, JSON: {id, tool, files, method, request, limit, load, max} → {id, ok} or {id, error};
// {cancel: id} stops a job, {drop: tool} its worker.
import type {Tool} from './tool.ts';

declare const WORKER: string;

/** One request to a worker. */
export interface Job { id: number; scripts: string[]; method: keyof Tool; request: string }
/** A request of the app; `files` – scripts of the tool, `limit` and `load` in milliseconds, `max` – characters of the answer. */
interface Task extends Omit<Job, 'scripts'> { tool: string; files: string[]; limit: number; load: number; max: number; scripts?: string[]; timer?: Timer; running?: boolean }
interface Runner { worker: Worker | null; loaded: Set<string>; queue: Task[]; job: Task | null }
type Answer = {ok: string} | {error: string; message?: string};

(() => {
    const boot = URL.createObjectURL(new Blob([WORKER], {type: 'text/javascript'}));
    const tools = new Map<string, Runner>();
    let port: MessagePort | undefined;

    const say = (m: object) => port!.postMessage(JSON.stringify(m));
    const url = async (f: string) => {
        const r = await fetch(f);
        if (!r.ok) throw new Error('file ' + f);
        return URL.createObjectURL(new Blob([await r.arrayBuffer()], {type: 'text/javascript'}));
    };

    function kill(t: Runner) {
        t.worker?.terminate();
        t.worker = null;
        t.loaded = new Set();
    }

    function finish(t: Runner, job: Task, answer: Answer) {
        if (t.job !== job) return;
        clearTimeout(job.timer);
        for (const s of job.scripts ?? []) URL.revokeObjectURL(s);
        t.job = null;
        if ('ok' in answer && answer.ok.length > job.max) answer = {error: 'large'};
        say({id: job.id, ...answer});
        next(t);
    }

    async function next(t: Runner) {
        const job = t.job ? undefined : t.queue.shift();
        if (!job) return;
        t.job = job;
        const failed = (x: unknown): Answer => ({error: 'script', message: String((x as Error | null)?.message || x).slice(0, 300)});
        const limit = (ms: number) => {
            clearTimeout(job.timer);
            job.timer = setTimeout(() => { if (t.job === job) { kill(t); finish(t, job, {error: 'timeout'}); } }, ms);
        };
        limit(job.load);
        try {
            const missing = job.files.filter(f => !t.loaded.has(f));
            const scripts = job.scripts = await Promise.all(missing.map(url));
            if (t.job !== job) { scripts.forEach(s => URL.revokeObjectURL(s)); return; }
            const w = t.worker ??= new Worker(boot);
            w.onmessage = ({data}) => {
                if (t.worker !== w || t.job !== job || !data || data.id !== job.id) return;
                if (data.loaded === true) { missing.forEach(f => t.loaded.add(f)); if (!job.running) { job.running = true; limit(job.limit); } }
                else if (typeof data.ok === 'string') finish(t, job, {ok: data.ok});
                else { if (!job.running) kill(t); finish(t, job, failed(data.error)); }
            };
            w.onerror = e => { e.preventDefault(); if (t.worker === w && t.job === job) { kill(t); finish(t, job, failed(e)); } };
            w.postMessage({id: job.id, scripts, method: job.method, request: job.request});
        } catch (x) { kill(t); finish(t, job, failed(x)); }
    }

    function receive(m: Task | {drop: string} | {cancel: number}) {
        if ('drop' in m) { const t = tools.get(m.drop); if (t && !t.job) kill(t); return; }
        if ('cancel' in m) {
            for (const t of tools.values()) {
                t.queue = t.queue.filter(j => j.id !== m.cancel);
                if (t.job && t.job.id === m.cancel) { kill(t); finish(t, t.job, {error: 'cancelled'}); }
            }
            return;
        }
        let t = tools.get(m.tool);
        if (!t) tools.set(m.tool, t = {worker: null, loaded: new Set(), queue: [], job: null});
        t.queue.push(m);
        next(t);
    }

    addEventListener('message', e => {
        if (port || !e.ports.length) return;
        port = e.ports[0]!;
        port.onmessage = m => receive(JSON.parse(m.data));
    });
})();
