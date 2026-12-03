(function (ticket, poll) {
    'use strict';

    const key = '__xustTimetableRequest';
    const current = window[key];
    if (poll) {
        if (!current || current.ticket !== ticket) return '';
        if (current.result === null) return null;
        delete window[key];
        return current.result;
    }

    const base = '/jwglxt/kbcx/';
    const path = location.pathname;
    const offset = path.indexOf(base);
    if (offset < 0 || (offset > 0 && !path.startsWith('/webvpn/'))) return false;
    const year = document.querySelector('select#xnm, select[name="xnm"], select#xn, select[name="xn"]');
    const term = document.querySelector('select#xqm, select[name="xqm"], select#xq, select[name="xq"]');
    const xnm = year && /^[2][0]\d{2}(?:[-–—]20\d{2})?$/.test(year.value) ? year.value.slice(0, 4) : '';
    const xqm = term && /^(?:1|2|3|12)$/.test(term.value) ? term.value : '';
    if (!xnm || !xqm) return false;

    const job = {ticket, result: null};
    window[key] = job;
    const fields = ['kcmc', 'xqj', 'xqjmc', 'jcs', 'jc', 'zcd', 'cdmc', 'jxcdmc', 'xm', 'jsxm', 'xqmc', 'xnm', 'xqm'];
    const parameters = 'xnm=' + xnm + '&xqm=' + xqm + '&kzlx=ck&xsdm=';
    (async () => {
        try {
            for (const endpoint of ['xskbcx_cxXsgrkb.html', 'xskbcx_cxXsKb.html']) {
                const controller = typeof AbortController === 'function' ? new AbortController() : null;
                const timeout = setTimeout(() => controller && controller.abort(), 4500);
                try {
                    const response = await fetch(path.slice(0, offset) + base + endpoint + '?gnmkdm=N2151', {
                        method: 'POST',
                        credentials: 'same-origin',
                        redirect: 'error',
                        headers: {'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8', 'X-Requested-With': 'XMLHttpRequest'},
                        body: parameters,
                        signal: controller ? controller.signal : undefined
                    });
                    if (!response.ok) continue;
                    const text = await response.text();
                    if (text.length > 200000) continue;
                    const body = JSON.parse(text);
                    if (!body || !Array.isArray(body.kbList) || !body.kbList.length || body.kbList.length > 500) continue;
                    const kbList = [];
                    for (const item of body.kbList) {
                        const course = {};
                        if (item) for (const field of fields) {
                            const value = item[field];
                            if (typeof value === 'number' || (typeof value === 'string' && value.length <= 300)) {
                                course[field] = value;
                            }
                        }
                        kbList.push(course);
                    }
                    job.result = JSON.stringify({xnm, xqm, kbList});
                    return;
                } catch (unavailable) {
                    // Some school deployments only serve one of these two read-only routes.
                } finally {
                    clearTimeout(timeout);
                }
            }
        } finally {
            if (job.result === null) job.result = '';
        }
    })();
    return true;
})

