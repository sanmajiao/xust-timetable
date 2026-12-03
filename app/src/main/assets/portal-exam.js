(function (action, retry) {
    'use strict';
    const origin = location.origin;
    const examName = /^(?:学生|个人)?考试(?:信息查询|安排查询|安排|查询)$/;
    const teachingName = /^(?:本科)?教务系统$/;
    const openTeaching = /^(?:打开|进入)(?:本科)?教务系统$/;
    const examTab = /^考试$/;
    const interactive = 'a,button,[role="button"],[role="tab"],input[type="button"],.van-tabbar-item,.uni-tabbar__item';
    const control = interactive + ',li,div,span,h3,h4,uni-view,uni-text';
    if (retry) window.__xustExamClicked = null;
    const seen = window.__xustExamClicked || (window.__xustExamClicked = new WeakSet());
    const reachedTab = window.__xustExamTabs || (window.__xustExamTabs = new WeakSet());
    const fields = [
        /^(课程|课程名称|课程名|考试科目|科目|科目名称|kcmc)$/,
        /^(考试时间|考试时段|考试时间段|时间|kssj)$/,
        /^(考试日期|考试日期时间|日期|ksrq)$/,
        /^(开始时间|考试开始时间|kssjkssj)$/,
        /^(结束时间|考试结束时间|jssj|ksjssj)$/,
        /^(考试地点|考试场地|考试教室|考场|地点|场地|教室|cdmc|jxcdmc|kcdm)$/,
        /^(座位|座位号|座号|考试座位|考试座位号|zwh)$/
    ];

    const visible = node => node.getClientRects().length > 0 &&
        node.ownerDocument.defaultView.getComputedStyle(node).visibility === 'visible' &&
        !node.closest('[hidden],[aria-hidden="true"],[inert]');
    const text = node => (node.innerText || node.value || node.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
    const compact = node => text(node).replace(/\s+/g, '');

    const query = /^(查询|查找|搜索)$/;

    function kind(node) {
        const label = compact(node);
        const key = (node.getAttribute('aria-describedby') || node.getAttribute('data-field') || node.id)
            .replace(/^.*_/, '');
        for (let i = 0; i < fields.length; i++) {
            if (fields[i].test(label) || fields[i].test(key)) return i;
        }
        return -1;
    }

    function getRows(table) {
        const result = [];
        let header = [];
        let constrained = false;
        for (const row of table.rows) {
            if (!visible(row)) continue;
            const fields = [];
            const values = [];
            let isHeader = false;
            for (const cell of row.cells) {
                if (!visible(cell)) continue;
                isHeader = isHeader || cell.tagName === 'TH' || cell.getAttribute('role') === 'columnheader';
                fields.push(kind(cell));
                values.push(text(cell));
            }
            if (isHeader) {
                if (fields.includes(0) && (fields.includes(1) || (fields.includes(2) && fields.includes(3)))) {
                    header = fields;
                }
                continue;
            }
            const columns = fields.includes(0) ? fields : header;
            if (!columns.includes(0) || !(columns.includes(1) || (columns.includes(2) && columns.includes(3)))) continue;
            const at = key => values[columns.indexOf(key)] || '';
            const course = at(0);
            const when = (at(2) + ' ' + (at(1) || (at(3) + (at(4) ? '-' + at(4) : '')))).trim();
            if (!course || !when || course === '课程名称') continue;
            if (values.length === 1 || course.length > 160 || when.length > 160) {
                constrained = true;
                continue;
            }
            result.push([course, when, at(5), at(6)]);
            if (result.length > 200) return {blocked: true, result: []};
        }
        return {blocked: constrained, result};
    }

    function clickable(node) {
        return node.closest(interactive + ',li') || node;
    }

    function find(root, pattern, actionOnly = false) {
        let match = null;
        for (const node of root.querySelectorAll(control)) {
            if (!visible(node) || node.closest('[disabled],[aria-disabled="true"]') || !pattern.test(compact(node))) continue;
            if (actionOnly && seen.has(clickable(node))) continue;
            if (node.matches(interactive)) return node;
            match = node;
        }
        return match;
    }

    function tabIsActive(node) {
        return node && Boolean(node.closest('[aria-selected="true"],[aria-current="page"],.active,.selected,.van-tabbar-item--active,.uni-tabbar__item--active'));
    }

    const candidates = [];
    let blocked = false;
    let target = null;
    let tabDocument = null;
    let status = 'search';
    function scan(doc, depth) {
        if (!doc || depth > 2 || doc.location.origin !== origin) return;
        const path = doc.location.pathname;
        for (const password of doc.querySelectorAll('input[type="password"]')) {
            if (visible(password)) return;
        }
        if (/\/auth(?:server|\/)|\/login|\/slogin/i.test(path)) return;
        const academic = path.includes('/jwglxt/');
        const teaching = path.includes('/app.php/portal_v3/home');
        let examHeading = false;
        for (const heading of doc.querySelectorAll('h1,h2,h3,.page-header,.panel-title')) {
            if (visible(heading) && examName.test(compact(heading))) examHeading = true;
        }
        const launch = academic || teaching ? find(doc, openTeaching, true) : null;
        const tab = academic || teaching ? find(doc, examTab) : null;
        const mobileExam = !launch && (reachedTab.has(doc) || tabIsActive(tab));
        const examPage = (academic && (/\/(?:kwgl|ksgl)\//.test(path) ||
            /考试(?:信息|安排|时间)/.test(doc.title) || examHeading)) || mobileExam;
        const busy = doc.querySelector('.loading[style*="block"],[aria-busy="true"]');
        if (!target && !examPage) {
            if (launch) target = launch;
            else if (tab && !seen.has(clickable(tab))) {
                target = tab;
                tabDocument = doc;
            }
        }
        if (examPage) {
            status = 'exam';
            if (busy && visible(busy)) return;
            for (const table of doc.querySelectorAll('table')) {
                if (!visible(table)) continue;
                const page = getRows(table);
                blocked = blocked || page.blocked;
                if (page.result.length) candidates.push(page.result);
            }
            const next = doc.querySelector('.ui-pg-button[id^="next_"]:not(.ui-state-disabled),li.next:not(.disabled) > a');
            if (next && visible(next)) blocked = true;
            if (!target) target = find(doc, query, true);
        }
        if (academic && !examPage && !target) {
            target = find(doc, examName, true) || find(doc, /^信息查询$/, true);
        }
        if (teaching && !examPage && !target) {
            const direct = find(doc, /^直接打开$/, true);
            if (direct) {
                for (let panel = direct.parentElement; panel && panel !== doc.body; panel = panel.parentElement) {
                    const title = compact(panel);
                    if (title.length > 1000) break;
                    if (/基本信息/.test(title) && (find(panel, teachingName) || find(panel, examName))) {
                        if (!target) target = direct;
                        break;
                    }
                }
            }
            if (!target) target = find(doc, examName, true) || find(doc, teachingName, true) || find(doc, /^教务应用$/, true);
        }
        for (const frame of doc.querySelectorAll('iframe,frame')) {
            if (visible(frame)) scan(frame.contentDocument, depth + 1);
        }
    }
    scan(document, 0);
    if (blocked) return 'partial';
    if (candidates.length) {
        const first = JSON.stringify(candidates[0]);
        for (const other of candidates) if (JSON.stringify(other) !== first) return 'multiple';
        return candidates[0];
    }
    if (target) {
        if (!action) return 'ready';
        const button = clickable(target);
        seen.add(button);
        if (tabDocument) reachedTab.add(tabDocument);
        button.click();
    }
    return status;
})

