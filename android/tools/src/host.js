// Script of the page of tools/ToolHost.kt (host.html); WORKER = text of worker.js, put in by build.mjs. Each tool of an extension runs in its own Web Worker: no DOM, no network – every request of
// this WebView is answered by the app. Messages through one port, JSON: {id, tool, files, method, request, limit, load, max} → {id, ok} or {id, error};
// {cancel: id} stops a job, {drop: tool} its worker.
'use strict';
(() => {
    const boot = URL.createObjectURL(new Blob([WORKER], {type: 'text/javascript'}));
    const tools = new Map();   // name → {worker, loaded: Set of files, queue, job}
    let port;

    const say = m => port.postMessage(JSON.stringify(m));
    const url = async f => {
        const r = await fetch(f);
        if (!r.ok) throw new Error('file ' + f);
        return URL.createObjectURL(new Blob([await r.arrayBuffer()], {type: 'text/javascript'}));
    };

    function kill(t) {
        if (t.worker) t.worker.terminate();
        t.worker = null;
        t.loaded = new Set();
    }

    function finish(t, job, answer) {
        if (t.job !== job) return;
        clearTimeout(job.timer);
        for (const s of job.scripts ?? []) URL.revokeObjectURL(s);
        t.job = null;
        if (typeof answer.ok === 'string' && answer.ok.length > job.max) answer = {error: 'large'};
        say({id: job.id, ...answer});
        next(t);
    }

    async function next(t) {
        if (t.job || !t.queue.length) return;
        const job = t.job = t.queue.shift();
        const limit = ms => {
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
                else { if (!job.running) kill(t); finish(t, job, {error: 'script', message: String(data.error).slice(0, 300)}); }
            };
            w.onerror = e => { e.preventDefault(); if (t.worker === w && t.job === job) { kill(t); finish(t, job, {error: 'script', message: String(e.message).slice(0, 300)}); } };
            w.postMessage({id: job.id, scripts, method: job.method, request: job.request});
        } catch (x) { kill(t); finish(t, job, {error: 'script', message: String(x && x.message || x).slice(0, 300)}); }
    }

    function receive(m) {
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
        port = e.ports[0];
        port.onmessage = m => receive(JSON.parse(m.data));
    });
})();
