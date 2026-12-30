// First script of every worker (WORKER in host.ts): runs the scripts of one tool and answers with JSON.
import type {Request} from './tool.ts';
import type {Job} from './host.ts';

(() => {
    const self = globalThis as unknown as Worker & {importScripts(url: string): void; tool?: Record<string, unknown>};
    const post: (m: object) => void = self.postMessage.bind(self), load = self.importScripts.bind(self), {parse, stringify} = JSON;
    self.addEventListener('message', async (e: MessageEvent<Job>) => {
        const {id, scripts, method, request} = e.data;
        let answer: object;
        try {
            for (const s of scripts) load(s);
            post({id, loaded: true});
            const f = self.tool && self.tool[method];
            if (typeof f !== 'function') throw new Error('no ' + method);
            answer = {id, ok: stringify(await (f as (request: Request) => unknown).call(self.tool, parse(request)))};
        } catch (x) { answer = {id, error: String((x as Error | null)?.message || x).slice(0, 300)}; }
        post(answer);
    });
})()
