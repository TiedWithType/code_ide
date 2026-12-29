// First script of every worker (WORKER in host.js): runs the scripts of one tool and answers with JSON.
(() => {
    const post = self.postMessage.bind(self), load = self.importScripts.bind(self), {parse, stringify} = JSON;
    self.addEventListener('message', async e => {
        const {id, scripts, method, request} = e.data;
        let answer;
        try {
            for (const s of scripts) load(s);
            post({id, loaded: true});
            const f = self.tool && self.tool[method];
            if (typeof f !== 'function') throw new Error('no ' + method);
            answer = {id, ok: stringify(await f.call(self.tool, parse(request)))};
        } catch (x) { answer = {id, error: String(x && x.message || x).slice(0, 300)}; }
        post(answer);
    });
})()
